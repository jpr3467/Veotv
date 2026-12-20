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

    @Test
    fun `classifies vod urls in non-movie groups and filters addon search results`() {
        assertEquals(
            StreamCategory.PELICULAS,
            CategoryClassifier.classify("Infantiles", "Chupa (2023)", "https://vod.example.com/movie/user/pass/chupa.mp4")
        )
        assertEquals(
            StreamCategory.SERIES,
            CategoryClassifier.classify("Latino", "Betty la fea S01E01", "https://vod.example.com/series/user/pass/101.mkv")
        )

        val client = com.example.parser.StremioAddonClient(okhttp3.OkHttpClient())
        val unrelated = com.example.model.AddonMediaItem(
            id = "tt15239678",
            type = "movie",
            title = "Dune: Part Two",
            posterUrl = "",
            backgroundUrl = "",
            releaseInfo = "2024",
            description = "",
            addonName = "Streaming Catalogs",
            addonDbId = 1L
        )
        val relevant = com.example.model.AddonMediaItem(
            id = "tt0233127",
            type = "series",
            title = "Yo soy Betty, la fea (RCN)",
            posterUrl = "",
            backgroundUrl = "",
            releaseInfo = "1999",
            description = "",
            addonName = "Cinemeta",
            addonDbId = 2L
        )
        assertFalse(client.matchesQuery(unrelated, "rcn"))
        assertTrue(client.matchesQuery(relevant, "rcn"))
    }

    @Test
    fun `detects spanish text and localizes genres and latam phrasing`() = kotlinx.coroutines.test.runTest {
        val translator = com.example.parser.SpanishSynopsisTranslator(
            okHttpClient = okhttp3.OkHttpClient(),
            onDeviceFallback = { "Vosotros tenéis que coger el coche rápido hasta el apartamento." }
        )

        assertTrue(translator.looksAlreadySpanish("Una familia lucha por sobrevivir en la ciudad tras un apagón."))
        assertFalse(translator.looksAlreadySpanish("Paul Atreides unites with Chani and the Fremen while on a warpath."))

        val localizedGenres = translator.localizeGenresToLatinSpanish(
            listOf("Action", "Sci-Fi", "Thriller", "Horror", "Drama")
        )
        assertEquals(
            listOf("Acción", "Ciencia ficción", "Suspenso", "Terror", "Drama"),
            localizedGenres
        )

        val polished = translator.polishLatinAmericanSpanish(
            "Vosotros debéis usar el ordenador en el apartamento y conducir el coche."
        )
        assertTrue(polished.contains("ustedes", ignoreCase = true))
        assertTrue(polished.contains("computadora", ignoreCase = true))
        assertTrue(polished.contains("departamento", ignoreCase = true))
        assertTrue(polished.contains("auto", ignoreCase = true))
    }

    @Test
    fun `builds torrserver stream url cleanly`() {
        val client = com.example.parser.StremioAddonClient(okhttp3.OkHttpClient())
        val torrServerUrl = client.buildTorrServerStreamUrl(
            torrServerBaseUrl = "http://192.168.1.50:8090/",
            infoHash = "ABCDEF1234567890ABCDEF1234567890ABCDEF12",
            fileIdx = 2,
            title = "Mi Pelicula"
        )
        assertEquals(
            "http://192.168.1.50:8090/stream/Mi%20Pelicula?link=abcdef1234567890abcdef1234567890abcdef12&index=2&play",
            torrServerUrl
        )
    }

    @Test
    fun `sanitizes http headers and validates playable stream urls`() {
        val rawHeaders = linkedMapOf(
            "User-Agent" to "VortexTV/1.0\r\nInjected: bad",
            "Referer" to "https://example.com/áéí/page",
            "Bad Header" to "should-drop",
            "Empty" to "\r\n",
            "X-Valid" to "ok-value"
        )
        val clean = com.example.player.HttpHeaderSanitizer.sanitizeHeaders(rawHeaders)
        assertFalse(clean.containsKey("Bad Header"))
        assertFalse(clean.containsKey("Empty"))
        assertEquals("VortexTV/1.0Injected: bad", clean["User-Agent"])
        assertEquals("https://example.com//page", clean["Referer"])
        assertEquals("ok-value", clean["X-Valid"])

        assertTrue(com.example.player.HttpHeaderSanitizer.isPlayableStreamUrl("https://cdn.example.com/movie.mp4"))
        assertTrue(com.example.player.HttpHeaderSanitizer.isPlayableStreamUrl("http://192.168.1.10:8090/stream/1"))
        assertFalse(com.example.player.HttpHeaderSanitizer.isPlayableStreamUrl("magnet:?xt=urn:btih:abc"))
        assertFalse(com.example.player.HttpHeaderSanitizer.isPlayableStreamUrl("   "))

        assertEquals(
            "https://cdn.example.com/My%20Movie.mp4",
            com.example.player.HttpHeaderSanitizer.normalizeStreamUrl("  https://cdn.example.com/My Movie.mp4\r\n ")
        )
    }

    @Test
    fun `selects adaptive 4k buffer profiles, containers, and resolution labels`() {
        val lowRam = com.example.player.PlaybackProfileSelector.selectBufferProfile(
            memoryClassMb = 128,
            isLowRamDevice = true,
            isTvDevice = true
        )
        assertEquals(48 * 1024 * 1024, lowRam.targetBufferBytes)
        assertFalse(lowRam.enableTunneling)

        val midTv = com.example.player.PlaybackProfileSelector.selectBufferProfile(
            memoryClassMb = 256,
            isLowRamDevice = false,
            isTvDevice = true
        )
        assertEquals(96 * 1024 * 1024, midTv.targetBufferBytes)
        assertFalse(midTv.enableTunneling)
        assertEquals(1_000, midTv.bufferForPlaybackMs)

        val highPhone = com.example.player.PlaybackProfileSelector.selectBufferProfile(
            memoryClassMb = 512,
            isLowRamDevice = false,
            isTvDevice = false
        )
        assertEquals(128 * 1024 * 1024, highPhone.targetBufferBytes)
        assertFalse(highPhone.enableTunneling)

        assertEquals(
            com.example.player.StreamContainerHint.HLS,
            com.example.player.PlaybackProfileSelector.detectContainer(
                "https://cdn.example.com/live/master.m3u8?token=1",
                "/live/master.m3u8",
                forceHls = false
            )
        )
        assertEquals(
            com.example.player.StreamContainerHint.DASH,
            com.example.player.PlaybackProfileSelector.detectContainer(
                "https://cdn.example.com/4k/manifest.mpd",
                "/4k/manifest.mpd",
                forceHls = false
            )
        )
        assertEquals(
            com.example.player.StreamContainerHint.PROGRESSIVE,
            com.example.player.PlaybackProfileSelector.detectContainer(
                "https://cdn.example.com/movies/film_4k.mkv",
                "/movies/film_4k.mkv",
                forceHls = false
            )
        )

        assertTrue(com.example.player.PlaybackProfileSelector.is4kVideo(3840, 2160))
        assertFalse(com.example.player.PlaybackProfileSelector.is4kVideo(1920, 1080))
        assertEquals("4K UHD", com.example.player.PlaybackProfileSelector.formatVideoResolutionLabel(3840, 1600))
        assertEquals("1440p QHD", com.example.player.PlaybackProfileSelector.formatVideoResolutionLabel(2560, 1440))
        assertEquals("1080p FHD", com.example.player.PlaybackProfileSelector.formatVideoResolutionLabel(1920, 1080))
        assertEquals("720p HD", com.example.player.PlaybackProfileSelector.formatVideoResolutionLabel(1280, 720))
        assertEquals(null, com.example.player.PlaybackProfileSelector.formatVideoResolutionLabel(0, 0))
        assertEquals("18.4 Mbps", com.example.player.PlaybackProfileSelector.formatBitrateMbps(18_400_000))
        assertEquals("850 kbps", com.example.player.PlaybackProfileSelector.formatBitrateMbps(850_000))
        assertEquals(null, com.example.player.PlaybackProfileSelector.formatBitrateMbps(0))
        assertEquals("HEVC", com.example.player.PlaybackProfileSelector.formatCodecShortLabel("video/hevc"))
        assertEquals("AV1", com.example.player.PlaybackProfileSelector.formatCodecShortLabel("video/av01"))
        assertEquals("H.264", com.example.player.PlaybackProfileSelector.formatCodecShortLabel("video/avc"))
        assertTrue(com.example.player.VideoQualityPreset.AUTO_MAX.forceHighestBitrate)
        assertEquals(1920, com.example.player.VideoQualityPreset.FHD_1080P.maxWidth)
    }

    @Test
    fun `streams 100k channel m3u playlist in bounded batches`() {
        val total = 100_000
        val sb = StringBuilder(total * 110)
        sb.append("#EXTM3U x-tvg-url=\"https://epg.example.com/big.xml\"\n")
        for (i in 1..total) {
            val group = if (i % 2 == 0) "Peliculas" else "Deportes"
            sb.append("#EXTINF:-1 tvg-id=\"ch$i\" group-title=\"$group\",Canal $i\n")
            sb.append("https://stream.example.com/live/ch$i.m3u8\n")
        }
        val inputBytes = sb.toString().toByteArray(Charsets.UTF_8)

        var seen = 0
        var maxBatch = 0
        var batches = 0
        var firstName = ""
        var lastCategory = StreamCategory.OTROS
        val summary = M3uParser.parseStreaming(
            inputStream = java.io.ByteArrayInputStream(inputBytes),
            sourceUrlHint = null,
            fallbackTitle = "Big List",
            batchSize = 2000
        ) { batch ->
            batches++
            if (batches == 1 && batch.isNotEmpty()) {
                firstName = batch.first().name
            }
            if (batch.isNotEmpty()) {
                lastCategory = batch.last().category
            }
            if (batch.size > maxBatch) maxBatch = batch.size
            seen += batch.size
        }

        assertEquals("https://epg.example.com/big.xml", summary.detectedEpgUrl)
        assertFalse(summary.isDirectHlsStream)
        assertEquals(total, summary.totalChannels)
        assertEquals(total, seen)
        assertEquals(50, batches)
        assertEquals(2000, maxBatch)
        assertEquals("Canal 1", firstName)
        assertEquals(StreamCategory.PELICULAS, lastCategory)
    }

    @Test
    fun `clamps tv pointer bounds and ramps speed smoothly`() {
        assertEquals(10f, com.example.ui.components.TvPointerMath.clamp(-25f, 10f, 1000f), 0.001f)
        assertEquals(1000f, com.example.ui.components.TvPointerMath.clamp(1500f, 10f, 1000f), 0.001f)
        assertEquals(500f, com.example.ui.components.TvPointerMath.clamp(500f, 10f, 1000f), 0.001f)
        assertEquals(10f, com.example.ui.components.TvPointerMath.clamp(50f, 10f, 5f), 0.001f)

        val startSpeed = com.example.ui.components.TvPointerMath.speedDpPerSecond(0L)
        val midSpeed = com.example.ui.components.TvPointerMath.speedDpPerSecond(210L)
        val maxSpeed = com.example.ui.components.TvPointerMath.speedDpPerSecond(600L)
        assertTrue(startSpeed < midSpeed)
        assertTrue(midSpeed < maxSpeed)
        assertEquals(830f, maxSpeed, 0.5f)
    }
}
