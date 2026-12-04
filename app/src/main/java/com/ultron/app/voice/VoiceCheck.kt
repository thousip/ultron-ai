package com.ultron.app.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Asks Android what speech recognition this phone really supports, for English and Telugu.
 * Results are reported exactly as Android returns them (nothing is assumed).
 */
object VoiceCheck {
    fun basics(context: Context): List<String> = listOf(
        "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}",
        "Speech recognition service installed: ${yesNo(SpeechRecognizer.isRecognitionAvailable(context))}",
        "On-device recognition available: ${
            yesNo(Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
        }",
    )

    /** Calls [onLine] once per language with the on-device support result (Android 13+). Main thread only. */
    fun onDeviceLanguages(context: Context, onLine: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            onLine("On-device language check: not available on this phone")
            return
        }
        listOf("en-IN" to "English", "te-IN" to "Telugu").forEach { (tag, name) ->
            val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            try {
                rec.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
                    override fun onSupportResult(s: RecognitionSupport) {
                        val status = when {
                            s.installedOnDeviceLanguages.any { it.startsWith(tag.take(2)) } -> "installed ✓ (works offline)"
                            s.pendingOnDeviceLanguages.any { it.startsWith(tag.take(2)) } -> "downloading…"
                            s.supportedOnDeviceLanguages.any { it.startsWith(tag.take(2)) } -> "supported, not downloaded"
                            s.onlineLanguages.any { it.startsWith(tag.take(2)) } -> "online only (needs Google online recognition)"
                            else -> "not supported"
                        }
                        onLine("Speech recognition $name: $status")
                        rec.destroy()
                    }
                    override fun onError(error: Int) {
                        onLine("Speech recognition $name: check failed (code $error)")
                        rec.destroy()
                    }
                })
            } catch (e: Exception) {
                onLine("Speech recognition $name: check failed (${e.message})")
                rec.destroy()
            }
        }
    }

    private fun yesNo(b: Boolean) = if (b) "yes" else "no"
}
