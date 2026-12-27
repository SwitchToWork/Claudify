package com.switchtowork.claudify.ui.screens.chats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.model.ConversationSummary
import com.switchtowork.claudify.data.repo.ChatRepository
import kotlinx.coroutines.launch

data class ChatsUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val chats: List<ConversationSummary> = emptyList(),
    val error: String? = null,
    val query: String = "",
    val starredOnly: Boolean = false,
)

class ChatsViewModel(private val repo: ChatRepository) : ViewModel() {
    var state by mutableStateOf(ChatsUiState())
        private set

    private var accountEpoch = -1

    /**
     * Called when the tab comes to the front. A different account (new [epoch]) starts from a clean
     * slate so the previous account's chats never flash on screen; the same one refreshes silently.
     */
    fun onTabActive(epoch: Int) {
        if (epoch != accountEpoch) {
            accountEpoch = epoch
            state = ChatsUiState()
        }
        refresh()
    }

    /** [user] is true only for the pull gesture: a silent refresh on returning to the tab shows no spinner. */
    fun refresh(user: Boolean = false) {
        viewModelScope.launch {
            state = state.copy(loading = state.chats.isEmpty(), refreshing = user, error = null)
            runCatching { repo.listConversations(limit = 80) }
                .onSuccess { list -> state = state.copy(loading = false, refreshing = false, chats = list) }
                .onFailure { e ->
                    state = state.copy(loading = false, refreshing = false, error = e.message ?: "Could not load your chats.")
                }
        }
    }

    fun setQuery(value: String) {
        state = state.copy(query = value)
    }

    fun setStarredOnly(value: Boolean) {
        state = state.copy(starredOnly = value)
    }

    fun rename(uuid: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        state = state.copy(chats = state.chats.map { if (it.uuid == uuid) it.copy(name = clean) else it })
        viewModelScope.launch {
            runCatching { repo.rename(uuid, clean) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not rename that chat.") }
        }
    }

    fun setStarred(uuid: String, starred: Boolean) {
        state = state.copy(chats = state.chats.map { if (it.uuid == uuid) it.copy(isStarred = starred) else it })
        viewModelScope.launch {
            runCatching { repo.setStarred(uuid, starred) }
                .onFailure { e -> state = state.copy(error = e.message ?: "Could not update that chat.") }
        }
    }

    fun delete(uuid: String) {
        val previous = state.chats
        state = state.copy(chats = previous.filterNot { it.uuid == uuid })
        viewModelScope.launch {
            runCatching { repo.delete(uuid) }
                .onFailure { e -> state = state.copy(chats = previous, error = e.message ?: "Could not delete that chat.") }
        }
    }
}
