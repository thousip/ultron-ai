package com.ultron.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ultron.app.ui.home.HomeScreen
import com.ultron.app.ui.theme.UltronTheme
import com.ultron.app.wake.WakeBus
import com.ultron.app.wake.WakeService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { UltronTheme { HomeScreen() } }
        if (intent?.getBooleanExtra(WakeService.EXTRA_WAKE, false) == true) WakeBus.wake()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Tapped the "Heard Sonu" notification: start listening.
        if (intent.getBooleanExtra(WakeService.EXTRA_WAKE, false)) WakeBus.wake()
    }

    override fun onResume() { super.onResume(); WakeBus.appVisible = true }
    override fun onPause() { WakeBus.appVisible = false; super.onPause() }
}
