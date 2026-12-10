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

class EncryptedSkillStore(context: Context) {
    private val baseFile = File(context.filesDir, SKILLS_FILE_NAME)
    private val file = AtomicFile(baseFile)

    fun load(): List<UserSkill> {
        val backupFile = File(baseFile.path + ".bak")
        if (!baseFile.exists() && !backupFile.exists()) return DefaultSkills.all

        return try {
            val encodedValue = file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parts = encodedValue.split(IV_SEPARATOR, limit = 2)
            require(parts.size == 2) { "Invalid saved skills" }
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encryptedBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            decodeSkills(cipher.doFinal(encryptedBytes).toString(Charsets.UTF_8))
        } catch (exception: Exception) {
            throw IOException("Could not read saved skills", exception)
        }
    }

    fun save(skills: List<UserSkill>) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encryptedBytes = cipher.doFinal(encodeSkills(skills).toByteArray(Charsets.UTF_8))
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
            throw IOException("Could not save skills", exception)
        }
    }

    private fun encodeSkills(skills: List<UserSkill>): String = JSONArray().apply {
        skills.forEach { skill ->
            put(
                JSONObject()
                    .put("id", skill.id)
                    .put("name", skill.name)
                    .put("description", skill.description)
                    .put("content", skill.content)
            )
        }
    }.toString()

    private fun decodeSkills(contents: String): List<UserSkill> {
        val json = JSONArray(contents)
        return (0 until json.length()).mapNotNull { index ->
            runCatching {
                val skill = json.getJSONObject(index)
                UserSkill(
                    id = skill.getString("id"),
                    name = skill.getString("name"),
                    description = skill.optString("description"),
                    content = skill.getString("content")
                )
            }.getOrNull()
        }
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
            ?: error("The skill encryption key is unavailable")

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    private companion object {
        const val SKILLS_FILE_NAME = "super_vision_skills.enc"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "super_vision_skill_encryption"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val IV_SEPARATOR = ":"
    }
}
