package com.ultron.app.notify

import com.ultron.app.features.NotifRules
import com.ultron.app.panels.NotifItem
import com.ultron.app.panels.PanelRules

/**
 * What SONU says when a notification arrives. Pure Kotlin, unit-tested.
 * Privacy: OTP/banking/password notifications were already replaced by PanelRules.HIDDEN; for those SONU says only
 * that a private notification came. Nothing here is ever sent to Gemini or any server.
 */
object AnnounceRules {
    data class Settings(
        val on: Boolean = true,
        val sender: Boolean = true,
        val preview: Boolean = false,
        val importantOnly: Boolean = false,
        val quiet: Boolean = false,
        val quietFrom: Int = 22,
        val quietTo: Int = 7,
    )

    enum class Kind { MESSAGE, CALL, REMINDER, OTHER }

    private val REMINDER_PKGS = setOf("com.google.android.calendar", "com.android.calendar", "com.coloros.calendar", "com.oplus.calendar",
        "com.google.android.deskclock", "com.coloros.alarmclock", "com.oplus.alarmclock", "com.google.android.keep")

    fun kind(n: NotifItem): Kind = when {
        NotifRules.isCall(n) -> Kind.CALL
        NotifRules.isMessage(n) -> Kind.MESSAGE
        n.pkg in REMINDER_PKGS || Regex("(?i)\\b(reminder|alarm|event|meeting)\\b").containsMatchIn(n.title) -> Kind.REMINDER
        else -> Kind.OTHER
    }

    /** Inside quiet hours (wraps over midnight: 22 → 7). */
    fun quietNow(s: Settings, hour: Int): Boolean = s.quiet && if (s.quietFrom <= s.quietTo) hour in s.quietFrom until s.quietTo else hour >= s.quietFrom || hour < s.quietTo

    /** Duplicate = same app and sender within [windowMs] (WhatsApp re-posts "2 new messages" updates). */
    fun duplicate(n: NotifItem, recent: Map<String, Long>, now: Long, windowMs: Long = 20_000): Boolean =
        recent[fingerprint(n)]?.let { now - it in 0..windowMs } ?: false

    fun fingerprint(n: NotifItem) = n.pkg + "|" + n.title.trim().lowercase()

    /** False = stay silent. [windowMs] = the "repeat" setting (same sender announced once per window). */
    fun shouldAnnounce(n: NotifItem, s: Settings, hour: Int, now: Long, recent: Map<String, Long>, windowMs: Long = 60_000): Boolean {
        if (!s.on || quietNow(s, hour)) return false
        if (n.title.isBlank() && n.text.isBlank()) return false
        if (duplicate(n, recent, now, windowMs)) return false
        if (s.importantOnly && kind(n) == Kind.OTHER && NotifRules.priority(n, now) < 25) return false
        return true
    }

    private fun hidden(n: NotifItem) = n.text == PanelRules.HIDDEN

    /** Who called, from a missed-call notification: title "Missed call" + text "Amma", or title "Amma". Null if unknown. */
    fun caller(n: NotifItem): String? {
        val t = n.title.trim(); val x = n.text.trim()
        val raw = if (Regex("(?i)^\\d* ?missed calls?$|^missed call from$").containsMatchIn(t) || t.isEmpty()) x else t
        val who = raw.replace(Regex("(?i)^(?:missed call(?:s)? from|missed call:?)\\s*"), "").replace(Regex("\\s*\\(\\d+\\)$"), "").trim()
        return who.takeIf { it.isNotEmpty() && !Regex("(?i)missed call").containsMatchIn(it) && it != PanelRules.HIDDEN }
    }

    /** Spoken text. Never starts with "Sonu" (that would wake ULTRON's own listener). */
    fun text(n: NotifItem, s: Settings, te: Boolean): String {
        val who = (if (kind(n) == Kind.CALL) caller(n) else n.title.trim()).takeIf { s.sender && !it.isNullOrEmpty() && !hidden(n) && it != n.app }
        val preview = n.text.trim().takeIf { s.preview && it.isNotEmpty() && !hidden(n) }?.take(120)
        if (hidden(n)) return if (te) "${n.app} నుండి ఒక ప్రైవేట్ నోటిఫికేషన్ వచ్చింది." else "You received a private notification from ${n.app}."
        val head = when (kind(n)) {
            Kind.MESSAGE -> when {
                who != null && te -> "$who నుండి ${n.app} మెసేజ్ వచ్చింది"
                who != null -> "You received ${a(n.app)} ${n.app} message from $who"
                te -> "${n.app} మెసేజ్ వచ్చింది"
                else -> "You received ${a(n.app)} ${n.app} message"
            }
            Kind.CALL -> if (te) "మిస్డ్ కాల్${who?.let { ": $it" } ?: ""}" else "Missed call${who?.let { " from $it" } ?: ""}"
            Kind.REMINDER -> if (te) "రిమైండర్${who?.let { ": $it" } ?: ""}" else "Reminder${who?.let { ": $it" } ?: ""}"
            // For other apps the title is usually a subject ("Order shipped"), not a person.
            Kind.OTHER -> when {
                who != null && te -> "${n.app} నోటిఫికేషన్: $who"
                who != null -> "You received ${a(n.app)} ${n.app} notification: $who"
                te -> "${n.app} నోటిఫికేషన్ వచ్చింది"
                else -> "You received ${a(n.app)} ${n.app} notification"
            }
        }
        val tail = if (preview != null) ": $preview" else if (kind(n) == Kind.MESSAGE) (if (te) ". చదవమంటావా? \"read it\" అను." else ". Say \"read it\" to hear it.") else ""
        return "$head$tail".let { if (it.endsWith(".") || it.endsWith("?")) it else "$it." }
    }

    private fun a(word: String) = if (word.firstOrNull()?.lowercaseChar() in setOf('a', 'e', 'i', 'o', 'u')) "an" else "a"

    /** "read it": the full message, unless it's private. */
    fun readOut(n: NotifItem?, te: Boolean): String = when {
        n == null -> if (te) "ఇప్పుడే చెప్పిన నోటిఫికేషన్ ఏదీ లేదు." else "There's no recent notification to read."
        hidden(n) -> if (te) "అది ప్రైవేట్ (కోడ్ లేదా బ్యాంక్), అందుకే చదవను." else "That one is private (a code or bank notification), so I won't read it."
        n.text.isBlank() -> if (te) "${n.app}: ${n.title}. అందులో టెక్స్ట్ లేదు." else "${n.app}, ${n.title}. It has no text."
        else -> (if (te) "${n.title.ifBlank { n.app }} (${n.app}): " else "${n.title.ifBlank { n.app }} on ${n.app} says: ") + n.text.take(400)
    }
}
