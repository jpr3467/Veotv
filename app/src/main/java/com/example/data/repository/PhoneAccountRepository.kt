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

data class VaultRestoreSummary(
    val restoredCount: Int = 0,
    val pendingCount: Int = 0
)

/**
 * Manages phone-number-only user accounts (no PIN required) allowing up to 7 linked screens
 * (phones/tablets/TVs). Playlists (URL) and Stremio/Nuvio addons are union-merged inside the
 * account vault so transient network failures during restore never wipe saved entries.
 */
class PhoneAccountRepository(
    context: Context,
    private val iptvRepository: IptvRepository,
    private val database: VortexDatabase = VortexDatabase.getInstance(context),
    private val cipher: CredentialCipher = KeystoreCredentialCipher(context)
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
        if (entity == null) {
            _activeProfile.value = null
            return@withContext null
        }

        // Safely merge current local Room items into the active account vault on launch
        val existingVault = decryptVaultSafe(entity.encryptedVaultJson)
        val mergedScreens = runCatching { mergeScreenIds(extractScreensFromVault(existingVault)) }
            .getOrElse { extractScreensFromVault(existingVault).ifEmpty { listOf(currentDeviceScreenId()) } }
        val mergedVault = buildMergedVaultJsonString(existingVault, mergedScreens)
        if (mergedVault != existingVault) {
            accountDao.updateVault(activePhone, cipher.encrypt(mergedVault), System.currentTimeMillis())
        }
        val refreshed = accountDao.getAccount(activePhone) ?: entity
        val profile = refreshed.toProfile(mergedVault)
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
                val existingVault = decryptVaultSafe(existing.encryptedVaultJson)
                val screens = mergeScreenIds(extractScreensFromVault(existingVault))
                restoreVaultIntoLibrary(existingVault)
                val now = System.currentTimeMillis()
                val mergedVault = buildMergedVaultJsonString(existingVault, screens)
                val updatedEntity = existing.copy(
                    displayName = displayName.trim().ifBlank { existing.displayName }.take(60),
                    pinSalt = "",
                    pinHash = "",
                    encryptedVaultJson = cipher.encrypt(mergedVault),
                    updatedAtMillis = now
                )
                accountDao.upsertAccount(updatedEntity)
                prefs.edit().putString(KEY_ACTIVE_PHONE, phoneE164).apply()
                val profile = updatedEntity.toProfile(mergedVault)
                _activeProfile.value = profile
                return@runCatching profile
            }

            val now = System.currentTimeMillis()
            val screens = mergeScreenIds(emptyList())
            val vaultPlain = buildMergedVaultJsonString("", screens)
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

            val profile = entity.toProfile(vaultPlain)
            _activeProfile.value = profile
            profile
        }
    }

    suspend fun signInPhoneAccount(
        countryCode: String,
        rawPhone: String
    ): Result<Pair<PhoneAccountProfile, VaultRestoreSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val phoneE164 = PortableAccountCrypto.normalizePhoneNumber(countryCode, rawPhone)
            require(PortableAccountCrypto.isValidPhoneE164(phoneE164)) {
                "Ingresa un número de celular válido."
            }
            val existing = accountDao.getAccount(phoneE164)
            val now = System.currentTimeMillis()

            if (existing == null) {
                val screens = mergeScreenIds(emptyList())
                val vaultPlain = buildMergedVaultJsonString("", screens)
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
                val profile = entity.toProfile(vaultPlain)
                _activeProfile.value = profile
                return@runCatching profile to VaultRestoreSummary()
            }

            val decryptedVault = decryptVaultSafe(existing.encryptedVaultJson)
            val screens = mergeScreenIds(extractScreensFromVault(decryptedVault))
            val restoreSummary = restoreVaultIntoLibrary(decryptedVault)
            prefs.edit().putString(KEY_ACTIVE_PHONE, phoneE164).apply()

            // Union-merge preserves any vault item that could not be fetched over HTTP right now.
            val mergedVault = buildMergedVaultJsonString(decryptedVault, screens)
            accountDao.updateVault(phoneE164, cipher.encrypt(mergedVault), now)

            val refreshed = accountDao.getAccount(phoneE164) ?: existing
            val profile = refreshed.toProfile(mergedVault)
            _activeProfile.value = profile
            profile to restoreSummary
        }
    }

    suspend fun restoreActiveVaultNow(): Result<Pair<PhoneAccountProfile, VaultRestoreSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val phone = prefs.getString(KEY_ACTIVE_PHONE, null).orEmpty()
                if (phone.isBlank()) throw IllegalStateException("Primero ingresa con tu número de celular.")
                val entity = accountDao.getAccount(phone)
                    ?: throw IllegalStateException("Cuenta no encontrada.")
                val existingVault = decryptVaultSafe(entity.encryptedVaultJson)
                val screens = mergeScreenIds(extractScreensFromVault(existingVault))
                val summary = restoreVaultIntoLibrary(existingVault)
                val mergedVault = buildMergedVaultJsonString(existingVault, screens)
                accountDao.updateVault(phone, cipher.encrypt(mergedVault), System.currentTimeMillis())
                val updated = accountDao.getAccount(phone) ?: entity
                val profile = updated.toProfile(mergedVault)
                _activeProfile.value = profile
                profile to summary
            }
        }

    suspend fun syncActiveVaultIfSignedIn(): Result<PhoneAccountProfile?> = withContext(Dispatchers.IO) {
        runCatching {
            val phone = prefs.getString(KEY_ACTIVE_PHONE, null).orEmpty()
            if (phone.isBlank()) return@runCatching null
            val existing = accountDao.getAccount(phone) ?: return@runCatching null
            val existingVault = decryptVaultSafe(existing.encryptedVaultJson)
            val currentScreens = mergeScreenIds(extractScreensFromVault(existingVault))
            val vaultPlain = buildMergedVaultJsonString(existingVault, currentScreens)
            val now = System.currentTimeMillis()
            accountDao.updateVault(phone, cipher.encrypt(vaultPlain), now)
            val updated = accountDao.getAccount(phone) ?: existing
            val profile = updated.toProfile(vaultPlain)
            _activeProfile.value = profile
            profile
        }
    }

    suspend fun removePlaylistFromVault(sourceUrl: String): Result<PhoneAccountProfile?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanUrl = sourceUrl.trim().lowercase()
                if (cleanUrl.isBlank()) return@runCatching _activeProfile.value
                val phone = prefs.getString(KEY_ACTIVE_PHONE, null).orEmpty()
                if (phone.isBlank()) return@runCatching null
                val existing = accountDao.getAccount(phone) ?: return@runCatching null
                val existingVault = decryptVaultSafe(existing.encryptedVaultJson)
                val filteredVault = removeUrlEntryFromVault(existingVault, "playlists", "sourceUrl", cleanUrl)
                val screens = mergeScreenIds(extractScreensFromVault(filteredVault))
                val mergedVault = buildMergedVaultJsonString(filteredVault, screens)
                accountDao.updateVault(phone, cipher.encrypt(mergedVault), System.currentTimeMillis())
                val updated = accountDao.getAccount(phone) ?: existing
                val profile = updated.toProfile(mergedVault)
                _activeProfile.value = profile
                profile
            }
        }

    suspend fun removeAddonFromVault(manifestUrl: String): Result<PhoneAccountProfile?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanUrl = manifestUrl.trim().lowercase()
                if (cleanUrl.isBlank()) return@runCatching _activeProfile.value
                val phone = prefs.getString(KEY_ACTIVE_PHONE, null).orEmpty()
                if (phone.isBlank()) return@runCatching null
                val existing = accountDao.getAccount(phone) ?: return@runCatching null
                val existingVault = decryptVaultSafe(existing.encryptedVaultJson)
                val filteredVault = removeUrlEntryFromVault(existingVault, "addons", "manifestUrl", cleanUrl)
                val screens = mergeScreenIds(extractScreensFromVault(filteredVault))
                val mergedVault = buildMergedVaultJsonString(filteredVault, screens)
                accountDao.updateVault(phone, cipher.encrypt(mergedVault), System.currentTimeMillis())
                val updated = accountDao.getAccount(phone) ?: existing
                val profile = updated.toProfile(mergedVault)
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
            val existingVault = decryptVaultSafe(entity.encryptedVaultJson)
            val currentScreens = mergeScreenIds(extractScreensFromVault(existingVault))
            val latestVault = buildMergedVaultJsonString(existingVault, currentScreens)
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
        rawPhone: String,
        trustEnvelopePhone: Boolean = false
    ): Result<Pair<PhoneAccountProfile, VaultRestoreSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val envelopePhone = PortableAccountCrypto.extractPhoneFromEnvelope(envelopeJson)
            val typedPhone = if (rawPhone.isNotBlank()) {
                PortableAccountCrypto.normalizePhoneNumber(countryCode, rawPhone)
            } else {
                ""
            }
            val phoneE164 = when {
                trustEnvelopePhone && PortableAccountCrypto.isValidPhoneE164(envelopePhone) -> envelopePhone
                typedPhone.isNotBlank() &&
                    PortableAccountCrypto.isValidPhoneE164(envelopePhone) &&
                    PortableAccountCrypto.matchesSameLocalNumber(typedPhone, envelopePhone) -> envelopePhone
                else -> typedPhone
            }
            require(PortableAccountCrypto.isValidPhoneE164(phoneE164)) {
                "Ingresa un número de celular válido."
            }

            val decrypted = PortableAccountCrypto.decryptPortableEnvelopeForPhone(envelopeJson, phoneE164)
            val obj = JSONObject(decrypted)
            val displayName = obj.optString("displayName").ifBlank { "Usuario $phoneE164" }
            val importedVaultStr = (obj.optJSONObject("vault") ?: JSONObject()).toString()

            val screens = mergeScreenIds(extractScreensFromVault(importedVaultStr))
            val summary = restoreVaultIntoLibrary(importedVaultStr)

            val existing = accountDao.getAccount(phoneE164)
            val existingVault = existing?.let { decryptVaultSafe(it.encryptedVaultJson) }.orEmpty()
            val preMergedVault = mergeVaultStrings(existingVault, importedVaultStr)
            val finalVault = buildMergedVaultJsonString(preMergedVault, screens)

            val now = System.currentTimeMillis()
            val entity = PhoneAccountEntity(
                phoneE164 = phoneE164,
                displayName = displayName,
                pinSalt = "",
                pinHash = "",
                encryptedVaultJson = cipher.encrypt(finalVault),
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now
            )
            accountDao.upsertAccount(entity)
            prefs.edit().putString(KEY_ACTIVE_PHONE, phoneE164).apply()
            val profile = entity.toProfile(finalVault)
            _activeProfile.value = profile
            profile to summary
        }
    }

    fun signOutPhoneAccount() {
        prefs.edit().remove(KEY_ACTIVE_PHONE).apply()
        _activeProfile.value = null
    }

    private fun decryptVaultSafe(encryptedVaultJson: String): String {
        if (encryptedVaultJson.isBlank()) return ""
        return runCatching { cipher.decrypt(encryptedVaultJson) }.getOrDefault("")
    }

    private fun removeUrlEntryFromVault(
        vaultJsonStr: String,
        arrayKey: String,
        urlField: String,
        targetLowerUrl: String
    ): String {
        if (vaultJsonStr.isBlank()) return vaultJsonStr
        val root = runCatching { JSONObject(vaultJsonStr) }.getOrNull() ?: return vaultJsonStr
        val arr = root.optJSONArray(arrayKey) ?: return vaultJsonStr
        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (!obj.optString(urlField).trim().equals(targetLowerUrl, ignoreCase = true)) {
                kept.put(obj)
            }
        }
        root.put(arrayKey, kept)
        return root.toString()
    }

    private fun mergeVaultStrings(baseVault: String, overlayVault: String): String {
        val baseObj = runCatching { if (baseVault.isNotBlank()) JSONObject(baseVault) else JSONObject() }
            .getOrDefault(JSONObject())
        val overlayObj = runCatching { if (overlayVault.isNotBlank()) JSONObject(overlayVault) else JSONObject() }
            .getOrDefault(JSONObject())

        val playlistsByUrl = LinkedHashMap<String, JSONObject>()
        putArrayByKey(playlistsByUrl, baseObj.optJSONArray("playlists"), "sourceUrl")
        putArrayByKey(playlistsByUrl, overlayObj.optJSONArray("playlists"), "sourceUrl")

        val addonsByUrl = LinkedHashMap<String, JSONObject>()
        putArrayByKey(addonsByUrl, baseObj.optJSONArray("addons"), "manifestUrl")
        putArrayByKey(addonsByUrl, overlayObj.optJSONArray("addons"), "manifestUrl")

        val vodByKey = LinkedHashMap<String, JSONObject>()
        putVodArrayNewest(vodByKey, baseObj.optJSONArray("vodProgress"))
        putVodArrayNewest(vodByKey, overlayObj.optJSONArray("vodProgress"))

        val screens = (extractScreensFromVault(baseVault) + extractScreensFromVault(overlayVault)).distinct()

        return JSONObject().apply {
            put("playlists", JSONArray().apply { playlistsByUrl.values.forEach { put(it) } })
            put("addons", JSONArray().apply { addonsByUrl.values.forEach { put(it) } })
            put("vodProgress", JSONArray().apply {
                vodByKey.values.sortedByDescending { it.optLong("updatedAtMillis", 0L) }.take(40).forEach { put(it) }
            })
            put("screens", JSONArray().apply { screens.forEach { put(it) } })
        }.toString()
    }

    private suspend fun buildMergedVaultJsonString(
        existingVaultJson: String,
        screens: List<String> = listOf(currentDeviceScreenId())
    ): String {
        val existingObj = runCatching {
            if (existingVaultJson.isNotBlank()) JSONObject(existingVaultJson) else JSONObject()
        }.getOrDefault(JSONObject())

        val playlistsByUrl = LinkedHashMap<String, JSONObject>()
        putArrayByKey(playlistsByUrl, existingObj.optJSONArray("playlists"), "sourceUrl")

        val addonsByUrl = LinkedHashMap<String, JSONObject>()
        putArrayByKey(addonsByUrl, existingObj.optJSONArray("addons"), "manifestUrl")

        val vodByKey = LinkedHashMap<String, JSONObject>()
        putVodArrayNewest(vodByKey, existingObj.optJSONArray("vodProgress"))

        val playlists = iptvRepository.getSyncableUrlPlaylists()
        playlists.forEach { pl ->
            val key = pl.sourceUrl.trim().lowercase()
            if (key.isNotBlank()) {
                playlistsByUrl[key] = JSONObject().apply {
                    put("name", pl.name)
                    put("sourceUrl", pl.sourceUrl)
                    put("epgUrl", pl.epgUrl.orEmpty())
                    put("userAgent", pl.userAgent)
                    put("isActive", pl.isActive)
                }
            }
        }

        val addons = iptvRepository.getSyncableAddons()
        addons.forEach { ad ->
            val key = ad.manifestUrl.trim().lowercase()
            if (key.isNotBlank()) {
                addonsByUrl[key] = JSONObject().apply {
                    put("addonId", ad.addonId)
                    put("name", ad.name)
                    put("platform", ad.platform.name)
                    put("manifestUrl", ad.manifestUrl)
                    put("isEnabled", ad.isEnabled)
                }
            }
        }

        val vodProgress = iptvRepository.getAllVodWatchProgressOnce()
        vodProgress.forEach { vp ->
            val key = vp.mediaKey.trim()
            if (key.isNotBlank()) {
                val existingTs = vodByKey[key]?.optLong("updatedAtMillis", 0L) ?: -1L
                if (vp.updatedAtMillis >= existingTs) {
                    vodByKey[key] = JSONObject().apply {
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
                }
            }
        }

        val screensArr = JSONArray().apply {
            screens.filter { it.isNotBlank() }.distinct().forEach { put(it) }
        }

        return JSONObject().apply {
            put("playlists", JSONArray().apply { playlistsByUrl.values.forEach { put(it) } })
            put("addons", JSONArray().apply { addonsByUrl.values.forEach { put(it) } })
            put("vodProgress", JSONArray().apply {
                vodByKey.values.sortedByDescending { it.optLong("updatedAtMillis", 0L) }.take(40).forEach { put(it) }
            })
            put("screens", screensArr)
        }.toString()
    }

    private fun putArrayByKey(target: LinkedHashMap<String, JSONObject>, array: JSONArray?, keyField: String) {
        if (array == null) return
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val key = obj.optString(keyField).trim().lowercase()
            if (key.isNotBlank()) target[key] = obj
        }
    }

    private fun putVodArrayNewest(target: LinkedHashMap<String, JSONObject>, array: JSONArray?) {
        if (array == null) return
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val key = obj.optString("mediaKey").trim()
            if (key.isBlank()) continue
            val ts = obj.optLong("updatedAtMillis", 0L)
            val prev = target[key]?.optLong("updatedAtMillis", -1L) ?: -1L
            if (ts >= prev) target[key] = obj
        }
    }

    private suspend fun restoreVaultIntoLibrary(vaultJsonStr: String): VaultRestoreSummary {
        if (vaultJsonStr.isBlank()) return VaultRestoreSummary()
        val root = runCatching { JSONObject(vaultJsonStr) }.getOrNull() ?: return VaultRestoreSummary()
        var restored = 0
        var pending = 0

        root.optJSONArray("addons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("manifestUrl").trim()
                if (url.isBlank()) continue
                val platform = if (obj.optString("platform").equals("NUVIO", true)) {
                    AddonPlatform.NUVIO
                } else {
                    AddonPlatform.STREMIO
                }
                val enabled = obj.optBoolean("isEnabled", true)
                iptvRepository.restoreCloudAddonIfMissing(url, platform, enabled)
                    .onSuccess { if (it) restored++ }
                    .onFailure { pending++ }
            }
        }

        root.optJSONArray("playlists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("sourceUrl").trim()
                if (url.isBlank()) continue
                val name = obj.optString("name", "Lista IPTV")
                val epgUrl = obj.optString("epgUrl").takeIf { it.isNotBlank() }
                val ua = obj.optString("userAgent").takeIf { it.isNotBlank() }
                val active = obj.optBoolean("isActive", true)
                iptvRepository.restoreCloudPlaylistIfMissing(name, url, epgUrl, ua, active)
                    .onSuccess { if (it) restored++ }
                    .onFailure { pending++ }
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
        return VaultRestoreSummary(restoredCount = restored, pendingCount = pending)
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

    private fun PhoneAccountEntity.toProfile(knownVaultJson: String? = null): PhoneAccountProfile {
        var plCount = 0
        var adCount = 0
        var screenCount = 1
        runCatching {
            val decrypted = knownVaultJson ?: decryptVaultSafe(encryptedVaultJson)
            if (decrypted.isNotBlank()) {
                val obj = JSONObject(decrypted)
                plCount = obj.optJSONArray("playlists")?.length() ?: 0
                adCount = obj.optJSONArray("addons")?.length() ?: 0
                val sc = obj.optJSONArray("screens")?.length() ?: 0
                screenCount = sc.coerceAtLeast(1)
            }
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
