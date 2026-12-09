package com.supervision.assistant.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class EncryptedProviderSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun loadOrMigrate(legacyStore: LegacyEncryptedApiKeyStore): ProviderSettings {
        val encryptedValue = preferences.getString(SETTINGS_KEY, null)
        if (!encryptedValue.isNullOrBlank()) {
            val settings = decryptSettings(encryptedValue)
            legacyStore.clearLegacyData()
            return settings
        }

        val migrated = migrateLegacySettings(legacyStore)
        save(migrated)
        legacyStore.clearLegacyData()
        return migrated
    }

    fun save(settings: ProviderSettings) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encryptedBytes = cipher.doFinal(encodeSettings(settings).toByteArray(Charsets.UTF_8))
        val encryptedValue = listOf(
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP),
            Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
        ).joinToString(IV_SEPARATOR)

        if (!preferences.edit().putString(SETTINGS_KEY, encryptedValue).commit()) {
            throw IOException("Could not save provider settings")
        }
    }

    private fun migrateLegacySettings(legacyStore: LegacyEncryptedApiKeyStore): ProviderSettings {
        val providers = LegacyAiProvider.entries.mapNotNull { legacyProvider ->
            val keyValue = legacyStore.getApiKey(legacyProvider) ?: return@mapNotNull null
            UserProvider(
                id = legacyProvider.preferenceId,
                name = legacyProvider.displayName,
                baseUrl = legacyProvider.baseUrl,
                protocol = legacyProvider.protocol,
                apiKeys = listOf(
                    ProviderApiKey(
                        id = UUID.randomUUID().toString(),
                        label = "Existing key",
                        value = keyValue
                    )
                )
            )
        }
        val models = providers.map { provider ->
            val legacyProvider = LegacyAiProvider.fromPreferenceId(provider.id)
            UserModel(
                id = "${provider.id}-default-model",
                providerId = provider.id,
                name = legacyStore.getModel(legacyProvider),
                isFavorite = true,
                isManual = true
            )
        }
        val selectedProviderId = legacyStore.getSelectedProvider()
            .preferenceId
            .takeIf { id -> providers.any { it.id == id } }
            ?: providers.firstOrNull()?.id
        val selectedModelId = models.firstOrNull { it.providerId == selectedProviderId }?.id

        return ProviderSettings(
            providers = providers,
            models = models,
            selectedProviderId = selectedProviderId,
            selectedModelId = selectedModelId
        )
    }

    private fun decryptSettings(value: String): ProviderSettings = try {
        val parts = value.split(IV_SEPARATOR, limit = 2)
        require(parts.size == 2) { "Invalid provider settings" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getSecretKey(),
            GCMParameterSpec(GCM_TAG_LENGTH_BITS, Base64.decode(parts[0], Base64.NO_WRAP))
        )
        decodeSettings(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)).toString(Charsets.UTF_8))
    } catch (exception: Exception) {
        throw IOException("Could not read provider settings", exception)
    }

    private fun encodeSettings(settings: ProviderSettings): String = JSONObject()
        .put("providers", JSONArray().apply {
            settings.providers.forEach { provider ->
                put(
                    JSONObject()
                        .put("id", provider.id)
                        .put("name", provider.name)
                        .put("baseUrl", provider.baseUrl)
                        .put("protocol", provider.protocol.name)
                        .put("lastSuccessfulApiKeyId", provider.lastSuccessfulApiKeyId)
                        .put("apiKeys", JSONArray().apply {
                            provider.apiKeys.forEach { key ->
                                put(
                                    JSONObject()
                                        .put("id", key.id)
                                        .put("label", key.label)
                                        .put("value", key.value)
                                )
                            }
                        })
                )
            }
        })
        .put("models", JSONArray().apply {
            settings.models.forEach { model ->
                put(
                    JSONObject()
                        .put("id", model.id)
                        .put("providerId", model.providerId)
                        .put("name", model.name)
                        .put("isFavorite", model.isFavorite)
                        .put("isManual", model.isManual)
                )
            }
        })
        .put("selectedProviderId", settings.selectedProviderId)
        .put("selectedModelId", settings.selectedModelId)
        .toString()

    private fun decodeSettings(value: String): ProviderSettings {
        val root = JSONObject(value)
        val providersJson = root.getJSONArray("providers")
        val providers = (0 until providersJson.length()).map { index ->
            val provider = providersJson.getJSONObject(index)
            val keysJson = provider.getJSONArray("apiKeys")
            val keys = (0 until keysJson.length()).map { keyIndex ->
                val key = keysJson.getJSONObject(keyIndex)
                ProviderApiKey(
                    id = key.getString("id"),
                    label = key.getString("label"),
                    value = key.getString("value")
                )
            }
            UserProvider(
                id = provider.getString("id"),
                name = provider.getString("name"),
                baseUrl = provider.getString("baseUrl"),
                protocol = ApiProtocol.valueOf(provider.getString("protocol")),
                apiKeys = keys,
                lastSuccessfulApiKeyId = provider.optString("lastSuccessfulApiKeyId")
                    .takeIf { it.isNotBlank() && it != JSONObject.NULL.toString() }
            )
        }
        val modelsJson = root.getJSONArray("models")
        val models = (0 until modelsJson.length()).map { index ->
            val model = modelsJson.getJSONObject(index)
            UserModel(
                id = model.getString("id"),
                providerId = model.getString("providerId"),
                name = model.getString("name"),
                isFavorite = model.optBoolean("isFavorite", true),
                isManual = model.optBoolean("isManual", false)
            )
        }
        return ProviderSettings(
            providers = providers,
            models = models,
            selectedProviderId = root.optString("selectedProviderId")
                .takeIf { it.isNotBlank() && it != JSONObject.NULL.toString() },
            selectedModelId = root.optString("selectedModelId")
                .takeIf { it.isNotBlank() && it != JSONObject.NULL.toString() }
        )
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
            ?: error("The provider settings encryption key is unavailable")

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply {
        load(null)
    }

    private companion object {
        const val PREFERENCES_NAME = "super_vision_provider_settings"
        const val SETTINGS_KEY = "encrypted_settings"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "super_vision_provider_settings_encryption"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val IV_SEPARATOR = ":"
    }
}
