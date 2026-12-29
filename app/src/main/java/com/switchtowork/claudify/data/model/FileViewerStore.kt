package com.switchtowork.claudify.data.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The file the in-app viewer is showing. Set right before navigating to the viewer route. */
object FileViewerStore {
    var conversationUuid: String? by mutableStateOf(null)
    var file: ChatFile? by mutableStateOf(null)

    fun open(conversationUuid: String?, file: ChatFile) {
        this.conversationUuid = conversationUuid
        this.file = file
    }
}
