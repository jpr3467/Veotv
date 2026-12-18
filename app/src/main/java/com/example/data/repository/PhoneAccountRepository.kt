package com.example.data.repository

import android.content.Context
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

/**
 * Manages phone-number user accounts, PIN authentication, automatic local vault backups
 * of M3U playlists + Stremio/Nuvio addons + VOD progress, and encrypted portable backups
 * so users can sign in with their phone number across sessions and devices.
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
        pin: String,
        displayName: String
    ): Result<PhoneAccountProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val phoneE164 = PortableAccountCrypto.normalizePhoneNumber(countryCode, rawPhone)
            require(PortableAccountCrypto.isValidPhoneE164(phoneE164)) {
                "Ingresa un número de celular válido (ej. 3001234567)."
            }
            val cleanPin = pin.trim()
            require(cleanPin.length in 4..8) {
                "El PIN de seguridad debe tener entre 4 y 8 caracteres."
            }
            if (accountDao.getAccount(phoneE164) != null) {
                throw IllegalStateException("El número $phoneE164 ya está registrado. Usa Iniciar sesión.")
            }

            val salt = PortableAccountCrypto.generateSaltBase64()
            val hash = PortableAccountCrypto.hashPin(phoneE164, cleanPin, salt)
            val now = System.currentTimeMillis()
            val vaultPlain = buildVaultJsonString()
            val encryptedVault = cipher.encrypt(vaultPlain)

            val entity = PhoneAccountEntity(
                phoneE164 = phoneE164,
                displayName = displayName.trim().ifBlank { "Usuario $phoneE164" }.take(60),
                pinSalt = salt,
                pinHash = hash,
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
        rawPhone: String,
        pin: String
    ): Result<Pair<PhoneAccountProfile, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val phoneE164 = PortableAccountCrypto.normalizePhoneNumber(countryCode, rawPhone)
            require(PortableAccountCrypto.isValidPhoneE164(phoneE164)) {
                "Ingresa un número de celular válido."
            }
            val cleanPin = pin.trim()
            require(cleanPin.length in 4..8) {
                "Ingresa tu PIN de 4 a 8 caracteres."
            }
            val entity = accountDao.getAccount(phoneE164)
                ?: throw IllegalStateException("No existe una cuenta local para $phoneE164 en este dispositivo. Regístrate o importa tu respaldo.")

            if (!PortableAccountCrypto.verifyPin(phoneE164, cleanPin, entity.pinSalt, entity.pinHash)) {
                throw IllegalArgumentException("PIN incorrecto para $phoneE164.")
            }

            val restoredCount = restoreVaultIntoLibrary(cipher.decrypt(entity.encryptedVaultJson))
            prefs.edit().putString(KEY_ACTIVE_PHONE, phoneE164).apply()

            // Re-sync merged state back into the account vault
            val mergedVault = buildVaultJsonString()
            val now = System.currentTimeMillis()
            accountDao.updateVault(phoneE164, cipher.encrypt(mergedVault), now)

            val refreshed = accountDao.getAccount(phoneE164) ?: entity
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
            val vaultPlain = buildVaultJsonString()
            val now = System.currentTimeMillis()
            accountDao.updateVault(phone, cipher.encrypt(vaultPlain), now)
            val updated = accountDao.getAccount(phone) ?: existing
            val profile = updated.toProfile()
            _activeProfile.value = profile
            profile
        }
    }

    suspend fun exportEncryptedBackup(pin: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val phone = _activeProfile.value?.phoneE164
                ?: throw IllegalStateException("Primero inicia sesión o regístrate con tu número de celular.")
            val entity = accountDao.getAccount(phone)
                ?: throw IllegalStateException("Cuenta no encontrada.")
            val cleanPin = pin.trim()
            if (!PortableAccountCrypto.verifyPin(phone, cleanPin, entity.pinSalt, entity.pinHash)) {
                throw IllegalArgumentException("El PIN ingresado no coincide con tu cuenta.")
            }
            val latestVault = buildVaultJsonString()
            accountDao.updateVault(phone, cipher.encrypt(latestVault), System.currentTimeMillis())

            val payload = JSONObject().apply {
                put("phoneE164", phone)
                put("displayName", entity.displayName)
                put("vault", JSONObject(latestVault))
            }.toString()
            PortableAccountCrypto.encryptPortableEnvelope(payload, phone, cleanPin)
        }
    }

    suspend fun importEncryptedBackup(
        envelopeJson: String,
        countryCode: String,
        rawPhone: String,
        pin: String
    ): Result<Pair<PhoneAccountProfile, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val phoneE164 = PortableAccountCrypto.normalizePhoneNumber(countryCode, rawPhone)
            require(PortableAccountCrypto.isValidPhoneE164(phoneE164)) {
                "Ingresa un número de celular válido."
            }
            val cleanPin = pin.trim()
            require(cleanPin.length in 4..8) {
                "Ingresa el PIN de tu respaldo (4 a 8 caracteres)."
            }

            val decrypted = PortableAccountCrypto.decryptPortableEnvelope(envelopeJson, phoneE164, cleanPin)
            val obj = JSONObject(decrypted)
            val displayName = obj.optString("displayName").ifBlank { "Usuario $phoneE164" }
            val vaultObj = obj.optJSONObject("vault") ?: JSONObject()
            val vaultStr = vaultObj.toString()

            val restoredCount = restoreVaultIntoLibrary(vaultStr)

            val salt = PortableAccountCrypto.generateSaltBase64()
            val hash = PortableAccountCrypto.hashPin(phoneE164, cleanPin, salt)
            val now = System.currentTimeMillis()
            val mergedVault = buildVaultJsonString()
            val entity = PhoneAccountEntity(
                phoneE164 = phoneE164,
                displayName = displayName,
                pinSalt = salt,
                pinHash = hash,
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

    private suspend fun buildVaultJsonString(): String {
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

        return JSONObject().apply {
            put("playlists", playlistsArr)
            put("addons", addonsArr)
            put("vodProgress", vodArr)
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

    private fun PhoneAccountEntity.toProfile(): PhoneAccountProfile {
        var plCount = 0
        var adCount = 0
        runCatching {
            val decrypted = cipher.decrypt(encryptedVaultJson)
            val obj = JSONObject(decrypted)
            plCount = obj.optJSONArray("playlists")?.length() ?: 0
            adCount = obj.optJSONArray("addons")?.length() ?: 0
        }
        return PhoneAccountProfile(
            phoneE164 = phoneE164,
            displayName = displayName,
            createdAtMillis = createdAtMillis,
            updatedAtMillis = updatedAtMillis,
            savedPlaylistsCount = plCount,
            savedAddonsCount = adCount
        )
    }

    companion object {
        private const val KEY_ACTIVE_PHONE = "active_phone_e164"
    }
}
