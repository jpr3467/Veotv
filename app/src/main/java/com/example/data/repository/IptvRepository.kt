package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.AddonDao
import com.example.data.local.AddonEntity
import com.example.data.local.ChannelDao
import com.example.data.local.ChannelEntity
import com.example.data.local.EpgDao
import com.example.data.local.EpgProgramEntity
import com.example.data.local.PlaylistDao
import com.example.data.local.PlaylistEntity
import com.example.data.local.VortexDatabase
import com.example.data.local.VodWatchProgressEntity
import com.example.data.local.WatchHistoryDao
import com.example.data.local.WatchHistoryEntity
import com.example.model.AddonCatalogSpec
import com.example.model.AddonEpisode
import com.example.model.AddonMediaItem
import com.example.model.AddonMetaDetail
import com.example.model.AddonPlatform
import com.example.model.AddonStreamOption
import com.example.model.AddonStreamsFetchResult
import com.example.model.AddonSubtitleTrack
import com.example.model.Channel
import com.example.model.DebridProvider
import com.example.model.EpgProgram
import com.example.model.InstalledAddon
import com.example.model.Playlist
import com.example.model.PlaylistSourceType
import com.example.model.StreamCategory
import com.example.model.TorrentBridgeConfig
import com.example.model.VodSourceOption
import com.example.model.VodWatchProgress
import com.example.model.WatchHistoryItem
import com.example.parser.M3uParser
import com.example.parser.M3uTitleCleaner
import com.example.parser.ParsedM3uPlaylist
import com.example.parser.SpanishSynopsisTranslator
import com.example.parser.StremioAddonClient
import com.example.parser.XmltvEpgParser
import com.example.player.HttpHeaderSanitizer
import com.example.security.CredentialCipher
import com.example.security.KeystoreCredentialCipher
import com.example.security.UrlCredentialSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.EnumSet
import java.util.UUID
import java.util.concurrent.TimeUnit

data class PlayableStream(
    val channel: Channel,
    val streamUrl: String,
    val headers: Map<String, String>,
    val externalSubtitles: List<AddonSubtitleTrack> = emptyList(),
    val isVod: Boolean = false,
    val overview: String = "",
    val seasonEpisodeLabel: String = "",
    val sourceLabel: String = ""
)

data class AddonCatalogBundle(
    val allItems: List<AddonMediaItem> = emptyList(),
    val estrenosItems: List<AddonMediaItem> = emptyList(),
    val topItems: List<AddonMediaItem> = emptyList(),
    val musicItems: List<AddonMediaItem> = emptyList(),
    val hasMore: Boolean = false
)

data class SyncableUrlPlaylist(
    val id: Long,
    val name: String,
    val sourceUrl: String,
    val epgUrl: String?,
    val userAgent: String,
    val isActive: Boolean
)

data class SyncableAddon(
    val id: Long,
    val addonId: String,
    val name: String,
    val platform: AddonPlatform,
    val manifestUrl: String,
    val isEnabled: Boolean
)

class IptvRepository(
    private val context: Context,
    private val database: VortexDatabase = VortexDatabase.getInstance(context),
    private val cipher: CredentialCipher = KeystoreCredentialCipher(context),
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    private val playlistDownloadClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    private val priorityCategories: Set<StreamCategory> = EnumSet.of(
        StreamCategory.NACIONALES,
        StreamCategory.DEPORTES,
        StreamCategory.NOTICIAS,
        StreamCategory.PELICULAS
    )
    private val playlistDao: PlaylistDao = database.playlistDao()
    private val channelDao: ChannelDao = database.channelDao()
    private val epgDao: EpgDao = database.epgDao()
    private val historyDao: WatchHistoryDao = database.watchHistoryDao()
    private val addonDao: AddonDao = database.addonDao()
    private val vodProgressDao = database.vodWatchProgressDao()
    private val bridgePrefs = context.getSharedPreferences("vortex_torrent_bridge_prefs", Context.MODE_PRIVATE)
    private val addonClient = StremioAddonClient(okHttpClient)
    private val spanishTranslator = SpanishSynopsisTranslator(okHttpClient)

    fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().map { list -> list.map { it.toDomain() } }

    fun observeActiveChannelCount(): Flow<Int> =
        channelDao.observeActiveChannelCount()

    fun observeCategoryCounts(): Flow<Map<StreamCategory, Int>> =
        channelDao.observeCategoryCounts().map { tuples ->
            val map = StreamCategory.entries.associateWith { 0 }.toMutableMap()
            tuples.forEach { tuple ->
                map[StreamCategory.fromStorage(tuple.category)] = tuple.total
            }
            map
        }

    fun observeFeaturedChannels(limit: Int = 20): Flow<List<Channel>> =
        channelDao.observeFeaturedChannels(limit).map { list -> list.map { it.toDomain() } }

    fun observeChannelsByCategoryPaged(category: StreamCategory?, limit: Int): Flow<List<Channel>> =
        channelDao.observeChannelsByCategoryPaged(category?.name, limit).map { list ->
            list.map { it.toDomain() }
        }

    fun observeVodMoviesCount(): Flow<Int> = channelDao.observeVodMoviesCount()

    fun observeVodSeriesCount(): Flow<Int> = channelDao.observeVodSeriesCount()

    fun observeMoviesAndSeriesPaged(
        subCategory: StreamCategory?,
        query: String,
        limit: Int
    ): Flow<List<Channel>> =
        channelDao.observeMoviesAndSeriesPaged(subCategory?.name, query.trim(), limit).map { list ->
            list.map { it.toDomain() }
        }

    fun observeMusicAndConcertChannels(limit: Int = 25): Flow<List<Channel>> =
        channelDao.observeMusicAndConcertChannels(limit).map { list -> list.map { it.toDomain() } }

    fun observeLiveChannelsMatchingQuery(query: String, limit: Int = 30): Flow<List<Channel>> =
        channelDao.observeLiveChannelsMatchingQuery(query.trim(), limit).map { list ->
            list.map { it.toDomain() }
        }

    fun searchActiveChannelsPaged(query: String, limit: Int): Flow<List<Channel>> =
        channelDao.searchActiveChannelsPaged(query.trim(), limit).map { list ->
            list.map { it.toDomain() }
        }

    fun observeQuickSwitcherChannels(limit: Int = 80): Flow<List<Channel>> =
        channelDao.observeQuickSwitcherChannels(limit).map { list ->
            list.map { it.toDomain() }
        }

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

    fun observeAddons(): Flow<List<InstalledAddon>> =
        addonDao.observeAddons().map { list -> list.map { it.toDomain() } }

    fun observeVodWatchHistory(): Flow<List<VodWatchProgress>> =
        vodProgressDao.observeAllProgress().map { list -> list.map { it.toDomain() } }

    suspend fun getAllVodWatchProgressOnce(): List<VodWatchProgress> = withContext(Dispatchers.IO) {
        vodProgressDao.getAllProgressOnce().map { it.toDomain() }
    }

    suspend fun getVodWatchProgress(mediaKey: String): VodWatchProgress? = withContext(Dispatchers.IO) {
        vodProgressDao.getByMediaKey(mediaKey)?.toDomain()
    }

    suspend fun saveVodWatchProgress(progress: VodWatchProgress) = withContext(Dispatchers.IO) {
        vodProgressDao.upsertProgress(progress.toEntity())
    }

    suspend fun saveVodWatchProgressIfNewer(progress: VodWatchProgress) = withContext(Dispatchers.IO) {
        val existing = vodProgressDao.getByMediaKey(progress.mediaKey)
        if (existing == null || progress.updatedAtMillis > existing.updatedAtMillis) {
            vodProgressDao.upsertProgress(progress.toEntity())
        }
    }

    suspend fun deleteVodWatchProgress(mediaKey: String) = withContext(Dispatchers.IO) {
        vodProgressDao.deleteByMediaKey(mediaKey)
    }

    suspend fun clearVodWatchHistory() = withContext(Dispatchers.IO) {
        vodProgressDao.clearAll()
    }

    fun getTorrentBridgeConfig(): TorrentBridgeConfig {
        val torrUrl = bridgePrefs.getString("torrserver_url", "").orEmpty().trim()
        val providerName = bridgePrefs.getString("debrid_provider", DebridProvider.NONE.name).orEmpty()
        val provider = DebridProvider.entries.firstOrNull { it.name == providerName } ?: DebridProvider.NONE
        val encToken = bridgePrefs.getString("debrid_token_enc", "").orEmpty()
        return TorrentBridgeConfig(
            torrServerUrl = torrUrl,
            debridProvider = provider,
            hasDebridToken = encToken.isNotBlank()
        )
    }

    fun saveTorrentBridgeConfig(
        torrServerUrl: String,
        debridProvider: DebridProvider,
        debridToken: String?
    ): TorrentBridgeConfig {
        val cleanTorr = torrServerUrl.trim().trimEnd('/')
        val editor = bridgePrefs.edit()
            .putString("torrserver_url", cleanTorr)
            .putString("debrid_provider", debridProvider.name)
        if (debridToken != null) {
            val cleanToken = debridToken.trim()
            if (cleanToken.isBlank()) {
                editor.remove("debrid_token_enc")
            } else {
                editor.putString("debrid_token_enc", cipher.encrypt(cleanToken))
            }
        }
        editor.apply()
        return getTorrentBridgeConfig()
    }

    suspend fun resolveTorrentSourceToHttp(source: VodSourceOption): Result<VodSourceOption> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cfg = getTorrentBridgeConfig()
                if (cfg.torrServerUrl.startsWith("http://", true) || cfg.torrServerUrl.startsWith("https://", true)) {
                    val directUrl = addonClient.buildTorrServerStreamUrl(
                        torrServerBaseUrl = cfg.torrServerUrl,
                        infoHash = source.infoHash,
                        fileIdx = source.fileIdx,
                        title = source.title
                    )
                    return@runCatching source.copy(
                        streamUrl = directUrl,
                        isTorrentP2P = false,
                        sourceBadge = "${source.sourceBadge} • TorrServer"
                    )
                }

                if (cfg.debridProvider != DebridProvider.NONE && cfg.hasDebridToken) {
                    val token = cipher.decrypt(bridgePrefs.getString("debrid_token_enc", "").orEmpty())
                    val magnet = source.magnetUri.ifBlank { "magnet:?xt=urn:btih:${source.infoHash}" }
                    val resolvedUrl = addonClient.resolveTorrentWithDebrid(
                        provider = cfg.debridProvider,
                        apiToken = token,
                        magnetUri = magnet,
                        fileIdx = source.fileIdx
                    )
                    return@runCatching source.copy(
                        streamUrl = resolvedUrl,
                        isTorrentP2P = false,
                        sourceBadge = "${source.sourceBadge} • ${cfg.debridProvider.displayName}"
                    )
                }

                throw IllegalStateException(
                    "Enlace P2P sin puente HTTP. Configura TorrServer o Debrid, o ábrelo en una app torrent externa."
                )
            }
        }

    suspend fun installAddon(manifestUrlInput: String, platform: AddonPlatform): Result<InstalledAddon> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = addonClient.fetchManifest(manifestUrlInput)
                val typesJson = JSONArray(parsed.types).toString()
                val resourcesJson = JSONArray(parsed.resources).toString()
                val catalogsArray = JSONArray().apply {
                    parsed.catalogs.forEach { cat ->
                        put(
                            JSONObject().apply {
                                put("type", cat.type)
                                put("id", cat.id)
                                put("name", cat.name)
                                put("supportsSearch", cat.supportsSearch)
                                put("genres", JSONArray(cat.genres))
                            }
                        )
                    }
                }

                val entity = AddonEntity(
                    addonId = parsed.addonId,
                    name = parsed.name,
                    version = parsed.version,
                    description = parsed.description,
                    logoUrl = parsed.logoUrl,
                    sourceType = platform.name,
                    encryptedManifestUrl = cipher.encrypt(parsed.normalizedManifestUrl),
                    maskedManifestUrl = UrlCredentialSanitizer.maskUrlForDisplay(parsed.normalizedManifestUrl),
                    baseUrl = parsed.baseUrl,
                    typesJson = typesJson,
                    resourcesJson = resourcesJson,
                    catalogsJson = catalogsArray.toString(),
                    isEnabled = true,
                    installedAtMillis = System.currentTimeMillis()
                )
                val id = addonDao.insertAddon(entity)
                entity.copy(id = id).toDomain()
            }
        }

    suspend fun setAddonEnabled(addonId: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        addonDao.setAddonEnabled(addonId, enabled)
    }

    suspend fun deleteAddon(addonId: Long) = withContext(Dispatchers.IO) {
        addonDao.deleteAddonById(addonId)
    }

    suspend fun getSyncableUrlPlaylists(): List<SyncableUrlPlaylist> = withContext(Dispatchers.IO) {
        playlistDao.getAllPlaylistsOnce().mapNotNull { entity ->
            if (entity.sourceType != PlaylistSourceType.URL.name) return@mapNotNull null
            val url = cipher.decrypt(entity.encryptedSource)
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return@mapNotNull null
            val headers = decodeHeaders(cipher.decrypt(entity.encryptedCustomHeaders))
            SyncableUrlPlaylist(
                id = entity.id,
                name = entity.name,
                sourceUrl = url,
                epgUrl = entity.epgUrl,
                userAgent = headers["User-Agent"].orEmpty(),
                isActive = entity.isActive
            )
        }
    }

    suspend fun getPlaylistSyncInfo(playlistId: Long): SyncableUrlPlaylist? = withContext(Dispatchers.IO) {
        val entity = playlistDao.getPlaylistById(playlistId) ?: return@withContext null
        if (entity.sourceType != PlaylistSourceType.URL.name) return@withContext null
        val url = cipher.decrypt(entity.encryptedSource)
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return@withContext null
        val headers = decodeHeaders(cipher.decrypt(entity.encryptedCustomHeaders))
        SyncableUrlPlaylist(
            id = entity.id,
            name = entity.name,
            sourceUrl = url,
            epgUrl = entity.epgUrl,
            userAgent = headers["User-Agent"].orEmpty(),
            isActive = entity.isActive
        )
    }

    suspend fun getSyncableAddons(): List<SyncableAddon> = withContext(Dispatchers.IO) {
        addonDao.getAllAddonsOnce().mapNotNull { entity ->
            val url = cipher.decrypt(entity.encryptedManifestUrl)
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return@mapNotNull null
            SyncableAddon(
                id = entity.id,
                addonId = entity.addonId,
                name = entity.name,
                platform = if (entity.sourceType == AddonPlatform.NUVIO.name) AddonPlatform.NUVIO else AddonPlatform.STREMIO,
                manifestUrl = url,
                isEnabled = entity.isEnabled
            )
        }
    }

    suspend fun getAddonSyncInfo(addonId: Long): SyncableAddon? = withContext(Dispatchers.IO) {
        val entity = addonDao.getAddonById(addonId) ?: return@withContext null
        val url = cipher.decrypt(entity.encryptedManifestUrl)
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return@withContext null
        SyncableAddon(
            id = entity.id,
            addonId = entity.addonId,
            name = entity.name,
            platform = if (entity.sourceType == AddonPlatform.NUVIO.name) AddonPlatform.NUVIO else AddonPlatform.STREMIO,
            manifestUrl = url,
            isEnabled = entity.isEnabled
        )
    }

    suspend fun restoreCloudPlaylistIfMissing(
        name: String,
        sourceUrl: String,
        epgUrl: String?,
        userAgent: String?,
        active: Boolean
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = sourceUrl.trim()
            val existing = getSyncableUrlPlaylists()
            if (existing.any { it.sourceUrl.equals(cleanUrl, ignoreCase = true) }) {
                return@runCatching false
            }
            val imported = importPlaylistFromUrl(
                name = name,
                url = cleanUrl,
                epgUrl = epgUrl,
                userAgent = userAgent.orEmpty()
            ).getOrThrow()
            if (!active) {
                setPlaylistActive(imported.id, false)
            }
            true
        }
    }

    suspend fun restoreCloudAddonIfMissing(
        manifestUrl: String,
        platform: AddonPlatform,
        enabled: Boolean
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = addonClient.normalizeManifestUrl(manifestUrl)
            val existing = getSyncableAddons()
            if (existing.any { it.manifestUrl.equals(normalized, ignoreCase = true) }) {
                return@runCatching false
            }
            val installed = installAddon(normalized, platform).getOrThrow()
            if (!enabled) {
                setAddonEnabled(installed.id, false)
            }
            true
        }
    }

    suspend fun loadAddonCatalogs(
        typeFilter: String? = null,
        searchQuery: String = "",
        skip: Int = 0
    ): Result<AddonCatalogBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val enabled = addonDao.getEnabledAddons()
            val domainAddons = enabled.map { it.toDomain() }
            val entityMap = enabled.associateBy { it.id }

            val typesToFetch = when (typeFilter) {
                "movie" -> listOf("movie")
                "series" -> listOf("series")
                else -> listOf("movie", "series")
            }

            if (searchQuery.isNotBlank()) {
                val trimmedQuery = searchQuery.trim()
                val searchableAddonJobs = domainAddons.flatMap { addon ->
                    val entity = entityMap[addon.id] ?: return@flatMap emptyList()
                    addon.catalogs.filter { spec ->
                        (typeFilter == null || spec.type.equals(typeFilter, ignoreCase = true)) &&
                            (spec.type == "movie" || spec.type == "series") &&
                            (spec.supportsSearch || spec.id.contains("search", ignoreCase = true))
                    }.take(4).map { spec ->
                        spec to entity
                    }
                }

                val results = coroutineScope {
                    val customJobs = searchableAddonJobs.map { (spec, entity) ->
                        async {
                            runCatching {
                                addonClient.fetchCatalog(
                                    baseUrl = entity.baseUrl,
                                    addonName = entity.name,
                                    addonDbId = entity.id,
                                    type = spec.type,
                                    catalogId = spec.id,
                                    searchQuery = trimmedQuery,
                                    catalogTag = "search"
                                ).filter { addonClient.matchesQuery(it, trimmedQuery) }
                            }.getOrDefault(emptyList())
                        }
                    }

                    val cinemetaJobs = typesToFetch.map { type ->
                        async {
                            runCatching {
                                addonClient.fetchCatalog(
                                    baseUrl = StremioAddonClient.CINEMETA_BASE_URL,
                                    addonName = "Catálogo Stremio",
                                    addonDbId = -1L,
                                    type = type,
                                    catalogId = "top",
                                    searchQuery = trimmedQuery,
                                    catalogTag = "search"
                                ).take(40)
                            }.getOrDefault(emptyList())
                        }
                    }

                    val customResults = customJobs.awaitAll().flatten()
                    val cinemetaResults = cinemetaJobs.awaitAll().flatten()
                    (customResults + cinemetaResults)
                        .distinctBy { "${it.type}:${it.id}" }
                }

                return@runCatching AddonCatalogBundle(
                    allItems = results,
                    hasMore = false
                )
            }

            // Browse mode: load full catalogs from installed addons + Cinemeta popular/recent/music feeds
            coroutineScope {
                val addonBrowseJobs = domainAddons.flatMap { addon ->
                    val entity = entityMap[addon.id] ?: return@flatMap emptyList()
                    addon.catalogs.filter { spec ->
                        (typeFilter == null || spec.type.equals(typeFilter, ignoreCase = true)) &&
                            (spec.type == "movie" || spec.type == "series")
                    }.take(5).map { spec ->
                        async {
                            runCatching {
                                addonClient.fetchCatalog(
                                    baseUrl = entity.baseUrl,
                                    addonName = addon.name,
                                    addonDbId = addon.id,
                                    type = spec.type,
                                    catalogId = spec.id,
                                    skip = skip,
                                    catalogTag = spec.name
                                ).take(50)
                            }.getOrDefault(emptyList())
                        }
                    }
                }

                val cinemetaTopJobs = typesToFetch.map { type ->
                    async {
                        runCatching {
                            addonClient.fetchCatalog(
                                baseUrl = StremioAddonClient.CINEMETA_BASE_URL,
                                addonName = "Cinemeta",
                                addonDbId = -1L,
                                type = type,
                                catalogId = "top",
                                skip = skip,
                                catalogTag = "top"
                            ).take(50)
                        }.getOrDefault(emptyList())
                    }
                }

                val cinemetaYearJobs = if (skip == 0) {
                    typesToFetch.map { type ->
                        async {
                            runCatching {
                                addonClient.fetchCatalog(
                                    baseUrl = StremioAddonClient.CINEMETA_BASE_URL,
                                    addonName = "Cinemeta",
                                    addonDbId = -1L,
                                    type = type,
                                    catalogId = "year",
                                    catalogTag = "estrenos"
                                ).take(30)
                            }.getOrDefault(emptyList())
                        }
                    }
                } else emptyList()

                val cinemetaMusicJob = if (skip == 0 && typeFilter != "series") {
                    async {
                        runCatching {
                            addonClient.fetchCatalog(
                                baseUrl = StremioAddonClient.CINEMETA_BASE_URL,
                                addonName = "Cinemeta",
                                addonDbId = -1L,
                                type = "movie",
                                catalogId = "top",
                                genre = "Music",
                                catalogTag = "music"
                            ).take(24)
                        }.getOrDefault(emptyList())
                    }
                } else null

                val addonItems = addonBrowseJobs.awaitAll().flatten()
                val topItems = cinemetaTopJobs.awaitAll().flatten()
                val yearItems = cinemetaYearJobs.awaitAll().flatten()
                val musicItems = cinemetaMusicJob?.await().orEmpty()

                val combined = (addonItems + topItems + yearItems + musicItems)
                    .distinctBy { "${it.type}:${it.id}" }

                AddonCatalogBundle(
                    allItems = combined,
                    estrenosItems = yearItems.distinctBy { "${it.type}:${it.id}" },
                    topItems = (topItems + addonItems).distinctBy { "${it.type}:${it.id}" }.take(30),
                    musicItems = musicItems.distinctBy { "${it.type}:${it.id}" },
                    hasMore = (addonItems.size + topItems.size) >= 20
                )
            }
        }
    }

    suspend fun loadAddonMeta(
        addonDbId: Long,
        type: String,
        mediaId: String,
        activeSeason: Int = 1
    ): Result<AddonMetaDetail> =
        withContext(Dispatchers.IO) {
            runCatching {
                var rawDetail: AddonMetaDetail? = null
                if (addonDbId > 0L) {
                    val primary = addonDao.getAddonById(addonDbId)
                    if (primary != null) {
                        val detail = runCatching {
                            addonClient.fetchMetaDetail(primary.baseUrl, type, mediaId)
                        }.getOrNull()
                        if (detail != null && (detail.description.isNotBlank() || detail.episodes.isNotEmpty())) {
                            rawDetail = detail
                        }
                    }
                }

                if (rawDetail == null) {
                    val enabledMetaAddons = addonDao.getEnabledAddons().filter {
                        it.resourcesJson.contains("meta", ignoreCase = true)
                    }
                    for (entity in enabledMetaAddons) {
                        val detail = runCatching {
                            addonClient.fetchMetaDetail(entity.baseUrl, type, mediaId)
                        }.getOrNull()
                        if (detail != null && (detail.description.isNotBlank() || detail.episodes.isNotEmpty())) {
                            rawDetail = detail
                            break
                        }
                    }
                }

                val finalRaw = rawDetail
                    ?: addonClient.fetchMetaDetail(StremioAddonClient.CINEMETA_BASE_URL, type, mediaId)

                spanishTranslator.localizeMetaDetail(finalRaw, activeSeason)
            }
        }

    suspend fun translateDescriptionToLatinSpanish(text: String): String =
        spanishTranslator.translateToLatinSpanish(text)

    suspend fun localizeGenresToLatinSpanish(genres: List<String>): List<String> =
        spanishTranslator.localizeGenresToLatinSpanish(genres)

    suspend fun localizeSeasonEpisodesToLatinSpanish(
        episodes: List<AddonEpisode>,
        season: Int
    ): List<AddonEpisode> = withContext(Dispatchers.IO) {
        spanishTranslator.localizeEpisodesForSeason(episodes, season)
    }

    fun looksAlreadySpanish(text: String): Boolean =
        spanishTranslator.looksAlreadySpanish(text)

    suspend fun resolveMediaMatchForM3uTitle(rawTitle: String, isSeries: Boolean): AddonMediaItem? =
        withContext(Dispatchers.IO) {
            val cleaned = M3uTitleCleaner.clean(rawTitle)
            if (cleaned.title.isBlank()) return@withContext null
            val targetType = if (isSeries) "series" else "movie"

            val enabled = addonDao.getEnabledAddons()
            val searchableAddons = enabled.map { it.toDomain() }.filter { addon ->
                addon.catalogs.any { it.type.equals(targetType, ignoreCase = true) && it.supportsSearch }
            }

            val candidates = mutableListOf<AddonMediaItem>()
            for (addon in searchableAddons.take(3)) {
                val spec = addon.catalogs.firstOrNull {
                    it.type.equals(targetType, ignoreCase = true) && it.supportsSearch
                } ?: continue
                val entity = addonDao.getAddonById(addon.id) ?: continue
                runCatching {
                    candidates += addonClient.fetchCatalog(
                        baseUrl = entity.baseUrl,
                        addonName = addon.name,
                        addonDbId = addon.id,
                        type = targetType,
                        catalogId = spec.id,
                        searchQuery = cleaned.title
                    ).filter { addonClient.matchesQuery(it, cleaned.title) }.take(8)
                }
            }

            if (candidates.isEmpty()) {
                runCatching {
                    candidates += addonClient.fetchCatalog(
                        baseUrl = StremioAddonClient.CINEMETA_BASE_URL,
                        addonName = "Cinemeta",
                        addonDbId = -1L,
                        type = targetType,
                        catalogId = "top",
                        searchQuery = cleaned.title
                    ).filter { addonClient.matchesQuery(it, cleaned.title) }.take(8)
                }
            }

            if (candidates.isEmpty()) return@withContext null

            val normalizedTarget = cleaned.title.lowercase()
            candidates.firstOrNull { item ->
                item.title.equals(cleaned.title, ignoreCase = true) &&
                    (cleaned.year == null || item.releaseInfo.contains(cleaned.year))
            } ?: candidates.firstOrNull { item ->
                item.title.lowercase().contains(normalizedTarget) ||
                    normalizedTarget.contains(item.title.lowercase())
            } ?: candidates.firstOrNull()
        }

    suspend fun loadStreamsForMedia(type: String, mediaId: String): Result<AddonStreamsFetchResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val enabled = addonDao.getEnabledAddons()
                if (enabled.isEmpty()) {
                    throw IllegalStateException("No hay addons de Stremio o Nuvio activos.")
                }

                coroutineScope {
                    val streamJobs = enabled
                        .filter {
                            val domain = it.toDomain()
                            (domain.resources.isEmpty() || domain.resources.any { r -> r.equals("stream", ignoreCase = true) }) &&
                                (domain.types.isEmpty() || domain.types.any { t -> t.equals(type, ignoreCase = true) })
                        }
                        .map { entity ->
                            async {
                                runCatching {
                                    addonClient.fetchStreams(entity.baseUrl, entity.name, type, mediaId)
                                }.getOrDefault(AddonStreamsFetchResult(emptyList(), 0))
                            }
                        }

                    val subtitleJobs = enabled
                        .filter { it.resourcesJson.contains("subtitles", ignoreCase = true) }
                        .map { entity ->
                            async {
                                runCatching {
                                    addonClient.fetchSubtitles(entity.baseUrl, type, mediaId)
                                }.getOrDefault(emptyList())
                            }
                        }

                    val fetchedResults = streamJobs.awaitAll()
                    val rawStreams = fetchedResults.flatMap { it.streams }
                    val torrentCount = fetchedResults.sumOf { it.torrentOnlyCount }
                    val extraSubs = subtitleJobs.awaitAll().flatten().distinctBy { it.url }

                    val bridgeConfig = getTorrentBridgeConfig()
                    val hasTorrServer = bridgeConfig.torrServerUrl.startsWith("http://", true) ||
                        bridgeConfig.torrServerUrl.startsWith("https://", true)

                    val bridgedStreams = rawStreams.map { opt ->
                        if (opt.isTorrentP2P && hasTorrServer && opt.infoHash.isNotBlank()) {
                            val httpUrl = addonClient.buildTorrServerStreamUrl(
                                torrServerBaseUrl = bridgeConfig.torrServerUrl,
                                infoHash = opt.infoHash,
                                fileIdx = opt.fileIdx,
                                title = opt.title
                            )
                            opt.copy(
                                streamUrl = httpUrl,
                                isTorrentP2P = false,
                                languageHint = listOfNotNull(
                                    opt.languageHint.takeIf { it.isNotBlank() },
                                    "TorrServer"
                                ).joinToString(" • ")
                            )
                        } else opt
                    }

                    val sortedStreams = bridgedStreams.sortedBy { it.isTorrentP2P }
                    val enrichedStreams = if (extraSubs.isEmpty()) {
                        sortedStreams
                    } else {
                        sortedStreams.map { opt ->
                            val combined = (opt.externalSubtitles + extraSubs).distinctBy { it.url }
                            opt.copy(externalSubtitles = combined)
                        }
                    }
                    AddonStreamsFetchResult(
                        streams = enrichedStreams,
                        torrentOnlyCount = torrentCount
                    )
                }
            }
        }

    suspend fun importPlaylistFromUrl(
        name: String,
        url: String,
        epgUrl: String? = null,
        username: String = "",
        password: String = "",
        userAgent: String = "",
        onProgress: ((String) -> Unit)? = null
    ): Result<Playlist> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = url.trim()
            require(cleanUrl.startsWith("http://", ignoreCase = true) || cleanUrl.startsWith("https://", ignoreCase = true)) {
                "La URL debe comenzar con http:// o https://"
            }

            val headers = buildRequestHeaders(username, password, userAgent)
            val fallbackName = name.ifBlank { "Lista IPTV" }
            val tempFile = File(context.cacheDir, "m3u_dl_${UUID.randomUUID()}.m3u")
            try {
                onProgress?.invoke("Descargando lista M3U...")
                downloadPlaylistToFile(cleanUrl, headers, tempFile, onProgress)

                val now = System.currentTimeMillis()
                val explicitEpg = epgUrl?.trim()?.takeIf { it.isNotEmpty() }
                val baseEntity = PlaylistEntity(
                    name = name.trim().ifEmpty { derivePlaylistNameFromUrl(cleanUrl) },
                    sourceType = PlaylistSourceType.URL.name,
                    maskedSource = UrlCredentialSanitizer.maskUrlForDisplay(cleanUrl),
                    encryptedSource = cipher.encrypt(cleanUrl),
                    encryptedUsername = cipher.encrypt(username.trim()),
                    encryptedPassword = cipher.encrypt(password),
                    encryptedCustomHeaders = cipher.encrypt(encodeHeaders(headers)),
                    epgUrl = explicitEpg,
                    channelCount = 0,
                    lastUpdatedMillis = now,
                    isActive = true
                )

                val (savedEntity, resolvedEpg) = streamFileIntoPlaylist(
                    file = tempFile,
                    sourceUrlHint = cleanUrl,
                    fallbackTitle = fallbackName,
                    existingPlaylist = null,
                    newPlaylistEntity = baseEntity,
                    explicitEpgUrl = explicitEpg,
                    emptyErrorMessage = "No se encontraron canales válidos en la lista M3U/M3U8.",
                    onProgress = onProgress
                )

                if (!resolvedEpg.isNullOrBlank()) {
                    onProgress?.invoke("Actualizando guía EPG...")
                    runCatching { downloadAndStoreEpg(savedEntity.id, resolvedEpg, headers) }
                }

                savedEntity.toDomain()
            } finally {
                runCatching { tempFile.delete() }
            }
        }
    }

    suspend fun importPlaylistFromUri(
        name: String,
        uri: Uri,
        displayFileName: String,
        epgUrl: String? = null,
        onProgress: ((String) -> Unit)? = null
    ): Result<Playlist> = withContext(Dispatchers.IO) {
        runCatching {
            val playlistsDir = File(context.filesDir, "playlists").apply { mkdirs() }
            val localFile = File(playlistsDir, "${UUID.randomUUID()}.m3u")
            try {
                onProgress?.invoke("Leyendo archivo $displayFileName...")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    copyStreamWithProgress(input, localFile, "Leyendo archivo", onProgress)
                } ?: throw IllegalStateException("No se pudo leer el archivo seleccionado.")

                val now = System.currentTimeMillis()
                val explicitEpg = epgUrl?.trim()?.takeIf { it.isNotEmpty() }
                val fallbackName = name.ifBlank { displayFileName }
                val baseEntity = PlaylistEntity(
                    name = name.trim().ifEmpty { displayFileName.substringBeforeLast('.') },
                    sourceType = PlaylistSourceType.LOCAL_FILE.name,
                    maskedSource = displayFileName,
                    encryptedSource = cipher.encrypt(localFile.absolutePath),
                    epgUrl = explicitEpg,
                    channelCount = 0,
                    lastUpdatedMillis = now,
                    isActive = true
                )

                val (savedEntity, resolvedEpg) = streamFileIntoPlaylist(
                    file = localFile,
                    sourceUrlHint = null,
                    fallbackTitle = fallbackName,
                    existingPlaylist = null,
                    newPlaylistEntity = baseEntity,
                    explicitEpgUrl = explicitEpg,
                    emptyErrorMessage = "El archivo no contiene canales M3U/M3U8 válidos.",
                    onProgress = onProgress
                )

                if (!resolvedEpg.isNullOrBlank()) {
                    onProgress?.invoke("Actualizando guía EPG...")
                    runCatching { downloadAndStoreEpg(savedEntity.id, resolvedEpg, emptyMap()) }
                }

                savedEntity.toDomain()
            } catch (err: Throwable) {
                runCatching { localFile.delete() }
                throw err
            }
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
        clearCredentials: Boolean = false,
        onProgress: ((String) -> Unit)? = null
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
                val tempFile = File(context.cacheDir, "m3u_upd_${UUID.randomUUID()}.m3u")
                try {
                    onProgress?.invoke("Descargando lista actualizada...")
                    downloadPlaylistToFile(resolvedSource, headers, tempFile, onProgress)
                    streamFileIntoPlaylist(
                        file = tempFile,
                        sourceUrlHint = resolvedSource,
                        fallbackTitle = updatedEntity.name,
                        existingPlaylist = updatedEntity,
                        newPlaylistEntity = null,
                        explicitEpgUrl = updatedEntity.epgUrl,
                        emptyErrorMessage = "La nueva URL no contiene canales válidos.",
                        onProgress = onProgress
                    )
                } finally {
                    runCatching { tempFile.delete() }
                }
            }

            val epg = updatedEntity.epgUrl
            if (!epg.isNullOrBlank()) {
                runCatching { downloadAndStoreEpg(playlistId, epg, headers) }
            }

            playlistDao.getPlaylistById(playlistId)?.toDomain()
                ?: throw IllegalStateException("No se pudo recuperar la lista actualizada.")
        }
    }

    suspend fun refreshPlaylist(
        playlistId: Long,
        onProgress: ((String) -> Unit)? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = playlistDao.getPlaylistById(playlistId)
                ?: throw IllegalArgumentException("Lista no encontrada.")
            val source = cipher.decrypt(existing.encryptedSource)
            val headers = decodeHeaders(cipher.decrypt(existing.encryptedCustomHeaders))

            val tempFile: File?
            val fileToParse: File
            val sourceHint: String?
            if (existing.sourceType == PlaylistSourceType.URL.name) {
                val downloaded = File(context.cacheDir, "m3u_ref_${UUID.randomUUID()}.m3u")
                tempFile = downloaded
                sourceHint = source
                onProgress?.invoke("Descargando lista M3U...")
                downloadPlaylistToFile(source, headers, downloaded, onProgress)
                fileToParse = downloaded
            } else {
                tempFile = null
                sourceHint = null
                val local = File(source)
                require(local.exists()) { "El archivo local guardado ya no está disponible." }
                fileToParse = local
            }

            try {
                val (savedEntity, resolvedEpg) = streamFileIntoPlaylist(
                    file = fileToParse,
                    sourceUrlHint = sourceHint,
                    fallbackTitle = existing.name,
                    existingPlaylist = existing,
                    newPlaylistEntity = null,
                    explicitEpgUrl = existing.epgUrl,
                    emptyErrorMessage = "La lista actualizada no devolvió canales válidos.",
                    onProgress = onProgress
                )

                if (!resolvedEpg.isNullOrBlank()) {
                    onProgress?.invoke("Actualizando guía EPG...")
                    runCatching { downloadAndStoreEpg(savedEntity.id, resolvedEpg, headers) }
                }

                savedEntity.channelCount
            } finally {
                tempFile?.let { runCatching { it.delete() } }
            }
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
        val domain = entity.toDomain()
        val isVod = domain.category == StreamCategory.PELICULAS || domain.category == StreamCategory.SERIES
        PlayableStream(
            channel = domain,
            streamUrl = streamUrl,
            headers = mergedHeaders,
            isVod = isVod,
            sourceLabel = playlist?.name ?: domain.rawGroupTitle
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

    private fun downloadPlaylistToFile(
        url: String,
        headers: Map<String, String>,
        destination: File,
        onProgress: ((String) -> Unit)?
    ) {
        val reqBuilder = Request.Builder().url(url)
        HttpHeaderSanitizer.sanitizeHeaders(headers).forEach { (k, v) -> reqBuilder.header(k, v) }
        playlistDownloadClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Error del servidor (${response.code}) al descargar la lista.")
            }
            val body = response.body ?: throw IllegalStateException("Respuesta vacía del servidor.")
            body.byteStream().use { input ->
                copyStreamWithProgress(input, destination, "Descargando lista M3U", onProgress)
            }
        }
    }

    private fun copyStreamWithProgress(
        input: InputStream,
        destination: File,
        prefix: String,
        onProgress: ((String) -> Unit)?
    ) {
        val buffer = ByteArray(64 * 1024)
        var totalBytes = 0L
        var lastReportAt = 0L
        FileOutputStream(destination).use { output ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                totalBytes += read
                val now = System.currentTimeMillis()
                if (onProgress != null && now - lastReportAt >= 280L) {
                    lastReportAt = now
                    val mb = totalBytes / (1024.0 * 1024.0)
                    onProgress(String.format(java.util.Locale.US, "%s... %.1f MB", prefix, mb))
                }
            }
            output.flush()
        }
    }

    private fun streamFileIntoPlaylist(
        file: File,
        sourceUrlHint: String?,
        fallbackTitle: String,
        existingPlaylist: PlaylistEntity?,
        newPlaylistEntity: PlaylistEntity?,
        explicitEpgUrl: String?,
        emptyErrorMessage: String,
        onProgress: ((String) -> Unit)?
    ): Pair<PlaylistEntity, String?> {
        var finalEntity: PlaylistEntity? = null
        var resolvedEpg: String? = null
        var processed = 0
        var lastReportAt = 0L
        onProgress?.invoke("Procesando canales M3U...")

        database.runInTransaction {
            val playlistId: Long
            val existingFavorites: HashSet<String>
            if (existingPlaylist != null) {
                playlistId = existingPlaylist.id
                existingFavorites = channelDao.getFavoriteChannelNamesByPlaylistBlocking(playlistId).toHashSet()
                channelDao.deleteChannelsByPlaylistBlocking(playlistId)
            } else {
                val entityToInsert = checkNotNull(newPlaylistEntity)
                playlistId = playlistDao.insertPlaylistBlocking(entityToInsert)
                existingFavorites = HashSet()
            }

            val summary = BufferedInputStream(FileInputStream(file), 64 * 1024).use { stream ->
                M3uParser.parseStreaming(
                    inputStream = stream,
                    sourceUrlHint = sourceUrlHint,
                    fallbackTitle = fallbackTitle,
                    batchSize = M3uParser.DEFAULT_STREAM_BATCH_SIZE
                ) { batch ->
                    val entities = ArrayList<ChannelEntity>(batch.size)
                    for (i in batch.indices) {
                        val ch = batch[i]
                        val sortOrder = processed + i
                        val hasLogo = ch.logoUrl.isNotBlank()
                        val isPriorityCategory = priorityCategories.contains(ch.category)
                        val isFav = existingFavorites.isNotEmpty() &&
                            existingFavorites.contains(ch.name.lowercase())
                        entities.add(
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
                                encryptedHeaders = if (ch.headers.isEmpty()) "" else cipher.encrypt(encodeHeaders(ch.headers)),
                                language = ch.language,
                                country = ch.country,
                                isFavorite = isFav,
                                isFeatured = (hasLogo && isPriorityCategory) || sortOrder < 12,
                                sortOrder = sortOrder
                            )
                        )
                    }
                    channelDao.insertChannelsBlocking(entities)
                    processed += batch.size
                    val now = System.currentTimeMillis()
                    if (onProgress != null && (now - lastReportAt >= 200L || batch.size < M3uParser.DEFAULT_STREAM_BATCH_SIZE)) {
                        lastReportAt = now
                        onProgress("Importando canales: ${String.format(java.util.Locale.getDefault(), "%,d", processed)}...")
                    }
                }
            }

            if (summary.totalChannels <= 0) {
                throw IllegalArgumentException(emptyErrorMessage)
            }

            resolvedEpg = explicitEpgUrl?.takeIf { it.isNotBlank() }
                ?: existingPlaylist?.epgUrl
                ?: summary.detectedEpgUrl
            val now = System.currentTimeMillis()
            val updated = (existingPlaylist ?: checkNotNull(newPlaylistEntity)).copy(
                id = playlistId,
                epgUrl = resolvedEpg,
                channelCount = summary.totalChannels,
                lastUpdatedMillis = now
            )
            playlistDao.updatePlaylistBlocking(updated)
            finalEntity = updated
        }

        return checkNotNull(finalEntity) to resolvedEpg
    }

    private suspend fun downloadAndStoreEpg(
        playlistId: Long,
        epgUrl: String,
        headers: Map<String, String>
    ): Int {
        val reqBuilder = Request.Builder().url(epgUrl)
        HttpHeaderSanitizer.sanitizeHeaders(headers).forEach { (k, v) -> reqBuilder.header(k, v) }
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

    private fun AddonEntity.toDomain(): InstalledAddon {
        val types = runCatching {
            val arr = JSONArray(typesJson)
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())

        val resources = runCatching {
            val arr = JSONArray(resourcesJson)
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())

        val catalogs = runCatching {
            val arr = JSONArray(catalogsJson)
            List(arr.length()) { i ->
                val obj = arr.optJSONObject(i)
                if (obj != null) {
                    val genresArr = obj.optJSONArray("genres")
                    val genres = if (genresArr != null) {
                        List(genresArr.length()) { gIdx -> genresArr.optString(gIdx) }.filter { it.isNotBlank() }
                    } else emptyList()
                    AddonCatalogSpec(
                        type = obj.optString("type"),
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        supportsSearch = obj.optBoolean("supportsSearch", false),
                        genres = genres
                    )
                } else null
            }.filterNotNull()
        }.getOrDefault(emptyList())

        return InstalledAddon(
            id = id,
            addonId = addonId,
            name = name,
            version = version,
            description = description,
            logoUrl = logoUrl,
            platform = if (sourceType == AddonPlatform.NUVIO.name) AddonPlatform.NUVIO else AddonPlatform.STREMIO,
            maskedManifestUrl = maskedManifestUrl,
            types = types,
            resources = resources,
            catalogs = catalogs,
            isEnabled = isEnabled
        )
    }

    private fun VodWatchProgressEntity.toDomain(): VodWatchProgress = VodWatchProgress(
        mediaKey = mediaKey,
        title = title,
        mediaType = mediaType,
        posterUrl = posterUrl,
        backgroundUrl = backgroundUrl,
        releaseInfo = releaseInfo,
        description = description,
        addonDbId = addonDbId,
        addonMediaId = addonMediaId,
        addonName = addonName,
        m3uChannelId = m3uChannelId,
        episodeId = episodeId,
        episodeSeason = episodeSeason,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        lastStreamUrl = lastStreamUrl,
        lastSourceBadge = lastSourceBadge,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAtMillis = updatedAtMillis
    )

    private fun VodWatchProgress.toEntity(): VodWatchProgressEntity = VodWatchProgressEntity(
        mediaKey = mediaKey,
        title = title,
        mediaType = mediaType,
        posterUrl = posterUrl,
        backgroundUrl = backgroundUrl,
        releaseInfo = releaseInfo,
        description = description,
        addonDbId = addonDbId,
        addonMediaId = addonMediaId,
        addonName = addonName,
        m3uChannelId = m3uChannelId,
        episodeId = episodeId,
        episodeSeason = episodeSeason,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        lastStreamUrl = lastStreamUrl,
        lastSourceBadge = lastSourceBadge,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAtMillis = updatedAtMillis
    )
}

