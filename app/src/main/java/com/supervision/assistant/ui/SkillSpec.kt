package com.supervision.assistant.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.ui.graphics.vector.ImageVector

data class SkillSpec(
    val title: String,
    val description: String,
    val prompt: String,
    val icon: ImageVector
) {
    companion object {
        val all = listOf(
            SkillSpec(
                title = "Write and refine",
                description = "Draft, rewrite, and find the right tone",
                prompt = "Help me write and refine a clear piece of writing. Ask what it is for and who will read it before you draft.",
                icon = Icons.Filled.EditNote
            ),
            SkillSpec(
                title = "Research a topic",
                description = "Explore a question and organize what you learn",
                prompt = "Help me research this topic. Clarify my question, organize the key points, and tell me what claims need reliable sources.",
                icon = Icons.Filled.MenuBook
            ),
            SkillSpec(
                title = "Plan a project",
                description = "Break a goal into milestones and next steps",
                prompt = "Help me plan a project. Ask about my goal, deadline, and constraints, then suggest milestones and a first action.",
                icon = Icons.Filled.TaskAlt
            ),
            SkillSpec(
                title = "Understand an idea",
                description = "Get a clear explanation at the depth you need",
                prompt = "Explain this idea clearly. Start with a simple overview, then add detail and a practical example.",
                icon = Icons.Filled.Lightbulb
            ),
            SkillSpec(
                title = "Think creatively",
                description = "Generate options and develop the promising ones",
                prompt = "Help me brainstorm useful, original options for my goal. Ask a few questions to understand the constraints, then group the ideas.",
                icon = Icons.Filled.AutoAwesome
            )
        )
    }
}
