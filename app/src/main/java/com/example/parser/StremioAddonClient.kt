package com.example.parser

import com.example.model.AddonCatalogSpec
import com.example.model.AddonEpisode
import com.example.model.AddonMediaItem
import com.example.model.AddonStreamOption
import com.example.model.AddonSubtitleTrack
import okhttp3.OkHttpClient
import okhttp3.Request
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

class StremioAddonClient(private val okHttpClient: OkHttpClient) {

    fun normalizeManifestUrl(rawInput: String): String {
        var trimmed = rawInput.trim()
        if (trimmed.startsWith("stremio://", ignoreCase = true)) {
            trimmed = "https://" + trimmed.removePrefix("stremio://")
        }
        if (trimmed.startsWith("nuvio://", ignoreCase = true)) {
            trimmed = "https://" + trimmed.removePrefix("nuvio://")
        }
        require(trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            "La URL del addon debe comenzar con https://, http:// o stremio://"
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
                if (type.isNotEmpty() && id.isNotEmpty()) {
                    catalogs.add(AddonCatalogSpec(type = type, id = id, name = catName))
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
        searchQuery: String = ""
    ): List<AddonMediaItem> {
        val cleanBase = baseUrl.trimEnd('/')
        val encodedType = encodeSegment(type)
        val encodedId = encodeSegment(catalogId)
        val url = if (searchQuery.isNotBlank()) {
            val encodedSearch = URLEncoder.encode(searchQuery.trim(), StandardCharsets.UTF_8.name()).replace("+", "%20")
            "$cleanBase/catalog/$encodedType/$encodedId/search=$encodedSearch.json"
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
            val desc = meta.optString("description", "")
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
                    addonDbId = addonDbId
                )
            )
        }
        return list
    }

    fun fetchSeriesEpisodes(baseUrl: String, type: String, mediaId: String): List<AddonEpisode> {
        val cleanBase = baseUrl.trimEnd('/')
        val url = "$cleanBase/meta/${encodeSegment(type)}/${encodeSegment(mediaId)}.json"
        val jsonStr = executeGet(url)
        val obj = JSONObject(jsonStr)
        val meta = obj.optJSONObject("meta") ?: return emptyList()
        val videos = meta.optJSONArray("videos") ?: return emptyList()
        val episodes = ArrayList<AddonEpisode>(videos.length())
        for (i in 0 until videos.length()) {
            val ep = videos.optJSONObject(i) ?: continue
            val id = ep.optString("id").ifBlank { continue }
            val season = ep.optInt("season", 1)
            val number = ep.optInt("episode", ep.optInt("number", i + 1))
            val title = ep.optString("title", ep.optString("name", "Episodio $number"))
            val overview = ep.optString("overview", "")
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
        return episodes.sortedWith(compareBy<AddonEpisode> { it.season }.thenBy { it.episode })
    }

    fun fetchStreams(baseUrl: String, addonName: String, type: String, mediaId: String): List<AddonStreamOption> {
        val cleanBase = baseUrl.trimEnd('/')
        val url = "$cleanBase/stream/${encodeSegment(type)}/${encodeSegment(mediaId)}.json"
        val jsonStr = executeGet(url)
        val obj = JSONObject(jsonStr)
        val streams = obj.optJSONArray("streams") ?: return emptyList()
        val results = mutableListOf<AddonStreamOption>()

        for (i in 0 until streams.length()) {
            val s = streams.optJSONObject(i) ?: continue
            val streamUrl = s.optString("url").trim()
            if (!streamUrl.startsWith("http://", true) && !streamUrl.startsWith("https://", true)) {
                continue
            }
            val namePart = s.optString("name", addonName).trim()
            val titlePart = s.optString("title", s.optString("description", "")).trim()

            val headers = mutableMapOf<String, String>()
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
            results.add(
                AddonStreamOption(
                    title = namePart.ifBlank { addonName },
                    subtitleInfo = titlePart.ifBlank { streamUrl.substringAfterLast('/').substringBefore('?') },
                    streamUrl = streamUrl,
                    headers = headers,
                    addonName = addonName,
                    externalSubtitles = subs
                )
            )
        }
        return results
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
            .header("User-Agent", "VortexTV/1.0 (Android)")
            .build()
        okHttpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("El addon respondió con error HTTP ${response.code}")
            }
            return response.body?.string() ?: throw IllegalStateException("Respuesta vacía del addon.")
        }
    }

    private fun encodeSegment(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}
