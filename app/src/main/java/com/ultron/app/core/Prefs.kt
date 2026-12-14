package com.ultron.app.core

import android.content.Context

/** Small settings stored on the phone only (SharedPreferences). */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)

    var selectedCharacter: String
        get() = p.getString("character", DEFAULT_CHARACTER) ?: DEFAULT_CHARACTER
        set(v) = p.edit().putString("character", v).apply()
    var muted: Boolean
        get() = p.getBoolean("muted", false)
        set(v) = p.edit().putBoolean("muted", v).apply()
    var lang: VoiceLang
        get() = VoiceLang.entries.firstOrNull { it.name == p.getString("lang", null) } ?: VoiceLang.ENGLISH
        set(v) = p.edit().putString("lang", v.name).apply()
    /** Off by default. When on, Google's online recognizer may receive your voice audio. */
    var onlineSpeech: Boolean
        get() = p.getBoolean("online_speech", false)
        set(v) = p.edit().putBoolean("online_speech", v).apply()
    var micExplained: Boolean
        get() = p.getBoolean("mic_explained", false)
        set(v) = p.edit().putBoolean("mic_explained", v).apply()
    /** Character animation strength and speed (Studio). 0.5 … 1.5. */
    var animIntensity: Float
        get() = p.getFloat("anim_intensity", 1f)
        set(v) = p.edit().putFloat("anim_intensity", v).apply()
    var animSpeed: Float
        get() = p.getFloat("anim_speed", 1f)
        set(v) = p.edit().putFloat("anim_speed", v).apply()
    /** M4: optional Gemini cloud AI. OFF by default (decision D4). */
    var cloudAi: Boolean
        get() = p.getBoolean("cloud_ai", false)
        set(v) = p.edit().putBoolean("cloud_ai", v).apply()
    var geminiModel: String
        get() = p.getString("gemini_model", null) ?: com.ultron.app.cloud.GeminiRequest.DEFAULT_MODEL
        set(v) = p.edit().putString("gemini_model", v).apply()
    /** M5: wake word "Sonu". OFF by default. */
    var wakeEnabled: Boolean
        get() = p.getBoolean("wake_enabled", false)
        set(v) = p.edit().putBoolean("wake_enabled", v).apply()
    var wakeScreenOnly: Boolean
        get() = p.getBoolean("wake_screen_only", true)
        set(v) = p.edit().putBoolean("wake_screen_only", v).apply()
    /** Same-provider fallback model, e.g. a Flash-Lite model when the main one is overloaded. Empty = none. */
    var geminiFallback: String
        get() = p.getString("gemini_fallback", "") ?: ""
        set(v) = p.edit().putString("gemini_fallback", v).apply()
    /** Optional backup provider (another free provider with its own key). Empty = none. */
    var backupProvider: String
        get() = p.getString("backup_provider", "") ?: ""
        set(v) = p.edit().putString("backup_provider", v).apply()
    var backupModel: String
        get() = p.getString("backup_model", "") ?: ""
        set(v) = p.edit().putString("backup_model", v).apply()
    var wakeSensitivity: String
        get() = p.getString("wake_sensitivity", "NORMAL") ?: "NORMAL"
        set(v) = p.edit().putString("wake_sensitivity", v).apply()
    /** Feature 03: voice phone control through the Accessibility service. OFF by default. */
    var phoneControl: Boolean
        get() = p.getBoolean("phone_control", false)
        set(v) = p.edit().putBoolean("phone_control", v).apply()
    /** Feature 02: after each spoken reply, listen again (until you say stop). OFF by default. */
    var handsFree: Boolean
        get() = p.getBoolean("hands_free", false)
        set(v) = p.edit().putBoolean("hands_free", v).apply()
    /** Feature 01: say "Yes?" when the wake word is heard. ON by default. */
    var wakeAck: Boolean
        get() = p.getBoolean("wake_ack", true)
        set(v) = p.edit().putBoolean("wake_ack", v).apply()
    /** When you last started a "new conversation": earlier messages are not sent to Cloud AI as context. */
    var chatResetAt: Long
        get() = p.getLong("chat_reset_at", 0L)
        set(v) = p.edit().putLong("chat_reset_at", v).apply()
    /** Requirement 4: when Cloud AI is ON and online, ask it first for conversation; offline brain otherwise. */
    var onlineFirst: Boolean
        get() = p.getBoolean("online_first", true)
        set(v) = p.edit().putBoolean("online_first", v).apply()
    /** Feature 04: apps whose notifications ULTRON leaves out when reading them to you. */
    var hiddenNotifApps: Set<String>
        get() = p.getStringSet("hidden_notif_apps", emptySet()) ?: emptySet()
        set(v) = p.edit().putStringSet("hidden_notif_apps", v.toSet()).apply()
    /** Your preferred music app for "play …" / "resume" when you don't name one ("" = ULTRON picks). */
    // ----- Notification announcements (SONU). Spoken on this phone only; never stored or sent. -----
    var announceOn: Boolean
        get() = p.getBoolean("announce_on", true)
        set(v) = p.edit().putBoolean("announce_on", v).apply()
    var announceSender: Boolean
        get() = p.getBoolean("announce_sender", true)
        set(v) = p.edit().putBoolean("announce_sender", v).apply()
    /** Off by default: the message text is read only when you say "read it". */
    var announcePreview: Boolean
        get() = p.getBoolean("announce_preview", false)
        set(v) = p.edit().putBoolean("announce_preview", v).apply()
    var announceImportantOnly: Boolean
        get() = p.getBoolean("announce_important", false)
        set(v) = p.edit().putBoolean("announce_important", v).apply()
    var quietHours: Boolean
        get() = p.getBoolean("quiet_hours", false)
        set(v) = p.edit().putBoolean("quiet_hours", v).apply()
    var quietFrom: Int
        get() = p.getInt("quiet_from", 22)
        set(v) = p.edit().putInt("quiet_from", v).apply()
    var quietTo: Int
        get() = p.getInt("quiet_to", 7)
        set(v) = p.edit().putInt("quiet_to", v).apply()
    /** "auto" (ULTRON's voice language), "en" or "te". */
    var announceLang: String
        get() = p.getString("announce_lang", "auto") ?: "auto"
        set(v) = p.edit().putString("announce_lang", v).apply()
    /** Same sender in the same app within this many seconds is announced once. */
    var announceRepeatSec: Int
        get() = p.getInt("announce_repeat", 60)
        set(v) = p.edit().putInt("announce_repeat", v).apply()
    /** Android's "call phones" permission was already asked once (if denied, ULTRON falls back to the dialer). */
    var callPermAsked: Boolean
        get() = p.getBoolean("call_perm_asked", false)
        set(v) = p.edit().putBoolean("call_perm_asked", v).apply()
    /** App library: favourites, your category choices, folders, recently opened (AppLibraryRules.encode). */
    var appLibrary: String
        get() = p.getString("app_library", "") ?: ""
        set(v) = p.edit().putString("app_library", v).apply()
    var musicApp: String
        get() = p.getString("music_app", "") ?: ""
        set(v) = p.edit().putString("music_app", v).apply()
    /** Your app nicknames, "alias=app" per line (AliasRules). Max 30. */
    var appAliases: String
        get() = p.getString("app_aliases", "") ?: ""
        set(v) = p.edit().putString("app_aliases", v).apply()
    /** Feature 10: the folder you picked for ULTRON's file manager (a content:// tree URI). */
    var filesFolder: String
        get() = p.getString("files_folder", "") ?: ""
        set(v) = p.edit().putString("files_folder", v).apply()
    /** Feature 07: the PUBLIC GitHub repository the coding partner reports on. */
    var devRepo: String
        get() = p.getString("dev_repo", null) ?: com.ultron.app.features.DevRules.DEFAULT_REPO
        set(v) = p.edit().putString("dev_repo", v).apply()
    /** SONU Core bridge: the Core API address. Only this phone (127.0.0.1 / localhost) is ever accepted. */
    var coreUrl: String
        get() = p.getString("core_url", null) ?: com.ultron.app.sonucore.CoreRules.DEFAULT_URL
        set(v) = p.edit().putString("core_url", v).apply()
    /** Feature 09: Wikipedia lookups allowed (only the spoken topic is sent). Off by default. */
    var onlineResearch: Boolean
        get() = p.getBoolean("online_research", false)
        set(v) = p.edit().putBoolean("online_research", v).apply()
    /** Feature 19: what ULTRON could use at the last security check (to report changes). */
    var securitySnapshot: String
        get() = p.getString("security_snapshot", "") ?: ""
        set(v) = p.edit().putString("security_snapshot", v).apply()
    /** Feature 20: agents that were running (restarted when ULTRON opens). */
    var agentKeys: Set<String>
        get() = p.getStringSet("agent_keys", emptySet()) ?: emptySet()
        set(v) = p.edit().putStringSet("agent_keys", v).apply()
}
