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
    /** Media keys sent to whatever app is playing (Android's standard media buttons). */
    data class Media(val op: MediaOp) : Command
    /** Media agent: what is playing now (title/artist from Android's media session). */
    data object MediaNowPlaying : Command
    /** Media agent: resume the last paused song, in [app] if named ("resume Spotify", "play my last paused song"). */
    data class MediaResume(val app: String? = null) : Command
    /** Media agent: "play Arijit Singh on Spotify" — Android's play-from-search, checked through the media session. */
    data class PlaySearch(val query: String, val app: String? = null) : Command
    /** Search inside an app: YouTube, Spotify, Play Store, Chrome/web, Maps. */
    data class AppSearch(val app: String, val query: String) : Command
    /** Maps: "find a petrol station near me" — a map search (your maps app uses your location, ULTRON doesn't). */
    data class PlaceSearch(val query: String) : Command
    /** Your memory for apps: preferred music app and nicknames ("when I say gram, open Instagram"). */
    data class SetMusicApp(val app: String) : Command
    data class SetAlias(val alias: String, val app: String) : Command
    data class RemoveAlias(val alias: String) : Command
    data object ListAliases : Command
    // ----- SONU operator (2026-12-05 mission) -----
    /** YouTube: search, then tap the Nth real video result (ads skipped) and check it plays. */
    data class YouTubePlay(val query: String, val n: Int = 1) : Command
    /** "read it" / "read message": the notification ULTRON just announced. */
    data object ReadLastNotification : Command
    /** "repeat that message". */
    data object RepeatNotification : Command
    /** "read my Instagram notification". */
    data class ReadAppNotifications(val app: String) : Command
    /** "clear my notifications" (asks first; only notifications Android lets apps clear). */
    data object ClearNotifications : Command
    /** Reply through the notification's own reply box (RemoteInput); asks first. [who] null = latest message. */
    data class NotifReply(val who: String?, val text: String) : Command
    /** "find John's number" (Contacts permission). */
    data class ContactLookup(val who: String) : Command
    /** "call the last missed caller" → the normal confirmed Call flow. */
    data object CallLastMissed : Command
    /** "switch back" / "previous app": the app before the current one, from ULTRON's verified launches. */
    data object PreviousApp : Command
    /** Notification announcement settings by voice. */
    data class AnnounceSetting(val what: String, val on: Boolean) : Command
    /** Opens turn-by-turn directions in your maps app; YOU press Start. */
    data class Navigate(val destination: String) : Command
    /** Several commands said together with "then". Each step is checked by the SafetyGate on its own. */
    data class Chain(val steps: List<Command>) : Command
    data class RoutineSave(val name: String, val steps: String) : Command
    data class RoutineRun(val name: String) : Command
    data object RoutineList : Command
    data class RoutineDelete(val name: String) : Command

    // ----- Notification intelligence + messaging assistant (Features 04/13). Read from YOUR allowed notifications. -----
    data class ReadNotifications(val importantOnly: Boolean = false) : Command
    data class ReadMessages(val from: String? = null) : Command
    /** Suggest short replies to the latest message (from [who] if given). Nothing is sent. */
    data class SuggestReply(val who: String? = null) : Command
    /** "reply 2" after suggestions: prepares that reply; you still confirm and press Send. */
    data class PickReply(val n: Int) : Command
    data class NotifFilter(val app: String, val hide: Boolean) : Command

    // ----- Personal secretary (Feature 05) -----
    /** Reminder: in [inMinutes] minutes, or at [hour]:[minute] (24 h) [dayOffset] days from today. */
    data class ReminderAdd(val text: String, val inMinutes: Int? = null, val hour: Int? = null, val minute: Int = 0, val dayOffset: Int = 0) : Command
    data object ReminderList : Command
    data class ListAdd(val list: String, val item: String) : Command
    data class ListShow(val list: String) : Command
    data class ListRemove(val list: String, val item: String) : Command
    data class ListClear(val list: String) : Command
    data object PlanDay : Command

    // ----- Screen intelligence (Feature 06): uses what you shared with the accessibility shortcut -----
    data object ScreenExplain : Command

    // ----- Smart file manager (Feature 10): only inside the ONE folder you picked in Settings -----
    data class FileFind(val query: String) : Command
    data class FileCreate(val name: String, val text: String) : Command
    data class FileRead(val name: String, val summarize: Boolean = false) : Command
    data class FileRename(val from: String, val to: String) : Command
    data object FilesOrganize : Command
    data object FileReport : Command

    // ----- AI project manager (Feature 08): local project memory -----
    data class ProjectAdd(val name: String) : Command
    data object ProjectList : Command
    /** [kind] = note, task or milestone. */
    data class ProjectItem(val project: String, val kind: String, val text: String) : Command
    data class ProjectTaskDone(val project: String, val task: String) : Command
    data class ProjectDeadline(val project: String, val date: String) : Command
    data class ProjectReport(val project: String? = null) : Command

    // ----- AI coding partner (Feature 07): public GitHub info, no token in the app -----
    data class DevStatus(val what: DevWhat) : Command
    data object DevWatchBuild : Command
    /** Ask Cloud AI as a debugging/coding helper (only this text is sent). */
    data class DevAsk(val text: String) : Command
    /** Save a task for Claude Code and open Android's share sheet with it. */
    data class DevTask(val text: String) : Command

    // ----- SONU Core bridge: hand an objective to the Python agent runtime running on this phone (localhost only) -----
    /** "core: research the Godavari river" — sends the objective to SONU Core and reports progress and the verified result. */
    data class CoreRun(val objective: String) : Command
    data object CoreStatus : Command
    data object CoreCancel : Command
    data object CoreHistory : Command
    /** Connection diagnostics: address, server up, token saved, token accepted. */
    data object CoreCheck : Command

    // ----- Web researcher (Feature 09): Wikipedia, only with your "online research" switch -----
    data class Research(val topic: String) : Command

    // ----- Camera vision (Feature 11): YOU take the photo; it's sent only after you approve it -----
    data class CameraLook(val question: String) : Command

    // ----- Content studio (Feature 15) -----
    data class Compose(val kind: String, val topic: String) : Command

    // ----- Translator (Feature 16): English ⇄ Telugu -----
    data class Translate(val text: String, val toTelugu: Boolean) : Command

    // ----- Personal finance (Feature 14): a private notebook. ULTRON never pays, transfers or opens banking apps -----
    data class ExpenseAdd(val amount: Long, val category: String, val note: String = "") : Command
    data class IncomeAdd(val amount: Long, val source: String) : Command
    data class BudgetSet(val amount: Long, val category: String? = null) : Command
    /** period: today, week, month. */
    data class FinanceSummary(val period: String) : Command
    data class EmiCalc(val principal: Long, val ratePct: Double, val months: Int) : Command
    data object ExpenseUndo : Command

    // ----- Call assistant (Feature 12): reads missed-call notifications; YOU press Call -----
    data object MissedCalls : Command
    data class CallNote(val who: String, val text: String) : Command
    data class CallNotesRead(val who: String) : Command

    // ----- Long-term memory (Feature 18) -----
    data class MemorySearch(val query: String) : Command
    data class MemoryUpdate(val about: String, val text: String) : Command

    // ----- Security guardian (Feature 19) -----
    data object SecurityCheck : Command
    /** [url] null = the link you copied. Checked offline. */
    data class LinkCheck(val url: String?) : Command
    data object SecurityTips : Command

    // ----- Multi-agent orchestration (Feature 20): fixed read-only agents -----
    data class AgentStart(val name: String) : Command
    data class AgentStop(val name: String) : Command
    data object AgentStopAll : Command
    data object AgentStatus : Command
    data object AgentLog : Command

    /** Recognised but never allowed (payments, banking, OTPs, passwords). */
    data class Blocked(val reason: String) : Command
}

enum class NavOp(val label: String) {
    BACK("Back"), HOME("Home"), RECENTS("Recent apps"), NOTIFICATIONS("Notifications"), QUICK_SETTINGS("Quick settings"),
    SCROLL_DOWN("Scroll down"), SCROLL_UP("Scroll up"), LOCK("Lock screen"), SCREENSHOT("Screenshot"),
}
enum class MediaOp(val label: String) { PLAY_PAUSE("Play/pause"), PLAY("Play"), PAUSE("Pause"), NEXT("Next track"), PREVIOUS("Previous track") }
enum class DevWhat(val label: String) { BUILD("latest build"), COMMIT("latest commit"), ISSUES("open issues"), PULLS("open pull requests") }
enum class VolumeOp { UP, DOWN, MUTE, UNMUTE, MAX, SET }
enum class SettingsPage(val label: String) {
    MAIN("Settings"), WIFI("Wi-Fi"), BLUETOOTH("Bluetooth"), DISPLAY("Display"), SOUND("Sound"), BATTERY("Battery"),
    APPS("Apps"), LOCATION("Location"), NOTIFICATIONS("Notifications"), MOBILE_DATA("Mobile data"), AIRPLANE("Airplane mode"),
    ULTRON("ULTRON app info (permissions)"),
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
