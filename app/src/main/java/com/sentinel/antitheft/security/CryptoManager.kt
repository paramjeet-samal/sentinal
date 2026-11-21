package com.sentinel.antitheft.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Hardware-backed Android Keystore AES-256-GCM cipher & PBKDF2 salted PIN hashing utility.
 */
class CryptoManager {
    private fun getAndroidKeyStore(): KeyStore {
        return KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    private fun getOrCreateAesKey(): SecretKey {
        val keyStore = getAndroidKeyStore()
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateAesKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + encrypted.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(ciphertextBase64: String): String? {
        if (ciphertextBase64.isBlank()) return null
        return runCatching {
            val combined = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
            val ivSize = combined[0].toInt() and 0xFF
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val encrypted = combined.copyOfRange(1 + ivSize, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateAesKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrNull()
    }

    fun hashPin(pin: String): Pair<String, String> {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        val saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val algo = preferredPbkdf2Algorithm()
        val hashBytes = derivePbkdf2(pin, salt, algo)
        val encoded = "$algo:${Base64.encodeToString(hashBytes, Base64.NO_WRAP)}"
        return encoded to saltBase64
    }

    fun verifyPin(pin: String, storedHash: String?, storedSaltBase64: String?): Boolean {
        if (storedHash.isNullOrBlank() || storedSaltBase64.isNullOrBlank()) return false
        return runCatching {
            val parts = storedHash.split(":", limit = 2)
            val algo = if (parts.size == 2) parts[0] else "PBKDF2WithHmacSHA1"
            val expectedBytes = Base64.decode(if (parts.size == 2) parts[1] else storedHash, Base64.NO_WRAP)
            val salt = Base64.decode(storedSaltBase64, Base64.NO_WRAP)
            val actualBytes = derivePbkdf2(pin, salt, algo)
            MessageDigest.isEqual(expectedBytes, actualBytes)
        }.getOrDefault(false)
    }

    private fun preferredPbkdf2Algorithm(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            "PBKDF2WithHmacSHA256"
        } else {
            "PBKDF2WithHmacSHA1"
        }
    }

    private fun derivePbkdf2(pin: String, salt: ByteArray, algorithm: String): ByteArray {
        val factory = SecretKeyFactory.getInstance(algorithm)
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return factory.generateSecret(spec).encoded
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "sentinel_master_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PBKDF2_ITERATIONS = 100_000
    }
}
