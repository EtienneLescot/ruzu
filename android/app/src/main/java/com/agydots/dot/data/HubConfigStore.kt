package com.agydots.dot.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class HubConfig(
    val serverUrl: String,
    val authToken: String,
    val isConfigured: Boolean = false,
    val isDemoMode: Boolean = false,
    val deviceId: String? = null,
    val pushE2eKey: String? = null,
    val themeMode: String = THEME_MODE_SYSTEM
) {
    companion object {
        const val THEME_MODE_SYSTEM = "system"
        const val THEME_MODE_LIGHT = "light"
        const val THEME_MODE_DARK = "dark"
    }
}

class HubConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("dot_hub_config", Context.MODE_PRIVATE)

    fun load(): HubConfig {
        val rawSavedUrl = prefs.getString(KEY_URL, null)?.trim().orEmpty()
        val isDemoMode = prefs.getBoolean(KEY_DEMO_MODE, false)
        val hasExplicitConfig = prefs.getBoolean(KEY_CONFIGURED, rawSavedUrl.isNotEmpty())
        val url = rawSavedUrl.ifEmpty { DEFAULT_SERVER_URL }
        val encryptedToken = prefs.getString(KEY_TOKEN_ENC, null)
        val token = if (encryptedToken.isNullOrEmpty()) "" else decryptSecret(encryptedToken)
        val deviceId = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
        val encryptedPushKey = prefs.getString(KEY_PUSH_E2E_ENC, null)
        val pushE2eKey = if (encryptedPushKey.isNullOrEmpty()) null else decryptSecret(encryptedPushKey).takeIf { it.isNotBlank() }
        val rawTheme = prefs.getString(KEY_THEME_MODE, HubConfig.THEME_MODE_SYSTEM)?.trim().orEmpty()
        val themeMode = when (rawTheme) {
            HubConfig.THEME_MODE_LIGHT, HubConfig.THEME_MODE_DARK -> rawTheme
            else -> HubConfig.THEME_MODE_SYSTEM
        }
        return HubConfig(
            serverUrl = url,
            authToken = token,
            isConfigured = hasExplicitConfig,
            isDemoMode = isDemoMode,
            deviceId = deviceId,
            pushE2eKey = pushE2eKey,
            themeMode = themeMode
        )
    }

    fun save(
        serverUrl: String,
        authToken: String,
        deviceId: String? = null,
        pushE2eKey: String? = null
    ) {
        val cleanUrl = serverUrl.trim().let {
            if (it.isEmpty()) "" else HubApiClient.normalizeBaseUrl(it)
        }
        val cleanToken = authToken.trim()
        val encryptedToken = if (cleanToken.isEmpty()) "" else encryptSecret(cleanToken)
        val encryptedPushKey = if (pushE2eKey.isNullOrBlank()) null else encryptSecret(pushE2eKey.trim())
        prefs.edit().apply {
            putString(KEY_URL, cleanUrl)
            putString(KEY_TOKEN_ENC, encryptedToken)
            putBoolean(KEY_CONFIGURED, true)
            putBoolean(KEY_DEMO_MODE, false)
            if (deviceId != null) putString(KEY_DEVICE_ID, deviceId)
            if (encryptedPushKey != null) putString(KEY_PUSH_E2E_ENC, encryptedPushKey)
            apply()
        }
    }

    fun setDemoMode(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_DEMO_MODE, enabled)
            .apply()
    }

    fun setThemeMode(mode: String) {
        val safe = when (mode.trim().lowercase()) {
            HubConfig.THEME_MODE_LIGHT -> HubConfig.THEME_MODE_LIGHT
            HubConfig.THEME_MODE_DARK -> HubConfig.THEME_MODE_DARK
            else -> HubConfig.THEME_MODE_SYSTEM
        }
        prefs.edit()
            .putString(KEY_THEME_MODE, safe)
            .apply()
    }

    fun clearToOnboarding() {
        prefs.edit()
            .putBoolean(KEY_CONFIGURED, false)
            .putBoolean(KEY_DEMO_MODE, false)
            .apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptSecret(plainText: String): String {
        return runCatching {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(encrypted, Base64.NO_WRAP)
        }.getOrDefault("")
    }

    private fun decryptSecret(stored: String): String {
        val parts = stored.split(":", limit = 2)
        if (parts.size != 2) return ""
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrDefault("")
    }

    companion object {
        const val DEFAULT_SERVER_URL = ""
        const val DEMO_SERVER_URL = "https://demo.ruzu.me"
        private const val KEY_URL = "server_url"
        private const val KEY_TOKEN_ENC = "auth_token_enc"
        private const val KEY_CONFIGURED = "is_configured"
        private const val KEY_DEMO_MODE = "is_demo_mode"
        private const val KEY_DEVICE_ID = "paired_device_id"
        private const val KEY_PUSH_E2E_ENC = "push_e2e_key_enc"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "dot_hub_token_aes_key"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
