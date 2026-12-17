package com.example.parser

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

data class ParsedEpgProgram(
    val channelId: String,
    val title: String,
    val description: String,
    val category: String,
    val startTimeMillis: Long,
    val endTimeMillis: Long
)

object XmltvEpgParser {

    private val formatWithTz = ThreadLocal.withInitial {
        SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
            isLenient = false
        }
    }
    private val formatUtcNoTz = ThreadLocal.withInitial {
        SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
    }

    fun parse(inputStream: InputStream, maxPrograms: Int = 25000): List<ParsedEpgProgram> {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(4)
        val header = ByteArray(2)
        val read = buffered.read(header)
        buffered.reset()

        val actualStream: InputStream = if (read == 2 && header[0] == 0x1f.toByte() && header[1] == 0x8b.toByte()) {
            GZIPInputStream(buffered)
        } else {
            buffered
        }

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(actualStream, null)

        val programs = mutableListOf<ParsedEpgProgram>()
        var currentChannelId = ""
        var currentStart = 0L
        var currentStop = 0L
        var currentTitle = ""
        var currentDesc = ""
        var currentCategory = ""
        var inProgramme = false
        var currentTag: String? = null

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && programs.size < maxPrograms) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name?.lowercase()
                    if (currentTag == "programme") {
                        inProgramme = true
                        currentChannelId = parser.getAttributeValue(null, "channel")?.trim().orEmpty().lowercase()
                        currentStart = parseXmltvTimestamp(parser.getAttributeValue(null, "start"))
                        currentStop = parseXmltvTimestamp(parser.getAttributeValue(null, "stop"))
                        currentTitle = ""
                        currentDesc = ""
                        currentCategory = ""
                    }
                }

                XmlPullParser.TEXT -> {
                    if (inProgramme) {
                        val text = parser.text.orEmpty().trim()
                        if (text.isNotEmpty()) {
                            when (currentTag) {
                                "title" -> if (currentTitle.isEmpty()) currentTitle = text
                                "desc" -> if (currentDesc.isEmpty()) currentDesc = text
                                "category" -> if (currentCategory.isEmpty()) currentCategory = text
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase()
                    if (tag == "programme" && inProgramme) {
                        if (currentChannelId.isNotEmpty() && currentTitle.isNotEmpty() && currentStart > 0L && currentStop >= currentStart) {
                            programs.add(
                                ParsedEpgProgram(
                                    channelId = currentChannelId,
                                    title = currentTitle,
                                    description = currentDesc,
                                    category = currentCategory,
                                    startTimeMillis = currentStart,
                                    endTimeMillis = currentStop
                                )
                            )
                        }
                        inProgramme = false
                    }
                    currentTag = null
                }
            }
            eventType = parser.next()
        }

        return programs
    }

    fun parseXmltvTimestamp(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val cleaned = raw.trim()
        return try {
            if (cleaned.contains(" ") || cleaned.contains("+") || cleaned.contains("-")) {
                val normalized = cleaned.replace(Regex("""([+-]\d{2}):(\d{2})$"""), "$1$2")
                formatWithTz.get()?.parse(normalized)?.time ?: 0L
            } else {
                val digitsOnly = cleaned.take(14)
                formatUtcNoTz.get()?.parse(digitsOnly)?.time ?: 0L
            }
        } catch (_: Exception) {
            0L
        }
    }
}
