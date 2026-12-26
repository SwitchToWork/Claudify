package com.switchtowork.claudify.data.model

/** The Claude models the picker offers when the account's own list is not available. */
object ModelCatalog {
    val webModels: List<ModelInfo> =
        listOf(
            ModelInfo("claude-sonnet-5-6", "Sonnet 5.6", "Balanced, fastest for daily work", "New"),
            ModelInfo("claude-opus-5", "Opus 5", "Most capable for hard reasoning", "Pro"),
            ModelInfo("claude-sonnet-5", "Sonnet 5", "Previous Sonnet"),
            ModelInfo("claude-opus-4-8", "Opus 4.8", "Previous Opus"),
            ModelInfo("claude-opus-4-7", "Opus 4.7", "Previous Opus"),
            ModelInfo("claude-sonnet-4-6", "Sonnet 4.6", "Previous Sonnet"),
            ModelInfo("claude-haiku-4-5", "Haiku 4.5", "Fast and light"),
        )

    val defaultModel: String = "claude-sonnet-5-6"

    fun labelFor(id: String?): String {
        if (id.isNullOrBlank()) return "Claude"
        return webModels.firstOrNull { it.id == id }?.label ?: id
    }

    fun shortLabel(id: String?): String {
        val label = labelFor(id)
        // "Sonnet 5.6" reads as "Sonnet 5.6"; an unknown id is cut at its first dash pair.
        return if (label.length > 18) label.take(18) else label
    }
}
