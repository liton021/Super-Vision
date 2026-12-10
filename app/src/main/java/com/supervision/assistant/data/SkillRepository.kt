package com.supervision.assistant.data

import android.content.Context
import java.util.UUID

class SkillRepository(context: Context) {
    private val store = EncryptedSkillStore(context)
    private val lock = Any()

    @Volatile
    private var cachedSkills: List<UserSkill> = emptyList()

    fun load(): List<UserSkill> = synchronized(lock) {
        cachedSkills = store.load()
        cachedSkills
    }

    fun current(): List<UserSkill> = cachedSkills

    fun saveSkill(skill: UserSkill): List<UserSkill> = synchronized(lock) {
        val normalized = skill.normalized()
        val duplicate = cachedSkills.any {
            it.id != normalized.id && it.name.equals(normalized.name, ignoreCase = true)
        }
        require(!duplicate) { "A skill named ${normalized.name} already exists" }

        val updated = if (cachedSkills.any { it.id == normalized.id }) {
            cachedSkills.map { if (it.id == normalized.id) normalized else it }
        } else {
            cachedSkills + normalized
        }
        store.save(updated)
        cachedSkills = updated
        updated
    }

    fun deleteSkill(skillId: String): List<UserSkill> = synchronized(lock) {
        val updated = cachedSkills.filterNot { it.id == skillId }
        if (updated.size == cachedSkills.size) return@synchronized cachedSkills
        store.save(updated)
        cachedSkills = updated
        updated
    }

    fun createSkill(name: String, description: String, content: String): UserSkill {
        val skill = UserSkill(
            id = UUID.randomUUID().toString(),
            name = name,
            description = description,
            content = content
        ).normalized()
        saveSkill(skill)
        return skill
    }

    fun editSkill(
        skillId: String,
        name: String?,
        description: String?,
        content: String?
    ): UserSkill {
        val existing = current().firstOrNull { it.id == skillId }
            ?: throw IllegalArgumentException("The requested skill no longer exists")
        val updated = existing.copy(
            name = name ?: existing.name,
            description = description ?: existing.description,
            content = content ?: existing.content
        ).normalized()
        saveSkill(updated)
        return updated
    }

    private fun UserSkill.normalized(): UserSkill {
        val normalized = copy(
            name = name.trim(),
            description = description.trim(),
            content = content.trim()
        )
        require(normalized.name.isNotEmpty()) { "Skill name is required" }
        require(normalized.description.isNotEmpty()) { "Skill description is required" }
        require(normalized.content.isNotEmpty()) { "Skill content is required" }
        require(normalized.name.length <= MAX_SKILL_NAME_LENGTH) { "Skill name is too long" }
        require(normalized.description.length <= MAX_SKILL_DESCRIPTION_LENGTH) { "Skill description is too long" }
        require(normalized.content.length <= MAX_SKILL_CONTENT_LENGTH) { "Skill content is too long" }
        return normalized
    }

    private companion object {
        const val MAX_SKILL_NAME_LENGTH = 80
        const val MAX_SKILL_DESCRIPTION_LENGTH = 240
        const val MAX_SKILL_CONTENT_LENGTH = 12_000
    }
}
