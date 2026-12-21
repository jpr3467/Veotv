package com.example.security

import android.util.Base64
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic helpers for phone-number-only accounts and portable AES-256-GCM
 * account snapshots (transferable across up to 7 phones, tablets, and TVs).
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
        // Prevent double country code (e.g. selecting CO +57 and typing "573101234567").
        if (ccDigits.isNotEmpty() &&
            localDigits.startsWith(ccDigits) &&
            localDigits.length >= ccDigits.length + 9
        ) {
            return "+$localDigits"
        }
        return if (ccDigits.isNotEmpty()) "+$ccDigits$localDigits" else "+$localDigits"
    }

    fun isValidPhoneE164(phoneE164: String): Boolean {
        if (!phoneE164.startsWith("+")) return false
        val digits = phoneE164.drop(1)
        return digits.length in 7..15 && digits.all { it.isDigit() }
    }

    fun extractPhoneFromEnvelope(envelopeJson: String): String {
        return runCatching {
            JSONObject(envelopeJson.trim()).optString("phone").trim()
        }.getOrDefault("")
    }

    /**
     * Checks whether two normalized numbers represent the same subscriber number even if
     * the country code chip differed on the TV (e.g. "+573101234567" vs "+523101234567"
     * or duplicated "+57573101234567").
     */
    fun matchesSameLocalNumber(phoneA: String, phoneB: String): Boolean {
        val digitsA = phoneA.filter { it.isDigit() }
        val digitsB = phoneB.filter { it.isDigit() }
        if (digitsA.isEmpty() || digitsB.isEmpty()) return false
        if (digitsA == digitsB) return true
        return if (digitsA.length >= 10 && digitsB.length >= 10) {
            digitsA.takeLast(10) == digitsB.takeLast(10)
        } else {
            false
        }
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
        val storedPhone = obj.optString("phone").trim()
        if (storedPhone.isNotBlank() && storedPhone != phoneE164) {
            throw IllegalArgumentException(
                "Este respaldo pertenece al número $storedPhone. Escribe ese mismo número o usa «Recibir desde celular (Wi-Fi)»."
            )
        }
        val version = obj.optInt("v", 1)
        if (version < 2) {
            throw IllegalArgumentException("Este archivo .vortex es de una versión antigua. Exporta uno nuevo desde la app.")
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

