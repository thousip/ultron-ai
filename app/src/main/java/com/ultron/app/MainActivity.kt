package com.ultron.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** M0: proves the build pipeline works. Shows a greeting and build info. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) { HelloScreen() }
        }
    }
}

@Composable
private fun HelloScreen() {
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0B0F1A)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Hello ULTRON", color = Color(0xFF7FDBFF), fontSize = 36.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text("Your companion is getting ready.", color = Color.White, fontSize = 16.sp)
        Spacer(Modifier.height(32.dp))
        Text(
            "Version ${BuildConfig.VERSION_NAME} · build ${BuildConfig.COMMIT}",
            color = Color(0xFF8899AA),
            fontSize = 12.sp,
        )
    }
}
