package com.switchtowork.claudify.data.model

import java.util.concurrent.ConcurrentHashMap

/**
 * Artifacts the app has seen, by id, so the artifact viewer can open one from a route that only
 * carries its id. Every artifact block that is parsed or streamed is registered here.
 */
object ArtifactStore {
    private val artifacts = ConcurrentHashMap<String, MessageBlock.Artifact>()

    fun put(artifact: MessageBlock.Artifact) {
        artifacts[artifact.id] = artifact
    }

    fun get(id: String): MessageBlock.Artifact? = artifacts[id]

    /** How the viewer decides between live preview and plain source. */
    fun previewKind(type: String): ArtifactPreview =
        when {
            type.contains("html", ignoreCase = true) -> ArtifactPreview.HTML
            type.contains("svg", ignoreCase = true) -> ArtifactPreview.SVG
            type.contains("markdown", ignoreCase = true) -> ArtifactPreview.MARKDOWN
            else -> ArtifactPreview.CODE
        }
}

enum class ArtifactPreview { HTML, SVG, MARKDOWN, CODE }
