package com.supervision.assistant.data

data class UserSkill(
    val id: String,
    val name: String,
    val description: String,
    val content: String
)

object DefaultSkills {
    val all = listOf(
        UserSkill(
            id = "write-and-refine",
            name = "Write and refine",
            description = "Draft, rewrite, and find the right tone",
            content = "Help me write and refine a clear piece of writing. Ask what it is for and who will read it before you draft."
        ),
        UserSkill(
            id = "research-a-topic",
            name = "Research a topic",
            description = "Explore a question and organize what you learn",
            content = "Help me research this topic. Clarify my question, organize the key points, and tell me what claims need reliable sources."
        ),
        UserSkill(
            id = "plan-a-project",
            name = "Plan a project",
            description = "Break a goal into milestones and next steps",
            content = "Help me plan a project. Ask about my goal, deadline, and constraints, then suggest milestones and a first action."
        ),
        UserSkill(
            id = "understand-an-idea",
            name = "Understand an idea",
            description = "Get a clear explanation at the depth you need",
            content = "Explain this idea clearly. Start with a simple overview, then add detail and a practical example."
        ),
        UserSkill(
            id = "think-creatively",
            name = "Think creatively",
            description = "Generate options and develop the promising ones",
            content = "Help me brainstorm useful, original options for my goal. Ask a few questions to understand the constraints, then group the ideas."
        )
    )
}
