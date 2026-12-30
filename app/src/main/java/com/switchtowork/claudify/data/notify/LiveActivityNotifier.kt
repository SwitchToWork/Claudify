package com.switchtowork.claudify.data.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.switchtowork.claudify.MainActivity
import com.switchtowork.claudify.R
import com.switchtowork.claudify.data.settings.SettingsStore

/**
 * The live notification that follows a reply: the step Claude is on and the thinking text, kept
 * where the phone shows live activity —
 *
 *  - Android 16+ Live Updates (Pixel and stock Android 16/17): promoted ongoing notification,
 *    status-bar chip, lock screen card;
 *  - Samsung One UI 8.5/9 (Android 16/17): the Now Bar — also carries the Now Bar automation
 *    extras, and the app should be allowed in Developer options → "Live notifications for all
 *    apps" (One UI only shows third-party live notifications once that is on);
 *  - OPPO / OnePlus / realme ColorOS 16/17, OxygenOS 16/17: Live Alerts — which only promote a
 *    notification that carries a ProgressStyle, so on API 36+ the rich progress style is used
 *    (segment bar + tracker icon), with the thinking line in the sub text;
 *  - Xiaomi HyperOS 3: HyperIsland (reads the short critical text);
 *  - vivo OriginOS, Honor MagicOS: whatever their island supports.
 *
 * On every older Android (API 26-35) the same notification is a plain ongoing notification with
 * an indeterminate progress bar and the big-text detail — a live progress notification there is
 * just that. No OEM code is needed for that path.
 */
class LiveActivityNotifier(private val context: Context, private val settings: SettingsStore) {
    private val channelId = "claudify_live"
    private val notificationId = 4101
    private val handler = Handler(Looper.getMainLooper())
    private val postRunnable = Runnable { postNow() }

    private var active = false
    private var ready = false
    private var chatTitle = ""
    private var step = "Thinking…"
    private var thinking: String? = null
    private var startedAt = 0L
    private var lastPost = 0L

    private val isSamsung: Boolean = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    /** A reply has started: put the live notification up straight away. */
    fun start(title: String?) {
        if (!settings.liveNotificationEnabled) return
        active = true
        ready = false
        chatTitle = title?.trim().orEmpty().takeIf { it.isNotEmpty() && it != "New chat" }.orEmpty()
        step = "Thinking…"
        thinking = null
        startedAt = System.currentTimeMillis()
        handler.removeCallbacks(postRunnable)
        postNow()
    }

    /** A step changed or more thinking arrived; posts at most a few times a second. */
    fun update(activity: String?, thinkingText: String?) {
        if (!active || ready) return
        val newStep = activity?.takeIf { it.isNotBlank() } ?: "Working…"
        val newThinking = thinkingText?.trim()?.takeIf { it.isNotEmpty() }
        if (newStep == step && newThinking == thinking) return
        step = newStep
        thinking = newThinking
        schedule()
    }

    /**
     * The reply is over. The notification stays up as "Reply ready" — that is the state that is
     * actually visible in the Now Bar / status chip when the app is in the background — and it is
     * taken down when the chat is opened or after 15 minutes.
     */
    fun finish(stopped: Boolean = false) {
        if (!active) return
        ready = true
        step = if (stopped) "Stopped" else "Reply ready"
        handler.removeCallbacks(postRunnable)
        postNow()
    }

    /** The chat is on screen (or the setting was turned off): take the live notification down. */
    fun stop() {
        handler.removeCallbacks(postRunnable)
        if (!active) return
        active = false
        ready = false
        runCatching { NotificationManagerCompat.from(context).cancel(notificationId) }
    }

    /** A short demo so the user can check their phone's live surface without waiting on a reply. */
    fun test() {
        stop()
        if (!settings.liveNotificationEnabled) return
        start("Live notification test")
        handler.postDelayed(
            {
                update("Searching the web…", "Looking through the latest results to answer the question.")
            },
            1800,
        )
        handler.postDelayed(
            {
                update("Reading a file…", "Opening the report and pulling out the numbers that matter.\nThe thinking text streams here as it arrives.")
            },
            3600,
        )
        handler.postDelayed({ finish() }, 5600)
        handler.postDelayed({ stop() }, 20_000)
    }

    // ── File downloads ──────────────────────────────────────────────────────

    private val downloadId = 4102
    private var dlActive = false
    private var dlReady = false
    private var dlCount = 1
    private var dlProgress = 0
    private var dlStatus = ""

    /** A file download started (one file, or the first of several). */
    fun downloadStart(name: String, total: Int = 1) {
        if (!settings.liveNotificationEnabled) return
        dlActive = true
        dlReady = false
        dlCount = total.coerceAtLeast(1)
        dlProgress = 0
        dlStatus = if (dlCount > 1) "Downloading 1 of $dlCount · $name" else "Downloading $name…"
        postDownload()
    }

    /** The next file of a multi-file download is starting. */
    fun downloadProgress(done: Int, total: Int, name: String) {
        if (!dlActive || dlReady) return
        dlCount = total.coerceAtLeast(1)
        dlProgress = ((done.toFloat() / dlCount) * 100).toInt().coerceIn(0, 99)
        dlStatus =
            if (dlCount > 1) {
                "Downloading ${(done + 1).coerceAtMost(dlCount)} of $dlCount · $name"
            } else {
                "Downloading $name…"
            }
        postDownload()
    }

    /** Saved: the notification says where, and the system takes it down a minute later. */
    fun downloadDone(where: String, count: Int = 1) {
        if (!settings.liveNotificationEnabled) return
        dlActive = true
        dlReady = true
        dlCount = count.coerceAtLeast(1)
        dlProgress = 100
        dlStatus = if (count > 1) "$count files saved to $where" else "Saved to $where"
        postDownload()
    }

    fun downloadFailed(message: String) {
        if (!settings.liveNotificationEnabled) return
        dlActive = true
        dlReady = true
        dlStatus = message
        postDownload()
    }

    fun cancelDownloads() {
        dlActive = false
        dlReady = false
        runCatching { NotificationManagerCompat.from(context).cancel(downloadId) }
    }

    private fun postDownload() {
        if (!dlActive) return
        if (!settings.liveNotificationEnabled) {
            cancelDownloads()
            return
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        ensureChannel()

        val title = if (dlCount > 1 && !dlReady) "Claudify · $dlCount files" else "Claudify · download"
        val builder =
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(dlStatus)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setContentIntent(tapIntent())
                .setRequestPromotedOngoing(true)
                .setShortCriticalText(if (dlReady) "Saved" else "${dlProgress}%")
                .addExtras(extras())
        if (Build.VERSION.SDK_INT >= 36) {
            builder.setStyle(
                NotificationCompat.ProgressStyle()
                    .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(100).setColor(ACCENT)))
                    .setProgressTrackerIcon(IconCompat.createWithResource(context, R.drawable.ic_launcher_foreground))
                    .setProgress(if (dlReady) 100 else dlProgress.coerceAtLeast(4)),
            )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(dlStatus))
            if (!dlReady) builder.setProgress(100, dlProgress, false)
        }
        if (dlReady) builder.setTimeoutAfter(DOWNLOAD_DONE_TIMEOUT_MS)
        runCatching { manager.notify(downloadId, builder.build()) }
    }

    private fun schedule() {
        // The stream sends many deltas a second; one post per 400 ms is plenty for a notification.
        handler.removeCallbacks(postRunnable)
        val wait = 400 - (System.currentTimeMillis() - lastPost)
        if (wait <= 0) postNow() else handler.postDelayed(postRunnable, wait)
    }

    private fun postNow() {
        if (!active) return
        if (!settings.liveNotificationEnabled) {
            stop()
            return
        }
        lastPost = System.currentTimeMillis()
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        ensureChannel()

        val title = if (chatTitle.isBlank()) "Claudify" else "Claudify · $chatTitle"
        val detail = thinking?.let(::tail)
        val sub = detail?.let(::subLine)
        val builder =
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(step)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(tapIntent())
                // Android 16 Live Updates: ask the system to promote this ongoing notification, and
                // give the status-bar chip its short text (ColorOS's capsule reads only this).
                .setRequestPromotedOngoing(true)
                .setShortCriticalText(chipText(step))
                .addExtras(extras())
        if (sub != null) builder.setSubText(sub)

        if (Build.VERSION.SDK_INT >= 36) {
            // Rich style: ColorOS / OxygenOS only promote a notification that carries a
            // ProgressStyle, and it is what draws the segment bar there.
            val style =
                NotificationCompat.ProgressStyle()
                    .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(100).setColor(ACCENT)))
                    .setProgressTrackerIcon(IconCompat.createWithResource(context, R.drawable.ic_launcher_foreground))
                    .setProgress(if (ready) 100 else progressPercent())
            builder.setStyle(style)
        } else {
            // Before Android 16: an ordinary ongoing notification — big text when expanded, an
            // indeterminate progress bar while Claude works.
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(detail ?: step))
            if (!ready) builder.setProgress(0, 0, true)
        }

        if (ready) builder.setTimeoutAfter(READY_TIMEOUT_MS)
        runCatching { manager.notify(notificationId, builder.build()) }
    }

    /** A bar that fills as the reply goes on, capped so it never looks finished before it is. */
    private fun progressPercent(): Int {
        val seconds = ((System.currentTimeMillis() - startedAt) / 1000).coerceAtLeast(0)
        return (seconds * 5).toInt().coerceIn(4, 95)
    }

    private fun extras(): Bundle =
        Bundle().apply {
            if (isSamsung) {
                // One UI's Now Bar runs its own pipeline and ignores a plain promoted post; this
                // pair is what admits it (inert below One UI 8.5, where nothing promotes).
                putBoolean("android.ongoingActivityNoti.automation", true)
                putString("android.ongoingActivityNoti.automationPackage", context.packageName)
            }
        }

    private fun chipText(step: String): String =
        when {
            step.startsWith("Thinking") -> "Think"
            step.startsWith("Searching") -> "Search"
            step.startsWith("Running") -> "Run"
            step.startsWith("Reading") -> "Read"
            step.startsWith("Editing") -> "Edit"
            step.startsWith("Sharing") -> "Share"
            step.startsWith("Building") -> "Build"
            step.startsWith("Using") -> "Use"
            step.startsWith("Reply") -> "Done"
            step.startsWith("Stopped") -> "Stop"
            else -> "…"
        }

    private fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(channelId) != null) return
        val channel =
            NotificationChannel(channelId, "Live activity", NotificationManager.IMPORTANCE_LOW).apply {
                description = "What Claude is doing while it answers — the step and the thinking."
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
        manager.createNotificationChannel(channel)
    }

    private fun tapIntent(): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** The last lines of the thinking text, what the expanded notification shows. */
    private fun tail(text: String): String {
        val lines = text.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }.takeLast(5)
        val joined = lines.joinToString("\n")
        return if (joined.length <= 320) joined else "…" + joined.takeLast(320)
    }

    /** One line for the sub text — the slot ColorOS's Live Alerts card reads. */
    private fun subLine(text: String): String {
        val line = text.trim().lines().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        return if (line.length <= 90) line else line.take(89) + "…"
    }

    private companion object {
        /** The reply-ready state lingers this long, then the system takes it down by itself. */
        const val READY_TIMEOUT_MS = 15 * 60 * 1000L
        /** The "Saved" download state lingers a minute. */
        const val DOWNLOAD_DONE_TIMEOUT_MS = 60 * 1000L
        /** Pebble sage — the segment bar's colour on ColorOS and elsewhere. */
        val ACCENT = 0xFF7C9A6B.toInt()
    }
}
