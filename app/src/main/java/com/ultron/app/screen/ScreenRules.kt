package com.ultron.app.screen

import com.ultron.app.actions.SafetyGate

/** What ULTRON read from your screen ONCE, when you pressed the accessibility shortcut. Memory only. */
data class ScreenSnapshot(val pkg: String, val app: String, val lines: List<String>, val time: Long, val blocked: Boolean = false)

/** Pure rules for consent-based screen awareness (M9). Unit-tested. */
object ScreenRules {
    const val MAX_LINES = 40
    const val FRESH_MS = 5 * 60_000L

    /** Cleans the raw texts from the screen: no private lines, no duplicates, limited size. Banking apps are refused. */
    fun snapshot(pkg: String, app: String, raw: List<String>, time: Long): ScreenSnapshot {
        if (SafetyGate.isFinancePackage(pkg) || SafetyGate.isFinanceName(app)) return ScreenSnapshot(pkg, app, emptyList(), time, blocked = true)
        val lines = raw.asSequence().map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 2 && !SafetyGate.isSensitiveText(it) }
            .distinct().take(MAX_LINES).map { it.take(200) }.toList()
        return ScreenSnapshot(pkg, app, lines, time)
    }

    fun fresh(s: ScreenSnapshot?, now: Long) = s != null && now - s.time in 0..FRESH_MS

    /** What ULTRON says about the screen (offline, never sent to Cloud AI). */
    fun describe(s: ScreenSnapshot, te: Boolean, full: Boolean = false): String {
        if (s.blocked) return if (te) "అది బ్యాంకింగ్/పేమెంట్ యాప్, అందుకే నేను చదవను." else "That's a banking or payment app, so I didn't read it."
        if (s.lines.isEmpty()) return if (te) "${s.app}లో నాకు చదవగలిగే టెక్స్ట్ కనిపించలేదు." else "I couldn't find readable text on ${s.app}."
        val shown = if (full) s.lines.take(15) else s.lines.take(5)
        val more = s.lines.size - shown.size
        val body = shown.joinToString(". ").take(if (full) 900 else 350)
        return if (te) "${s.app} స్క్రీన్‌పై: $body${if (more > 0) " … ఇంకా $more లైన్లు." else ""}"
        else "On ${s.app} I see: $body${if (more > 0) " … and $more more lines. Say \"read all of it\" to hear more." else ""}"
    }
}
