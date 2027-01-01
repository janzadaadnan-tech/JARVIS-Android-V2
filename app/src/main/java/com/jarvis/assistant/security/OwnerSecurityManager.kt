package com.jarvis.assistant.security

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.os.Build
import com.jarvis.assistant.data.security.SecureStore
import java.security.MessageDigest
import java.security.SecureRandom

enum class BiometricCapability {
    READY,
    NOT_ENROLLED,
    UNAVAILABLE
}

data class OwnerSecurityConfig(
    val biometricGateEnabled: Boolean = false,
    val protectSensitiveActions: Boolean = true,
    val voiceConsentEnrolled: Boolean = false,
    val hasPassphraseFallback: Boolean = false
)

/**
 * Owner identification policy backed by Android platform Biometric/Face/Device-Credential APIs
 * (which enforce hardware TEE liveness/anti-spoofing where supported by the phone) and an optional
 * salted SHA-256 owner passphrase stored in encrypted SecureStore.
 *
 * Explicitly does NOT claim unbundled ML face-embedding or cryptographic voiceprint verification.
 */
class OwnerSecurityManager(private val context: Context) {

    private val secureStore = SecureStore(context)

    fun loadConfig(): OwnerSecurityConfig = OwnerSecurityConfig(
        biometricGateEnabled = secureStore.getString(KEY_BIO_ENABLED) == "true",
        protectSensitiveActions = secureStore.getString(KEY_PROTECT_SENSITIVE) != "false",
        voiceConsentEnrolled = secureStore.getString(KEY_VOICE_CONSENT) == "true",
        hasPassphraseFallback = !secureStore.getString(KEY_PASS_HASH).isNullOrBlank()
    )

    fun setBiometricGateEnabled(enabled: Boolean) {
        secureStore.putString(KEY_BIO_ENABLED, enabled.toString())
    }

    fun setProtectSensitiveActions(enabled: Boolean) {
        secureStore.putString(KEY_PROTECT_SENSITIVE, enabled.toString())
    }

    fun setVoiceConsentEnrolled(enrolled: Boolean) {
        secureStore.putString(KEY_VOICE_CONSENT, enrolled.toString())
    }

    fun enrollPassphrase(passphrase: String): Boolean {
        val clean = passphrase.trim()
        if (clean.length < 4) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val hashHex = sha256Hex("$saltHex:$clean")
        secureStore.putString(KEY_PASS_SALT, saltHex)
        secureStore.putString(KEY_PASS_HASH, hashHex)
        return true
    }

    fun verifyPassphrase(passphrase: String): Boolean {
        val salt = secureStore.getString(KEY_PASS_SALT) ?: return false
        val storedHash = secureStore.getString(KEY_PASS_HASH) ?: return false
        val candidate = sha256Hex("$salt:${passphrase.trim()}")
        return constantTimeEquals(candidate, storedHash)
    }

    fun clearPassphrase() {
        secureStore.remove(KEY_PASS_SALT)
        secureStore.remove(KEY_PASS_HASH)
    }

    fun checkBiometricCapability(): BiometricCapability {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return BiometricCapability.UNAVAILABLE
        }
        val bm = context.getSystemService(BiometricManager::class.java) ?: return BiometricCapability.UNAVAILABLE
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            bm.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            bm.canAuthenticate()
        }
        return when (result) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricCapability.READY
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricCapability.NOT_ENROLLED
            else -> BiometricCapability.UNAVAILABLE
        }
    }

    companion object {
        private const val KEY_BIO_ENABLED = "owner_bio_enabled"
        private const val KEY_PROTECT_SENSITIVE = "owner_protect_sensitive"
        private const val KEY_VOICE_CONSENT = "owner_voice_consent"
        private const val KEY_PASS_SALT = "owner_pass_salt"
        private const val KEY_PASS_HASH = "owner_pass_hash"

        internal fun sha256Hex(value: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        internal fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) {
                diff = diff or (a[i].code xor b[i].code)
            }
            return diff == 0
        }
    }
}
