package com.switchtowork.claudify.ui.screens.signin

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.switchtowork.claudify.ui.LocalAppGraph
import com.switchtowork.claudify.ui.components.ErrorLine
import com.switchtowork.claudify.ui.pebble.PebbleCard
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebblePage
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebblePrimaryButton
import com.switchtowork.claudify.ui.pebble.PebbleTopBar
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.launch

private const val LOGIN_URL = "https://claude.ai/login"

private fun isClaudeUrl(url: String?): Boolean {
    val host = url?.let { runCatching { Uri.parse(it).host?.lowercase() }.getOrNull() } ?: return false
    return host == "claude.ai" || host.endsWith(".claude.ai")
}

/**
 * Collects the claude.ai cookies the WebView is holding, deduplicated by name.
 *
 * Only claude.ai origins are read: Google or Cloudflare cookies from the sign-in hops would be
 * noise in the Cookie header. [CookieManager.flush] makes sure the jar on disk matches memory.
 */
private fun collectClaudeCookies(currentUrl: String?): String {
    val jar = CookieManager.getInstance()
    jar.flush()
    val origins =
        buildList {
            if (isClaudeUrl(currentUrl)) add(currentUrl!!)
            add("https://claude.ai")
            add("https://claude.ai/")
        }.distinct()
    val merged = LinkedHashMap<String, String>()
    for (origin in origins) {
        val raw = jar.getCookie(origin) ?: continue
        for (part in raw.split(';')) {
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq <= 0) continue
            val name = trimmed.substring(0, eq).trim()
            val value = trimmed.substring(eq + 1).trim()
            if (name.isNotEmpty() && name !in merged) {
                merged[name] = value
            }
        }
    }
    return merged.entries.joinToString("; ") { (k, v) -> "$k=$v" }
}

/**
 * claude.ai's own sign-in page, inside the app.
 *
 * The WebView is the real claude.ai login, so passwords, passkeys, magic links and 2FA all work
 * exactly as they do in a browser. When the page comes back to claude.ai with a session, the
 * session cookie is read out of the WebView's cookie jar and offered — nothing is saved until
 * "Use this session" is pressed, so a login that is still waiting on a verification step is never
 * imported half-done.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebLoginScreen(
    onBack: () -> Unit,
    onSignedIn: () -> Unit,
    /**
     * True when adding another account. The WebView's cookie jar still holds the account that is
     * already signed in, so claude.ai would just open that account's home page; the jar and the
     * page storage are wiped first so the login form appears and a different account can sign in.
     * (The accounts already connected are unaffected — the app sends their saved cookie strings.)
     */
    freshSession: Boolean = false,
) {
    val graph = LocalAppGraph.current
    val pal = pebble
    val scope = rememberCoroutineScope()

    var webView by remember { mutableStateOf<WebView?>(null) }
    var captured by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun captureNow(manual: Boolean) {
        val view = webView ?: return
        val cookie = collectClaudeCookies(view.url)
        if (!cookie.contains("sessionKey=")) {
            if (manual) error = "Not signed in yet. Finish signing in to claude.ai, then tap the button again."
            return
        }
        error = null
        captured = cookie
    }

    fun useSession(cookie: String) {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            runCatching { graph.signInWithCookie(cookie) }
                .onSuccess {
                    busy = false
                    onSignedIn()
                }
                .onFailure { e ->
                    busy = false
                    error = e.message ?: "Claude did not accept that session. Try signing in again."
                    captured = null
                }
        }
    }

    PebblePage {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PebbleTopBar(title = "Sign in to Claude", eyebrow = "claude.ai", onBack = onBack)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = PebbleDim.gutter)
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(PebbleDim.card))
                    .background(Color.White),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.builtInZoomControls = false
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient =
                                object : WebViewClient() {
                                    override fun onPageFinished(view: WebView, url: String) {
                                        if (!isClaudeUrl(url)) return
                                        val cookie = collectClaudeCookies(url)
                                        if (cookie.contains("sessionKey=") && captured == null) {
                                            captured = cookie
                                        }
                                    }
                                }
                            webChromeClient = WebChromeClient()
                            webView = this
                            if (freshSession) {
                                val cookies = CookieManager.getInstance()
                                WebStorage.getInstance().deleteAllData()
                                clearCache(true)
                                clearHistory()
                                cookies.removeAllCookies {
                                    cookies.flush()
                                    loadUrl(LOGIN_URL)
                                }
                            } else {
                                loadUrl(LOGIN_URL)
                            }
                        }
                    },
                )
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = PebbleDim.gutter)
                    .padding(bottom = 12.dp),
            ) {
                if (error != null) {
                    ErrorLine(error ?: "")
                    Spacer(Modifier.height(10.dp))
                }
                val cookie = captured
                if (cookie == null) {
                    PebblePrimaryButton(
                        text = "I've signed in — use this session",
                        enabled = !busy,
                        onClick = { captureNow(manual = true) },
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Sign in above with your Claude account. Once claude.ai opens, Claudify picks the session up by itself.",
                        style = PebbleType.caption,
                        color = pal.muted,
                    )
                } else {
                    PebbleCard {
                        Column(Modifier.padding(PebbleDim.cardPad)) {
                            Text("Signed in to claude.ai", style = PebbleType.row, color = pal.ink)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Claudify found your session cookie. Use it to connect this account?",
                                style = PebbleType.body,
                                color = pal.muted,
                            )
                            Spacer(Modifier.height(14.dp))
                            Row {
                                PebblePrimaryButton(
                                    text = if (busy) "Connecting…" else "Use this session",
                                    enabled = !busy,
                                    onClick = { useSession(cookie) },
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(10.dp))
                                PebblePill(
                                    text = "Not yet",
                                    onClick = {
                                        captured = null
                                        captureNow(manual = false)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
