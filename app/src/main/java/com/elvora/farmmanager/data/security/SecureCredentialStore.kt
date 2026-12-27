package com.elvora.farmmanager.data.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware/Android Keystore-backed encrypted credential store for device-local API keys.
 *
 * - Encrypts secrets using AES-256-GCM with a non-exportable Android Keystore key.
 * - Stores only Base64(iv + ciphertext) inside private SharedPreferences excluded from
 *   Android Auto Backup and device-to-device transfer (`backup_rules.xml`, `data_extraction_rules.xml`).
 * - Never includes secrets in Room exports or Google Drive JSON backups.
 */
class SecureCredentialStore(
    context: Context,
    prefsName: String = PREFS_NAME,
    private val keyAlias: String = KEY_ALIAS,
    private val cipherProvider: (() -> SecretKey)? = null,
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun saveAiApiKey(apiKey: String): Boolean {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            clearAiApiKey()
            return true
        }
        val secretKey = getOrCreateKey() ?: return false
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val encoded = Base64.encodeToString(iv, Base64.NO_WRAP) +
                SEPARATOR +
                Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            prefs.edit().putString(KEY_ENCRYPTED_AI_API_KEY, encoded).apply()
            true
        }.getOrDefault(false)
    }

    fun getAiApiKey(): String {
        val encoded = prefs.getString(KEY_ENCRYPTED_AI_API_KEY, null) ?: return ""
        val parts = encoded.split(SEPARATOR, limit = 2)
        if (parts.size != 2) return ""
        return runCatching {
            val secretKey = getExistingKey() ?: return@runCatching ""
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun hasAiApiKey(): Boolean = prefs.contains(KEY_ENCRYPTED_AI_API_KEY) && getAiApiKey().isNotBlank()

    fun clearAiApiKey() {
        prefs.edit().remove(KEY_ENCRYPTED_AI_API_KEY).apply()
    }

    /**
     * One-time helper to migrate a legacy plaintext key from Room settings into Keystore storage.
     * Returns true if the legacy plaintext column should now be cleared.
     */
    fun migrateLegacyPlaintextKeyIfNeeded(plaintextKey: String): Boolean {
        val clean = plaintextKey.trim()
        if (clean.isEmpty()) return false
        if (getAiApiKey().isBlank()) {
            saveAiApiKey(clean)
        }
        return getAiApiKey().isNotBlank()
    }

    private fun getOrCreateKey(): SecretKey? {
        cipherProvider?.let { return runCatching { it() }.getOrNull() }
        return runCatching {
            getExistingKey() ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
                init(
                    KeyGenParameterSpec.Builder(
                        keyAlias,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build(),
                )
                generateKey()
            }
        }.getOrNull()
    }

    private fun getExistingKey(): SecretKey? {
        cipherProvider?.let { return runCatching { it() }.getOrNull() }
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            ks.getKey(keyAlias, null) as? SecretKey
        }.getOrNull()
    }

    companion object {
        const val PREFS_NAME = "elvora_secure_credentials"
        private const val KEY_ALIAS = "elvora_ai_credential_key_v1"
        private const val KEY_ENCRYPTED_AI_API_KEY = "encrypted_ai_api_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val SEPARATOR = ":"
    }
}
