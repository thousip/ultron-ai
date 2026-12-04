package com.ultron.app.wake

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import com.ultron.app.diag.DiagLog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.ultron.app.MainActivity
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * M5: listens on the phone for the wake word with the offline Vosk model. Audio never leaves the phone and is never stored.
 * Android rules: a microphone foreground service may only be STARTED while ULTRON is open, and it must show a notification.
 * Battery care: tiny grammar (2 words), pauses with the screen off (default) and below 15 % battery, and while ULTRON's
 * normal speech recognition is using the mic.
 */
class WakeService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var model: Model? = null
    private var speech: SpeechService? = null
    private var recognizer: Recognizer? = null      // native object: must be closed (audit B2)
    private var lastStatus: String? = null
    private var screenOnly = true
    private var sensitivity = WakeWord.Sensitivity.NORMAL
    private var waitingForApp = false
    private val resumeTimeout = Runnable { waitingForApp = false; update() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = update()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        screenOnly = intent?.getBooleanExtra(EXTRA_SCREEN_ONLY, true) ?: true
        val sens = WakeWord.Sensitivity.entries.firstOrNull { it.name == intent?.getStringExtra(EXTRA_SENSITIVITY) } ?: WakeWord.Sensitivity.NORMAL
        if (sens != sensitivity) { sensitivity = sens; stopMic() }
        try {
            ServiceCompat.startForeground(this, NOTE_ID, note("Starting…"),
                if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
        } catch (e: Exception) {
            // Android refuses a mic service started from the background. Report honestly and stop.
            WakeBus.status.value = "Android didn't allow listening right now. Open ULTRON and switch it on again."
            stopSelf(); return START_NOT_STICKY
        }
        WakeBus.running.value = true
        if (model == null) {
            ContextCompat.registerReceiver(this, receiver, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_BATTERY_CHANGED)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            scope.launch { WakeBus.resume.collect { main.removeCallbacks(resumeTimeout); waitingForApp = false; update() } }
            scope.launch {
                WakeBus.pause.collect {
                    waitingForApp = true; stopMic(); setStatus("ULTRON is listening to you…")
                    main.removeCallbacks(resumeTimeout); main.postDelayed(resumeTimeout, 20_000)
                }
            }
            setStatus("Loading wake model…")
            worker.execute {
                try {
                    val m = Model(WakeModel(this).dir.absolutePath)
                    main.post { model = m; DiagLog.add(DiagLog.Cat.WAKE, "Model loaded"); update() }
                } catch (e: Throwable) {
                    DiagLog.add(DiagLog.Cat.WAKE, "Model failed to load: ${e.javaClass.simpleName}")
                    main.post { setStatus("Couldn't load the wake model. Use Settings → Wake word → Re-download model."); stopSelf() }
                }
            }
        } else update()
        return START_NOT_STICKY   // never restart by itself in the background
    }

    private fun battery(): Pair<Int, Boolean> {
        val bm = getSystemService(BatteryManager::class.java)
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) to bm.isCharging
    }

    /** Start or pause the microphone according to screen, battery and the app's own listening. */
    private fun update() {
        val m = model ?: return
        val (pct, charging) = battery()
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        when {
            waitingForApp -> { stopMic(); setStatus("ULTRON is listening to you…") }
            WakeWord.shouldPause(screenOn, screenOnly, pct, charging) -> {
                stopMic(); setStatus(if (pct in 0..14 && !charging) "Paused: battery below 15 %" else "Paused while the screen is off")
            }
            speech == null -> try {
                val rec = Recognizer(m, 16000f, WakeWord.grammar(sensitivity))
                recognizer = rec
                speech = SpeechService(rec, 16000f).also { it.startListening(listener) }
                WakeBus.micFree.value = false
                setStatus("Listening for \"Sonu\" (on this phone only)")
            } catch (e: Exception) {
                stopMic()
                DiagLog.add(DiagLog.Cat.WAKE, "Mic start failed: ${e.javaClass.simpleName}")
                setStatus("Microphone unavailable (another app may be using it). Retrying in 5 s")
                main.postDelayed({ update() }, 5000)
            }
        }
    }

    private fun stopMic() {
        speech?.let { try { it.stop(); it.shutdown() } catch (_: Exception) {} }
        speech = null
        recognizer?.let { try { it.close() } catch (_: Exception) {} }   // frees native memory (audit B2)
        recognizer = null
        WakeBus.micFree.value = true
    }

    private val listener = object : RecognitionListener {
        override fun onResult(hypothesis: String?) {
            val heard = WakeWord.text(hypothesis)
            val wake = WakeWord.matches(heard, sensitivity)
            if (heard.isNotEmpty()) DiagLog.add(DiagLog.Cat.WAKE, "Heard \"$heard\"" + if (wake) " → WAKE" else " → ignored")
            if (!wake) return
            // Free the mic for ULTRON's normal listening, then wake the app.
            stopMic()
            waitingForApp = true
            main.removeCallbacks(resumeTimeout)
            main.postDelayed(resumeTimeout, 20_000)
            if (WakeBus.appVisible) {
                WakeBus.wake()
                setStatus("Heard \"Sonu\"")
            } else {
                // Android doesn't let a background service open the screen by itself: show a tap-to-talk notification.
                getSystemService(NotificationManager::class.java).notify(HEARD_ID, heardNote())
                waitingForApp = false
                main.postDelayed({ update() }, 3000)
            }
        }
        override fun onPartialResult(hypothesis: String?) {}
        override fun onFinalResult(hypothesis: String?) {}
        override fun onError(exception: Exception?) {
            DiagLog.add(DiagLog.Cat.WAKE, "Recognizer error: ${exception?.javaClass?.simpleName ?: "unknown"}")
            stopMic(); setStatus("Microphone error. Retrying…"); main.postDelayed({ update() }, 5000)
        }
        override fun onTimeout() { stopMic(); update() }
    }

    /** Updates the status and the notification only when it changed (audit B3: no re-posting on every battery tick). */
    private fun setStatus(s: String) {
        if (s == lastStatus) return
        lastStatus = s
        DiagLog.add(DiagLog.Cat.WAKE, "Status: $s")
        WakeBus.status.value = s
        getSystemService(NotificationManager::class.java).notify(NOTE_ID, note(s))
    }

    private fun channel(id: String, name: String, importance: Int) {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(id, name, importance))
    }

    private fun open(wake: Boolean) = PendingIntent.getActivity(
        this, if (wake) 2 else 1,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(EXTRA_WAKE, wake),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun note(text: String): Notification {
        channel(CH_LISTEN, "Wake word", NotificationManager.IMPORTANCE_LOW)
        val stop = PendingIntent.getService(this, 3, Intent(this, WakeService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CH_LISTEN).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("ULTRON wake word")
            .setContentText(text).setOngoing(true).setContentIntent(open(false))
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
    }

    private fun heardNote(): Notification {
        channel(CH_HEARD, "Wake word heard", NotificationManager.IMPORTANCE_HIGH)
        return Notification.Builder(this, CH_HEARD).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Heard \"Sonu\"")
            .setContentText("Tap to talk to ULTRON").setAutoCancel(true).setContentIntent(open(true)).setTimeoutAfter(15_000).build()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        stopMic()
        scope.cancel()
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        val m = model; model = null
        worker.execute { m?.close() }
        worker.shutdown()
        WakeBus.running.value = false
        WakeBus.micFree.value = true
        if (!WakeBus.status.value.startsWith("Android didn't")) WakeBus.status.value = "Off"
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.ultron.app.wake.STOP"
        const val EXTRA_SCREEN_ONLY = "screen_only"
        const val EXTRA_SENSITIVITY = "sensitivity"
        const val EXTRA_WAKE = "wake"
        private const val NOTE_ID = 41
        private const val HEARD_ID = 42
        private const val CH_LISTEN = "wake"
        private const val CH_HEARD = "wake_heard"
    }
}
