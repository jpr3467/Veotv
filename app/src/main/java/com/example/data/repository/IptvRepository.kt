package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.ChannelDao
import com.example.data.local.ChannelEntity
import com.example.data.local.EpgDao
import com.example.data.local.EpgProgramEntity
import com.example.data.local.PlaylistDao
import com.example.data.local.PlaylistEntity
import com.example.data.local.VortexDatabase
import com.example.data.local.WatchHistoryDao
import com.example.data.local.WatchHistoryEntity
import com.example.model.Channel
import com.example.model.EpgProgram
import com.example.model.Playlist
import com.example.model.PlaylistSourceType
import com.example.model.StreamCategory
import com.example.model.WatchHistoryItem
import com.example.parser.M3uParser
import com.example.parser.ParsedM3uPlaylist
import com.example.parser.XmltvEpgParser
import com.example.security.CredentialCipher
import com.example.security.KeystoreCredentialCipher
import com.example.security.UrlCredentialSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

data class PlayableStream(
    val channel: Channel,
    val streamUrl: String,
    val headers: Map<String, String>
)

class IptvRepository(
    private val context: Context,
    private val database: VortexDatabase = VortexDatabase.getInstance(context),
    private val cipher: CredentialCipher = KeystoreCredentialCipher(),
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val playlistDao: PlaylistDao = database.playlistDao()
    private val channelDao: ChannelDao = database.channelDao()
    private val epgDao: EpgDao = database.epgDao()
    private val historyDao: WatchHistoryDao = database.watchHistoryDao()

    fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().map { list -> list.map { it.toDomain() } }

    fun observeActiveChannels(): Flow<List<Channel>> =
        channelDao.observeActiveChannels().map { list -> list.map { it.toDomain() } }

    fun observeFavoriteChannels(): Flow<List<Channel>> =
        channelDao.observeFavoriteChannels().map { list -> list.map { it.toDomain() } }

    fun observeEpgWindow(fromMillis: Long, toMillis: Long): Flow<List<EpgProgram>> =
        epgDao.observeProgramsInWindow(fromMillis, toMillis).map { list -> list.map { it.toDomain() } }

    fun observeWatchHistory(): Flow<List<WatchHistoryItem>> =
        historyDao.observeWatchHistory().map { list ->
            list.mapNotNull { joined ->
                val ch = joined.channel ?: return@mapNotNull null
                WatchHistoryItem(
                    channel = ch.toDomain(),
                    watchedAtMillis = joined.history.watchedAtMillis,
                    lastPositionMillis = joined.history.lastPositionMillis
                )
            }
        }

    suspend fun importPlaylistFromUrl(
        name: String,
        url: String,
        epgUrl: String? = null,
        username: String = "",
        password: String = "",
        userAgent: String = ""
    ): Result<Playlist> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = url.trim()
            require(cleanUrl.startsWith("http://", ignoreCase = true) || cleanUrl.startsWith("https://", ignoreCase = true)) {
                "La URL debe comenzar con http:// o https://"
            }

            val headers = buildRequestHeaders(username, password, userAgent)
            val parsed = downloadAndParseM3u(cleanUrl, headers, name.ifBlank { "Lista IPTV" })
            require(parsed.channels.isNotEmpty()) {
                "No se encontraron canales válidos en la lista M3U/M3U8."
            }

            val resolvedEpg = epgUrl?.trim()?.takeIf { it.isNotEmpty() } ?: parsed.detectedEpgUrl
            val now = System.currentTimeMillis()
            val entity = PlaylistEntity(
                name = name.trim().ifEmpty { derivePlaylistNameFromUrl(cleanUrl) },
                sourceType = PlaylistSourceType.URL.name,
                maskedSource = UrlCredentialSanitizer.maskUrlForDisplay(cleanUrl),
                encryptedSource = cipher.encrypt(cleanUrl),
                encryptedUsername = cipher.encrypt(username.trim()),
                encryptedPassword = cipher.encrypt(password),
                encryptedCustomHeaders = cipher.encrypt(encodeHeaders(headers)),
                epgUrl = resolvedEpg,
                channelCount = parsed.channels.size,
                lastUpdatedMillis = now,
                isActive = true
            )

            val playlistId = playlistDao.insertPlaylist(entity)
            val channelEntities = parsed.toChannelEntities(playlistId, cipher)
            channelDao.replaceChannelsForPlaylist(playlistId, channelEntities)

            if (!resolvedEpg.isNullOrBlank()) {
                runCatching { downloadAndStoreEpg(playlistId, resolvedEpg, headers) }
            }

            entity.copy(id = playlistId).toDomain()
        }
    }

    suspend fun importPlaylistFromUri(
        name: String,
        uri: Uri,
        displayFileName: String,
        epgUrl: String? = null
    ): Result<Playlist> = withContext(Dispatchers.IO) {
        runCatching {
            val playlistsDir = File(context.filesDir, "playlists").apply { mkdirs() }
            val localFile = File(playlistsDir, "${UUID.randomUUID()}.m3u")

            context.contentResolver.openInputStream(uri)?.use { input ->
                localFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("No se pudo leer el archivo seleccionado.")

            val parsed = FileInputStream(localFile).use { stream ->
                M3uParser.parse(stream, sourceUrlHint = null, fallbackTitle = name.ifBlank { displayFileName })
            }
            require(parsed.channels.isNotEmpty()) {
                localFile.delete()
                "El archivo no contiene canales M3U/M3U8 válidos."
            }

            val resolvedEpg = epgUrl?.trim()?.takeIf { it.isNotEmpty() } ?: parsed.detectedEpgUrl
            val now = System.currentTimeMillis()
            val entity = PlaylistEntity(
                name = name.trim().ifEmpty { displayFileName.substringBeforeLast('.') },
                sourceType = PlaylistSourceType.LOCAL_FILE.name,
                maskedSource = displayFileName,
                encryptedSource = cipher.encrypt(localFile.absolutePath),
                epgUrl = resolvedEpg,
                channelCount = parsed.channels.size,
                lastUpdatedMillis = now,
                isActive = true
            )

            val playlistId = playlistDao.insertPlaylist(entity)
            val channelEntities = parsed.toChannelEntities(playlistId, cipher)
            channelDao.replaceChannelsForPlaylist(playlistId, channelEntities)

            if (!resolvedEpg.isNullOrBlank()) {
                runCatching { downloadAndStoreEpg(playlistId, resolvedEpg, emptyMap()) }
            }

            entity.copy(id = playlistId).toDomain()
        }
    }

    suspend fun updatePlaylist(
        playlistId: Long,
        newName: String,
        newUrlOrPath: String?,
        newEpgUrl: String?,
        newUsername: String?,
        newPassword: String?,
        newUserAgent: String?,
        clearCredentials: Boolean = false
    ): Result<Playlist> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = playlistDao.getPlaylistById(playlistId)
                ?: throw IllegalArgumentException("Lista no encontrada.")

            val isUrl = existing.sourceType == PlaylistSourceType.URL.name
            val resolvedSource = if (isUrl && !newUrlOrPath.isNullOrBlank() && !newUrlOrPath.contains("••••")) {
                val trimmed = newUrlOrPath.trim()
                require(trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                    "La URL debe comenzar con http:// o https://"
                }
                trimmed
            } else {
                cipher.decrypt(existing.encryptedSource)
            }

            val resolvedUser = when {
                clearCredentials -> ""
                newUsername != null -> newUsername.trim()
                else -> cipher.decrypt(existing.encryptedUsername)
            }
            val resolvedPass = when {
                clearCredentials -> ""
                !newPassword.isNullOrEmpty() -> newPassword
                else -> cipher.decrypt(existing.encryptedPassword)
            }
            val existingHeaders = decodeHeaders(cipher.decrypt(existing.encryptedCustomHeaders))
            val resolvedUserAgent = when {
                clearCredentials -> ""
                newUserAgent != null -> newUserAgent.trim()
                else -> existingHeaders["User-Agent"].orEmpty()
            }
            val headers = buildRequestHeaders(resolvedUser, resolvedPass, resolvedUserAgent)

            val updatedEntity = existing.copy(
                name = newName.trim().ifEmpty { existing.name },
                maskedSource = if (isUrl) UrlCredentialSanitizer.maskUrlForDisplay(resolvedSource) else existing.maskedSource,
                encryptedSource = cipher.encrypt(resolvedSource),
                encryptedUsername = cipher.encrypt(resolvedUser),
                encryptedPassword = cipher.encrypt(resolvedPass),
                encryptedCustomHeaders = cipher.encrypt(encodeHeaders(headers)),
                epgUrl = newEpgUrl?.trim()?.takeIf { it.isNotEmpty() },
                lastUpdatedMillis = System.currentTimeMillis()
            )
            playlistDao.updatePlaylist(updatedEntity)

            if (isUrl && !newUrlOrPath.isNullOrBlank() && !newUrlOrPath.contains("••••")) {
                val parsed = downloadAndParseM3u(resolvedSource, headers, updatedEntity.name)
                if (parsed.channels.isNotEmpty()) {
                    channelDao.replaceChannelsForPlaylist(playlistId, parsed.toChannelEntities(playlistId, cipher))
                    playlistDao.updatePlaylist(updatedEntity.copy(channelCount = parsed.channels.size))
                }
            }

            val epg = updatedEntity.epgUrl
            if (!epg.isNullOrBlank()) {
                runCatching { downloadAndStoreEpg(playlistId, epg, headers) }
            }

            playlistDao.getPlaylistById(playlistId)!!.toDomain()
        }
    }

    suspend fun refreshPlaylist(playlistId: Long): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = playlistDao.getPlaylistById(playlistId)
                ?: throw IllegalArgumentException("Lista no encontrada.")
            val source = cipher.decrypt(existing.encryptedSource)
            val headers = decodeHeaders(cipher.decrypt(existing.encryptedCustomHeaders))

            val parsed = if (existing.sourceType == PlaylistSourceType.URL.name) {
                downloadAndParseM3u(source, headers, existing.name)
            } else {
                val file = File(source)
                require(file.exists()) { "El archivo local guardado ya no está disponible." }
                FileInputStream(file).use { M3uParser.parse(it, null, existing.name) }
            }

            require(parsed.channels.isNotEmpty()) {
                "La lista actualizada no devolvió canales válidos."
            }

            channelDao.replaceChannelsForPlaylist(playlistId, parsed.toChannelEntities(playlistId, cipher))
            val resolvedEpg = existing.epgUrl ?: parsed.detectedEpgUrl
            playlistDao.updatePlaylist(
                existing.copy(
                    epgUrl = resolvedEpg,
                    channelCount = parsed.channels.size,
                    lastUpdatedMillis = System.currentTimeMillis()
                )
            )

            if (!resolvedEpg.isNullOrBlank()) {
                runCatching { downloadAndStoreEpg(playlistId, resolvedEpg, headers) }
            }

            parsed.channels.size
        }
    }

    suspend fun refreshEpgForPlaylist(playlistId: Long): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = playlistDao.getPlaylistById(playlistId)
                ?: throw IllegalArgumentException("Lista no encontrada.")
            val epgUrl = existing.epgUrl
                ?: throw IllegalStateException("Esta lista no tiene una fuente EPG configurada.")
            val headers = decodeHeaders(cipher.decrypt(existing.encryptedCustomHeaders))
            downloadAndStoreEpg(playlistId, epgUrl, headers)
        }
    }

    suspend fun deletePlaylist(playlistId: Long) = withContext(Dispatchers.IO) {
        val existing = playlistDao.getPlaylistById(playlistId)
        if (existing != null && existing.sourceType == PlaylistSourceType.LOCAL_FILE.name) {
            val path = cipher.decrypt(existing.encryptedSource)
            runCatching { if (path.isNotBlank()) File(path).delete() }
        }
        playlistDao.deletePlaylistById(playlistId)
    }

    suspend fun setPlaylistActive(playlistId: Long, active: Boolean) = withContext(Dispatchers.IO) {
        playlistDao.setPlaylistActive(playlistId, active)
    }

    suspend fun toggleFavorite(channelId: Long, favorite: Boolean) = withContext(Dispatchers.IO) {
        channelDao.setFavorite(channelId, favorite)
    }

    suspend fun resolvePlayableStream(channelId: Long): PlayableStream? = withContext(Dispatchers.IO) {
        val entity = channelDao.getChannelById(channelId) ?: return@withContext null
        val streamUrl = cipher.decrypt(entity.encryptedStreamUrl)
        if (streamUrl.isBlank()) return@withContext null

        val playlist = playlistDao.getPlaylistById(entity.playlistId)
        val playlistHeaders = playlist?.let { decodeHeaders(cipher.decrypt(it.encryptedCustomHeaders)) }.orEmpty()
        val channelHeaders = decodeHeaders(cipher.decrypt(entity.encryptedHeaders))

        val mergedHeaders = LinkedHashMap<String, String>().apply {
            putAll(playlistHeaders)
            putAll(channelHeaders)
        }
        PlayableStream(
            channel = entity.toDomain(),
            streamUrl = streamUrl,
            headers = mergedHeaders
        )
    }

    suspend fun recordWatchHistory(channelId: Long, playlistId: Long, positionMillis: Long = 0L) =
        withContext(Dispatchers.IO) {
            historyDao.upsertHistory(
                WatchHistoryEntity(
                    channelId = channelId,
                    playlistId = playlistId,
                    watchedAtMillis = System.currentTimeMillis(),
                    lastPositionMillis = positionMillis
                )
            )
        }

    suspend fun clearWatchHistory() = withContext(Dispatchers.IO) {
        historyDao.clearHistory()
    }

    suspend fun getUpcomingEpgForChannel(channel: Channel): List<EpgProgram> = withContext(Dispatchers.IO) {
        val key = channel.tvgId.ifBlank { channel.tvgName.ifBlank { channel.name } }.lowercase()
        if (key.isBlank()) return@withContext emptyList()
        epgDao.getUpcomingForChannel(key, System.currentTimeMillis()).map { it.toDomain() }
    }

    private fun downloadAndParseM3u(
        url: String,
        headers: Map<String, String>,
        fallbackName: String
    ): ParsedM3uPlaylist {
        val reqBuilder = Request.Builder().url(url)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Error del servidor (${response.code}) al descargar la lista.")
            }
            val body = response.body ?: throw IllegalStateException("Respuesta vacía del servidor.")
            return body.byteStream().use { stream ->
                M3uParser.parse(stream, sourceUrlHint = url, fallbackTitle = fallbackName)
            }
        }
    }

    private suspend fun downloadAndStoreEpg(
        playlistId: Long,
        epgUrl: String,
        headers: Map<String, String>
    ): Int {
        val reqBuilder = Request.Builder().url(epgUrl)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Error HTTP ${response.code} al descargar guía EPG.")
            }
            val body = response.body ?: return 0
            val programs = body.byteStream().use { XmltvEpgParser.parse(it) }
            val entities = programs.map { p ->
                EpgProgramEntity(
                    playlistId = playlistId,
                    channelEpgId = p.channelId,
                    title = p.title,
                    description = p.description,
                    category = p.category,
                    startTimeMillis = p.startTimeMillis,
                    endTimeMillis = p.endTimeMillis
                )
            }
            epgDao.replaceProgramsForPlaylist(playlistId, entities)
            return entities.size
        }
    }

    private fun buildRequestHeaders(
        username: String,
        password: String,
        userAgent: String
    ): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        UrlCredentialSanitizer.buildAuthHeader(username, password)?.let {
            map["Authorization"] = it
        }
        if (userAgent.isNotBlank()) {
            map["User-Agent"] = userAgent.trim()
        }
        return map
    }

    private fun encodeHeaders(headers: Map<String, String>): String {
        if (headers.isEmpty()) return ""
        return headers.entries.joinToString("\n") { "${it.key}=${it.value}" }
    }

    private fun decodeHeaders(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        raw.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                map[line.substring(0, idx)] = line.substring(idx + 1)
            }
        }
        return map
    }

    private fun derivePlaylistNameFromUrl(url: String): String {
        val segment = url.substringAfterLast('/').substringBefore('?')
        return segment.substringBeforeLast('.').ifBlank { "Lista IPTV" }
    }

    private fun ParsedM3uPlaylist.toChannelEntities(
        playlistId: Long,
        cipher: CredentialCipher
    ): List<ChannelEntity> {
        return channels.mapIndexed { index, ch ->
            val hasLogo = ch.logoUrl.isNotBlank()
            val isPriorityCategory = ch.category in listOf(
                StreamCategory.NACIONALES,
                StreamCategory.DEPORTES,
                StreamCategory.NOTICIAS,
                StreamCategory.PELICULAS
            )
            ChannelEntity(
                playlistId = playlistId,
                name = ch.name,
                tvgId = ch.tvgId,
                tvgName = ch.tvgName,
                logoUrl = ch.logoUrl,
                rawGroupTitle = ch.rawGroupTitle,
                category = ch.category.name,
                maskedStreamUrl = UrlCredentialSanitizer.maskUrlForDisplay(ch.streamUrl),
                encryptedStreamUrl = cipher.encrypt(ch.streamUrl),
                encryptedHeaders = cipher.encrypt(encodeHeaders(ch.headers)),
                language = ch.language,
                country = ch.country,
                isFavorite = false,
                isFeatured = (hasLogo && isPriorityCategory) || index < 12,
                sortOrder = index
            )
        }
    }

    private fun PlaylistEntity.toDomain(): Playlist = Playlist(
        id = id,
        name = name,
        sourceType = if (sourceType == PlaylistSourceType.LOCAL_FILE.name) {
            PlaylistSourceType.LOCAL_FILE
        } else {
            PlaylistSourceType.URL
        },
        maskedSource = maskedSource,
        epgUrl = epgUrl,
        channelCount = channelCount,
        lastUpdatedMillis = lastUpdatedMillis,
        isActive = isActive,
        hasCredentials = encryptedUsername.isNotEmpty() || encryptedPassword.isNotEmpty()
    )

    private fun ChannelEntity.toDomain(): Channel = Channel(
        id = id,
        playlistId = playlistId,
        name = name,
        tvgId = tvgId,
        tvgName = tvgName,
        logoUrl = logoUrl,
        rawGroupTitle = rawGroupTitle,
        category = StreamCategory.fromStorage(category),
        maskedStreamUrl = maskedStreamUrl,
        language = language,
        country = country,
        isFavorite = isFavorite,
        isFeatured = isFeatured,
        sortOrder = sortOrder
    )

    private fun EpgProgramEntity.toDomain(): EpgProgram = EpgProgram(
        id = id,
        channelEpgId = channelEpgId,
        title = title,
        description = description,
        category = category,
        startTimeMillis = startTimeMillis,
        endTimeMillis = endTimeMillis
    )
}
