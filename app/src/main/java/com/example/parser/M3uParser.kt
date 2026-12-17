package com.example.parser

import com.example.model.CategoryClassifier
import com.example.model.StreamCategory
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

data class ParsedChannel(
    val name: String,
    val streamUrl: String,
    val tvgId: String,
    val tvgName: String,
    val logoUrl: String,
    val rawGroupTitle: String,
    val category: StreamCategory,
    val language: String,
    val country: String,
    val headers: Map<String, String>
)

data class ParsedM3uPlaylist(
    val detectedEpgUrl: String?,
    val channels: List<ParsedChannel>,
    val isDirectHlsStream: Boolean = false
)

object M3uParser {

    private val attributeRegex = Regex("""([a-zA-Z0-9_-]+)\s*=\s*"([^"]*)"""")
    private val headerTvgRegex = Regex("""(?:x-tvg-url|url-tvg)\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)

    fun parse(inputStream: InputStream, sourceUrlHint: String? = null, fallbackTitle: String = "Stream"): ParsedM3uPlaylist {
        val reader = BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8))
        return parseLines(reader.lineSequence(), sourceUrlHint, fallbackTitle)
    }

    fun parseContent(content: String, sourceUrlHint: String? = null, fallbackTitle: String = "Stream"): ParsedM3uPlaylist {
        return parseLines(content.lineSequence(), sourceUrlHint, fallbackTitle)
    }

    private fun parseLines(
        lines: Sequence<String>,
        sourceUrlHint: String?,
        fallbackTitle: String
    ): ParsedM3uPlaylist {
        var detectedEpgUrl: String? = null
        val channels = mutableListOf<ParsedChannel>()

        var pendingName: String? = null
        var pendingTvgId = ""
        var pendingTvgName = ""
        var pendingLogo = ""
        var pendingGroup = ""
        var pendingLanguage = ""
        var pendingCountry = ""
        val pendingHeaders = mutableMapOf<String, String>()

        var sawHlsPlaylistTags = false
        var sawMediaSegmentUrls = false
        var lineIndex = 0

        for (rawLine in lines) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            lineIndex++

            if (lineIndex == 1 && line.startsWith("#EXTM3U", ignoreCase = true)) {
                val epgMatch = headerTvgRegex.find(line)
                if (epgMatch != null) {
                    detectedEpgUrl = epgMatch.groupValues[1].split(",").firstOrNull()?.trim()
                }
                continue
            }

            if (line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) ||
                line.startsWith("#EXT-X-TARGETDURATION", ignoreCase = true) ||
                line.startsWith("#EXT-X-MEDIA-SEQUENCE", ignoreCase = true)
            ) {
                sawHlsPlaylistTags = true
                continue
            }

            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val afterTag = line.substringAfter(":", "")
                val commaIdx = findUnquotedCommaIndex(afterTag)
                val metaPart = if (commaIdx >= 0) afterTag.substring(0, commaIdx) else afterTag
                val titlePart = if (commaIdx >= 0) afterTag.substring(commaIdx + 1).trim() else ""

                // Check if this looks like an HLS media segment duration (e.g. #EXTINF:6.006,)
                val durationToken = metaPart.trim().split(" ", limit = 2).firstOrNull().orEmpty()
                val isSegmentDuration = durationToken.toDoubleOrNull()?.let { it > 0.0 && titlePart.isEmpty() } ?: false
                if (isSegmentDuration && sawHlsPlaylistTags) {
                    sawMediaSegmentUrls = true
                    continue
                }

                val attrs = mutableMapOf<String, String>()
                attributeRegex.findAll(metaPart).forEach { match ->
                    attrs[match.groupValues[1].lowercase()] = match.groupValues[2].trim()
                }

                pendingTvgId = attrs["tvg-id"].orEmpty()
                pendingTvgName = attrs["tvg-name"].orEmpty()
                pendingLogo = attrs["tvg-logo"].orEmpty()
                pendingGroup = attrs["group-title"] ?: attrs["tvg-group"].orEmpty()
                pendingLanguage = attrs["tvg-language"].orEmpty()
                pendingCountry = attrs["tvg-country"].orEmpty()
                pendingName = titlePart.ifBlank { pendingTvgName.ifBlank { "Canal ${channels.size + 1}" } }
                continue
            }

            if (line.startsWith("#EXTGRP:", ignoreCase = true)) {
                val grp = line.substringAfter(":", "").trim()
                if (grp.isNotEmpty() && pendingGroup.isBlank()) {
                    pendingGroup = grp
                }
                continue
            }

            if (line.startsWith("#EXTVLCOPT:", ignoreCase = true)) {
                val opt = line.substringAfter(":", "").trim()
                when {
                    opt.startsWith("http-user-agent=", ignoreCase = true) -> {
                        pendingHeaders["User-Agent"] = opt.substringAfter("=")
                    }
                    opt.startsWith("http-referrer=", ignoreCase = true) -> {
                        pendingHeaders["Referer"] = opt.substringAfter("=")
                    }
                }
                continue
            }

            if (line.startsWith("#")) {
                continue
            }

            // Stream URL line
            if (sawHlsPlaylistTags && (sawMediaSegmentUrls || line.endsWith(".ts", ignoreCase = true) || line.endsWith(".m4s", ignoreCase = true))) {
                // Direct HLS media/multivariant M3U8 was passed instead of an IPTV channel list
                if (!sourceUrlHint.isNullOrBlank()) {
                    val directChannel = ParsedChannel(
                        name = fallbackTitle,
                        streamUrl = sourceUrlHint,
                        tvgId = "",
                        tvgName = fallbackTitle,
                        logoUrl = "",
                        rawGroupTitle = "HLS Directo",
                        category = StreamCategory.INTERNACIONALES,
                        language = "",
                        country = "",
                        headers = emptyMap()
                    )
                    return ParsedM3uPlaylist(
                        detectedEpgUrl = detectedEpgUrl,
                        channels = listOf(directChannel),
                        isDirectHlsStream = true
                    )
                }
                continue
            }

            val (cleanUrl, inlineHeaders) = splitInlinePipeHeaders(line)
            if (!isSupportedStreamScheme(cleanUrl)) {
                // Reset pending state for non-stream relative or invalid lines
                pendingName = null
                pendingTvgId = ""
                pendingTvgName = ""
                pendingLogo = ""
                pendingGroup = ""
                pendingLanguage = ""
                pendingCountry = ""
                pendingHeaders.clear()
                continue
            }

            val mergedHeaders = LinkedHashMap<String, String>().apply {
                putAll(pendingHeaders)
                putAll(inlineHeaders)
            }

            val resolvedName = pendingName ?: cleanUrl.substringAfterLast("/").substringBefore("?").ifBlank {
                "Canal ${channels.size + 1}"
            }
            val resolvedGroup = pendingGroup.ifBlank { "General" }
            val resolvedCategory = CategoryClassifier.classify(resolvedGroup, resolvedName, cleanUrl)

            channels.add(
                ParsedChannel(
                    name = resolvedName,
                    streamUrl = cleanUrl,
                    tvgId = pendingTvgId,
                    tvgName = pendingTvgName,
                    logoUrl = pendingLogo,
                    rawGroupTitle = resolvedGroup,
                    category = resolvedCategory,
                    language = pendingLanguage,
                    country = pendingCountry,
                    headers = mergedHeaders
                )
            )

            // Reset pending metadata for next channel
            pendingName = null
            pendingTvgId = ""
            pendingTvgName = ""
            pendingLogo = ""
            pendingGroup = ""
            pendingLanguage = ""
            pendingCountry = ""
            pendingHeaders.clear()
        }

        // If an M3U8 master playlist had #EXT-X-STREAM-INF pointing to variant .m3u8 files, treat sourceUrlHint as single playable channel
        if (sawHlsPlaylistTags && !sourceUrlHint.isNullOrBlank() && channels.all { it.streamUrl.contains(".m3u8", ignoreCase = true) } && channels.size <= 6) {
            return ParsedM3uPlaylist(
                detectedEpgUrl = detectedEpgUrl,
                channels = listOf(
                    ParsedChannel(
                        name = fallbackTitle,
                        streamUrl = sourceUrlHint,
                        tvgId = "",
                        tvgName = fallbackTitle,
                        logoUrl = "",
                        rawGroupTitle = "HLS Directo",
                        category = StreamCategory.INTERNACIONALES,
                        language = "",
                        country = "",
                        headers = emptyMap()
                    )
                ),
                isDirectHlsStream = true
            )
        }

        return ParsedM3uPlaylist(
            detectedEpgUrl = detectedEpgUrl,
            channels = channels,
            isDirectHlsStream = false
        )
    }

    private fun findUnquotedCommaIndex(input: String): Int {
        var inQuotes = false
        for (i in input.indices) {
            val ch = input[i]
            if (ch == '"') {
                inQuotes = !inQuotes
            } else if (ch == ',' && !inQuotes) {
                return i
            }
        }
        return -1
    }

    private fun splitInlinePipeHeaders(rawUrl: String): Pair<String, Map<String, String>> {
        val pipeIdx = rawUrl.indexOf('|')
        if (pipeIdx <= 0) return rawUrl to emptyMap()
        val url = rawUrl.substring(0, pipeIdx).trim()
        val headerSegment = rawUrl.substring(pipeIdx + 1)
        val headers = mutableMapOf<String, String>()
        headerSegment.split("&").forEach { pair ->
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val key = pair.substring(0, eqIdx).trim()
                val value = pair.substring(eqIdx + 1).trim()
                if (key.equals("User-Agent", ignoreCase = true)) {
                    headers["User-Agent"] = value
                } else if (key.equals("Referer", ignoreCase = true) || key.equals("Referrer", ignoreCase = true)) {
                    headers["Referer"] = value
                } else if (key.isNotEmpty()) {
                    headers[key] = value
                }
            }
        }
        return url to headers
    }

    private fun isSupportedStreamScheme(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("rtsp://") ||
            lower.startsWith("rtmp://") ||
            lower.startsWith("udp://")
    }
}
