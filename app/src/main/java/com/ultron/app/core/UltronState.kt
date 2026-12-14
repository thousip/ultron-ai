package com.ultron.app.core

import androidx.compose.ui.graphics.ImageBitmap
import com.ultron.app.actions.Command
import com.ultron.app.actions.Contact
import com.ultron.app.anim.ReplyCategory
import com.ultron.app.anim.Rig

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
    val eyesClosed: ImageBitmap? = null, // M2 optional blink layer (not needed any more: blinking is automatic)
    val rig: Rig? = null,                // face/body points that let the engine animate an image character
    val id: String = DEFAULT_CHARACTER,
)

/** A conversation event for the animation engine. [seq] changes every time something new happens. */
data class AnimCue(val seq: Int = 0, val category: ReplyCategory? = null, val question: Boolean = false)

data class CharacterCard(val info: CharacterInfo, val thumb: ImageBitmap?)

/** Real device information shown in the panels (no permissions needed). */
data class DeviceInfo(
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val installedApps: Int = 0,
    val time: String = "",
)

enum class Role { USER, ULTRON }
/** [cloud] = part of a Cloud AI exchange (the question sent, or the AI's answer). Only these are used as AI context. */
data class ChatMessage(val role: Role, val text: String, val time: Long, val telugu: Boolean, val cloud: Boolean = false)

/** Voice language for speech recognition. */
enum class VoiceLang(val tag: String, val short: String, val label: String) {
    ENGLISH("en-IN", "EN", "English"), TELUGU("te-IN", "తె", "తెలుగు (Telugu)")
}

/** A photo YOU just took, waiting for your approval before it goes to Gemini. */
data class PhotoConsent(val file: String, val question: String, val te: Boolean)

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
    // animation
    val cue: AnimCue = AnimCue(),
    val animIntensity: Float = 1f,
    val animSpeed: Float = 1f,
    val studioPreview: CharacterLayers? = null, // character being previewed in the Studio (not yet selected)
    // voice
    val listening: Boolean = false,
    val partial: String = "",
    val level: Float = 0f,
    val speaking: Boolean = false,
    val muted: Boolean = false,
    val lang: VoiceLang = VoiceLang.ENGLISH,
    val onlineSpeech: Boolean = false,
    // M4 optional cloud AI (Gemini). OFF by default; the key itself is never kept in UI state.
    val cloudAi: Boolean = false,
    val hasGeminiKey: Boolean = false,
    val geminiModel: String = com.ultron.app.cloud.GeminiRequest.DEFAULT_MODEL,
    val cloudBusy: Boolean = false,
    val geminiFallback: String = "",
    val backupKind: com.ultron.app.cloud.ProviderKind? = null,
    val backupModel: String = "",
    val backupHasKey: Boolean = false,
    val modelList: List<String> = emptyList(),
    val modelListFor: com.ultron.app.cloud.ProviderKind? = null,
    // Diagnostics (in memory only)
    val diag: Map<com.ultron.app.diag.DiagLog.Cat, List<com.ultron.app.diag.DiagLog.Entry>> = emptyMap(),
    val launchDiag: List<com.ultron.app.diag.LaunchDiag.Record> = emptyList(),
    // M5 wake word "Sonu" (offline Vosk). OFF by default.
    val wakeEnabled: Boolean = false,
    val wakeRunning: Boolean = false,
    val wakeScreenOnly: Boolean = true,
    val wakeAck: Boolean = true,
    // Features 02/03
    val handsFree: Boolean = false,
    val phoneControl: Boolean = false,
    val chainRunning: Boolean = false,
    val onlineFirst: Boolean = true,
    val filesFolder: String? = null,
    // SONU Core bridge
    val coreUrl: String = com.ultron.app.sonucore.CoreRules.DEFAULT_URL,
    val coreHasToken: Boolean = false,
    val coreTasks: List<com.ultron.app.sonucore.CoreRules.Entry> = emptyList(),
    val coreDiag: List<com.ultron.app.sonucore.CoreRules.Check> = emptyList(),
    val devRepo: String = com.ultron.app.features.DevRules.DEFAULT_REPO,   // Feature 10: name of the folder you picked
    val wakeSensitivity: com.ultron.app.wake.WakeWord.Sensitivity = com.ultron.app.wake.WakeWord.Sensitivity.NORMAL,
    val wakeModelReady: Boolean = false,
    val wakeDownload: Int = -1,          // -1 = not downloading, else 0..100
    val wakeStatus: String = "Off",
    // M6 local memory (on this phone only)
    val memories: List<com.ultron.app.memory.MemoryItem> = emptyList(),
    // M7 real panels
    val notifAccess: Boolean = false,
    val notifs: List<com.ultron.app.panels.NotifItem> = emptyList(),
    val usageAccess: Boolean = false,
    val recentApps: List<Pair<String, String>> = emptyList(),
    val tasks: List<com.ultron.app.panels.TaskItem> = emptyList(),
    val nextAlarm: String? = null,
    val progress: String? = null,
    /** The current multi-step plan, one line per step (PlanRules). Empty when no plan runs. */
    val plan: List<String> = emptyList(),                                  // what ULTRON is doing right now
    val lastAction: com.ultron.app.actions.ActionResult? = null,   // honest result of the last action
    // M9 screen awareness (consent-based)
    val screenEnabled: Boolean = false,
    /** Phone-control setup checklist (label → status), read from Android. See UltronViewModel.phoneSetup(). */
    val phoneSetup: List<Pair<String, String>> = emptyList(),
    /** Notification announcement settings (SONU). */
    val announce: com.ultron.app.notify.AnnounceRules.Settings = com.ultron.app.notify.AnnounceRules.Settings(),
    val announceLang: String = "auto",
    val announceRepeatSec: Int = 60,
    val screenReadAt: Long = 0,           // when ULTRON last read the screen (0 = nothing held)
    // M10 launcher mode + reliability
    val launcherMode: Boolean = false,    // ULTRON offered as a Home app (you still choose it in Android)
    val isDefaultHome: Boolean = false,
    val drawerOpen: Boolean = false,
    val allApps: List<Pair<String, String>> = emptyList(),
    /** App library (category bar + folders). [libraryCategory] null = closed. */
    val library: com.ultron.app.apps.AppLibraryRules.State = com.ultron.app.apps.AppLibraryRules.State(),
    val libraryCategory: String? = null,
    /** What SONU is doing now, shown under the category bar (see AgentPhase). */
    val phase: com.ultron.app.actions.AgentPhase = com.ultron.app.actions.AgentPhase.IDLE,
    val homeSeq: Int = 0,                 // bumps when the Home button is pressed
    val batteryUnrestricted: Boolean = false,
    val lastCrash: String? = null,
    val voiceCheck: List<String> = emptyList(),
    // conversation
    val messages: List<ChatMessage> = emptyList(),
    // phone actions (M3/M8)
    val pendingAction: PendingAction? = null,      // waiting for your Confirm / Cancel
    val permissionRequest: String? = null,         // Android permission the home screen should ask for
    val cameraRequest: android.net.Uri? = null,    // Feature 11: the home screen opens the camera app for this file
    val photoConsent: PhotoConsent? = null,        // Feature 11: "Send this photo?" — nothing is sent before you approve
    val onlineResearch: Boolean = false,           // Feature 09: Wikipedia lookups allowed
    // other
    val device: DeviceInfo = DeviceInfo(),
    val message: String? = null,
) {
    /** Panels show when you open them, or automatically whenever ULTRON is active. */
    val panelsVisible get() = panelsOpen || state != CharacterState.IDLE
    val lastReply get() = messages.lastOrNull { it.role == Role.ULTRON }
}

/** An action that needs your "yes" first. Nothing happens until you confirm. */
data class PendingAction(
    val command: Command,
    val title: String,
    val detail: String,
    val contact: Contact?,
    val te: Boolean,
    val lastAnswer: String?,
    val choices: List<Contact> = emptyList(),   // several contacts matched: you pick one
)

const val DEFAULT_CHARACTER = "builtin_core"
