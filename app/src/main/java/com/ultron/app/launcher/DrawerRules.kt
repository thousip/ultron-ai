package com.ultron.app.launcher

/** Pure app-drawer rules (M10). Unit-tested. Apps are (label, package). */
object DrawerRules {
    /** Alphabetical; with a search, names starting with it first, then names containing it. */
    fun filter(apps: List<Pair<String, String>>, query: String): List<Pair<String, String>> {
        val q = query.trim().lowercase()
        val sorted = apps.distinctBy { it.second }.sortedBy { it.first.lowercase() }
        if (q.isEmpty()) return sorted
        val starts = sorted.filter { it.first.lowercase().startsWith(q) }
        val words = sorted.filter { a -> a !in starts && a.first.lowercase().split(" ").any { it.startsWith(q) } }
        val contains = sorted.filter { a -> a !in starts && a !in words && (a.first.lowercase().contains(q) || a.second.lowercase().contains(q)) }
        return starts + words + contains
    }
}
