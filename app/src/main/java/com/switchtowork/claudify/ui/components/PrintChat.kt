package com.switchtowork.claudify.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Sends a chat transcript to Android's print dialog.
 *
 * The transcript is laid out as a small HTML document in an off-screen WebView, and the WebView's
 * own print adapter does the pagination — the same path Chrome uses, so long chats split cleanly.
 */
@SuppressLint("SetJavaScriptEnabled")
fun printChat(context: Context, title: String, transcript: String) {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val jobName = title.ifBlank { "Claudify chat" }
    val webView = WebView(context)
    webView.settings.javaScriptEnabled = false
    webView.webViewClient =
        object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                val adapter = view.createPrintDocumentAdapter(jobName)
                printManager.print(jobName, adapter, PrintAttributes.Builder().build())
            }
        }
    val html =
        """
        <html><head><meta name="viewport" content="width=device-width">
        <style>
        body{font-family:sans-serif;font-size:11pt;line-height:1.45;padding:14px;color:#111}
        h1{font-size:15pt;margin:0 0 12px}
        .body{white-space:pre-wrap;word-wrap:break-word}
        </style></head><body>
        <h1>${escapeHtml(jobName)}</h1>
        <div class="body">${escapeHtml(transcript)}</div>
        </body></html>
        """.trimIndent()
    webView.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
}

private fun escapeHtml(text: String): String =
    text.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
