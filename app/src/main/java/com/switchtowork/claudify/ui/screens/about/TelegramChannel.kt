package com.switchtowork.claudify.ui.screens.about

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebblePill
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** A Telegram channel or group, as Telegram's own preview page describes it. */
data class TelegramChannelInfo(
    val title: String,
    val photoUrl: String?,
    val members: String?,
)

const val TELEGRAM_CHANNEL = "MockUpToAlive"
const val TELEGRAM_CHANNEL_URL = "https://t.me/$TELEGRAM_CHANNEL"

/** The group that was here first, shown under the newer channel. */
const val TELEGRAM_GROUP = "WorkFluentlySupport"
const val TELEGRAM_GROUP_URL = "https://t.me/$TELEGRAM_GROUP"

private val telegramClient: OkHttpClient by lazy {
    OkHttpClient
        .Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
}

private val Title = Regex("""<meta property="og:title" content="([^"]+)"""")
private val Photo = Regex("""<meta property="og:image" content="([^"]+)"""")
private val Members = Regex("""tgme_page_extra">([^<]+)<""")

/** The last read per handle, so a card that scrolls back into view draws at once. */
object TelegramChannelCache {
    val byHandle = ConcurrentHashMap<String, TelegramChannelInfo>()
}

/**
 * Reads the channel's public preview page — Telegram has no open API for a channel's name,
 * picture and member count, so the page a browser gets is the source. Null on failure; the card
 * then falls back to the handle, which needs no network.
 */
suspend fun fetchTelegramChannel(handle: String): TelegramChannelInfo? =
    withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url("https://t.me/$handle").header("Accept-Language", "en").build()
            telegramClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val html = response.body?.string().orEmpty()
                val title = Title.find(html)?.groupValues?.get(1)?.trim() ?: return@use null
                TelegramChannelInfo(
                    title = title,
                    photoUrl = Photo.find(html)?.groupValues?.get(1),
                    members = Members.find(html)?.groupValues?.get(1)?.trim(),
                )
            }
        }.getOrNull()
    }

private val imageClient: OkHttpClient by lazy {
    OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
}

/** Loads a small remote picture (a Telegram avatar) into an ImageBitmap; null until it arrives. */
@Composable
fun rememberRemoteBitmap(url: String?): ImageBitmap? {
    val bitmap by
        produceState<ImageBitmap?>(initialValue = null, url) {
            if (url.isNullOrBlank()) {
                value = null
                return@produceState
            }
            value =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val request = Request.Builder().url(url).build()
                        val bytes = imageClient.newCall(request).execute().use { it.body?.bytes() }
                        bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                    }.getOrNull()
                }
        }
    return bitmap
}

/**
 * The support channel card: its own picture, name and member count, and a Join button.
 * The count comes from Telegram's preview page; until it loads the handle is shown.
 */
@Composable
fun TelegramChannelCard(handle: String, onJoin: () -> Unit) {
    val pal = pebble
    val channel by
        produceState<TelegramChannelInfo?>(initialValue = TelegramChannelCache.byHandle[handle], handle) {
            val fresh = fetchTelegramChannel(handle)
            if (fresh != null) TelegramChannelCache.byHandle[handle] = fresh
            value = fresh ?: TelegramChannelCache.byHandle[handle]
        }
    val photo = rememberRemoteBitmap(channel?.photoUrl)

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(PebbleDim.card))
                .background(pal.card)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(52.dp).clip(CircleShape).background(pal.soft),
            contentAlignment = Alignment.Center,
        ) {
            if (photo != null) {
                Image(
                    bitmap = photo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(52.dp).clip(CircleShape),
                )
            } else {
                Icon(
                    imageVector = PebblifyIcons.ChatBubble,
                    contentDescription = null,
                    tint = pal.accentDeep,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = channel?.title ?: "Telegram",
                style = PebbleType.row,
                color = pal.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                // Telegram's own wording ("1 234 members") is shown as it arrives.
                text = channel?.members ?: "@$handle",
                style = PebbleType.caption,
                color = pal.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PebblePill(text = "Join", selected = true, onClick = onJoin)
    }
}
