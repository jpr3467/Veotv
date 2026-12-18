package com.example

import com.example.model.CategoryClassifier
import com.example.model.StreamCategory
import com.example.parser.M3uParser
import com.example.parser.XmltvEpgParser
import com.example.security.UrlCredentialSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uAndSecurityTest {

    @Test
    fun `parses extended m3u metadata, headers, and categories accurately`() {
        val sampleM3u = """
            #EXTM3U x-tvg-url="https://epg.example.com/guide.xml"
            #EXTINF:-1 tvg-id="espn.hd" tvg-name="ESPN HD" tvg-logo="https://img.example.com/espn.png" group-title="Deportes",ESPN Deportes
            #EXTVLCOPT:http-user-agent=CustomPlayer/2.0
            https://stream.example.com/espn/playlist.m3u8|Referer=https://ref.example.com
            #EXTINF:-1 tvg-id="cine1" group-title="Cine y Estrenos",Canal Cine Plus
            https://stream.example.com/cine/index.m3u8
            #EXTINF:-1 tvg-id="kids1" group-title="Infantil",Cartoon Channel
            https://stream.example.com/kids/live.m3u8
        """.trimIndent()

        val parsed = M3uParser.parseContent(sampleM3u)
        assertEquals("https://epg.example.com/guide.xml", parsed.detectedEpgUrl)
        assertFalse(parsed.isDirectHlsStream)
        assertEquals(3, parsed.channels.size)

        val first = parsed.channels[0]
        assertEquals("ESPN Deportes", first.name)
        assertEquals("espn.hd", first.tvgId)
        assertEquals("https://img.example.com/espn.png", first.logoUrl)
        assertEquals(StreamCategory.DEPORTES, first.category)
        assertEquals("https://stream.example.com/espn/playlist.m3u8", first.streamUrl)
        assertEquals("CustomPlayer/2.0", first.headers["User-Agent"])
        assertEquals("https://ref.example.com", first.headers["Referer"])

        assertEquals(StreamCategory.PELICULAS, parsed.channels[1].category)
        assertEquals(StreamCategory.INFANTILES, parsed.channels[2].category)
    }

    @Test
    fun `detects direct hls m3u8 variant stream`() {
        val directM3u8 = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720
            720p/stream.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=854x480
            480p/stream.m3u8
        """.trimIndent()

        val parsed = M3uParser.parseContent(
            content = directM3u8,
            sourceUrlHint = "https://cdn.example.com/live/master.m3u8",
            fallbackTitle = "Canal Directo HLS"
        )
        assertTrue(parsed.isDirectHlsStream)
        assertEquals(1, parsed.channels.size)
        assertEquals("https://cdn.example.com/live/master.m3u8", parsed.channels.first().streamUrl)
    }

    @Test
    fun `classifies all primary categories`() {
        assertEquals(StreamCategory.NACIONALES, CategoryClassifier.classify("TV Abierta", "Las Estrellas"))
        assertEquals(StreamCategory.INTERNACIONALES, CategoryClassifier.classify("Mundo", "BBC World"))
        assertEquals(StreamCategory.NOTICIAS, CategoryClassifier.classify("Noticias", "24 Horas"))
        assertEquals(StreamCategory.SERIES, CategoryClassifier.classify("Series", "Drama TV"))
        assertEquals(StreamCategory.MUSICA, CategoryClassifier.classify("Música", "MTV Hits"))
    }

    @Test
    fun `masks credentials in urls without exposing passwords`() {
        val urlWithBasic = "https://myuser:superSecret123@iptv.example.com/live.m3u8"
        val maskedBasic = UrlCredentialSanitizer.maskUrlForDisplay(urlWithBasic)
        assertFalse(maskedBasic.contains("superSecret123"))
        assertTrue(maskedBasic.contains("myuser:••••@"))

        val urlWithQuery = "https://iptv.example.com/get.php?username=demo&password=mypassword99&type=m3u"
        val maskedQuery = UrlCredentialSanitizer.maskUrlForDisplay(urlWithQuery)
        assertFalse(maskedQuery.contains("mypassword99"))
        assertTrue(maskedQuery.contains("password=••••"))
    }

    @Test
    fun `parses xmltv timestamps with and without timezone`() {
        val utcMillis = XmltvEpgParser.parseXmltvTimestamp("20261217120000 +0000")
        val noTzMillis = XmltvEpgParser.parseXmltvTimestamp("20261217120000")
        assertTrue(utcMillis > 0L)
        assertEquals(utcMillis, noTzMillis)
    }

    @Test
    fun `normalizes stremio and nuvio addon manifest urls`() {
        val client = com.example.parser.StremioAddonClient(okhttp3.OkHttpClient())
        assertEquals(
            "https://v3-cinemeta.strem.io/manifest.json",
            client.normalizeManifestUrl("stremio://v3-cinemeta.strem.io/manifest.json")
        )
        assertEquals(
            "https://addon.nuvio.example.com/manifest.json",
            client.normalizeManifestUrl("nuvio://addon.nuvio.example.com")
        )
        assertEquals(
            "https://addons.example.com/custom/manifest.json",
            client.normalizeManifestUrl("https://addons.example.com/custom/")
        )
    }

    @Test
    fun `cleans m3u movie and series titles for addon lookup`() {
        val movie = com.example.parser.M3uTitleCleaner.clean("LAT | Deadpool & Wolverine (2024) [4K] [DUAL].mp4")
        assertEquals("Deadpool & Wolverine", movie.title)
        assertEquals("2024", movie.year)
        assertEquals(null, movie.season)

        val episode = com.example.parser.M3uTitleCleaner.clean("Breaking Bad S02E05 [1080p]")
        assertEquals("Breaking Bad", episode.title)
        assertEquals(2, episode.season)
        assertEquals(5, episode.episode)
    }
}
