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

data class ParsedM3uSummary(
    val detectedEpgUrl: String?,
    val totalChannels: Int,
    val isDirectHlsStream: Boolean = false
)

object M3uParser {

    private const val READER_BUFFER_BYTES = 64 * 1024
    const val DEFAULT_STREAM_BATCH_SIZE = 2000
    private val headerTvgRegex = Regex("""(?:x-tvg-url|url-tvg)\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)

    fun parse(inputStream: InputStream, sourceUrlHint: String? = null, fallbackTitle: String = "Stream"): ParsedM3uPlaylist {
        val collected = mutableListOf<ParsedChannel>()
        val summary = parseStreaming(
            inputStream = inputStream,
            sourceUrlHint = sourceUrlHint,
            fallbackTitle = fallbackTitle,
            batchSize = DEFAULT_STREAM_BATCH_SIZE
        ) { batch ->
            collected.addAll(batch)
        }
        return ParsedM3uPlaylist(
            detectedEpgUrl = summary.detectedEpgUrl,
            channels = collected,
            isDirectHlsStream = summary.isDirectHlsStream
        )
    }

    fun parseContent(content: String, sourceUrlHint: String? = null, fallbackTitle: String = "Stream"): ParsedM3uPlaylist {
        val collected = mutableListOf<ParsedChannel>()
        val summary = parseLinesStreaming(
            readNextLine = content.lineSequence().iterator().let { iter ->
                { if (iter.hasNext()) iter.next() else null }
            },
            sourceUrlHint = sourceUrlHint,
            fallbackTitle = fallbackTitle,
            batchSize = DEFAULT_STREAM_BATCH_SIZE
        ) { batch ->
            collected.addAll(batch)
        }
        return ParsedM3uPlaylist(
            detectedEpgUrl = summary.detectedEpgUrl,
            channels = collected,
            isDirectHlsStream = summary.isDirectHlsStream
        )
    }

    /**
     * Streams an M3U/M3U8 input using constant memory (only [batchSize] channels held in RAM at once),
     * supporting 100k–500k+ channel playlists smoothly on phones and Android TV.
     */
    fun parseStreaming(
        inputStream: InputStream,
        sourceUrlHint: String? = null,
        fallbackTitle: String = "Stream",
        batchSize: Int = DEFAULT_STREAM_BATCH_SIZE,
        onBatch: (List<ParsedChannel>) -> Unit
    ): ParsedM3uSummary {
        val reader = BufferedReader(
            InputStreamReader(inputStream, StandardCharsets.UTF_8),
            READER_BUFFER_BYTES
        )
        return parseLinesStreaming(
            readNextLine = { reader.readLine() },
            sourceUrlHint = sourceUrlHint,
            fallbackTitle = fallbackTitle,
            batchSize = batchSize.coerceAtLeast(100),
            onBatch = onBatch
        )
    }

    private fun parseLinesStreaming(
        readNextLine: () -> String?,
        sourceUrlHint: String?,
        fallbackTitle: String,
        batchSize: Int,
        onBatch: (List<ParsedChannel>) -> Unit
    ): ParsedM3uSummary {
        var detectedEpgUrl: String? = null
        val batch = ArrayList<ParsedChannel>(batchSize.coerceAtMost(2000))
        // Keep up to 6 initial channels buffered only if HLS tags are seen so direct HLS master M3U8s
        // can be collapsed into a single playable stream cleanly.
        var totalFlushed = 0
        var allEarlyChannelsAreM3u8 = true
        var hlsProbeHold = false

        var pendingName: String? = null
        var pendingTvgId = ""
        var pendingTvgName = ""
        var pendingLogo = ""
        var pendingGroup = ""
        var pendingLanguage = ""
        var pendingCountry = ""
        var pendingHeaders: MutableMap<String, String>? = null

        var sawHlsPlaylistTags = false
        var sawMediaSegmentUrls = false
        var lineIndex = 0

        fun flushBatch(force: Boolean = false) {
            if (batch.isEmpty()) return
            if (!force && hlsProbeHold && totalFlushed == 0 && batch.size <= 6) {
                return
            }
            if (!force && batch.size < batchSize) return
            totalFlushed += batch.size
            hlsProbeHold = false
            onBatch(batch)
            batch.clear()
        }

        fun resetPending() {
            pendingName = null
            pendingTvgId = ""
            pendingTvgName = ""
            pendingLogo = ""
            pendingGroup = ""
            pendingLanguage = ""
            pendingCountry = ""
            pendingHeaders?.clear()
        }

        while (true) {
            val rawLine = readNextLine() ?: break
            var line = rawLine.trim()
            if (line.isNotEmpty() && line[0] == '\uFEFF') {
                line = line.substring(1).trimStart()
            }
            if (line.isEmpty()) continue
            lineIndex++

            if (lineIndex == 1 && line.startsWith("#EXTM3U", ignoreCase = true)) {
                val epgMatch = headerTvgRegex.find(line)
                if (epgMatch != null) {
                    detectedEpgUrl = epgMatch.groupValues[1].split(",").firstOrNull()?.trim()
                }
                continue
            }

            if (line[0] == '#') {
                if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                    val colonIdx = line.indexOf(':')
                    val afterTag = if (colonIdx >= 0) line.substring(colonIdx + 1) else ""
                    val commaIdx = findUnquotedCommaIndex(afterTag)
                    val metaPart = if (commaIdx >= 0) afterTag.substring(0, commaIdx) else afterTag
                    val titlePart = if (commaIdx >= 0) afterTag.substring(commaIdx + 1).trim() else ""

                    if (sawHlsPlaylistTags && titlePart.isEmpty() && isPositiveSegmentDuration(metaPart)) {
                        sawMediaSegmentUrls = true
                        continue
                    }

                    var tvgId = ""
                    var tvgName = ""
                    var logo = ""
                    var group = ""
                    var language = ""
                    var country = ""

                    parseExtInfAttributes(metaPart) { key, value ->
                        when {
                            key.equals("tvg-id", ignoreCase = true) -> tvgId = value
                            key.equals("tvg-name", ignoreCase = true) -> tvgName = value
                            key.equals("tvg-logo", ignoreCase = true) -> logo = value
                            key.equals("group-title", ignoreCase = true) -> group = value
                            key.equals("tvg-group", ignoreCase = true) -> if (group.isEmpty()) group = value
                            key.equals("tvg-language", ignoreCase = true) -> language = value
                            key.equals("tvg-country", ignoreCase = true) -> country = value
                        }
                    }

                    pendingTvgId = tvgId
                    pendingTvgName = tvgName
                    pendingLogo = logo
                    pendingGroup = group
                    pendingLanguage = language
                    pendingCountry = country
                    val nextCount = totalFlushed + batch.size + 1
                    pendingName = when {
                        titlePart.isNotEmpty() -> titlePart
                        tvgName.isNotEmpty() -> tvgName
                        else -> "Canal $nextCount"
                    }
                    continue
                }

                if (line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) ||
                    line.startsWith("#EXT-X-TARGETDURATION", ignoreCase = true) ||
                    line.startsWith("#EXT-X-MEDIA-SEQUENCE", ignoreCase = true)
                ) {
                    sawHlsPlaylistTags = true
                    if (!sourceUrlHint.isNullOrBlank() && totalFlushed == 0) {
                        hlsProbeHold = true
                    }
                    continue
                }

                if (line.startsWith("#EXTGRP:", ignoreCase = true)) {
                    if (pendingGroup.isBlank()) {
                        val grp = line.substring(8).trim()
                        if (grp.isNotEmpty()) pendingGroup = grp
                    }
                    continue
                }

                if (line.startsWith("#EXTVLCOPT:", ignoreCase = true)) {
                    val opt = line.substring(11).trim()
                    when {
                        opt.startsWith("http-user-agent=", ignoreCase = true) -> {
                            val map = pendingHeaders ?: mutableMapOf<String, String>().also { pendingHeaders = it }
                            map["User-Agent"] = opt.substringAfter("=")
                        }
                        opt.startsWith("http-referrer=", ignoreCase = true) -> {
                            val map = pendingHeaders ?: mutableMapOf<String, String>().also { pendingHeaders = it }
                            map["Referer"] = opt.substringAfter("=")
                        }
                    }
                    continue
                }
                continue
            }

            // Stream URL line
            if (sawHlsPlaylistTags &&
                (sawMediaSegmentUrls || line.endsWith(".ts", ignoreCase = true) || line.endsWith(".m4s", ignoreCase = true))
            ) {
                if (!sourceUrlHint.isNullOrBlank() && totalFlushed == 0) {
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
                    onBatch(listOf(directChannel))
                    return ParsedM3uSummary(
                        detectedEpgUrl = detectedEpgUrl,
                        totalChannels = 1,
                        isDirectHlsStream = true
                    )
                }
                continue
            }

            val pipeIdx = line.indexOf('|')
            val cleanUrl: String
            val inlineHeaders: Map<String, String>?
            if (pipeIdx > 0) {
                val pair = splitInlinePipeHeaders(line, pipeIdx)
                cleanUrl = pair.first
                inlineHeaders = pair.second
            } else {
                cleanUrl = line
                inlineHeaders = null
            }

            if (!isSupportedStreamScheme(cleanUrl)) {
                resetPending()
                continue
            }

            val pHeaders = pendingHeaders
            val mergedHeaders: Map<String, String> = when {
                (pHeaders == null || pHeaders.isEmpty()) && (inlineHeaders == null || inlineHeaders.isEmpty()) -> emptyMap()
                pHeaders == null || pHeaders.isEmpty() -> inlineHeaders!!
                inlineHeaders == null || inlineHeaders.isEmpty() -> HashMap(pHeaders)
                else -> LinkedHashMap<String, String>(pHeaders.size + inlineHeaders.size).apply {
                    putAll(pHeaders)
                    putAll(inlineHeaders)
                }
            }

            val currentIndex = totalFlushed + batch.size + 1
            val resolvedName = pendingName ?: cleanUrl.substringAfterLast("/").substringBefore("?").ifBlank {
                "Canal $currentIndex"
            }
            val resolvedGroup = pendingGroup.ifBlank { "General" }
            val resolvedCategory = CategoryClassifier.classify(resolvedGroup, resolvedName, cleanUrl)

            if (totalFlushed == 0 && batch.size < 6) {
                if (!cleanUrl.contains(".m3u8", ignoreCase = true)) {
                    allEarlyChannelsAreM3u8 = false
                }
            } else {
                hlsProbeHold = false
            }

            batch.add(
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
            resetPending()
            flushBatch(force = false)
        }

        if (sawHlsPlaylistTags &&
            !sourceUrlHint.isNullOrBlank() &&
            totalFlushed == 0 &&
            batch.size <= 6 &&
            allEarlyChannelsAreM3u8
        ) {
            onBatch(
                listOf(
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
                )
            )
            return ParsedM3uSummary(
                detectedEpgUrl = detectedEpgUrl,
                totalChannels = 1,
                isDirectHlsStream = true
            )
        }

        flushBatch(force = true)
        return ParsedM3uSummary(
            detectedEpgUrl = detectedEpgUrl,
            totalChannels = totalFlushed,
            isDirectHlsStream = false
        )
    }

    private fun isPositiveSegmentDuration(metaPart: String): Boolean {
        val trimmed = metaPart.trim()
        if (trimmed.isEmpty()) return false
        val spaceIdx = trimmed.indexOf(' ')
        val token = if (spaceIdx >= 0) trimmed.substring(0, spaceIdx) else trimmed
        val value = token.toDoubleOrNull() ?: return false
        return value > 0.0
    }

    /**
     * Zero-regex single-pass parser for `#EXTINF` key="value" attributes.
     */
    private inline fun parseExtInfAttributes(
        metaPart: String,
        onAttribute: (key: String, value: String) -> Unit
    ) {
        val len = metaPart.length
        var i = 0
        while (i < len) {
            while (i < len && metaPart[i] <= ' ') i++
            if (i >= len) break
            val keyStart = i
            while (i < len && isAttrKeyChar(metaPart[i])) i++
            val keyEnd = i
            if (keyEnd == keyStart) {
                i++
                continue
            }
            while (i < len && metaPart[i] <= ' ') i++
            if (i >= len || metaPart[i] != '=') {
                continue
            }
            i++ // skip '='
            while (i < len && metaPart[i] <= ' ') i++
            if (i < len && metaPart[i] == '"') {
                i++ // skip opening quote
                val valStart = i
                while (i < len && metaPart[i] != '"') i++
                val valEnd = i
                if (i < len) i++ // skip closing quote
                onAttribute(
                    metaPart.substring(keyStart, keyEnd),
                    metaPart.substring(valStart, valEnd).trim()
                )
            }
        }
    }

    private fun isAttrKeyChar(ch: Char): Boolean {
        return (ch in 'a'..'z') ||
            (ch in 'A'..'Z') ||
            (ch in '0'..'9') ||
            ch == '_' || ch == '-'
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

    private fun splitInlinePipeHeaders(rawUrl: String, pipeIdx: Int): Pair<String, Map<String, String>> {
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
        return url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("rtsp://", ignoreCase = true) ||
            url.startsWith("rtmp://", ignoreCase = true) ||
            url.startsWith("udp://", ignoreCase = true)
    }
}
