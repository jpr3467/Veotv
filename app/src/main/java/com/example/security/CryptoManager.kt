package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface CredentialCipher {
    fun encrypt(plainText: String): String
    fun decrypt(cipherText: String): String
}

class KeystoreCredentialCipher(
    context: Context? = null
) : CredentialCipher {
    private val appContext = context?.applicationContext

    override fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val dataKey = appContext?.let { getOrCreateDataKey(it) }
        return if (dataKey != null) {
            val iv = ByteArray(GCM_IV_LENGTH_BYTES).also { threadRandom.get()?.nextBytes(it) ?: SecureRandom().nextBytes(it) }
            val cipher = getThreadCipher()
            cipher.init(Cipher.ENCRYPT_MODE, dataKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            "$V2_PREFIX$ivB64:$dataB64"
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            "$ivB64:$dataB64"
        }
    }

    override fun decrypt(cipherText: String): String {
        if (cipherText.isEmpty()) return ""
        return if (cipherText.startsWith(V2_PREFIX)) {
            val payload = cipherText.substring(V2_PREFIX.length)
            val parts = payload.split(":", limit = 2)
            if (parts.size != 2) return ""
            val dataKey = appContext?.let { getOrCreateDataKey(it) } ?: return ""
            try {
                val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
                val cipher = getThreadCipher()
                cipher.init(Cipher.DECRYPT_MODE, dataKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                ""
            }
        } else {
            val parts = cipherText.split(":", limit = 2)
            if (parts.size != 2) return ""
            try {
                val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
                String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                ""
            }
        }
    }

    private fun getThreadCipher(): Cipher {
        return threadCipher.get() ?: Cipher.getInstance(TRANSFORMATION).also { threadCipher.set(it) }
    }

    companion object {
        private const val KEY_ALIAS = "vortextv_credentials_aes_key"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val DEK_PREFS_NAME = "vortex_dek_prefs"
        private const val DEK_PREF_KEY = "wrapped_dek_v2"
        private const val V2_PREFIX = "v2:"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_BITS = 128

        @Volatile
        private var cachedMasterKey: SecretKey? = null

        @Volatile
        private var cachedDataKey: SecretKey? = null

        private val lock = Any()

        private val threadCipher = object : ThreadLocal<Cipher>() {
            override fun initialValue(): Cipher = Cipher.getInstance(TRANSFORMATION)
        }

        private val threadRandom = object : ThreadLocal<SecureRandom>() {
            override fun initialValue(): SecureRandom = SecureRandom()
        }

        private fun getOrCreateMasterKey(): SecretKey {
            cachedMasterKey?.let { return it }
            synchronized(lock) {
                cachedMasterKey?.let { return it }
                val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
                val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
                val key = existing?.secretKey ?: run {
                    val keyGenerator = KeyGenerator.getInstance(
                        KeyProperties.KEY_ALGORITHM_AES,
                        ANDROID_KEY_STORE
                    )
                    val spec = KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                    keyGenerator.init(spec)
                    keyGenerator.generateKey()
                }
                cachedMasterKey = key
                return key
            }
        }

        private fun getOrCreateDataKey(context: Context): SecretKey? {
            cachedDataKey?.let { return it }
            synchronized(lock) {
                cachedDataKey?.let { return it }
                return try {
                    val prefs = context.getSharedPreferences(DEK_PREFS_NAME, Context.MODE_PRIVATE)
                    val masterKey = getOrCreateMasterKey()
                    val wrapped = prefs.getString(DEK_PREF_KEY, null)
                    val unwrappedKey = if (!wrapped.isNullOrBlank()) {
                        val parts = wrapped.split(":", limit = 2)
                        if (parts.size == 2) {
                            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
                            val cipher = Cipher.getInstance(TRANSFORMATION)
                            cipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                            SecretKeySpec(cipher.doFinal(cipherBytes), "AES")
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                    val resolved = unwrappedKey ?: run {
                        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
                        val cipher = Cipher.getInstance(TRANSFORMATION)
                        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
                        val encrypted = cipher.doFinal(raw)
                        val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
                        val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
                        prefs.edit().putString(DEK_PREF_KEY, "$ivB64:$dataB64").apply()
                        SecretKeySpec(raw, "AES")
                    }
                    cachedDataKey = resolved
                    resolved
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
}

object UrlCredentialSanitizer {
    private val sensitiveQueryParams = Regex(
        "([?&](?:password|pass|pwd|token|auth|key)=)([^&]+)",
        RegexOption.IGNORE_CASE
    )
    private val basicAuthPattern = Regex(
        "^(https?://)([^:@/]+):([^@/]+)@(.+)$",
        RegexOption.IGNORE_CASE
    )

    fun maskUrlForDisplay(rawUrl: String): String {
        val masked = rawUrl.trim()
        val mightHaveBasicAuth = masked.indexOf('@') >= 0
        val mightHaveQueryCreds = masked.indexOf('?') >= 0 && (
            masked.contains("pass", ignoreCase = true) ||
                masked.contains("pwd", ignoreCase = true) ||
                masked.contains("token", ignoreCase = true) ||
                masked.contains("auth", ignoreCase = true) ||
                masked.contains("key", ignoreCase = true)
            )
        if (!mightHaveBasicAuth && !mightHaveQueryCreds) {
            return masked
        }
        var out = masked
        if (mightHaveBasicAuth) {
            out = basicAuthPattern.replace(out) { match ->
                "${match.groupValues[1]}${match.groupValues[2]}:••••@${match.groupValues[4]}"
            }
        }
        if (mightHaveQueryCreds) {
            out = sensitiveQueryParams.replace(out) { match ->
                "${match.groupValues[1]}••••"
            }
        }
        return out
    }

    fun buildAuthHeader(username: String, password: String): String? {
        if (username.isBlank() && password.isBlank()) return null
        val token = "$username:$password".toByteArray(StandardCharsets.UTF_8)
        val encoded = Base64.encodeToString(token, Base64.NO_WRAP)
        return "Basic $encoded"
    }
}
