package com.example.parser

import com.example.model.AddonCatalogSpec
import com.example.model.AddonEpisode
import com.example.model.AddonMediaItem
import com.example.model.AddonMetaDetail
import com.example.model.AddonStreamOption
import com.example.model.AddonStreamsFetchResult
import com.example.model.AddonSubtitleTrack
import com.example.model.DebridProvider
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class ParsedAddonManifest(
    val addonId: String,
    val name: String,
    val version: String,
    val description: String,
    val logoUrl: String,
    val normalizedManifestUrl: String,
    val baseUrl: String,
    val types: List<String>,
    val resources: List<String>,
    val catalogs: List<AddonCatalogSpec>
)

data class CleanedVodTitle(
    val title: String,
    val year: String?,
    val season: Int?,
    val episode: Int?
)

object M3uTitleCleaner {
    private val bracketTagRegex = Regex("""\[[^\]]*\]|\((?!\d{4}\))[^)]*\)""")
    private val yearRegex = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val seasonEpRegex = Regex("""(?i)\bS(\d{1,2})\s*[-_.]?\s*E(\d{1,3})\b|\b(\d{1,2})x(\d{1,3})\b""")
    private val prefixRegex = Regex("""^(?:[A-Z]{2,5}\s*[|:\-]\s*)+""")
    private val qualityNoiseRegex = Regex("""(?i)\b(4K|UHD|FHD|HD|SD|1080p|720p|2160p|HEVC|H\.?264|H\.?265|x264|x265|LAT|LATINO|CAST|CASTELLANO|ESP|ESPAÑOL|ENG|SUB|SUBTITULADA|DUAL|BLURAY|WEBRIP|WEB-DL)\b""")
    private val extensionRegex = Regex("""(?i)\.(mp4|mkv|avi|mov|m3u8|ts|flv|webm)$""")

    fun clean(rawTitle: String): CleanedVodTitle {
        var working = rawTitle.trim()
        working = extensionRegex.replace(working, "")

        val seMatch = seasonEpRegex.find(working)
        val season = seMatch?.let { (it.groupValues[1].ifBlank { it.groupValues[3] }).toIntOrNull() }
        val episode = seMatch?.let { (it.groupValues[2].ifBlank { it.groupValues[4] }).toIntOrNull() }
        if (seMatch != null) {
            working = working.substring(0, seMatch.range.first).trim()
        }

        working = prefixRegex.replace(working, "")
        working = bracketTagRegex.replace(working, " ")

        val yearMatch = yearRegex.find(working)
        val year = yearMatch?.groupValues?.getOrNull(1)
        working = yearRegex.replace(working, " ")
        working = qualityNoiseRegex.replace(working, " ")
        working = working.replace(Regex("""[._|]+"""), " ")
        working = working.replace(Regex("""\s*-\s*$"""), "")
        working = working.replace(Regex("""\s{2,}"""), " ").trim(' ', '-', ':', '(', ')')

        val finalTitle = if (working.length >= 2) working else rawTitle.trim()
        return CleanedVodTitle(
            title = finalTitle,
            year = year,
            season = season,
            episode = episode
        )
    }
}

class StremioAddonClient(private val okHttpClient: OkHttpClient) {

    companion object {
        const val CINEMETA_BASE_URL = "https://v3-cinemeta.strem.io"
    }

    fun normalizeManifestUrl(rawInput: String): String {
        var trimmed = rawInput.trim()
        if (trimmed.startsWith("stremio://", ignoreCase = true)) {
            trimmed = "https://" + trimmed.removePrefix("stremio://")
        }
        if (trimmed.startsWith("nuvio://", ignoreCase = true)) {
            trimmed = "https://" + trimmed.removePrefix("nuvio://")
        }
        require(trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            "La URL del addon debe comenzar con https://, http://, stremio:// o nuvio://"
        }
        return if (trimmed.endsWith("manifest.json", ignoreCase = true) || trimmed.contains("manifest.json?", ignoreCase = true)) {
            trimmed
        } else {
            "${trimmed.trimEnd('/')}/manifest.json"
        }
    }

    fun fetchManifest(rawInput: String): ParsedAddonManifest {
        val manifestUrl = normalizeManifestUrl(rawInput)
        val jsonStr = executeGet(manifestUrl)
        val obj = JSONObject(jsonStr)

        val addonId = obj.optString("id").ifBlank { manifestUrl.hashCode().toString() }
        val name = obj.optString("name").ifBlank { "Addon sin nombre" }
        val version = obj.optString("version", "1.0.0")
        val description = obj.optString("description", "")
        val logo = obj.optString("logo", obj.optString("icon", ""))

        val types = mutableListOf<String>()
        obj.optJSONArray("types")?.let { arr ->
            for (i in 0 until arr.length()) {
                val t = arr.optString(i).trim()
                if (t.isNotEmpty()) types.add(t)
            }
        }

        val resources = mutableListOf<String>()
        obj.optJSONArray("resources")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                when (item) {
                    is String -> if (item.isNotBlank()) resources.add(item)
                    is JSONObject -> {
                        val resName = item.optString("name")
                        if (resName.isNotBlank()) resources.add(resName)
                    }
                }
            }
        }

        val catalogs = mutableListOf<AddonCatalogSpec>()
        obj.optJSONArray("catalogs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val catObj = arr.optJSONObject(i) ?: continue
                val type = catObj.optString("type").trim()
                val id = catObj.optString("id").trim()
                val catName = catObj.optString("name", id).trim()

                var supportsSearch = false
                val genreOptions = mutableListOf<String>()

                catObj.optJSONArray("extra")?.let { extraArr ->
                    for (j in 0 until extraArr.length()) {
                        val extraObj = extraArr.optJSONObject(j) ?: continue
                        val extraName = extraObj.optString("name")
                        if (extraName.equals("search", ignoreCase = true)) {
                            supportsSearch = true
                        }
                        if (extraName.equals("genre", ignoreCase = true)) {
                            extraObj.optJSONArray("options")?.let { opts ->
                                for (k in 0 until opts.length()) {
                                    val g = opts.optString(k).trim()
                                    if (g.isNotEmpty()) genreOptions.add(g)
                                }
                            }
                        }
                    }
                }
                catObj.optJSONArray("extraSupported")?.let { extraSupp ->
                    for (j in 0 until extraSupp.length()) {
                        if (extraSupp.optString(j).equals("search", ignoreCase = true)) {
                            supportsSearch = true
                        }
                    }
                }
                catObj.optJSONArray("genres")?.let { gArr ->
                    for (j in 0 until gArr.length()) {
                        val g = gArr.optString(j).trim()
                        if (g.isNotEmpty()) genreOptions.add(g)
                    }
                }

                if (type.isNotEmpty() && id.isNotEmpty()) {
                    catalogs.add(
                        AddonCatalogSpec(
                            type = type,
                            id = id,
                            name = catName,
                            supportsSearch = supportsSearch,
                            genres = genreOptions.distinct()
                        )
                    )
                }
            }
        }

        val baseUrl = manifestUrl.substringBeforeLast("/manifest.json").trimEnd('/')

        return ParsedAddonManifest(
            addonId = addonId,
            name = name,
            version = version,
            description = description,
            logoUrl = logo,
            normalizedManifestUrl = manifestUrl,
            baseUrl = baseUrl,
            types = types,
            resources = resources.distinct(),
            catalogs = catalogs
        )
    }

    fun fetchCatalog(
        baseUrl: String,
        addonName: String,
        addonDbId: Long,
        type: String,
        catalogId: String,
        searchQuery: String = "",
        skip: Int = 0,
        genre: String? = null,
        catalogTag: String = ""
    ): List<AddonMediaItem> {
        val cleanBase = baseUrl.trimEnd('/')
        val encodedType = encodeSegment(type)
        val encodedId = encodeSegment(catalogId)
        val extras = mutableListOf<String>()
        if (searchQuery.isNotBlank()) {
            extras += "search=${encodeSegment(searchQuery.trim())}"
        }
        if (!genre.isNullOrBlank()) {
            extras += "genre=${encodeSegment(genre.trim())}"
        }
        if (skip > 0) {
            extras += "skip=$skip"
        }
        val url = if (extras.isNotEmpty()) {
            "$cleanBase/catalog/$encodedType/$encodedId/${extras.joinToString("&")}.json"
        } else {
            "$cleanBase/catalog/$encodedType/$encodedId.json"
        }

        val jsonStr = executeGet(url)
        val obj = JSONObject(jsonStr)
        val metas = obj.optJSONArray("metas") ?: return emptyList()
        val list = ArrayList<AddonMediaItem>(metas.length())
        for (i in 0 until metas.length()) {
            val meta = metas.optJSONObject(i) ?: continue
            val id = meta.optString("id").ifBlank { continue }
            val title = meta.optString("name").ifBlank { continue }
            val itemType = meta.optString("type", type)
            val poster = meta.optString("poster", "")
            val bg = meta.optString("background", poster)
            val release = meta.optString("releaseInfo", meta.optString("year", ""))
            val desc = meta.optString("description_es")
                .ifBlank { meta.optString("descriptionEs") }
                .ifBlank { meta.optString("description", "") }
            val genres = mutableListOf<String>()
            meta.optJSONArray("genres")?.let { gArr ->
                for (j in 0 until gArr.length()) {
                    val g = gArr.optString(j).trim()
                    if (g.isNotEmpty()) genres.add(g)
                }
            }
            list.add(
                AddonMediaItem(
                    id = id,
                    type = itemType,
                    title = title,
                    posterUrl = poster,
                    backgroundUrl = bg,
                    releaseInfo = release,
                    description = desc,
                    addonName = addonName,
                    addonDbId = addonDbId,
                    genres = genres,
                    catalogTag = catalogTag.ifBlank { catalogId }
                )
            )
        }
        return list
    }

    fun matchesQuery(item: AddonMediaItem, query: String): Boolean {
        val tokens = normalizeForMatch(query)
            .split(Regex("""\s+"""))
            .filter { it.length >= 2 }
        if (tokens.isEmpty()) return true
        val haystack = normalizeForMatch("${item.title} ${item.description} ${item.genres.joinToString(" ")}")
        return tokens.all { token -> haystack.contains(token) }
    }

    private fun normalizeForMatch(text: String): String {
        val normalized = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
        return normalized.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
    }

    fun fetchMetaDetail(baseUrl: String, type: String, mediaId: String): AddonMetaDetail {
        val cleanBase = baseUrl.trimEnd('/')
        val url = "$cleanBase/meta/${encodeSegment(type)}/${encodeSegment(mediaId)}.json"
        val jsonStr = executeGet(url)
        val obj = JSONObject(jsonStr)
        val meta = obj.optJSONObject("meta") ?: return AddonMetaDetail()

        val description = meta.optString("description_es")
            .ifBlank { meta.optString("descriptionEs") }
            .ifBlank { meta.optString("description", "") }
        val poster = meta.optString("poster", "")
        val background = meta.optString("background", poster)
        val release = meta.optString("releaseInfo", meta.optString("year", ""))

        val genres = mutableListOf<String>()
        meta.optJSONArray("genres")?.let { arr ->
            for (i in 0 until arr.length()) {
                val g = arr.optString(i).trim()
                if (g.isNotEmpty()) genres.add(g)
            }
        }

        val episodes = mutableListOf<AddonEpisode>()
        meta.optJSONArray("videos")?.let { videos ->
            for (i in 0 until videos.length()) {
                val ep = videos.optJSONObject(i) ?: continue
                val id = ep.optString("id").ifBlank { continue }
                val season = ep.optInt("season", 1)
                val number = ep.optInt("episode", ep.optInt("number", i + 1))
                val title = ep.optString("title", ep.optString("name", "Episodio $number"))
                val overview = ep.optString("overview_es")
                    .ifBlank { ep.optString("overviewEs") }
                    .ifBlank { ep.optString("overview", "") }
                val thumb = ep.optString("thumbnail", "")
                episodes.add(
                    AddonEpisode(
                        id = id,
                        season = season,
                        episode = number,
                        title = title,
                        overview = overview,
                        thumbnailUrl = thumb
                    )
                )
            }
        }

        return AddonMetaDetail(
            description = description,
            backgroundUrl = background,
            posterUrl = poster,
            releaseInfo = release,
            genres = genres,
            episodes = episodes
                .distinctBy { "${it.season}:${it.episode}:${it.id}" }
                .sortedWith(compareBy<AddonEpisode> { it.season }.thenBy { it.episode })
        )
    }

    fun fetchStreams(baseUrl: String, addonName: String, type: String, mediaId: String): AddonStreamsFetchResult {
        val cleanBase = baseUrl.trimEnd('/')
        val url = "$cleanBase/stream/${encodeSegment(type)}/${encodeSegment(mediaId)}.json"
        val jsonStr = executeGet(url)
        val obj = JSONObject(jsonStr)
        val streams = obj.optJSONArray("streams") ?: return AddonStreamsFetchResult(emptyList(), 0)
        val results = mutableListOf<AddonStreamOption>()
        var torrentOnlyCount = 0

        for (i in 0 until streams.length()) {
            val s = streams.optJSONObject(i) ?: continue
            val candidateUrls = mutableListOf<String>()

            fun addCandidateUrl(raw: String) {
                val trimmed = raw.trim()
                if (trimmed.isBlank()) return
                val resolved = if (trimmed.startsWith("/")) "$cleanBase$trimmed" else trimmed
                if (resolved.startsWith("http://", true) || resolved.startsWith("https://", true)) {
                    candidateUrls.add(resolved)
                }
            }

            addCandidateUrl(s.optString("url"))
            addCandidateUrl(s.optString("hls"))
            addCandidateUrl(s.optString("fileUrl"))
            addCandidateUrl(s.optString("directUrl"))
            addCandidateUrl(s.optString("streamUrl"))

            val trackers = mutableListOf<String>()
            val sourcesArr = s.optJSONArray("sources")
            if (sourcesArr != null && sourcesArr.length() > 0) {
                for (j in 0 until sourcesArr.length()) {
                    val item = sourcesArr.opt(j)
                    when (item) {
                        is String -> {
                            val trimmed = item.trim()
                            if (trimmed.startsWith("tracker:", ignoreCase = true)) {
                                val tr = trimmed.removePrefix("tracker:").trim()
                                if (tr.isNotBlank()) trackers.add(tr)
                            } else {
                                addCandidateUrl(trimmed)
                            }
                        }
                        is JSONObject -> {
                            addCandidateUrl(item.optString("url"))
                            addCandidateUrl(item.optString("file"))
                            addCandidateUrl(item.optString("src"))
                        }
                    }
                }
            }

            val namePart = s.optString("name", addonName).trim()
            val titlePart = s.optString("title", s.optString("description", "")).trim()
            val combinedText = "$namePart $titlePart"

            val headers = LinkedHashMap<String, String>()
            s.optJSONObject("headers")?.let { directHeaders ->
                directHeaders.keys().forEach { key ->
                    val valStr = directHeaders.optString(key)
                    if (valStr.isNotBlank()) headers[key] = valStr
                }
            }
            s.optJSONObject("behaviorHints")
                ?.optJSONObject("proxyHeaders")
                ?.optJSONObject("request")
                ?.let { reqHeaders ->
                    reqHeaders.keys().forEach { key ->
                        val valStr = reqHeaders.optString(key)
                        if (valStr.isNotBlank()) headers[key] = valStr
                    }
                }

            val subs = parseSubtitlesArray(s.optJSONArray("subtitles"))
            val distinctUrls = candidateUrls.distinct()

            if (distinctUrls.isNotEmpty()) {
                distinctUrls.forEachIndexed { idx, streamUrl ->
                    val suffix = if (distinctUrls.size > 1) " (#${idx + 1})" else ""
                    results.add(
                        AddonStreamOption(
                            title = (namePart.ifBlank { addonName }) + suffix,
                            subtitleInfo = titlePart.ifBlank { streamUrl.substringAfterLast('/').substringBefore('?') },
                            streamUrl = streamUrl,
                            headers = headers,
                            addonName = addonName,
                            externalSubtitles = subs,
                            qualityTag = detectQualityTag(combinedText),
                            languageHint = detectLanguageHint(combinedText)
                        )
                    )
                }
                continue
            }

            val infoHash = s.optString("infoHash").trim()
            if (infoHash.isNotBlank()) {
                torrentOnlyCount++
                val fileIdx = if (s.has("fileIdx") && !s.isNull("fileIdx")) s.optInt("fileIdx") else null
                val trackerQuery = trackers.take(6).joinToString("") { "&tr=${encodeSegment(it)}" }
                val dnQuery = encodeSegment(titlePart.ifBlank { namePart.ifBlank { infoHash } }.take(80))
                val magnetUri = "magnet:?xt=urn:btih:$infoHash&dn=$dnQuery$trackerQuery"
                results.add(
                    AddonStreamOption(
                        title = namePart.ifBlank { addonName },
                        subtitleInfo = titlePart.ifBlank { "Torrent P2P ($infoHash)" },
                        streamUrl = magnetUri,
                        headers = headers,
                        addonName = addonName,
                        externalSubtitles = subs,
                        qualityTag = detectQualityTag(combinedText),
                        languageHint = detectLanguageHint(combinedText),
                        isTorrentP2P = true,
                        infoHash = infoHash,
                        fileIdx = fileIdx,
                        magnetUri = magnetUri,
                        trackers = trackers
                    )
                )
            }
        }
        return AddonStreamsFetchResult(streams = results, torrentOnlyCount = torrentOnlyCount)
    }

    fun buildTorrServerStreamUrl(
        torrServerBaseUrl: String,
        infoHash: String,
        fileIdx: Int?,
        title: String
    ): String {
        val clean = torrServerBaseUrl.trim().trimEnd('/')
        val safeName = encodeSegment(title.ifBlank { "video" }.take(60))
        val idx = fileIdx ?: 0
        return "$clean/stream/$safeName?link=${infoHash.lowercase()}&index=$idx&play"
    }

    fun resolveTorrentWithDebrid(
        provider: DebridProvider,
        apiToken: String,
        magnetUri: String,
        fileIdx: Int?
    ): String {
        val token = apiToken.trim()
        require(token.isNotBlank()) { "Falta el token de ${provider.displayName}." }
        return when (provider) {
            DebridProvider.NONE -> throw IllegalStateException("No hay proveedor Debrid configurado.")
            DebridProvider.REAL_DEBRID -> resolveRealDebrid(token, magnetUri, fileIdx)
            DebridProvider.TORBOX -> resolveTorBox(token, magnetUri, fileIdx)
            DebridProvider.ALLDEBRID -> resolveAllDebrid(token, magnetUri, fileIdx)
        }
    }

    private fun resolveRealDebrid(token: String, magnetUri: String, fileIdx: Int?): String {
        val addBody = FormBody.Builder().add("magnet", magnetUri).build()
        val addJson = executePostJson(
            url = "https://api.real-debrid.com/rest/1.0/torrents/addMagnet",
            body = addBody,
            bearerToken = token
        )
        val torrentId = JSONObject(addJson).getString("id")

        val infoUrl = "https://api.real-debrid.com/rest/1.0/torrents/info/$torrentId"
        var infoObj = JSONObject(executeGetWithAuth(infoUrl, token))
        val filesArr = infoObj.optJSONArray("files")
        val selectedFileId = if (filesArr != null && filesArr.length() > 0) {
            if (fileIdx != null && fileIdx in 0 until filesArr.length()) {
                filesArr.optJSONObject(fileIdx)?.optInt("id")?.toString() ?: "all"
            } else {
                var bestId = "all"
                var bestBytes = -1L
                for (i in 0 until filesArr.length()) {
                    val f = filesArr.optJSONObject(i) ?: continue
                    val path = f.optString("path").lowercase()
                    val bytes = f.optLong("bytes", 0L)
                    if ((path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".avi") || path.endsWith(".mov")) && bytes > bestBytes) {
                        bestBytes = bytes
                        bestId = f.optInt("id").toString()
                    }
                }
                bestId
            }
        } else "all"

        executePostJson(
            url = "https://api.real-debrid.com/rest/1.0/torrents/selectFiles/$torrentId",
            body = FormBody.Builder().add("files", selectedFileId).build(),
            bearerToken = token
        )

        repeat(6) {
            infoObj = JSONObject(executeGetWithAuth(infoUrl, token))
            val links = infoObj.optJSONArray("links")
            if (links != null && links.length() > 0) {
                val restrictedUrl = links.optString(0)
                if (restrictedUrl.isNotBlank()) {
                    val unrestrictJson = executePostJson(
                        url = "https://api.real-debrid.com/rest/1.0/unrestrict/link",
                        body = FormBody.Builder().add("link", restrictedUrl).build(),
                        bearerToken = token
                    )
                    val downloadUrl = JSONObject(unrestrictJson).optString("download")
                    if (downloadUrl.startsWith("http", true)) return downloadUrl
                }
            }
            val status = infoObj.optString("status").lowercase()
            if (status == "error" || status == "dead" || status == "magnet_error" || status == "virus") {
                throw IllegalStateException("Real-Debrid marcó este enlace como no disponible ($status).")
            }
            Thread.sleep(600)
        }
        throw IllegalStateException("El torrent aún no está en caché de Real-Debrid. Intenta otra fuente.")
    }

    private fun resolveTorBox(token: String, magnetUri: String, fileIdx: Int?): String {
        val reqBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("magnet", magnetUri)
            .build()
        val addJson = executePostJson(
            url = "https://api.torbox.app/v1/api/torrents/createtorrent",
            body = reqBody,
            bearerToken = token
        )
        val dataObj = JSONObject(addJson).optJSONObject("data")
            ?: throw IllegalStateException("TorBox no devolvió información del torrent.")
        val torrentId = dataObj.optInt("torrent_id", -1)
        require(torrentId > 0) { "TorBox no pudo registrar este torrent." }

        val listJson = executeGetWithAuth("https://api.torbox.app/v1/api/torrents/mylist?id=$torrentId", token)
        val listData = JSONObject(listJson).optJSONObject("data")
        val files = listData?.optJSONArray("files")
        var fileId = fileIdx ?: 0
        if (files != null && files.length() > 0) {
            if (fileIdx != null && fileIdx in 0 until files.length()) {
                fileId = files.optJSONObject(fileIdx)?.optInt("id", fileIdx) ?: fileIdx
            } else {
                var maxSize = -1L
                for (i in 0 until files.length()) {
                    val f = files.optJSONObject(i) ?: continue
                    val size = f.optLong("size", 0L)
                    if (size > maxSize) {
                        maxSize = size
                        fileId = f.optInt("id", i)
                    }
                }
            }
        }
        val encodedToken = encodeSegment(token)
        val dlJson = executeGetWithAuth(
            "https://api.torbox.app/v1/api/torrents/requestdl?token=$encodedToken&torrent_id=$torrentId&file_id=$fileId&zip_link=false",
            token
        )
        val dlUrl = JSONObject(dlJson).optString("data")
        if (dlUrl.startsWith("http", true)) return dlUrl
        throw IllegalStateException("El enlace aún no está en caché listo en TorBox.")
    }

    private fun resolveAllDebrid(token: String, magnetUri: String, fileIdx: Int?): String {
        val encodedToken = encodeSegment(token)
        val uploadJson = executePostJson(
            url = "https://api.alldebrid.com/v4/magnet/upload?agent=VortexTV&apikey=$encodedToken",
            body = FormBody.Builder().add("magnets[]", magnetUri).build(),
            bearerToken = null
        )
        val magnets = JSONObject(uploadJson).optJSONObject("data")?.optJSONArray("magnets")
        val magnetId = magnets?.optJSONObject(0)?.optInt("id", -1) ?: -1
        require(magnetId > 0) { "AllDebrid no aceptó este magnet." }

        val statusJson = executeGet("https://api.alldebrid.com/v4/magnet/status?agent=VortexTV&apikey=$encodedToken&id=$magnetId")
        val dataObj = JSONObject(statusJson).optJSONObject("data")
        // AllDebrid v4 returns "magnets" as an object when id is specified, while v4.1 may return an array
        val magnetEntry = dataObj?.optJSONObject("magnets")
            ?: dataObj?.optJSONArray("magnets")?.optJSONObject(0)
        val links = magnetEntry?.optJSONArray("links")
        val targetIdx = (fileIdx ?: 0).coerceIn(0, ((links?.length() ?: 1) - 1).coerceAtLeast(0))
        val lockedLink = links?.optJSONObject(targetIdx)?.optString("link").orEmpty()
        require(lockedLink.isNotBlank()) { "El torrent no está en caché de AllDebrid todavía." }

        val unlockJson = executeGet("https://api.alldebrid.com/v4/link/unlock?agent=VortexTV&apikey=$encodedToken&link=${encodeSegment(lockedLink)}")
        val streamUrl = JSONObject(unlockJson).optJSONObject("data")?.optString("link").orEmpty()
        if (streamUrl.startsWith("http", true)) return streamUrl
        throw IllegalStateException("No se pudo desbloquear el enlace en AllDebrid.")
    }

    fun fetchSubtitles(baseUrl: String, type: String, mediaId: String): List<AddonSubtitleTrack> {
        val cleanBase = baseUrl.trimEnd('/')
        val url = "$cleanBase/subtitles/${encodeSegment(type)}/${encodeSegment(mediaId)}.json"
        val jsonStr = executeGet(url)
        val obj = JSONObject(jsonStr)
        return parseSubtitlesArray(obj.optJSONArray("subtitles"))
    }

    private fun parseSubtitlesArray(arr: JSONArray?): List<AddonSubtitleTrack> {
        if (arr == null) return emptyList()
        val list = mutableListOf<AddonSubtitleTrack>()
        for (i in 0 until arr.length()) {
            val sub = arr.optJSONObject(i) ?: continue
            val url = sub.optString("url").trim()
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) continue
            val lang = sub.optString("lang", "es").trim()
            val label = formatSubtitleLangLabel(lang)
            list.add(AddonSubtitleTrack(url = url, lang = lang, label = label))
        }
        return list
    }

    private fun detectQualityTag(text: String): String {
        val lower = text.lowercase()
        return when {
            lower.contains("2160") || lower.contains("4k") -> "4K"
            lower.contains("1080") -> "1080p"
            lower.contains("720") -> "720p"
            lower.contains("480") -> "480p"
            else -> ""
        }
    }

    private fun detectLanguageHint(text: String): String {
        val lower = text.lowercase()
        return when {
            lower.contains("latino") || lower.contains("lat") || lower.contains("español") || lower.contains("castellano") -> "Español"
            lower.contains("dual") || lower.contains("multi") -> "Dual Audio"
            lower.contains("eng") || lower.contains("english") || lower.contains("inglés") -> "Inglés"
            else -> ""
        }
    }

    private fun formatSubtitleLangLabel(lang: String): String {
        return when (lang.lowercase()) {
            "es", "spa", "lat", "es-419", "es-mx", "es-es" -> "Español ($lang)"
            "en", "eng", "en-us", "en-gb" -> "Inglés ($lang)"
            "pt", "por", "pt-br" -> "Portugués ($lang)"
            else -> lang.uppercase()
        }
    }

    private fun executeGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Accept-Language", "es-419,es-MX;q=0.9,es;q=0.8")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
            .build()
        okHttpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("El addon respondió con error HTTP ${response.code}")
            }
            return response.body?.string() ?: throw IllegalStateException("Respuesta vacía del addon.")
        }
    }

    private fun executeGetWithAuth(url: String, bearerToken: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $bearerToken")
            .build()
        okHttpClient.newCall(req).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Error Debrid HTTP ${response.code}: ${bodyStr.take(120)}")
            }
            return bodyStr
        }
    }

    private fun executePostJson(url: String, body: okhttp3.RequestBody, bearerToken: String?): String {
        val builder = Request.Builder()
            .url(url)
            .post(body)
            .header("Accept", "application/json")
        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        okHttpClient.newCall(builder.build()).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Error Debrid HTTP ${response.code}: ${bodyStr.take(120)}")
            }
            return bodyStr
        }
    }

    private fun encodeSegment(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}
