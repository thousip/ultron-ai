package com.ultron.app.core

import androidx.compose.ui.graphics.ImageBitmap

/** What ULTRON is doing right now. Each state has its own look. */
enum class CharacterState(val label: String) {
    IDLE("Idle"), LISTENING("Listening"), THINKING("Thinking"), SPEAKING("Speaking"), WORKING("Working")
}

/** The four panels around the character. */
enum class PanelId(val title: String, val glyph: String) {
    APPS("Apps", "▦"), TASKS("Tasks", "✓"), NOTIFICATIONS("Alerts", "◉"), PROGRESS("Status", "⚡")
}

/** The character image plus optional layers for blinking and mouth movement. */
data class CharacterLayers(
    val base: ImageBitmap? = null,
    val baseIsCutout: Boolean = false,   // true when the image has a transparent background
    val eyesClosed: ImageBitmap? = null,
    val mouthOpen: ImageBitmap? = null,
)

/** Real device information shown in the panels (no permissions needed). */
data class DeviceInfo(
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val installedApps: Int = 0,
    val time: String = "",
)

data class UiState(
    val state: CharacterState = CharacterState.IDLE,
    val panelsOpen: Boolean = false,
    val expandedPanel: PanelId? = null,
    val settingsOpen: Boolean = false,
    val layers: CharacterLayers = CharacterLayers(),
    val loaded: Boolean = false,
    val device: DeviceInfo = DeviceInfo(),
    val message: String? = null,
) {
    /** Panels show when you open them, or automatically whenever ULTRON is active. */
    val panelsVisible get() = panelsOpen || state != CharacterState.IDLE
}
