package com.switchtowork.claudify.ui.components

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * One WebView setup for every in-app HTML preview (artifacts and web-page files):
 * a wide viewport laid out to the phone's width, zoom enabled, no file access, white behind the
 * page, and the page scrolled back to its top once it has finished loading.
 *
 * Without useWideViewPort + loadWithOverviewMode a page is laid out at a desktop-ish width and
 * scaled up, so it arrives zoomed in and clipped at the top — that was the web-page viewer bug.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPreview(
    html: String,
    modifier: Modifier = Modifier,
    baseUrl: String = "https://viewer.local/",
) {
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
                setBackgroundColor(android.graphics.Color.WHITE)
                webViewClient =
                    object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            // A page taller than the viewport can come up part-scrolled; show its top.
                            view.scrollTo(0, 0)
                        }
                    }
                webChromeClient = WebChromeClient()
            }
        },
        update = { web ->
            if (web.tag != html) {
                web.tag = html
                web.loadDataWithBaseURL(baseUrl, html, "text/html", "utf-8", null)
            }
        },
    )
}
