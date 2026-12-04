package com.ultron.app.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Push-to-talk speech recognition. Only starts when you tap the mic.
 *
 * Privacy:
 * - Default: Android's ON-DEVICE recognizer (audio stays on the phone).
 * - Only if you switch on "online speech" in Settings: the normal recognizer, which may send audio to Google.
 * Must be used from the main thread.
 */
class SpeechInput(private val context: Context, private val listener: Listener) {
    interface Listener {
        fun onListening()
        fun onLevel(level: Float)
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onError(message: String, code: Int)
    }

    private var recognizer: SpeechRecognizer? = null

    fun onDeviceAvailable(): Boolean =
        Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    fun start(languageTag: String, allowOnline: Boolean) {
        stop()
        val rec = when {
            !allowOnline && onDeviceAvailable() -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            !allowOnline -> {
                listener.onError(
                    "On-device speech recognition isn't available on this phone. You can allow Google " +
                        "online recognition in Settings → Voice (your voice would then be sent to Google).", -1,
                )
                return
            }
            SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
            else -> {
                listener.onError("No speech recognition service is installed on this phone.", -1)
                return
            }
        }
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = listener.onListening()
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) = listener.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                stop()
                listener.onError(describe(error, languageTag), error)
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                stop()
                if (text.isBlank()) listener.onError("I didn't catch that. Try again?", SpeechRecognizer.ERROR_NO_MATCH)
                else listener.onFinal(text)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.let { if (it.isNotBlank()) listener.onPartial(it) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !allowOnline)
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            stop()
            listener.onError("Couldn't start listening: ${e.message ?: "unknown error"}", -1)
        }
    }

    /** Asks the system to download the on-device model for a language (Android 13+). */
    fun downloadOnDeviceModel(languageTag: String): String {
        if (Build.VERSION.SDK_INT < 33 || !onDeviceAvailable()) return "On-device recognition isn't available on this phone."
        return try {
            val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            rec.triggerModelDownload(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag),
            )
            rec.destroy()
            "Asked Android to download the $languageTag speech model. Run Voice check again in a few minutes."
        } catch (e: Exception) {
            "Couldn't request the download: ${e.message ?: "unknown error"}"
        }
    }

    fun stop() {
        recognizer?.let {
            it.cancel()
            it.destroy()
        }
        recognizer = null
    }

    private fun describe(error: Int, lang: String): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that. Try again?"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't hear anything. Tap the mic and speak."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition needs the internet for this language right now."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
            "Speech recognition for $lang isn't supported on this phone."
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "The $lang speech model isn't installed. Try Settings → Voice → Download speech model."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The speech service is busy. Try again in a moment."
        SpeechRecognizer.ERROR_AUDIO -> "The microphone couldn't record audio."
        else -> "Speech recognition error (code $error)."
    }
}
