package com.switchtowork.claudify.ui.screens.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.data.settings.AuthMode
import com.switchtowork.claudify.di.AppGraph
import kotlinx.coroutines.launch

/** The one-line subtitles the Settings rows show: account email, plan and usage, connector count. */
data class SettingsSummary(
    val email: String? = null,
    val planLabel: String? = null,
    val weeklyPercent: Double? = null,
    val connectorCount: Int? = null,
)

class SettingsSummaryViewModel(private val graph: AppGraph) : ViewModel() {
    var summary by mutableStateOf(SettingsSummary())
        private set

    init {
        refresh()
    }

    fun refresh() {
        if (graph.settings.authMode != AuthMode.COOKIE) return
        viewModelScope.launch {
            val account = runCatching { graph.account.account() }.getOrNull()
            val usage = runCatching { graph.account.usage() }.getOrNull()
            val connectors = runCatching { graph.account.connectors() }.getOrNull()
            val membership =
                account?.memberships?.firstOrNull { it.orgUuid == graph.settings.orgUuid }
                    ?: account?.memberships?.firstOrNull()
            summary =
                SettingsSummary(
                    email = account?.email,
                    planLabel = membership?.planLabel,
                    weeklyPercent = usage?.sevenDay?.utilization,
                    connectorCount = connectors?.size,
                )
        }
    }
}
