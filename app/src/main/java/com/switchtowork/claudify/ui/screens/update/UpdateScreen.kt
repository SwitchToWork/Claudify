package com.switchtowork.claudify.ui.screens.update

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import com.switchtowork.claudify.BuildConfig
import com.switchtowork.claudify.data.update.AppRelease
import com.switchtowork.claudify.data.update.ReleaseNote
import com.switchtowork.claudify.data.update.UpdateInstaller
import com.switchtowork.claudify.data.update.parseReleaseNotes
import com.switchtowork.claudify.di.AppGraph
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.components.formatDay
import com.switchtowork.claudify.ui.graphViewModel
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebblePrimaryButton
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch

data class UpdateUiState(
    val loading: Boolean = true,
    val release: AppRelease? = null,
    val notes: ReleaseNote? = null,
    val currentNotes: ReleaseNote? = null,
    val error: String? = null,
    val downloadId: Long? = null,
    val downloaded: Boolean = false,
    val canInstall: Boolean = true,
)

/** Checks Claudify's GitHub releases, downloads the APK with DownloadManager and hands it to the installer. */
class UpdateViewModel(
    private val graph: AppGraph,
    private val app: Context,
) : ViewModel() {
    private val repo = graph.updates
    private val installer = UpdateInstaller(app)
    private var receiver: BroadcastReceiver? = null

    var state by mutableStateOf(
        UpdateUiState(
            currentNotes = repo.changelog(BuildConfig.VERSION_NAME)?.let(::parseReleaseNotes),
            canInstall = installer.canInstall(),
        ),
    )
        private set

    init {
        registerDownloadReceiver()
        refresh()
    }

    private fun registerDownloadReceiver() {
        val r =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                    if (id != -1L && id == state.downloadId) {
                        state = state.copy(downloaded = true, canInstall = installer.canInstall())
                        tryInstallIfAllowed()
                    }
                }
            }
        receiver = r
        runCatching {
            ContextCompat.registerReceiver(app, r, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_EXPORTED)
        }
    }

    override fun onCleared() {
        receiver?.let { runCatching { app.unregisterReceiver(it) } }
        super.onCleared()
    }

    fun refresh() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching { repo.latest() }
                .onSuccess { latest ->
                    val newer = latest != null && isNewer(latest.version, BuildConfig.VERSION_NAME)
                    val available = if (newer) latest else null
                    state =
                        state.copy(
                            loading = false,
                            release = available,
                            notes = available?.let { parseReleaseNotes(it.notes).takeIf { note -> note.sections.isNotEmpty() } }
                                ?: state.currentNotes,
                            downloaded = available?.let { installer.apkFile(it.version) != null } ?: false,
                            canInstall = installer.canInstall(),
                        )
                }
                .onFailure { e ->
                    state = state.copy(loading = false, error = e.message ?: "Could not check for updates.")
                }
        }
    }

    fun primaryAction() {
        val release = state.release ?: return
        when {
            state.downloaded -> install()
            state.downloadId != null -> Unit // still downloading
            else -> download()
        }
    }

    private fun download() {
        val release = state.release ?: return
        if (!installer.canInstall()) {
            openPermission()
            return
        }
        val id = installer.enqueue(release)
        if (id == null) {
            state = state.copy(error = "This release has no APK attached — open it on GitHub instead.")
            return
        }
        state = state.copy(downloadId = id, error = null)
    }

    private fun install() {
        val release = state.release ?: return
        if (!installer.canInstall()) {
            openPermission()
            return
        }
        if (!installer.install(release.version)) {
            state = state.copy(downloaded = false, downloadId = null, error = "The update file is not on the phone any more — download it again.")
        }
    }

    fun openPermission() {
        runCatching { app.startActivity(installer.permissionIntent()) }
    }

    /** Back from system settings: the permission may have been granted while the page was in the background. */
    fun onResume() {
        val allowed = installer.canInstall()
        state = state.copy(canInstall = allowed)
        if (allowed) tryInstallIfAllowed()
    }

    private fun tryInstallIfAllowed() {
        val release = state.release ?: return
        if (state.downloaded && installer.canInstall()) installer.install(release.version)
    }

    private fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.removePrefix("v").substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}

/** The Update page: what's new in the release GitHub offers, with a Download pill that installs it. */
@Composable
fun UpdateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val vm = graphViewModel { UpdateViewModel(it, context.applicationContext) }
    val state = vm.state
    val pal = pebble
    val release = state.release

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(
                title = "Update",
                eyebrow = "Settings",
                onBack = onBack,
                actions = {
                    PebbleRoundButton(
                        icon = PebblifyIcons.Refresh,
                        description = "Check again",
                        onClick = vm::refresh,
                        size = 40.dp,
                        iconSize = 18.dp,
                    )
                },
            )

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PebbleDim.gutter),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(pal.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (release != null) PebblifyIcons.Download else PebblifyIcons.CheckCircle,
                            null,
                            tint = pal.onAccent,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text =
                            when {
                                state.loading -> "Checking for updates…"
                                release != null -> "Update available"
                                else -> "You're up to date"
                            },
                        style = PebbleType.title,
                        color = pal.ink,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text =
                            if (release != null) {
                                "Claudify ${release.version} is ready to install."
                            } else {
                                "Claudify ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) is the latest build."
                            },
                        style = PebbleType.body,
                        color = pal.muted,
                        textAlign = TextAlign.Center,
                    )
                }

                if (release != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        FactChip("${BuildConfig.VERSION_NAME} → ${release.version}")
                        release.apkSize?.let { FactChip(sizeLabel(it)) }
                        release.publishedAt?.let { FactChip(formatDay(it)) }
                    }
                }

                if (state.error != null) {
                    Column(Modifier.padding(vertical = 8.dp)) { ErrorLine(state.error) }
                }

                val note = state.notes
                if (note != null && note.sections.isNotEmpty()) {
                    Text(
                        text = if (release != null) "What's new in ${release.version}" else "What's new in ${BuildConfig.VERSION_NAME}",
                        style = PebbleType.section,
                        color = pal.muted,
                        modifier = Modifier.padding(start = 4.dp, top = 12.dp),
                    )
                    ReleaseNotesList(note)
                }

                Spacer(Modifier.height(20.dp))
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = PebbleDim.gutter, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (release != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PebblePill(text = "Not now", onClick = onBack)
                        PebblePrimaryButton(
                            text =
                                when {
                                    !state.canInstall -> "Allow installs"
                                    state.downloaded -> "Install ${release.version}"
                                    state.downloadId != null -> "Downloading…"
                                    else -> "Download ${release.version}"
                                },
                            onClick = vm::primaryAction,
                            enabled = state.downloadId == null || state.downloaded || !state.canInstall,
                            icon = if (state.downloaded) PebblifyIcons.CheckCircle else PebblifyIcons.Download,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    PebblePrimaryButton(
                        text = if (state.loading) "Checking…" else "Check again",
                        onClick = vm::refresh,
                        enabled = !state.loading,
                        icon = PebblifyIcons.Refresh,
                    )
                }
            }
        }
    }
}

@Composable
private fun FactChip(text: String) {
    val pal = pebble
    Text(
        text = text,
        style = PebbleType.caption,
        color = pal.accentDeep,
        modifier =
            Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(pal.soft)
                .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

private fun sizeLabel(bytes: Long): String =
    when {
        bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
