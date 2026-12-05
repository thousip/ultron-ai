package com.ultron.app.screen

import com.ultron.app.actions.SafetyGate

/** Pure rules for voice phone control (Feature 03). Unit-tested. Nothing here touches the phone. */
object AutomationRules {
    /** One thing on screen that has a label. */
    data class Item(val label: String, val clickable: Boolean, val editable: Boolean = false)

    fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** How well a screen label matches what you said (0 = no match). */
    fun score(said: String, label: String): Int {
        val a = norm(said); val b = norm(label)
        if (a.isEmpty() || b.isEmpty()) return 0
        return when {
            a == b || a.replace(" ", "") == b.replace(" ", "") -> 100   // "wifi" = "Wi-Fi"
            b.startsWith("$a ") || b.startsWith(a) && a.length >= 4 -> 80
            Regex("(^| )" + Regex.escape(a) + "( |$)").containsMatchIn(b) -> 60
            a.length >= 4 && b.contains(a) -> 40
            else -> 0
        }
    }

    /** Best match, preferring exact, clickable and short labels. Null if nothing matches well enough. */
    fun pick(said: String, items: List<Item>): Item? =
        items.map { it to score(said, it.label) }.filter { it.second >= 40 }
            .sortedWith(compareByDescending<Pair<Item, Int>> { it.second }.thenByDescending { it.first.clickable }.thenBy { it.first.label.length })
            .firstOrNull()?.first

    /** What to tap for what you said: exactly one control, several (ULTRON asks instead of guessing), or none. */
    sealed interface Choice {
        data class One(val index: Int) : Choice
        data class Many(val labels: List<String>, val count: Int) : Choice
        data object None : Choice
    }

    /**
     * Like [pick], but never guesses: if two or more tappable controls match equally well (two "OK" buttons, "Wi-Fi" and
     * "Wi-Fi calling" for "wi"), it returns [Choice.Many] so ULTRON asks which one.
     */
    fun choose(said: String, items: List<Item>): Choice {
        val scored = items.mapIndexed { i, it -> Triple(i, it, score(said, it.label)) }.filter { it.third >= 40 }
        if (scored.isEmpty()) return Choice.None
        val top = scored.maxOf { it.third }
        var best = scored.filter { it.third == top }
        if (best.any { it.second.clickable }) best = best.filter { it.second.clickable }
        if (best.size == 1) return Choice.One(best[0].first)
        // The same text twice where only one is tappable is handled above; real duplicates are ambiguous.
        return Choice.Many(best.map { it.second.label }.distinctBy { norm(it) }.take(4), best.size)
    }

    /** A control that opens an app's search ("Search", "Search YouTube", id …/search_button). Never a "search history" list item. */
    fun isSearchControl(label: String?, viewId: String?): Boolean {
        val l = norm(label.orEmpty()); val id = viewId.orEmpty().lowercase().substringAfter(":id/")
        if (Regex("history|recent|clear|settings").containsMatchIn(l)) return false
        return Regex("(^| )(search|find|వెతుకు)( |$)").containsMatchIn(l) && l.length <= 40 || Regex("(^|_)search(_|$)|search_?(button|icon|bar|box|view|src|edit)").containsMatchIn(id)
    }

    /** Buttons whose effect is hard to undo: ULTRON asks before tapping them. */
    private val RISKY = Regex("(?i)\\b(delete|remove|uninstall|erase|clear|reset|format|wipe|send|post|publish|submit|upload|buy|purchase|order|checkout|check out|" +
        "subscribe|unsubscribe|call|dial|sign out|log out|logout|block|report|discard|forward|reply all|install|update|accept|agree|confirm)\\b")

    fun risky(label: String) = RISKY.containsMatchIn(label)

    /** Apps ULTRON must never control (banking/payments). */
    fun blockedApp(pkg: String, appLabel: String) = SafetyGate.isFinancePackage(pkg) || SafetyGate.isFinanceName(appLabel)

    /** Short spoken list of what can be tapped here: no private text, no duplicates. */
    fun actionList(items: List<Item>, max: Int = 10): List<String> =
        items.asSequence().filter { it.clickable }.map { it.label.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length in 2..40 && !SafetyGate.isSensitiveText(it) && !SafetyGate.isBlockedRequest(it) }
            .distinctBy { norm(it) }.take(max).toList()
}
