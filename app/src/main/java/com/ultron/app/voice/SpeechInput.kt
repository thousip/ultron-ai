package com.ultron.app.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.ModelDownloadListener
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.ultron.app.diag.DiagLog

/**
 * Push-to-talk speech recognition. Only starts when you tap the mic (or after the wake word).
 *
 * Privacy:
 * - Default: Android's ON-DEVICE recognizer (audio stays on the phone).
 * - Only if you switch on "online speech" in Settings: the normal recognizer, which may send audio to Google.
 * Must be used from the main thread.
 *
 * Stage 0 fixes (audit C1/C2): checks the language is really installed before listening, downloads models
 * with a progress listener (recognizer kept alive until Android reports the result), clear text for every error,
 * one automatic retry when the service was only busy, and every event goes to Settings → Diagnostics.
 */
class SpeechInput(private val context: Context, private val listener: Listener) {
    interface Listener {
        fun onListening()
        fun onLevel(level: Float)
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onError(message: String, code: Int)
        /** Progress or result of a model download / language check. */
        fun onStatus(message: String) {}
    }

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var downloader: SpeechRecognizer? = null
    private var retried = false
    /** Result of the on-device language check per language tag, for this app session. */
    private val support = mutableMapOf<String, LangSupport>()

    enum class LangSupport { INSTALLED, DOWNLOADING, NOT_DOWNLOADED, ONLINE_ONLY, UNSUPPORTED, UNKNOWN }

    fun onDeviceAvailable(): Boolean =
        Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    private fun label(tag: String) = if (tag.startsWith("te")) "Telugu" else "English"

    fun start(languageTag: String, allowOnline: Boolean) {
        stop()
        retried = false
        if (!allowOnline && onDeviceAvailable() && Build.VERSION.SDK_INT >= 33 && support[languageTag] == null) {
            // First time for this language: ask Android whether its model is really installed, then listen.
            checkSupport(languageTag) { s ->
                when (s) {
                    LangSupport.NOT_DOWNLOADED, LangSupport.DOWNLOADING, LangSupport.ONLINE_ONLY, LangSupport.UNSUPPORTED -> {
                        val msg = when (s) {
                            LangSupport.DOWNLOADING -> "The ${label(languageTag)} speech model is still downloading. Try again in a few minutes."
                            LangSupport.NOT_DOWNLOADED -> "The ${label(languageTag)} speech model isn't downloaded yet. Settings → Voice → Download speech model."
                            LangSupport.ONLINE_ONLY -> "${label(languageTag)} works only with online recognition on this phone. Allow it in Settings → Voice, or switch language."
                            else -> "This phone has no on-device ${label(languageTag)} recognition. Allow online recognition in Settings → Voice, or switch language."
                        }
                        support.remove(languageTag)   // check again next time (it may finish downloading)
                        listener.onError(msg, SpeechErrors.LANGUAGE_UNAVAILABLE)
                    }
                    else -> begin(languageTag, allowOnline)
                }
            }
            return
        }
        begin(languageTag, allowOnline)
    }

    private fun begin(languageTag: String, allowOnline: Boolean) {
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
        val mode = if (allowOnline) "online" else "on-device"
        DiagLog.add(DiagLog.Cat.VOICE, "Listen start: $languageTag, $mode")
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = listener.onListening()
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) = listener.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                DiagLog.add(DiagLog.Cat.VOICE, "Error $error ${SpeechErrors.name(error)} ($languageTag, $mode)")
                stop()
                if (SpeechErrors.retryable(error) && !retried) {
                    // The service was busy or just shutting down: one quiet retry.
                    retried = true
                    main.postDelayed({ begin(languageTag, allowOnline) }, 400)
                    return
                }
                if (error == SpeechErrors.LANGUAGE_UNAVAILABLE || error == SpeechErrors.LANGUAGE_NOT_SUPPORTED) support.remove(languageTag)
                listener.onError(SpeechErrors.describe(error, label(languageTag), allowOnline), error)
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                DiagLog.add(DiagLog.Cat.VOICE, if (text.isBlank()) "Result: empty" else "Result: ${text.length} characters")
                stop()
                if (text.isBlank()) listener.onError("I didn't catch that. Try again?", SpeechErrors.NO_MATCH)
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
            DiagLog.add(DiagLog.Cat.VOICE, "startListening failed: ${e.javaClass.simpleName}")
            stop()
            listener.onError("Couldn't start listening: ${e.message ?: "unknown error"}", -1)
        }
    }

    /** Asks Android whether [tag] is installed on-device (Android 13+). Calls [done] on the main thread. */
    fun checkSupport(tag: String, done: (LangSupport) -> Unit) {
        if (Build.VERSION.SDK_INT < 33 || !onDeviceAvailable()) { done(LangSupport.UNKNOWN); return }
        val rec = try { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) } catch (e: Exception) { done(LangSupport.UNKNOWN); return }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
        val lang = tag.take(2)
        var finished = false
        fun finish(s: LangSupport) {
            if (finished) return
            finished = true
            try { rec.destroy() } catch (_: Exception) {}
            if (s != LangSupport.UNKNOWN) support[tag] = s
            DiagLog.add(DiagLog.Cat.VOICE, "Language check $tag: $s")
            done(s)
        }
        try {
            rec.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(s: RecognitionSupport) = finish(
                    when {
                        s.installedOnDeviceLanguages.any { it.startsWith(lang) } -> LangSupport.INSTALLED
                        s.pendingOnDeviceLanguages.any { it.startsWith(lang) } -> LangSupport.DOWNLOADING
                        s.supportedOnDeviceLanguages.any { it.startsWith(lang) } -> LangSupport.NOT_DOWNLOADED
                        s.onlineLanguages.any { it.startsWith(lang) } -> LangSupport.ONLINE_ONLY
                        else -> LangSupport.UNSUPPORTED
                    },
                )
                override fun onError(error: Int) {
                    DiagLog.add(DiagLog.Cat.VOICE, "Language check error $error ${SpeechErrors.name(error)}")
                    finish(LangSupport.UNKNOWN)
                }
            })
            // Some services never answer: don't block listening for more than 3 s.
            main.postDelayed({ finish(LangSupport.UNKNOWN) }, 3000)
        } catch (e: Exception) {
            finish(LangSupport.UNKNOWN)
        }
    }

    /**
     * Asks Android to download the on-device model for a language. On Android 14+ progress and the final result
     * are reported through [Listener.onStatus]; the recognizer stays alive until Android answers (audit C1).
     */
    fun downloadOnDeviceModel(languageTag: String): String {
        if (Build.VERSION.SDK_INT < 33 || !onDeviceAvailable()) return "On-device recognition isn't available on this phone."
        val name = label(languageTag)
        return try {
            downloader?.destroy()
            val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            downloader = rec
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            support.remove(languageTag)
            DiagLog.add(DiagLog.Cat.VOICE, "Model download requested: $languageTag")
            if (Build.VERSION.SDK_INT >= 34) {
                rec.triggerModelDownload(intent, context.mainExecutor, object : ModelDownloadListener {
                    override fun onProgress(completedPercent: Int) = listener.onStatus("Downloading $name speech model… $completedPercent%")
                    override fun onSuccess() { done("$name speech model installed ✓", "success") }
                    override fun onScheduled() { done("Android scheduled the $name model download (it may wait for Wi-Fi). Run Voice check later.", "scheduled") }
                    override fun onError(error: Int) {
                        done("$name model download failed: ${SpeechErrors.describe(error, name, false)}", "error $error ${SpeechErrors.name(error)}")
                    }
                })
                "Asked Android to download the $name speech model…"
            } else {
                rec.triggerModelDownload(intent)
                // Android 13 gives no progress: keep the recognizer alive for a minute instead of destroying it at once.
                main.postDelayed({ if (downloader === rec) { rec.destroy(); downloader = null } }, 60_000)
                "Asked Android to download the $name speech model. Android 13 can't report progress: run Voice check in a few minutes."
            }
        } catch (e: Exception) {
            DiagLog.add(DiagLog.Cat.VOICE, "Model download request failed: ${e.javaClass.simpleName}")
            "Couldn't request the download: ${e.message ?: "unknown error"}"
        }
    }

    private fun done(message: String, diag: String) {
        DiagLog.add(DiagLog.Cat.VOICE, "Model download: $diag")
        downloader?.let { try { it.destroy() } catch (_: Exception) {} }
        downloader = null
        listener.onStatus(message)
    }

    fun stop() {
        recognizer?.let {
            try { it.cancel(); it.destroy() } catch (_: Exception) {}
        }
        recognizer = null
    }

    fun release() {
        stop()
        main.removeCallbacksAndMessages(null)
        downloader?.let { try { it.destroy() } catch (_: Exception) {} }
        downloader = null
    }
}
