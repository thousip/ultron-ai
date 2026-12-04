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

    /** Apps ULTRON must never control (banking/payments). */
    fun blockedApp(pkg: String, appLabel: String) = SafetyGate.isFinancePackage(pkg) || SafetyGate.isFinanceName(appLabel)

    /** Short spoken list of what can be tapped here: no private text, no duplicates. */
    fun actionList(items: List<Item>, max: Int = 10): List<String> =
        items.asSequence().filter { it.clickable }.map { it.label.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length in 2..40 && !SafetyGate.isSensitiveText(it) && !SafetyGate.isBlockedRequest(it) }
            .distinctBy { norm(it) }.take(max).toList()
}
