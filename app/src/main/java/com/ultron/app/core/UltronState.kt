package com.ultron.app.core

import androidx.compose.ui.graphics.ImageBitmap

/** What ULTRON is doing or feeling right now. Each state has its own animation. No lip-sync. */
enum class CharacterState(val label: String) {
    IDLE("Idle"), LISTENING("Listening"), THINKING("Thinking"), GREETING("Greeting"), HAPPY("Happy"),
    EXPLAINING("Explaining"), SUPPORTIVE("Supportive"), CONFIDENT("Confident"), SUCCESS("Success"),
    ERROR("Error"), WORKING("Working"),
}

/** The four panels around the character. */
enum class PanelId(val title: String, val glyph: String) {
    APPS("Apps", "▦"), TASKS("Tasks", "✓"), NOTIFICATIONS("Alerts", "◉"), PROGRESS("Status", "⚡")
}

/** Built-in characters are drawn in code (original designs, safe for the public repo). */
enum class VectorStyle(val title: String) { CORE("ULTRON Core"), VISOR("Visor"), SPIRIT("Spirit") }

/** One selectable character. Built-ins have [vector]; private ones are images stored only on the phone. */
data class CharacterInfo(val id: String, val name: String, val vector: VectorStyle? = null)

/** Everything needed to draw the selected character. */
data class CharacterLayers(
    val vector: VectorStyle? = null,
    val base: ImageBitmap? = null,
    val baseIsCutout: Boolean = false,   // true when the image has a transparent background
    val eyesClosed: ImageBitmap? = null, // optional blink layer for image characters
)

data class CharacterCard(val info: CharacterInfo, val thumb: ImageBitmap?)

/** Real device information shown in the panels (no permissions needed). */
data class DeviceInfo(
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val installedApps: Int = 0,
    val time: String = "",
)

enum class Role { USER, ULTRON }
data class ChatMessage(val role: Role, val text: String, val time: Long, val telugu: Boolean)

/** Voice language for speech recognition. */
enum class VoiceLang(val tag: String, val short: String, val label: String) {
    ENGLISH("en-IN", "EN", "English"), TELUGU("te-IN", "తె", "తెలుగు (Telugu)")
}

data class UiState(
    val state: CharacterState = CharacterState.IDLE,
    val panelsOpen: Boolean = false,
    val expandedPanel: PanelId? = null,
    val settingsOpen: Boolean = false,
    val studioOpen: Boolean = false,
    val chatOpen: Boolean = false,
    // character
    val selectedId: String = DEFAULT_CHARACTER,
    val layers: CharacterLayers = CharacterLayers(vector = VectorStyle.CORE),
    val privateCharacters: List<CharacterCard> = emptyList(),
    val toonPreview: ImageBitmap? = null,
    val toonBusy: Boolean = false,
    // voice
    val listening: Boolean = false,
    val partial: String = "",
    val level: Float = 0f,
    val speaking: Boolean = false,
    val muted: Boolean = false,
    val lang: VoiceLang = VoiceLang.ENGLISH,
    val onlineSpeech: Boolean = false,
    val voiceCheck: List<String> = emptyList(),
    // conversation
    val messages: List<ChatMessage> = emptyList(),
    // other
    val device: DeviceInfo = DeviceInfo(),
    val message: String? = null,
) {
    /** Panels show when you open them, or automatically whenever ULTRON is active. */
    val panelsVisible get() = panelsOpen || state != CharacterState.IDLE
    val lastReply get() = messages.lastOrNull { it.role == Role.ULTRON }
}

const val DEFAULT_CHARACTER = "builtin_core"
