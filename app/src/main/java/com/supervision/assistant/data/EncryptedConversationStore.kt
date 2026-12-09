package com.supervision.assistant.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class EncryptedConversationStore(context: Context) {
    private val baseFile = File(context.filesDir, HISTORY_FILE_NAME)
    private val file = AtomicFile(baseFile)

    fun load(): List<ChatConversation> {
        val backupFile = File(baseFile.path + ".bak")
        if (!baseFile.exists() && !backupFile.exists()) return emptyList()

        return try {
            val encodedValue = file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parts = encodedValue.split(IV_SEPARATOR, limit = 2)
            require(parts.size == 2) { "Invalid conversation history" }

            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encryptedBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            decodeConversations(cipher.doFinal(encryptedBytes).toString(Charsets.UTF_8))
        } catch (exception: Exception) {
            throw IOException("Could not read conversation history", exception)
        }
    }

    fun save(conversations: List<ChatConversation>) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encryptedBytes = cipher.doFinal(encodeConversations(conversations).toByteArray(Charsets.UTF_8))
        val encodedValue = listOf(
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP),
            Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
        ).joinToString(IV_SEPARATOR)

        val output = file.startWrite()
        try {
            output.write(encodedValue.toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (exception: Exception) {
            file.failWrite(output)
            throw IOException("Could not save conversation history", exception)
        }
    }

    private fun encodeConversations(conversations: List<ChatConversation>): String =
        JSONArray().apply {
            conversations.forEach { conversation ->
                put(
                    JSONObject()
                        .put("id", conversation.id)
                        .put("title", conversation.title)
                        .put("providerId", conversation.providerId)
                        .put("model", conversation.model)
                        .put("createdAt", conversation.createdAt)
                        .put("updatedAt", conversation.updatedAt)
                        .put("messages", JSONArray().apply {
                            conversation.messages.forEach { message ->
                                put(
                                    JSONObject()
                                        .put("role", message.role.name)
                                        .put("content", message.content)
                                        .put("isError", message.isError)
                                )
                            }
                        })
                )
            }
        }.toString()

    private fun decodeConversations(contents: String): List<ChatConversation> {
        val json = JSONArray(contents)
        return (0 until json.length()).mapNotNull { index ->
            runCatching {
                val conversation = json.getJSONObject(index)
                val messagesJson = conversation.getJSONArray("messages")
                val messages = (0 until messagesJson.length()).mapNotNull { messageIndex ->
                    runCatching {
                        val message = messagesJson.getJSONObject(messageIndex)
                        ChatMessage(
                            role = MessageRole.valueOf(message.getString("role")),
                            content = message.getString("content"),
                            isError = message.optBoolean("isError", false)
                        )
                    }.getOrNull()
                }
                val providerId = conversation.optString("providerId")
                    .ifBlank { conversation.optString("provider") }
                val legacyModel = LegacyAiProvider.entries
                    .firstOrNull { it.preferenceId == providerId }
                    ?.defaultModel
                    .orEmpty()
                ChatConversation(
                    id = conversation.getString("id"),
                    title = conversation.getString("title"),
                    providerId = providerId,
                    model = conversation.optString("model").ifBlank { legacyModel },
                    createdAt = conversation.optLong("createdAt"),
                    updatedAt = conversation.optLong("updatedAt"),
                    messages = messages
                )
            }.getOrNull()
        }.sortedByDescending(ChatConversation::updatedAt)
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
            ?: error("The conversation history encryption key is unavailable")

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply {
        load(null)
    }

    private companion object {
        const val HISTORY_FILE_NAME = "super_vision_conversations.enc"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "super_vision_conversation_encryption"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val IV_SEPARATOR = ":"
    }
}
