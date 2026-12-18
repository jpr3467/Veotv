package com.example.security

import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic helpers for phone-number-only account verification and
 * portable AES-256-GCM account snapshots (transferable across unlimited phones and TVs).
 */
object PortableAccountCrypto {
    private const val PBKDF2_ITERATIONS = 65_536
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val PHONE_ONLY_SECRET_TAG = "VORTEX_PHONE_ONLY_V2"

    fun normalizePhoneNumber(countryCodeInput: String, rawNumberInput: String): String {
        val raw = rawNumberInput.trim()
        if (raw.startsWith("+")) {
            val digits = raw.filter { it.isDigit() }
            return if (digits.isNotEmpty()) "+$digits" else ""
        }
        val ccDigits = countryCodeInput.filter { it.isDigit() }
        val localDigits = raw.filter { it.isDigit() }.trimStart('0')
        if (localDigits.isBlank()) return ""
        return if (ccDigits.isNotEmpty()) "+$ccDigits$localDigits" else "+$localDigits"
    }

    fun isValidPhoneE164(phoneE164: String): Boolean {
        if (!phoneE164.startsWith("+")) return false
        val digits = phoneE164.drop(1)
        return digits.length in 7..15 && digits.all { it.isDigit() }
    }

    fun generateSaltBase64(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun hashPin(phoneE164: String, pin: String, saltBase64: String): String {
        val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
        val spec = PBEKeySpec(
            "${phoneE164.trim()}:${pin.trim()}".toCharArray(),
            salt,
            PBKDF2_ITERATIONS,
            KEY_LENGTH_BITS
        )
        val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec)
            .encoded
        return Base64.encodeToString(keyBytes, Base64.NO_WRAP)
    }

    fun verifyPin(phoneE164: String, pin: String, saltBase64: String, expectedHash: String): Boolean {
        if (saltBase64.isBlank() || expectedHash.isBlank()) return false
        val computed = hashPin(phoneE164, pin, saltBase64)
        return MessageDigest.isEqual(
            computed.toByteArray(Charsets.UTF_8),
            expectedHash.toByteArray(Charsets.UTF_8)
        )
    }

    fun encryptPortableEnvelopeForPhone(plainJson: String, phoneE164: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val secretKey = deriveAesKey(phoneE164, PHONE_ONLY_SECRET_TAG, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

        return JSONObject().apply {
            put("v", 2)
            put("phone", phoneE164)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        }.toString()
    }

    fun decryptPortableEnvelopeForPhone(envelopeJson: String, phoneE164: String): String {
        val obj = JSONObject(envelopeJson.trim())
        val storedPhone = obj.optString("phone")
        if (storedPhone.isNotBlank() && storedPhone != phoneE164) {
            throw IllegalArgumentException("Este respaldo pertenece al número $storedPhone.")
        }
        val version = obj.optInt("v", 1)
        if (version < 2) {
            throw IllegalArgumentException("Este archivo .vortex es de una versión anterior protegida con PIN. Exporta uno nuevo desde la app.")
        }
        val salt = Base64.decode(obj.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
        val cipherBytes = Base64.decode(obj.getString("data"), Base64.NO_WRAP)
        val secretKey = deriveAesKey(phoneE164, PHONE_ONLY_SECRET_TAG, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val decrypted = cipher.doFinal(cipherBytes)
        return String(decrypted, Charsets.UTF_8)
    }

    fun encryptPortableEnvelope(plainJson: String, phoneE164: String, pin: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val secretKey = deriveAesKey(phoneE164, pin, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

        return JSONObject().apply {
            put("v", 1)
            put("phone", phoneE164)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        }.toString()
    }

    fun decryptPortableEnvelope(envelopeJson: String, phoneE164: String, pin: String): String {
        val obj = JSONObject(envelopeJson.trim())
        val storedPhone = obj.optString("phone")
        if (storedPhone.isNotBlank() && storedPhone != phoneE164) {
            throw IllegalArgumentException("Este respaldo pertenece al número $storedPhone.")
        }
        val salt = Base64.decode(obj.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
        val cipherBytes = Base64.decode(obj.getString("data"), Base64.NO_WRAP)
        val secretKey = deriveAesKey(phoneE164, pin, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val decrypted = cipher.doFinal(cipherBytes)
        return String(decrypted, Charsets.UTF_8)
    }

    private fun deriveAesKey(phoneE164: String, secret: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(
            "VORTEX:${phoneE164.trim()}:${secret.trim()}".toCharArray(),
            salt,
            PBKDF2_ITERATIONS,
            KEY_LENGTH_BITS
        )
        val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec)
            .encoded
        return SecretKeySpec(keyBytes, "AES")
    }
}

