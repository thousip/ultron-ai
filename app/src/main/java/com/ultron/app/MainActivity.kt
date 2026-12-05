package com.ultron.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ultron.app.core.AppEvents
import com.ultron.app.core.AppForeground
import com.ultron.app.launcher.CrashLog
import com.ultron.app.ui.home.HomeScreen
import com.ultron.app.ui.theme.UltronTheme
import com.ultron.app.wake.WakeBus
import com.ultron.app.wake.WakeService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        enableEdgeToEdge()
        setContent { UltronTheme { HomeScreen() } }
        if (intent?.getBooleanExtra(WakeService.EXTRA_WAKE, false) == true) WakeBus.wake()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Tapped the "Heard Sonu" notification: start listening.
        if (intent.getBooleanExtra(WakeService.EXTRA_WAKE, false)) WakeBus.wake()
        // Home button while ULTRON is the launcher.
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) AppEvents.homePressed()
    }

    override fun onResume() { super.onResume(); WakeBus.appVisible = true; AppForeground.resumed(this) }
    override fun onPause() { WakeBus.appVisible = false; AppForeground.paused(); super.onPause() }
    override fun onDestroy() { AppForeground.destroyed(this); super.onDestroy() }
}
