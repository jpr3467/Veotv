package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PhoneAccountEntity
import com.example.data.local.VodWatchProgressEntity
import com.example.data.local.VortexDatabase
import com.example.security.PortableAccountCrypto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertTrue("Expected non-blank app_name", appName.isNotBlank())
    }

    @Test
    fun `phone crypto normalizes and validates phone numbers`() {
        val normalized = PortableAccountCrypto.normalizePhoneNumber("+57", "300 123 4567")
        assertEquals("+573001234567", normalized)
        assertTrue(PortableAccountCrypto.isValidPhoneE164(normalized))
        assertFalse(PortableAccountCrypto.isValidPhoneE164("+123"))
    }

    @Test
    fun `room database persists vod watch progress and phone accounts`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, VortexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val vodDao = db.vodWatchProgressDao()
            val entry = VodWatchProgressEntity(
                mediaKey = "addon:series:tt0903747",
                title = "Breaking Bad",
                mediaType = "series",
                posterUrl = "https://img.example.com/bb.jpg",
                backgroundUrl = "",
                addonDbId = 1L,
                addonMediaId = "tt0903747",
                addonName = "Cinemeta",
                m3uChannelId = 0L,
                episodeId = "tt0903747:2:5",
                episodeSeason = 2,
                episodeNumber = 5,
                episodeTitle = "Breakage",
                lastStreamUrl = "https://cdn.example.com/bb_s2e5.mp4",
                lastSourceBadge = "1080p Latino",
                positionMs = 1_250_000L,
                durationMs = 2_800_000L,
                updatedAtMillis = 1700000000000L
            )
            vodDao.upsertProgress(entry)

            val loaded = vodDao.getByMediaKey("addon:series:tt0903747")
            assertNotNull(loaded)
            assertEquals(2, loaded?.episodeSeason)
            assertEquals(5, loaded?.episodeNumber)
            assertEquals(1_250_000L, loaded?.positionMs)

            vodDao.deleteByMediaKey("addon:series:tt0903747")
            assertNull(vodDao.getByMediaKey("addon:series:tt0903747"))

            val phoneDao = db.phoneAccountDao()
            phoneDao.upsertAccount(
                PhoneAccountEntity(
                    phoneE164 = "+573001234567",
                    displayName = "Usuario Vortex",
                    pinSalt = "c2FsdA==",
                    pinHash = "aGFzaA==",
                    encryptedVaultJson = "{}",
                    createdAtMillis = 100L,
                    updatedAtMillis = 100L
                )
            )
            val account = phoneDao.getAccount("+573001234567")
            assertNotNull(account)
            assertEquals("Usuario Vortex", account?.displayName)
        } finally {
            db.close()
        }
    }

    @Test
    fun `stremio client parses direct http, relative urls, and p2p infoHash streams`() {
        val mockPayload = """
            {
              "streams": [
                {
                  "name": "Nuvio 1080p",
                  "title": "Latino / Dual",
                  "url": "/play/movie.m3u8"
                },
                {
                  "name": "Torrentio 4K",
                  "title": "Movie.2026.2160p.Latino",
                  "infoHash": "ABCDEF1234567890ABCDEF1234567890ABCDEF12",
                  "fileIdx": 2,
                  "sources": ["tracker:udp://tracker.opentrackr.org:1337/announce"]
                }
              ]
            }
        """.trimIndent()

        val fakeClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(
                        okhttp3.ResponseBody.Companion.run {
                            mockPayload.toResponseBody(
                                okhttp3.MediaType.Companion.run {
                                    "application/json".toMediaType()
                                }
                            )
                        }
                    )
                    .build()
            }
            .build()

        val client = com.example.parser.StremioAddonClient(fakeClient)
        val result = client.fetchStreams(
            baseUrl = "https://addon.example.com",
            addonName = "TestAddon",
            type = "movie",
            mediaId = "tt1234567"
        )

        assertEquals(2, result.streams.size)
        assertEquals(1, result.torrentOnlyCount)

        val direct = result.streams[0]
        assertFalse(direct.isTorrentP2P)
        assertEquals("https://addon.example.com/play/movie.m3u8", direct.streamUrl)
        assertEquals("1080p", direct.qualityTag)

        val torrent = result.streams[1]
        assertTrue(torrent.isTorrentP2P)
        assertEquals("ABCDEF1234567890ABCDEF1234567890ABCDEF12", torrent.infoHash)
        assertEquals(2, torrent.fileIdx)
        assertTrue(torrent.magnetUri.startsWith("magnet:?xt=urn:btih:ABCDEF1234567890ABCDEF1234567890ABCDEF12"))
        assertTrue(torrent.magnetUri.contains("tracker.opentrackr.org"))
        assertEquals("4K", torrent.qualityTag)
    }

    @Test
    fun `stremio client deduplicates duplicate episodes in meta detail`() {
        val metaPayload = """
            {
              "meta": {
                "id": "tt0903747",
                "type": "series",
                "name": "Breaking Bad",
                "videos": [
                  { "id": "tt0903747:1:1", "title": "Pilot", "season": 1, "episode": 1 },
                  { "id": "tt0903747:1:1", "title": "Pilot Duplicate", "season": 1, "episode": 1 },
                  { "id": "tt0903747:1:2", "title": "Cat's in the Bag", "season": 1, "episode": 2 }
                ]
              }
            }
        """.trimIndent()

        val fakeClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(
                        okhttp3.ResponseBody.Companion.run {
                            metaPayload.toResponseBody(
                                okhttp3.MediaType.Companion.run {
                                    "application/json".toMediaType()
                                }
                            )
                        }
                    )
                    .build()
            }
            .build()

        val client = com.example.parser.StremioAddonClient(fakeClient)
        val detail = client.fetchMetaDetail(
            baseUrl = "https://v3-cinemeta.strem.io",
            type = "series",
            mediaId = "tt0903747"
        )
        assertNotNull(detail)
        assertEquals(2, detail.episodes.size)
        assertEquals(1, detail.episodes.first().episode)
        assertEquals(2, detail.episodes.last().episode)
    }

    @Test
    fun `phone crypto v2 encrypts and decrypts portable vault without pin`() {
        val phone = PortableAccountCrypto.normalizePhoneNumber("+57", "300 555 0199")
        val payload = """{"phoneE164":"$phone","displayName":"Vortex","vault":{"screens":["tv1","tv2","phone1","tablet1"]}}"""

        val v2Envelope = PortableAccountCrypto.encryptPortableEnvelopeForPhone(payload, phone)
        val decrypted = PortableAccountCrypto.decryptPortableEnvelopeForPhone(v2Envelope, phone)
        assertEquals(payload, decrypted)

        var failedDifferentPhone = false
        try {
            PortableAccountCrypto.decryptPortableEnvelopeForPhone(v2Envelope, "+573001112233")
        } catch (_: Exception) {
            failedDifferentPhone = true
        }
        assertTrue("Different phone number must be rejected", failedDifferentPhone)

        val legacyV1Envelope = """{"v":1,"phone":"$phone","salt":"c2FsdA==","iv":"aXY=","data":"ZGF0YQ=="}"""
        var failedV1Envelope = false
        try {
            PortableAccountCrypto.decryptPortableEnvelopeForPhone(legacyV1Envelope, phone)
        } catch (_: Exception) {
            failedV1Envelope = true
        }
        assertTrue("Legacy v1 envelope must be rejected by phone-only import", failedV1Envelope)

        // Duplicate country code without '+' must NOT produce +5757...
        assertEquals(
            "+573101234567",
            PortableAccountCrypto.normalizePhoneNumber("+57", "573101234567")
        )
        assertTrue(PortableAccountCrypto.matchesSameLocalNumber("+573101234567", "+523101234567"))
        assertTrue(PortableAccountCrypto.matchesSameLocalNumber("+57573101234567", "+573101234567"))
        assertFalse(PortableAccountCrypto.matchesSameLocalNumber("+573101234567", "+573009998877"))
        assertEquals(phone, PortableAccountCrypto.extractPhoneFromEnvelope(v2Envelope))
    }

    @Test
    fun `phone account repository allows phone-only sign in up to 7 screens and rejects 8th`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, VortexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val passthroughCipher = object : com.example.security.CredentialCipher {
            override fun encrypt(plainText: String): String = plainText
            override fun decrypt(cipherText: String): String = cipherText
        }
        try {
            val iptvRepo = com.example.data.repository.IptvRepository(
                context = context,
                database = db,
                cipher = passthroughCipher
            )
            val accountRepo = com.example.data.repository.PhoneAccountRepository(
                context = context,
                iptvRepository = iptvRepo,
                database = db,
                cipher = passthroughCipher
            )

            val registered = accountRepo.registerPhoneAccount("+57", "310 123 4567", "Casa").getOrThrow()
            assertEquals("+573101234567", registered.phoneE164)
            assertEquals(7, registered.maxScreensAllowed)

            val signedIn = accountRepo.signInPhoneAccount("+57", "310 123 4567").getOrThrow().first
            assertEquals("+573101234567", signedIn.phoneE164)
            assertEquals(1, signedIn.linkedScreensCount)
            assertEquals(7, signedIn.maxScreensAllowed)

            // 6 other screens + this device = exactly 7 screens (allowed).
            val sevenScreensPayload = """
                {
                  "phoneE164": "+573101234567",
                  "displayName": "Casa",
                  "vault": {
                    "playlists": [],
                    "addons": [],
                    "vodProgress": [],
                    "screens": ["tv-1", "tv-2", "tv-3", "cel-1", "cel-2", "tab-1"]
                  }
                }
            """.trimIndent()
            val sevenEnvelope = PortableAccountCrypto.encryptPortableEnvelopeForPhone(sevenScreensPayload, "+573101234567")
            val importedSeven = accountRepo.importPhoneBackup(sevenEnvelope, "+57", "310 123 4567").getOrThrow().first
            assertEquals(7, importedSeven.linkedScreensCount)
            assertEquals(7, importedSeven.maxScreensAllowed)

            // Re-signing in on an already-linked screen still succeeds and stays at 7.
            val resignedIn = accountRepo.signInPhoneAccount("+57", "310 123 4567").getOrThrow().first
            assertEquals(7, resignedIn.linkedScreensCount)

            // 7 other screens + this device = 8 distinct screens (rejected).
            val eightScreensPayload = """
                {
                  "phoneE164": "+573101234567",
                  "displayName": "Casa",
                  "vault": {
                    "playlists": [],
                    "addons": [],
                    "vodProgress": [],
                    "screens": ["tv-1", "tv-2", "tv-3", "cel-1", "cel-2", "tab-1", "tv-4"]
                  }
                }
            """.trimIndent()
            val eightEnvelope = PortableAccountCrypto.encryptPortableEnvelopeForPhone(eightScreensPayload, "+573101234567")
            val eighthResult = accountRepo.importPhoneBackup(eightEnvelope, "+57", "310 123 4567")
            assertTrue("8th screen must be rejected", eighthResult.isFailure)
            assertTrue(
                "Error message should mention 7 screens limit",
                eighthResult.exceptionOrNull()?.message?.contains("7") == true
            )

            // Importing with a different country code chip for the same local 10 digits must succeed.
            val crossCountryImport = accountRepo.importPhoneBackup(sevenEnvelope, "+52", "310 123 4567").getOrThrow().first
            assertEquals("+573101234567", crossCountryImport.phoneE164)

            // Wi-Fi pairing path trusts the envelope phone even when TV phone field is blank.
            val wifiAutoImport = accountRepo.importPhoneBackup(
                envelopeJson = sevenEnvelope,
                countryCode = "+57",
                rawPhone = "",
                trustEnvelopePhone = true
            ).getOrThrow().first
            assertEquals("+573101234567", wifiAutoImport.phoneE164)
        } finally {
            db.close()
        }
    }

    @Test
    fun `phone account vault preserves saved playlists and addons even when offline on sign in`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, VortexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val passthroughCipher = object : com.example.security.CredentialCipher {
            override fun encrypt(plainText: String): String = plainText
            override fun decrypt(cipherText: String): String = cipherText
        }
        val offlineClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { throw java.io.IOException("Sin internet") }
            .build()
        try {
            val iptvRepo = com.example.data.repository.IptvRepository(
                context = context,
                database = db,
                cipher = passthroughCipher,
                okHttpClient = offlineClient
            )
            val accountRepo = com.example.data.repository.PhoneAccountRepository(
                context = context,
                iptvRepository = iptvRepo,
                database = db,
                cipher = passthroughCipher
            )

            val phone = "+573009998877"
            val payload = """
                {
                  "phoneE164": "$phone",
                  "displayName": "Mi Cuenta",
                  "vault": {
                    "playlists": [
                      {"name":"Deportes","sourceUrl":"https://iptv.example.com/deportes.m3u","epgUrl":"","userAgent":"","isActive":true},
                      {"name":"Películas","sourceUrl":"https://iptv.example.com/pelis.m3u","epgUrl":"","userAgent":"","isActive":true}
                    ],
                    "addons": [
                      {"addonId":"org.stremio.one","name":"Addon Uno","platform":"STREMIO","manifestUrl":"https://addon1.example.com/manifest.json","isEnabled":true},
                      {"addonId":"org.nuvio.two","name":"Addon Dos","platform":"NUVIO","manifestUrl":"https://addon2.example.com/manifest.json","isEnabled":true}
                    ],
                    "vodProgress": [],
                    "screens": ["tv-sala"]
                  }
                }
            """.trimIndent()
            val env = PortableAccountCrypto.encryptPortableEnvelopeForPhone(payload, phone)

            // Import while offline: items cannot be downloaded yet, but must stay saved in the account!
            val (imported, importSummary) = accountRepo.importPhoneBackup(env, "+57", "300 999 8877").getOrThrow()
            assertEquals(2, imported.savedPlaylistsCount)
            assertEquals(2, imported.savedAddonsCount)
            assertEquals(4, importSummary.pendingCount)

            // Sign out and sign back in while still offline: saved items MUST NOT disappear.
            accountRepo.signOutPhoneAccount()
            val (reSigned, reSignSummary) = accountRepo.signInPhoneAccount("+57", "300 999 8877").getOrThrow()
            assertEquals(2, reSigned.savedPlaylistsCount)
            assertEquals(2, reSigned.savedAddonsCount)
            assertEquals(4, reSignSummary.pendingCount)

            // Explicit delete removes only the chosen playlist and addon.
            val afterDelPl = accountRepo.removePlaylistFromVault("https://iptv.example.com/deportes.m3u").getOrThrow()
            assertEquals(1, afterDelPl?.savedPlaylistsCount)
            val afterDelAd = accountRepo.removeAddonFromVault("https://addon1.example.com/manifest.json").getOrThrow()
            assertEquals(1, afterDelAd?.savedAddonsCount)

            // Export still contains the remaining playlist and addon.
            val exported = accountRepo.exportPhoneBackup().getOrThrow()
            val decrypted = PortableAccountCrypto.decryptPortableEnvelopeForPhone(exported, phone)
            assertTrue(decrypted.contains("pelis.m3u"))
            assertTrue(decrypted.contains("addon2.example.com"))
            assertFalse(decrypted.contains("deportes.m3u"))
            assertFalse(decrypted.contains("addon1.example.com"))
        } finally {
            db.close()
        }
    }

    @Test
    fun `wifi sync validates lan hosts and transfers encrypted backup only with matching code`() = runTest {
        assertEquals("192.168.1.25" to 8765, com.example.security.LocalWifiSyncClient.parseHostAndPort("192.168.1.25"))
        assertEquals("192.168.1.25" to 9001, com.example.security.LocalWifiSyncClient.parseHostAndPort("http://192.168.1.25:9001/sync"))
        assertNull(com.example.security.LocalWifiSyncClient.parseHostAndPort("example.com:8765"))
        assertNull(com.example.security.LocalWifiSyncClient.parseHostAndPort("8.8.8.8:8765"))

        val server = com.example.security.LocalWifiSyncServer()
        try {
            val payload = """{"v":2,"phone":"+573001112233","data":"ok"}"""
            // Directly start loopback socket test via helper
            val socket = java.net.ServerSocket(0).apply { soTimeout = 1_500 }
            val port = socket.localPort
            val testCode = "4829"
            val thread = Thread {
                socket.use { srv ->
                    for (i in 0 until 2) {
                        val client = runCatching { srv.accept() }.getOrNull() ?: break
                        client.use { c ->
                            val req = c.getInputStream().bufferedReader().readLine().orEmpty()
                            val ok = req.contains("code=$testCode")
                            val code = if (ok) "200 OK" else "403 Forbidden"
                            val body = if (ok) payload else "Forbidden"
                            val bytes = body.toByteArray(Charsets.UTF_8)
                            c.getOutputStream().write(
                                "HTTP/1.1 $code\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(Charsets.UTF_8)
                            )
                            c.getOutputStream().write(bytes)
                            c.getOutputStream().flush()
                        }
                    }
                }
            }.apply { start() }

            val okResult = com.example.security.LocalWifiSyncClient.fetchFromPhone("127.0.0.1:$port", testCode)
            assertEquals(payload, okResult.getOrThrow())

            val badResult = com.example.security.LocalWifiSyncClient.fetchFromPhone("127.0.0.1:$port", "0000")
            assertTrue("Wrong code must fail", badResult.isFailure)

            thread.join(2_000)
        } finally {
            server.stop()
        }

        val tvProfile = com.example.player.PlaybackProfileSelector.selectBufferProfile(
            memoryClassMb = 384,
            isLowRamDevice = false,
            isTvDevice = true
        )
        assertFalse("TV tunneling should stay disabled by default to prevent box stalls", tvProfile.enableTunneling)
        assertTrue("Fast TV startup buffer should be <= 1000ms", tvProfile.bufferForPlaybackMs <= 1_000)
    }
}

