package com.switchtowork.claudify.data.model

/** Memory flags from /organizations/{org}/memory/settings ("saffron" is the consumer memory feature). */
data class MemorySettings(
    val enabled: Boolean = false,
    val searchEnabled: Boolean = false,
    /** True when the account uses the newer topic-based memory (melange). */
    val melange: Boolean = false,
)

/** The classic account memory: one Markdown summary, regenerated nightly. */
data class MemoryDoc(
    val text: String,
    val updatedAt: String? = null,
)

/** One topic in the newer memory: listed with a path, read for its content. */
data class MemoryTopic(
    val memoryId: String,
    val path: String,
    val displayName: String,
    val description: String? = null,
    val updatedAt: String? = null,
)

/** A chat style (Normal, Formal, Concise, …) from /organizations/{org}/styles. */
data class StyleItem(
    val key: String,
    val name: String,
    val summary: String? = null,
    val prompt: String? = null,
    val isDefault: Boolean = false,
)

/** A personal skill from /organizations/{org}/skills/list-skills. */
data class SkillItem(
    val id: String,
    val name: String,
    val description: String? = null,
    val enabled: Boolean = true,
    val source: String? = null,
)
