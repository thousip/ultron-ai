package com.ultron.app.notify

import android.content.Context
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.ultron.app.core.Prefs
import com.ultron.app.core.VoiceLang
import com.ultron.app.diag.DiagLog
import com.ultron.app.panels.NotifItem
import com.ultron.app.wake.WakeBus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Speaks "Ravi sent you a WhatsApp message" when a notification arrives (Notification access needed).
 * - Queue: several notifications are said one after another (at most [MAX_QUEUE] waiting; older ones are dropped).
 * - Never talks over a phone call, a ringing phone or ULTRON's own answer: it waits (up to 10 minutes).
 * - Duplicates (same app + sender within the repeat window) are said once. Quiet hours and "important only" respected.
 * - Privacy: OTP/bank/password notifications are only said to be "private". Nothing is stored or sent anywhere.
 * - The wake-word listener lets go of the microphone while SONU speaks, so it never hears itself.
 */
object Announcer {
    private const val MAX_QUEUE = 5
    private const val MAX_WAIT_MS = 10 * 60_000L

    /** True while ULTRON's main voice is speaking (set by the screen). */
    @Volatile var appSpeaking = false
    /** The notification SONU announced last ("read it" reads this one). */
    @Volatile var last: NotifItem? = null
        private set

    private val recent = HashMap<String, Long>()
    private val queue = ArrayDeque<NotifItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var worker: Job? = null
    // Only the APPLICATION context is kept (lives as long as the process), so this is not an Activity leak.
    @android.annotation.SuppressLint("StaticFieldLeak")
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    @android.annotation.SuppressLint("StaticFieldLeak")
    private var app: Context? = null
    private var done: CompletableDeferred<Unit>? = null

    fun settings(p: Prefs) = AnnounceRules.Settings(
        on = p.announceOn, sender = p.announceSender, preview = p.announcePreview, importantOnly = p.announceImportantOnly,
        quiet = p.quietHours, quietFrom = p.quietFrom, quietTo = p.quietTo,
    )

    /** Called by the notification listener for a NEW notification (not for ones already there when it connected). */
    fun onPosted(ctx: Context, n: NotifItem) {
        val c = ctx.applicationContext
        app = c
        val p = Prefs(c)
        val now = System.currentTimeMillis()
        val hour = java.time.LocalTime.now().hour
        synchronized(recent) {
            recent.entries.removeAll { now - it.value > 30 * 60_000L }
            if (!AnnounceRules.shouldAnnounce(n, settings(p), hour, now, recent, p.announceRepeatSec * 1000L)) return
            recent[AnnounceRules.fingerprint(n)] = now
        }
        scope.launch {
            if (queue.size >= MAX_QUEUE) queue.removeFirst()
            queue.addLast(n)
            if (worker?.isActive != true) worker = scope.launch { drain() }
        }
    }

    /** Settings → "Test announcement": says the newest notification now (same privacy rules, ignores quiet hours). */
    fun announceNow(ctx: Context, n: NotifItem) {
        app = ctx.applicationContext
        scope.launch {
            queue.addLast(n)
            if (worker?.isActive != true) worker = scope.launch { drain(force = true) }
        }
    }

    /** "stop reading": empty the queue and stop speaking now. */
    fun stop() {
        scope.launch {
            queue.clear()
            worker?.cancel(); worker = null
            tts?.stop()
            done?.complete(Unit)
        }
    }

    fun pending(): Int = queue.size

    private fun busy(c: Context): Boolean {
        val mode = try { c.getSystemService(AudioManager::class.java)?.mode ?: AudioManager.MODE_NORMAL } catch (_: Exception) { AudioManager.MODE_NORMAL }
        return appSpeaking || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE
    }

    private suspend fun drain(force: Boolean = false) {
        val c = app ?: return
        while (queue.isNotEmpty()) {
            val started = System.currentTimeMillis()
            while (busy(c) && System.currentTimeMillis() - started < MAX_WAIT_MS) delay(700)
            val n = queue.removeFirstOrNull() ?: break
            val p = Prefs(c)
            val s = settings(p)
            if (!force && (!s.on || AnnounceRules.quietNow(s, java.time.LocalTime.now().hour))) { queue.clear(); break }
            if (busy(c)) { DiagLog.add(DiagLog.Cat.SYSTEM, "Announcer: still busy after 10 min, skipped one"); continue }
            val te = when (p.announceLang) { "te" -> true; "en" -> false; else -> p.lang == VoiceLang.TELUGU }
            last = n
            say(c, AnnounceRules.text(n, s, te), te)
            delay(400)
        }
    }

    private suspend fun say(c: Context, text: String, te: Boolean) {
        val engine = engine(c) ?: return
        val ok = withTimeoutOrNull(4000) { while (!ttsReady) delay(100); true } ?: false
        if (!ok) return DiagLog.add(DiagLog.Cat.SYSTEM, "Announcer: text-to-speech not ready")
        val loc = Locale.forLanguageTag(if (te) "te-IN" else "en-IN")
        if (engine.setLanguage(loc) < TextToSpeech.LANG_AVAILABLE) engine.setLanguage(Locale.US)
        val wake = WakeBus.running.value
        if (wake) { WakeBus.requestPause(); delay(250) }
        val d = CompletableDeferred<Unit>()
        done = d
        try {
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sonu-announce-${System.nanoTime()}") == TextToSpeech.SUCCESS)
                withTimeoutOrNull(30_000) { d.await() }
        } finally {
            if (wake) WakeBus.requestResume()
        }
    }

    private fun engine(c: Context): TextToSpeech? {
        tts?.let { return it }
        return try {
            TextToSpeech(c) { status -> ttsReady = status == TextToSpeech.SUCCESS }.also { t ->
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { done?.complete(Unit) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { done?.complete(Unit) }
                    override fun onStop(utteranceId: String?, interrupted: Boolean) { done?.complete(Unit) }
                })
                tts = t
            }
        } catch (_: Exception) { null }
    }
}
