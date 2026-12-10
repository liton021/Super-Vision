package com.supervision.assistant.data

import org.json.JSONArray
import org.json.JSONObject

data class ProviderToolCall(
    val id: String,
    val name: String,
    val arguments: JSONObject
)

data class SkillToolDefinition(
    val name: String,
    val description: String,
    val parameters: JSONObject
)

object SkillTools {
    const val SYSTEM_INSTRUCTION =
        "You can manage the user's Super Vision skill library with the provided tools. " +
            "Every skill has a name, description, and reusable instruction content. " +
            "Use read_skills to inspect the current library before editing. " +
            "Only create or edit a skill when the user asks for that change. " +
            "Confirm a change only after the tool reports success."

    val definitions = listOf(
        SkillToolDefinition(
            name = "read_skills",
            description = "Read all saved skills, including their IDs, names, descriptions, and instruction content.",
            parameters = JSONObject()
                .put("type", "object")
                .put("properties", JSONObject())
        ),
        SkillToolDefinition(
            name = "create_skill",
            description = "Create a new reusable skill. All three fields are required: name, description, and content.",
            parameters = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject()
                        .put("name", stringSchema("Short, unique skill name"))
                        .put("description", stringSchema("What the skill helps with"))
                        .put("content", stringSchema("The reusable instructions for the assistant"))
                )
                .put("required", JSONArray(listOf("name", "description", "content")))
        ),
        SkillToolDefinition(
            name = "edit_skill",
            description = "Edit an existing skill by ID. Supply only the fields that should change; at least one field is required.",
            parameters = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject()
                        .put("id", stringSchema("Skill ID returned by read_skills"))
                        .put("name", stringSchema("Replacement skill name"))
                        .put("description", stringSchema("Replacement description"))
                        .put("content", stringSchema("Replacement instruction content"))
                )
                .put("required", JSONArray(listOf("id")))
        )
    )

    private fun stringSchema(description: String): JSONObject =
        JSONObject().put("type", "string").put("description", description)
}

class SkillToolExecutor(private val repository: SkillRepository) {
    fun execute(call: ProviderToolCall): String = try {
        when (call.name) {
            "read_skills" -> JSONObject()
                .put("success", true)
                .put("skills", JSONArray().apply {
                    repository.current().forEach { skill -> put(skill.toJson()) }
                })

            "create_skill" -> {
                val skill = repository.createSkill(
                    name = call.arguments.getString("name"),
                    description = call.arguments.getString("description"),
                    content = call.arguments.getString("content")
                )
                JSONObject().put("success", true).put("skill", skill.toJson())
            }

            "edit_skill" -> {
                require(
                    call.arguments.has("name") || call.arguments.has("description") ||
                        call.arguments.has("content")
                ) { "Provide at least one field to edit" }
                val skill = repository.editSkill(
                    skillId = call.arguments.getString("id"),
                    name = call.arguments.optionalString("name"),
                    description = call.arguments.optionalString("description"),
                    content = call.arguments.optionalString("content")
                )
                JSONObject().put("success", true).put("skill", skill.toJson())
            }

            else -> throw IllegalArgumentException("Unknown skill tool: ${call.name}")
        }.toString()
    } catch (exception: Exception) {
        JSONObject()
            .put("success", false)
            .put("error", exception.localizedMessage ?: "The skill operation failed")
            .toString()
    }

    private fun UserSkill.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("description", description)
        .put("content", content)

    private fun JSONObject.optionalString(key: String): String? =
        if (has(key) && !isNull(key)) getString(key) else null
}
