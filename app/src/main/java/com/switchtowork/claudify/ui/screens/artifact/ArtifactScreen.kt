package com.switchtowork.claudify.ui.screens.artifact

import android.graphics.Color as AndroidColor
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.switchtowork.claudify.data.model.ArtifactPreview
import com.switchtowork.claudify.data.model.ArtifactStore
import com.switchtowork.claudify.data.model.MessageBlock
import com.switchtowork.claudify.ui.components.MarkdownText
import com.switchtowork.claudify.ui.components.extensionForArtifact
import com.switchtowork.claudify.ui.components.mimeForExtension
import com.switchtowork.claudify.ui.components.saveToDownloads
import com.switchtowork.claudify.ui.components.sanitizeFileName
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebbleEmpty
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebbleRoundButton
import com.switchtowork.claudify.ui.pebble.PebbleSegmented
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ArtifactScreen(id: String, onBack: () -> Unit) {
    val artifact = remember(id) { ArtifactStore.get(id) }
    val pal = pebble
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var savedNotice by remember { mutableStateOf<String?>(null) }
    val kind = artifact?.let { ArtifactStore.previewKind(it.type) } ?: ArtifactPreview.CODE

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(
                title = artifact?.title ?: "Artifact",
                eyebrow = artifact?.type?.substringBefore(';')?.substringAfterLast('/')?.uppercase() ?: "Artifact",
                onBack = onBack,
                actions = {
                    if (artifact != null) {
                        PebbleRoundButton(
                            icon = PebblifyIcons.ContentCopy,
                            description = "Copy source",
                            onClick = { clipboard.setText(AnnotatedString(artifact.content)) },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                        PebbleRoundButton(
                            icon = if (savedNotice != null) PebblifyIcons.CheckCircle else PebblifyIcons.Download,
                            description = "Download artifact",
                            onClick = {
                                val extension = extensionForArtifact(artifact.type)
                                val fileName = sanitizeFileName(artifact.title) + "." + extension
                                scope.launch {
                                    val where =
                                        withContext(Dispatchers.IO) {
                                            runCatching {
                                                saveToDownloads(
                                                    context.applicationContext,
                                                    fileName,
                                                    mimeForExtension(extension),
                                                    artifact.content.toByteArray(Charsets.UTF_8),
                                                )
                                            }.getOrNull()
                                        }
                                    savedNotice = where?.let { "Saved to $it" } ?: "Could not save the artifact."
                                }
                            },
                            size = 40.dp,
                            iconSize = 18.dp,
                        )
                    }
                },
            )

            if (artifact == null) {
                PebbleEmpty(
                    title = "Artifact not found",
                    message = "Artifacts live in the chat that produced them. Open it again from there.",
                    icon = PebblifyIcons.Code,
                )
            } else {
                if (kind != ArtifactPreview.CODE) {
                    PebbleSegmented(
                        options = listOf("Preview", "Code"),
                        selected = tab,
                        onSelect = { tab = it },
                        modifier = Modifier.padding(horizontal = PebbleDim.gutter),
                    )
                    Spacer(Modifier.height(10.dp))
                }
                savedNotice?.let { notice ->
                    Text(
                        notice,
                        style = PebbleType.caption,
                        color = pal.muted,
                        modifier = Modifier.padding(horizontal = PebbleDim.gutter).padding(bottom = 8.dp),
                    )
                }
                val showRendered = tab == 0
                when {
                    showRendered && kind == ArtifactPreview.MARKDOWN -> {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = PebbleDim.gutter, vertical = 4.dp),
                        ) {
                            MarkdownText(artifact.content)
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                    showRendered -> {
                        ArtifactWebView(
                            artifact = artifact,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = PebbleDim.gutter)
                                    .padding(bottom = 12.dp)
                                    .clip(RoundedCornerShape(PebbleDim.tile))
                                    .background(androidx.compose.ui.graphics.Color.White),
                        )
                    }
                    else -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = PebbleDim.gutter)
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(PebbleDim.tile))
                                .background(pal.panel),
                        ) {
                            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                Box(Modifier.horizontalScroll(rememberScrollState()).padding(14.dp)) {
                                    Text(
                                        artifact.content,
                                        style = PebbleType.body.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp),
                                        color = pal.ink,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtifactWebView(artifact: MessageBlock.Artifact, modifier: Modifier = Modifier) {
    val kind = ArtifactStore.previewKind(artifact.type)
    val html =
        when (kind) {
            ArtifactPreview.SVG ->
                """
                <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                <style>html,body{margin:0;height:100%;background:#fff;display:flex;align-items:center;justify-content:center}
                svg{max-width:96vw;max-height:96vh}</style></head><body>${artifact.content}</body></html>
                """.trimIndent()
            else -> artifact.content
        }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                setBackgroundColor(AndroidColor.WHITE)
                webViewClient =
                    object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            view.scrollTo(0, 0)
                        }
                    }
                webChromeClient = WebChromeClient()
            }
        },
        update = { web ->
            if (web.tag != html) {
                web.tag = html
                web.loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null)
            }
        },
    )
}

private const val BASE_URL = "https://artifact.claudify.local/"
