package com.ultron.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** ULTRON colours, taken from the red/black character reference. */
object UltronColors {
    val Black = Color(0xFF0A0505)
    val Red = Color(0xFFFF1E1E)
    val DeepRed = Color(0xFF8B0000)
    val Panel = Color(0xE6120707)
    val TextDim = Color(0xFFB8A9A9)
}

@Composable
fun UltronTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = UltronColors.Red,
            background = UltronColors.Black,
            surface = Color(0xFF140808),
        ),
        content = content,
    )
}
