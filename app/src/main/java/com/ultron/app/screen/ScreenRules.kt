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

    /** Feature 06: what kind of screen this is and a sensible next step (offline, from the lines you shared). */
    fun explain(s: ScreenSnapshot, te: Boolean): String {
        if (s.blocked) return describe(s, te)
        val all = s.lines.joinToString(" ").lowercase()
        fun any(vararg w: String) = w.any { all.contains(it) }
        val (kind, next) = when {
            any("error", "failed", "something went wrong", "try again", "not responding", "no internet", "couldn't") ->
                "an error message" to "Read the message, then tap \"Try again\" or go back. If it repeats, check the internet or restart the app."
            any("sign in", "log in", "login", "username", "forgot password") ->
                "a sign-in screen" to "Type your details yourself. I never read or type passwords."
            any("allow", "deny", "permission", "while using the app", "don't allow") ->
                "a permission request" to "Allow only if this app really needs it for what you're doing. If unsure, choose \"Don't allow\"; you can change it later."
            any("update", "install", "download") && any("now", "later") ->
                "an update or download prompt" to "Updates from the Play Store are usually safe. Avoid installing apps from unknown links."
            any("cart", "checkout", "add to bag", "buy now", "price") ->
                "a shopping page" to "Check the price and seller. I won't help with paying, but I can tell you what's on screen."
            any("type a message", "message", "send", "online", "last seen") ->
                "a chat" to "You can ask me to suggest a reply, or say \"type …\" and then press Send yourself."
            any("settings", "wi-fi", "bluetooth", "display", "battery", "notifications") ->
                "a settings page" to "Say \"tap\" and an option's name to open it, or \"scroll down\" for more."
            any("search", "results") -> "search results" to "Say \"tap\" and a result's name to open it."
            else -> "a ${s.app} page" to "Say \"what can I do here\" (with phone control on) to hear the buttons."
        }
        val gist = s.lines.take(3).joinToString(". ").take(160)
        return if (te) "ఇది ${s.app}లో $kind లా ఉంది. పైన: $gist. సూచన: $next"
        else "This looks like $kind in ${s.app}. At the top: $gist. Suggestion: $next"
    }
}
