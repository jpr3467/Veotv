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
    fun `phone crypto normalizes numbers, verifies pin, and encrypts portable vault`() {
        val normalized = PortableAccountCrypto.normalizePhoneNumber("+57", "300 123 4567")
        assertEquals("+573001234567", normalized)
        assertTrue(PortableAccountCrypto.isValidPhoneE164(normalized))
        assertFalse(PortableAccountCrypto.isValidPhoneE164("+123"))

        val salt = PortableAccountCrypto.generateSaltBase64()
        val pinHash = PortableAccountCrypto.hashPin(normalized, "4829", salt)
        assertTrue(PortableAccountCrypto.verifyPin(normalized, "4829", salt, pinHash))
        assertFalse(PortableAccountCrypto.verifyPin(normalized, "0000", salt, pinHash))

        val payload = """{"playlists":[{"name":"Mi Lista","url":"https://tv.example.com/list.m3u"}]}"""
        val envelope = PortableAccountCrypto.encryptPortableEnvelope(payload, normalized, "4829")
        val decrypted = PortableAccountCrypto.decryptPortableEnvelope(envelope, normalized, "4829")
        assertEquals(payload, decrypted)

        var failedWrongPin = false
        try {
            PortableAccountCrypto.decryptPortableEnvelope(envelope, normalized, "9999")
        } catch (_: Exception) {
            failedWrongPin = true
        }
        assertTrue("Wrong PIN must fail GCM decryption", failedWrongPin)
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
}

