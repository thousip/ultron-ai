package com.ultron.app.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Spoken replies with Android TextToSpeech.
 * Uses only voices that work WITHOUT internet, so the text never leaves the phone.
 * [onSpeaking] is called (possibly from a background thread) when speech starts and stops.
 */
class SpeechOutput(context: Context, private val onSpeaking: (Boolean) -> Unit) {
    private var ready = false
    private var initStatus: Int? = null
    private var counter = 0

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        initStatus = status
        ready = status == TextToSpeech.SUCCESS
        if (ready) setupListener()
    }

    private fun setupListener() {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = onSpeaking(true)
            override fun onDone(utteranceId: String?) = onSpeaking(false)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = onSpeaking(false)
            override fun onError(utteranceId: String?, errorCode: Int) = onSpeaking(false)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = onSpeaking(false)
        })
    }

    /** Speaks [text]. Returns null on success, or the exact reason it couldn't speak. */
    fun speak(text: String, telugu: Boolean): String? {
        if (!ready) return if (initStatus == null) "Voice output is still starting." else "Voice output isn't available on this phone."
        val locale = Locale.forLanguageTag(if (telugu) "te-IN" else "en-IN")
        val local = tts.voices.orEmpty()
            .filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
            .sortedWith(compareByDescending<android.speech.tts.Voice> { it.locale.country == locale.country }.thenByDescending { it.quality })
            .firstOrNull()
        if (local != null) {
            tts.voice = local
        } else if (telugu) {
            return "No offline Telugu voice is installed. Install one in Android Settings → Text-to-speech."
        } else {
            val r = tts.setLanguage(Locale.US)
            if (r < TextToSpeech.LANG_AVAILABLE) return "No offline English voice is installed."
        }
        val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ultron-${counter++}")
        return if (result == TextToSpeech.SUCCESS) null else "Couldn't speak (error $result)."
    }

    fun stop() {
        if (ready) tts.stop()
        onSpeaking(false)
    }

    /** Facts about this phone's voices, for the Voice check screen. */
    fun report(): List<String> {
        if (!ready) return listOf("Text-to-speech: not ready (status ${initStatus ?: "starting"})")
        val voices = tts.voices.orEmpty()
        fun line(tag: String, name: String): String {
            val lang = Locale.forLanguageTag(tag).language
            val all = voices.filter { it.locale.language == lang }
            val offline = all.count { !it.isNetworkConnectionRequired }
            val status = when (tts.isLanguageAvailable(Locale.forLanguageTag(tag))) {
                TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE, TextToSpeech.LANG_COUNTRY_AVAILABLE, TextToSpeech.LANG_AVAILABLE -> "supported"
                TextToSpeech.LANG_MISSING_DATA -> "voice data missing"
                else -> "not supported"
            }
            return "Speech output $name: $status · $offline offline voice(s), ${all.size - offline} online-only"
        }
        return listOf(
            "Speech output engine: ${tts.defaultEngine ?: "unknown"}",
            line("en-IN", "English"),
            line("te-IN", "Telugu"),
        )
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}
