package com.skypilot.agent.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class TtsHelper(context: Context) {

    private var tts: TextToSpeech? = null
    @Volatile
    private var ready = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.setSpeechRate(1.08f)
            }
        }
    }

    fun speak(text: String, localeTag: String = "en-US") {
        if (!ready || text.isBlank()) return
        val hasBengali = text.any { it in '\u0980'..'\u09FF' }
        val locale = if (hasBengali) Locale("bn", "BD") else Locale.forLanguageTag(localeTag)
        runCatching {
            tts?.language = locale
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "skypilot_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun release() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ready = false
    }
}
