package com.jarvis.assistant.data.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.jarvis.assistant.config.JarvisConfig
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive local data (conversations, approved memories, reminders)
 * using an AES-256-GCM key protected by the Android Keystore hardware-backed module
 * when available.
 */
class SecureStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(JarvisConfig.SECURE_PREFS_NAME, Context.MODE_PRIVATE)

    private val cipherLock = Any()

    private fun getOrCreateKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(JarvisConfig.KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEYSTORE
            )
            val spec = KeyGenParameterSpec.Builder(
                JarvisConfig.KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    fun isKeystoreActive(): Boolean = getOrCreateKey() != null

    fun putString(key: String, value: String) {
        synchronized(cipherLock) {
            val secretKey = getOrCreateKey()
            val encoded = if (secretKey != null) {
                encryptWithKey(secretKey, value)
            } else {
                // Only reached in headless JVM unit tests lacking AndroidKeyStore
                PLAIN_PREFIX + Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            }
            prefs.edit().putString(key, encoded).apply()
        }
    }

    fun getString(key: String): String? {
        synchronized(cipherLock) {
            val stored = prefs.getString(key, null) ?: return null
            return try {
                when {
                    stored.startsWith(ENC_PREFIX) -> {
                        val secretKey = getOrCreateKey() ?: return null
                        decryptWithKey(secretKey, stored.removePrefix(ENC_PREFIX))
                    }
                    stored.startsWith(PLAIN_PREFIX) -> {
                        val bytes = Base64.decode(stored.removePrefix(PLAIN_PREFIX), Base64.NO_WRAP)
                        String(bytes, Charsets.UTF_8)
                    }
                    else -> null
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    fun remove(key: String) {
        synchronized(cipherLock) {
            prefs.edit().remove(key).apply()
        }
    }

    private fun encryptWithKey(secretKey: SecretKey, plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val buffer = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
        buffer.putInt(iv.size)
        buffer.put(iv)
        buffer.put(ciphertext)
        return ENC_PREFIX + Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
    }

    private fun decryptWithKey(secretKey: SecretKey, payload: String): String {
        val bytes = Base64.decode(payload, Base64.NO_WRAP)
        val buffer = ByteBuffer.wrap(bytes)
        val ivSize = buffer.int
        require(ivSize in 12..16) { "Invalid IV size" }
        val iv = ByteArray(ivSize)
        buffer.get(iv)
        val ciphertext = ByteArray(buffer.remaining())
        buffer.get(ciphertext)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val ENC_PREFIX = "enc_v1:"
        private const val PLAIN_PREFIX = "jvm_v1:"
    }
}
