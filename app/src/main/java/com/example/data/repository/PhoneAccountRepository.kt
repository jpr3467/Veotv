package com.example.data.repository

import android.content.Context
import android.os.Build
import com.example.data.local.PhoneAccountEntity
import com.example.data.local.VortexDatabase
import com.example.model.AddonPlatform
import com.example.model.PhoneAccountProfile
import com.example.model.VodWatchProgress
import com.example.security.CredentialCipher
import com.example.security.KeystoreCredentialCipher
import com.example.security.PortableAccountCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Manages phone-number-only user accounts (no PIN required) allowing up to 7 linked screens
 * (phones/tablets/TVs), automatic local vault backups of M3U playlists +
 * Stremio/Nuvio addons + VOD progress, and portable encrypted .vortex snapshots.
 */
class PhoneAccountRepository(
    context: Context,
    private val iptvRepository: IptvRepository,
    private val database: VortexDatabase = VortexDatabase.getInstance(context),
    private val cipher: CredentialCipher = KeystoreCredentialCipher()
) {
    private val accountDao = database.phoneAccountDao()
    private val prefs = context.getSharedPreferences("vortex_phone_account_prefs", Context.MODE_PRIVATE)

    private val _activeProfile = MutableStateFlow<PhoneAccountProfile?>(null)
    val activeProfile: Flow<PhoneAccountProfile?> = _activeProfile.asStateFlow()

    suspend fun loadInitialSession(): PhoneAccountProfile? = withContext(Dispatchers.IO) {
        val activePhone = prefs.getString(KEY_ACTIVE_PHONE, null).orEmpty()
        if (activePhone.isBlank()) {
            _activeProfile.value = null
            return@withContext null
        }
        val entity = accountDao.getAccount(activePhone)
        val profile = entity?.toProfile()
        _activeProfile.value = profile
        profile
    }

    fun currentPhoneE164(): String? = _activeProfile.value?.phoneE164

    suspend fun registerPhoneAccount(
        countryCode: String,
        rawPhone: String,
        displayName: String
    ): Result<PhoneAccountProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val phoneE164 = PortableAccountCrypto.normalizePhoneNumber(countryCode, rawPhone)
            require(PortableAccountCrypto.isValidPhoneE164(phoneE164)) {
                "Ingresa un número de celular válido (ej. 3001234567)."
            }
            val existing = accountDao.getAccount(phoneE164)
            if (existing != null) {
                val restoredVault = runCatching { cipher.decrypt(existing.encryptedVaultJson) }.getOrDefault("")
                val screens = mergeScreenIds(extractScreensFromVault(restoredVault))
                restoreVaultIntoLibrary(restoredVault)
                val now = System.currentTimeMillis()
                val mergedVault = buildVaultJsonString(screens)
                val updatedEntity = existing.copy(
                    displayName = displayName.trim().ifBlank { existing.displayName }.take(60),
                    pinSalt = "",
                    pinHash = "",
                    encryptedVaultJson = cipher.encrypt(mergedVault),
                    updatedAtMillis = now
                )
                accountDao.upsertAccount(updatedEntity)
                prefs.edit().putString(KEY_ACTIVE_PHONE, phoneE164).apply()
                val profile = updatedEntity.toProfile()
                _activeProfile.value = profile
                return@runCatching profile
            }

            val now = System.currentTimeMillis()
            val screens = mergeScreenIds(emptyList())
            val vaultPlain = buildVaultJsonString(screens)
            val encryptedVault = cipher.encrypt(vaultPlain)

            val entity = PhoneAccountEntity(
                phoneE164 = phoneE164,
                displayName = displayName.trim().ifBlank { "Usuario $phoneE164" }.take(60),
                pinSalt = "",
                pinHash = "",
                encryptedVaultJson = encryptedVault,
                createdAtMillis = now,
                updatedAtMillis = now
            )
            accountDao.upsertAccount(entity)
            prefs.edit().putString(KEY_ACTIVE_PHONE, phoneE164).apply()

            val profile = entity.toProfile()
            _activeProfile.value = profile
            profile
        }
    }

    suspend fun signInPhoneAccount(
        countryCode: String,
        rawPhone: String
    ): Result<Pair<PhoneAccountProfile, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val phoneE164 = PortableAccountCrypto.normalizePhoneNumber(countryCode, rawPhone)
            require(PortableAccountCrypto.isValidPhoneE164(phoneE164)) {
                "Ingresa un número de celular válido."
            }
            val existing = accountDao.getAccount(phoneE164)
            val now = System.currentTimeMillis()

            if (existing == null) {
                // Phone-only access: create the account on this screen immediately (up to 7 screens).
                val screens = mergeScreenIds(emptyList())
                val vaultPlain = buildVaultJsonString(screens)
                val entity = PhoneAccountEntity(
                    phoneE164 = phoneE164,
                    displayName = "Usuario $phoneE164",
                    pinSalt = "",
                    pinHash = "",
                    encryptedVaultJson = cipher.encrypt(vaultPlain),
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
                accountDao.upsertAccount(entity)
                prefs.edit().putString(KEY_ACTIVE_PHONE, phoneE164).apply()
                val profile = entity.toProfile()
                _activeProfile.value = profile
                return@runCatching profile to 0
            }

            val decryptedVault = runCatching { cipher.decrypt(existing.encryptedVaultJson) }.getOrDefault("")
            val screens = mergeScreenIds(extractScreensFromVault(decryptedVault))
            val restoredCount = restoreVaultIntoLibrary(decryptedVault)
            prefs.edit().putString(KEY_ACTIVE_PHONE, phoneE164).apply()

            val mergedVault = buildVaultJsonString(screens)
            accountDao.updateVault(phoneE164, cipher.encrypt(mergedVault), now)

            val refreshed = accountDao.getAccount(phoneE164) ?: existing
            val profile = refreshed.toProfile()
            _activeProfile.value = profile
            profile to restoredCount
        }
    }

    suspend fun syncActiveVaultIfSignedIn(): Result<PhoneAccountProfile?> = withContext(Dispatchers.IO) {
        runCatching {
            val phone = prefs.getString(KEY_ACTIVE_PHONE, null).orEmpty()
            if (phone.isBlank()) return@runCatching null
            val existing = accountDao.getAccount(phone) ?: return@runCatching null
            val currentScreens = mergeScreenIds(
                extractScreensFromVault(runCatching { cipher.decrypt(existing.encryptedVaultJson) }.getOrDefault(""))
            )
            val vaultPlain = buildVaultJsonString(currentScreens)
            val now = System.currentTimeMillis()
            accountDao.updateVault(phone, cipher.encrypt(vaultPlain), now)
            val updated = accountDao.getAccount(phone) ?: existing
            val profile = updated.toProfile()
            _activeProfile.value = profile
            profile
        }
    }

    suspend fun exportPhoneBackup(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val phone = _activeProfile.value?.phoneE164
                ?: throw IllegalStateException("Primero ingresa con tu número de celular.")
            val entity = accountDao.getAccount(phone)
                ?: throw IllegalStateException("Cuenta no encontrada.")
            val currentScreens = mergeScreenIds(
                extractScreensFromVault(runCatching { cipher.decrypt(entity.encryptedVaultJson) }.getOrDefault(""))
            )
            val latestVault = buildVaultJsonString(currentScreens)
            accountDao.updateVault(phone, cipher.encrypt(latestVault), System.currentTimeMillis())

            val payload = JSONObject().apply {
                put("phoneE164", phone)
                put("displayName", entity.displayName)
                put("vault", JSONObject(latestVault))
            }.toString()
            PortableAccountCrypto.encryptPortableEnvelopeForPhone(payload, phone)
        }
    }

    suspend fun importPhoneBackup(
        envelopeJson: String,
        countryCode: String,
        rawPhone: String
    ): Result<Pair<PhoneAccountProfile, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val phoneE164 = PortableAccountCrypto.normalizePhoneNumber(countryCode, rawPhone)
            require(PortableAccountCrypto.isValidPhoneE164(phoneE164)) {
                "Ingresa un número de celular válido."
            }

            val decrypted = PortableAccountCrypto.decryptPortableEnvelopeForPhone(envelopeJson, phoneE164)
            val obj = JSONObject(decrypted)
            val displayName = obj.optString("displayName").ifBlank { "Usuario $phoneE164" }
            val vaultObj = obj.optJSONObject("vault") ?: JSONObject()
            val vaultStr = vaultObj.toString()

            val screens = mergeScreenIds(extractScreensFromVault(vaultStr))
            val restoredCount = restoreVaultIntoLibrary(vaultStr)

            val now = System.currentTimeMillis()
            val mergedVault = buildVaultJsonString(screens)
            val entity = PhoneAccountEntity(
                phoneE164 = phoneE164,
                displayName = displayName,
                pinSalt = "",
                pinHash = "",
                encryptedVaultJson = cipher.encrypt(mergedVault),
                createdAtMillis = now,
                updatedAtMillis = now
            )
            accountDao.upsertAccount(entity)
            prefs.edit().putString(KEY_ACTIVE_PHONE, phoneE164).apply()
            val profile = entity.toProfile()
            _activeProfile.value = profile
            profile to restoredCount
        }
    }

    fun signOutPhoneAccount() {
        prefs.edit().remove(KEY_ACTIVE_PHONE).apply()
        _activeProfile.value = null
    }

    private suspend fun buildVaultJsonString(screens: List<String> = listOf(currentDeviceScreenId())): String {
        val playlists = iptvRepository.getSyncableUrlPlaylists()
        val addons = iptvRepository.getSyncableAddons()
        val vodProgress = iptvRepository.getAllVodWatchProgressOnce()

        val playlistsArr = JSONArray().apply {
            playlists.forEach { pl ->
                put(
                    JSONObject().apply {
                        put("name", pl.name)
                        put("sourceUrl", pl.sourceUrl)
                        put("epgUrl", pl.epgUrl.orEmpty())
                        put("userAgent", pl.userAgent)
                        put("isActive", pl.isActive)
                    }
                )
            }
        }
        val addonsArr = JSONArray().apply {
            addons.forEach { ad ->
                put(
                    JSONObject().apply {
                        put("addonId", ad.addonId)
                        put("name", ad.name)
                        put("platform", ad.platform.name)
                        put("manifestUrl", ad.manifestUrl)
                        put("isEnabled", ad.isEnabled)
                    }
                )
            }
        }
        val vodArr = JSONArray().apply {
            vodProgress.take(40).forEach { vp ->
                put(
                    JSONObject().apply {
                        put("mediaKey", vp.mediaKey)
                        put("title", vp.title)
                        put("mediaType", vp.mediaType)
                        put("posterUrl", vp.posterUrl)
                        put("backgroundUrl", vp.backgroundUrl)
                        put("releaseInfo", vp.releaseInfo)
                        put("description", vp.description)
                        put("addonDbId", vp.addonDbId)
                        put("addonMediaId", vp.addonMediaId)
                        put("addonName", vp.addonName)
                        put("m3uChannelId", vp.m3uChannelId)
                        put("episodeId", vp.episodeId)
                        put("episodeSeason", vp.episodeSeason)
                        put("episodeNumber", vp.episodeNumber)
                        put("episodeTitle", vp.episodeTitle)
                        put("lastStreamUrl", vp.lastStreamUrl)
                        put("lastSourceBadge", vp.lastSourceBadge)
                        put("positionMs", vp.positionMs)
                        put("durationMs", vp.durationMs)
                        put("updatedAtMillis", vp.updatedAtMillis)
                    }
                )
            }
        }

        val screensArr = JSONArray().apply {
            screens.distinct().forEach { put(it) }
        }

        return JSONObject().apply {
            put("playlists", playlistsArr)
            put("addons", addonsArr)
            put("vodProgress", vodArr)
            put("screens", screensArr)
        }.toString()
    }

    private suspend fun restoreVaultIntoLibrary(vaultJsonStr: String): Int {
        if (vaultJsonStr.isBlank()) return 0
        val root = runCatching { JSONObject(vaultJsonStr) }.getOrNull() ?: return 0
        var restored = 0

        root.optJSONArray("addons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("manifestUrl")
                if (url.isBlank()) continue
                val platform = if (obj.optString("platform").equals("NUVIO", true)) {
                    AddonPlatform.NUVIO
                } else {
                    AddonPlatform.STREMIO
                }
                val enabled = obj.optBoolean("isEnabled", true)
                iptvRepository.restoreCloudAddonIfMissing(url, platform, enabled)
                    .onSuccess { if (it) restored++ }
            }
        }

        root.optJSONArray("playlists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("sourceUrl")
                if (url.isBlank()) continue
                val name = obj.optString("name", "Lista IPTV")
                val epgUrl = obj.optString("epgUrl").takeIf { it.isNotBlank() }
                val ua = obj.optString("userAgent").takeIf { it.isNotBlank() }
                val active = obj.optBoolean("isActive", true)
                iptvRepository.restoreCloudPlaylistIfMissing(name, url, epgUrl, ua, active)
                    .onSuccess { if (it) restored++ }
            }
        }

        root.optJSONArray("vodProgress")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val mediaKey = obj.optString("mediaKey")
                if (mediaKey.isBlank()) continue
                val item = VodWatchProgress(
                    mediaKey = mediaKey,
                    title = obj.optString("title"),
                    mediaType = obj.optString("mediaType", "movie"),
                    posterUrl = obj.optString("posterUrl"),
                    backgroundUrl = obj.optString("backgroundUrl"),
                    releaseInfo = obj.optString("releaseInfo"),
                    description = obj.optString("description"),
                    addonDbId = obj.optLong("addonDbId", -1L),
                    addonMediaId = obj.optString("addonMediaId"),
                    addonName = obj.optString("addonName"),
                    m3uChannelId = obj.optLong("m3uChannelId", 0L),
                    episodeId = obj.optString("episodeId"),
                    episodeSeason = obj.optInt("episodeSeason", 0),
                    episodeNumber = obj.optInt("episodeNumber", 0),
                    episodeTitle = obj.optString("episodeTitle"),
                    lastStreamUrl = obj.optString("lastStreamUrl"),
                    lastSourceBadge = obj.optString("lastSourceBadge"),
                    positionMs = obj.optLong("positionMs", 0L),
                    durationMs = obj.optLong("durationMs", 0L),
                    updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
                )
                iptvRepository.saveVodWatchProgressIfNewer(item)
            }
        }
        return restored
    }

    private fun currentDeviceScreenId(): String {
        val saved = prefs.getString(KEY_DEVICE_SCREEN_ID, null)
        if (!saved.isNullOrBlank()) return saved
        val model = (Build.MODEL ?: "Dispositivo").take(24).replace(":", " ")
        val generated = "${model}:${UUID.randomUUID().toString().take(8)}"
        prefs.edit().putString(KEY_DEVICE_SCREEN_ID, generated).apply()
        return generated
    }

    private fun mergeScreenIds(existing: List<String>): List<String> {
        val current = currentDeviceScreenId()
        val merged = (existing + current).filter { it.isNotBlank() }.distinct()
        require(merged.size <= PhoneAccountProfile.MAX_SCREENS) {
            "Este número ya alcanzó el límite de ${PhoneAccountProfile.MAX_SCREENS} pantallas vinculadas."
        }
        return merged
    }

    private fun extractScreensFromVault(vaultJsonStr: String): List<String> {
        if (vaultJsonStr.isBlank()) return emptyList()
        val root = runCatching { JSONObject(vaultJsonStr) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("screens") ?: return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val id = arr.optString(i).trim()
            if (id.isNotBlank()) list.add(id)
        }
        return list.distinct()
    }

    private fun PhoneAccountEntity.toProfile(): PhoneAccountProfile {
        var plCount = 0
        var adCount = 0
        var screenCount = 1
        runCatching {
            val decrypted = cipher.decrypt(encryptedVaultJson)
            val obj = JSONObject(decrypted)
            plCount = obj.optJSONArray("playlists")?.length() ?: 0
            adCount = obj.optJSONArray("addons")?.length() ?: 0
            val sc = obj.optJSONArray("screens")?.length() ?: 0
            screenCount = sc.coerceAtLeast(1)
        }
        return PhoneAccountProfile(
            phoneE164 = phoneE164,
            displayName = displayName,
            createdAtMillis = createdAtMillis,
            updatedAtMillis = updatedAtMillis,
            savedPlaylistsCount = plCount,
            savedAddonsCount = adCount,
            linkedScreensCount = screenCount,
            maxScreensAllowed = PhoneAccountProfile.MAX_SCREENS
        )
    }

    companion object {
        private const val KEY_ACTIVE_PHONE = "active_phone_e164"
        private const val KEY_DEVICE_SCREEN_ID = "device_screen_id"
    }
}
