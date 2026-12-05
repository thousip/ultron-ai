package com.ultron.app.diag

/**
 * Settings → Diagnostics → App launch: one record per app launch ULTRON tried. In memory only, last 15.
 * Holds only technical facts (what you asked, app label/package, what Android did). Never message text, passwords or keys.
 * Pure Kotlin, unit-tested.
 */
object LaunchDiag {
    data class Record(
        val time: Long,
        val source: String,              // voice/text, drawer, panel, category, plan
        val command: String,             // what you said or typed (redacted, shortened)
        val recognised: String,          // the app name taken from it
        val label: String?,              // matched app label
        val pkg: String?,                // matched package
        val intentFound: Boolean,        // Android has a launch screen for it
        val ultronInFront: Boolean,
        val accessibility: Boolean,
        val accepted: Boolean,           // startActivity didn't refuse
        val observed: String?,           // app seen in front afterwards (Accessibility or Usage access), null = unknown
        val result: String,              // CONFIRMED / LIKELY / BLOCKED / UNKNOWN / NOT_FOUND / AMBIGUOUS / NO_INTENT / REFUSED
        val reason: String,
    )

    private const val MAX = 15
    private val list = ArrayDeque<Record>()

    /** The last thing you said or typed (set by the screen before a command runs). Redacted and shortened. */
    @Volatile var lastCommand: String = ""
        private set

    fun command(text: String) { lastCommand = DiagLog.redact(text).take(80) }

    fun add(r: Record) = synchronized(list) {
        list.addFirst(r.copy(command = DiagLog.redact(r.command).take(80), recognised = r.recognised.take(40)))
        while (list.size > MAX) list.removeLast()
    }

    fun all(): List<Record> = synchronized(list) { list.toList() }
    fun clear() = synchronized(list) { list.clear() }

    /** Human-readable lines for one record. */
    fun lines(r: Record): List<String> = listOf(
        "Command: \"${r.command.ifEmpty { "(tap)" }}\" · from ${r.source}",
        "Recognised app name: ${r.recognised.ifEmpty { "—" }}",
        "Matched: ${r.label ?: "—"} (${r.pkg ?: "no package"})",
        "Launch intent: ${if (r.intentFound) "available" else "missing"}",
        "ULTRON in front: ${yes(r.ultronInFront)} · Accessibility connected: ${yes(r.accessibility)}",
        "Android accepted the request: ${yes(r.accepted)}",
        "Seen in front afterwards: ${r.observed ?: "unknown (needs Accessibility or Usage access)"}",
        "Result: ${r.result}" + if (r.reason.isNotEmpty()) " — ${r.reason}" else "",
    )

    private fun yes(b: Boolean) = if (b) "yes" else "no"
}
