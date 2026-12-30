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
import com.switchtowork.claudify.MainActivity
import com.switchtowork.claudify.R
import com.switchtowork.claudify.data.settings.SettingsStore

/**
 * The live notification that follows a reply while it streams: the step Claude is on and the
 * thinking text, kept where the phone shows live activity — Android 16 Live Updates (Pixel and
 * stock Android), Samsung's Now Bar (One UI 8.5+), OPPO / OnePlus / realme Live Alerts (ColorOS
 * and OxygenOS 16), Xiaomi's HyperIsland (HyperOS 3) and vivo's OriginOS island.
 *
 * It is a plain NotificationCompat notification, no new dependency: the Live Updates contract is
 * a set of extras and flags —
 *  - ongoing, a content title, a standard style (BigTextStyle) and no custom view;
 *  - the promotion request in the `android.requestPromotedOngoing` extra;
 *  - the status-bar chip text in the `android.shortCriticalText` extra;
 *  - the sub text (what ColorOS's Live Alerts card reads) and the big text (what everything else
 *    expands to);
 *  - and, on Samsung only, the Now Bar automation extra that admits the post to One UI's own
 *    pipeline, which otherwise ignores a plain promoted notification.
 *
 * The channel must not be IMPORTANCE_MIN, so it is IMPORTANCE_LOW: no sound, no heads-up.
 */
class LiveActivityNotifier(private val context: Context, private val settings: SettingsStore) {
    private val channelId = "claudify_live"
    private val notificationId = 4101
    private val handler = Handler(Looper.getMainLooper())
    private val postRunnable = Runnable { postNow() }

    private var active = false
    private var chatTitle = ""
    private var step = "Thinking…"
    private var thinking: String? = null
    private var lastPost = 0L

    private val isSamsung: Boolean = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    /** A reply has started: put the live notification up straight away. */
    fun start(title: String?) {
        if (!settings.liveNotificationEnabled) return
        active = true
        chatTitle = title?.trim().orEmpty().takeIf { it.isNotEmpty() && it != "New chat" }.orEmpty()
        step = "Thinking…"
        thinking = null
        handler.removeCallbacks(postRunnable)
        postNow()
    }

    /** A step changed or more thinking arrived; posts at most a few times a second. */
    fun update(activity: String?, thinkingText: String?) {
        if (!active) return
        val newStep = activity?.takeIf { it.isNotBlank() } ?: "Working…"
        val newThinking = thinkingText?.trim()?.takeIf { it.isNotEmpty() }
        if (newStep == step && newThinking == thinking) return
        step = newStep
        thinking = newThinking
        schedule()
    }

    /** The reply is over (or was stopped): take the live notification down. */
    fun stop() {
        handler.removeCallbacks(postRunnable)
        if (!active) return
        active = false
        runCatching { NotificationManagerCompat.from(context).cancel(notificationId) }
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
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail ?: step))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(tapIntent())
                .addExtras(extras(step))
        if (sub != null) builder.setSubText(sub)
        runCatching { manager.notify(notificationId, builder.build()) }
    }

    private fun extras(step: String): Bundle =
        Bundle().apply {
            // Android 16 Live Updates: ask the system to promote this ongoing notification.
            putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            // The chip beside the clock (kept short so it fits the 96dp chip).
            putString(EXTRA_SHORT_CRITICAL_TEXT, chipText(step))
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
        const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
        const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"
    }
}
