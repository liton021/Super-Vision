package com.supervision.assistant.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class LegacyEncryptedApiKeyStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun saveApiKey(provider: LegacyAiProvider, apiKey: String) {
        require(apiKey.isNotBlank()) { "API key cannot be empty" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encryptedBytes = cipher.doFinal(apiKey.toByteArray(Charsets.UTF_8))
        val encodedValue = listOf(
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP),
            Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
        ).joinToString(IV_SEPARATOR)

        preferences.edit().putString(apiKeyPreference(provider), encodedValue).apply()
    }

    fun getApiKey(provider: LegacyAiProvider): String? {
        val encodedValue = preferences.getString(apiKeyPreference(provider), null) ?: return null
        val parts = encodedValue.split(IV_SEPARATOR, limit = 2)
        if (parts.size != 2) {
            removeApiKey(provider)
            return null
        }

        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encryptedBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            cipher.doFinal(encryptedBytes).toString(Charsets.UTF_8)
        } catch (_: Exception) {
            removeApiKey(provider)
            null
        }
    }

    fun removeApiKey(provider: LegacyAiProvider) {
        preferences.edit().remove(apiKeyPreference(provider)).apply()
    }

    fun hasApiKey(provider: LegacyAiProvider): Boolean =
        preferences.contains(apiKeyPreference(provider)) && getApiKey(provider) != null

    fun getSelectedProvider(): LegacyAiProvider =
        LegacyAiProvider.fromPreferenceId(preferences.getString(SELECTED_PROVIDER, null))

    fun saveSelectedProvider(provider: LegacyAiProvider) {
        preferences.edit().putString(SELECTED_PROVIDER, provider.preferenceId).apply()
    }

    fun getModel(provider: LegacyAiProvider): String =
        preferences.getString(modelPreference(provider), null)
            ?.takeIf(String::isNotBlank)
            ?: provider.defaultModel

    fun saveModel(provider: LegacyAiProvider, model: String) {
        preferences.edit().putString(modelPreference(provider), model.trim()).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = loadKeyStore()
        val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existingKey != null) return existingKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        keyGenerator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return keyGenerator.generateKey()
    }

    private fun getSecretKey(): SecretKey =
        loadKeyStore().getKey(KEY_ALIAS, null) as? SecretKey
            ?: error("The local encryption key is unavailable")

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply {
        load(null)
    }

    fun clearLegacyData() {
        preferences.edit().apply {
            LegacyAiProvider.entries.forEach { provider ->
                remove(apiKeyPreference(provider))
                remove(modelPreference(provider))
            }
            remove(SELECTED_PROVIDER)
        }.apply()
    }

    private fun apiKeyPreference(provider: LegacyAiProvider): String = "api_key_${provider.preferenceId}"

    private fun modelPreference(provider: LegacyAiProvider): String = "model_${provider.preferenceId}"

    private companion object {
        const val PREFERENCES_NAME = "super_vision_private_settings"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "super_vision_api_key_encryption"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val IV_SEPARATOR = ":"
        const val SELECTED_PROVIDER = "selected_provider"
    }
}
