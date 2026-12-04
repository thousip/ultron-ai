package com.ultron.app.actions

/** A phone action ULTRON understood. Parsed fully offline by [CommandRouter]. */
sealed interface Command {
    data class OpenApp(val name: String) : Command
    data class Torch(val on: Boolean) : Command
    data class Volume(val op: VolumeOp, val percent: Int? = null) : Command
    data class Alarm(val hour: Int, val minute: Int, val label: String? = null) : Command
    data class Timer(val seconds: Int) : Command
    data class OpenSettings(val page: SettingsPage) : Command
    data class Status(val what: StatusKind) : Command
    data class Search(val query: String) : Command
    data class CalendarAdd(val title: String) : Command
    data object CalendarOpen : Command
    data object CopyLastReply : Command
    data object ReadClipboard : Command
    data object ShareLastReply : Command
    /** M8: opens the dialer with the number filled in; you press Call yourself. */
    data class Call(val who: String) : Command
    /** M8: opens your SMS app (or WhatsApp) with the text filled in; you press Send yourself. */
    data class Message(val who: String, val text: String, val whatsapp: Boolean = false) : Command
    /** M6 local memory. Forget / ForgetAll delete data, so they always ask first. */
    data class Remember(val text: String) : Command
    data object ListMemories : Command
    data class Forget(val about: String) : Command
    data object ForgetAll : Command
    /** M9: tell what ULTRON read from the screen (only after you pressed the accessibility shortcut). */
    data class ReadScreen(val full: Boolean = false) : Command
    data object ForgetScreen : Command
    // ----- Voice control (Features 01/02/19) -----
    /** "stop" / "cancel" / "ఆపు": stop speaking, listening, chains and agents. */
    data object StopAll : Command
    /** "emergency stop": everything above + wake word off + phone control off + pending action cancelled. */
    data object EmergencyStop : Command
    /** Hands-free conversation: after each reply ULTRON listens again until you say stop. */
    data class HandsFree(val on: Boolean) : Command

    // ----- Phone control through the Accessibility service you enable (Feature 03) -----
    data class Nav(val op: NavOp) : Command
    /** Tap the button/item whose visible label matches. */
    data class Tap(val label: String) : Command
    /** Type into the focused text field (asks first; never into password fields). */
    data class TypeText(val text: String) : Command
    /** "What can I do here?" — buttons on the current screen (Feature 06). */
    data object ScreenActions : Command
    /** Several commands said together with "then". Each step is checked by the SafetyGate on its own. */
    data class Chain(val steps: List<Command>) : Command
    data class RoutineSave(val name: String, val steps: String) : Command
    data class RoutineRun(val name: String) : Command
    data object RoutineList : Command
    data class RoutineDelete(val name: String) : Command

    /** Recognised but never allowed (payments, banking, OTPs, passwords). */
    data class Blocked(val reason: String) : Command
}

enum class NavOp(val label: String) {
    BACK("Back"), HOME("Home"), RECENTS("Recent apps"), NOTIFICATIONS("Notifications"), QUICK_SETTINGS("Quick settings"),
    SCROLL_DOWN("Scroll down"), SCROLL_UP("Scroll up"), LOCK("Lock screen"), SCREENSHOT("Screenshot"),
}
enum class VolumeOp { UP, DOWN, MUTE, UNMUTE, MAX, SET }
enum class SettingsPage(val label: String) {
    MAIN("Settings"), WIFI("Wi-Fi"), BLUETOOTH("Bluetooth"), DISPLAY("Display"), SOUND("Sound"), BATTERY("Battery"),
    APPS("Apps"), LOCATION("Location"), NOTIFICATIONS("Notifications"), MOBILE_DATA("Mobile data"), AIRPLANE("Airplane mode"),
}
enum class StatusKind { ALL, STORAGE, ANDROID, BATTERY }

/** The honest result of an action. ULTRON speaks [message]; it never claims more than [verified] allows. */
data class ActionResult(
    val success: Boolean,
    /** True only if ULTRON checked the result itself (e.g. read the volume back). */
    val verified: Boolean,
    val message: String,
)

/** A contact found on the phone (only when you allowed Contacts), or a number you said. */
data class Contact(val name: String, val number: String)
