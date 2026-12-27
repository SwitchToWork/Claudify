package com.switchtowork.claudify.ui.components

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * Reads a reply aloud with Android's TextToSpeech — the play button under a Claude message.
 * Tapping the same message again stops it; starting another one stops the first.
 */
class Speaker(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false

    /** The message currently being read, by its uuid — Compose state so the button can show Stop. */
    var speakingId: String? by mutableStateOf(null)
        private set

    fun init() {
        if (tts != null) return
        tts =
            TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.getDefault()
                    tts?.setOnUtteranceProgressListener(
                        object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit

                            override fun onDone(utteranceId: String?) {
                                speakingId = null
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                speakingId = null
                            }
                        },
                    )
                    ready = true
                }
            }
    }

    fun speak(id: String, text: String) {
        val engine = tts ?: return
        if (!ready) return
        if (speakingId == id) {
            engine.stop()
            speakingId = null
            return
        }
        engine.stop()
        speakingId = id
        engine.speak(text.take(4000), TextToSpeech.QUEUE_FLUSH, null, id)
    }

    /** Stops whatever is being read, without shutting the engine down. */
    fun stop() {
        tts?.stop()
        speakingId = null
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
        speakingId = null
    }
}

@Composable
fun rememberSpeaker(): Speaker {
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    DisposableEffect(speaker) {
        speaker.init()
        onDispose { speaker.shutdown() }
    }
    return speaker
}
