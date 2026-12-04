package com.ultron.app.panels

import com.ultron.app.actions.SafetyGate

/** A notification shown in the Alerts panel. Kept in memory only, never stored or sent anywhere. */
data class NotifItem(val key: String, val pkg: String, val app: String, val title: String, val text: String, val time: Long)

/** A task ULTRON started for you (alarm, timer, calendar event). */
data class TaskItem(val id: Long, val kind: String, val text: String, val created: Long, val endsAt: Long = 0, val verified: Boolean = false)

/** Pure rules for the M7 panels. Unit-tested. */
object PanelRules {
    const val MAX_NOTIFS = 30
    const val HIDDEN = "Hidden: private (code, bank or password)"

    /** Banking/payment apps and OTP-like texts are never shown or read aloud. */
    fun sanitize(n: NotifItem): NotifItem? {
        if (SafetyGate.isFinancePackage(n.pkg) || SafetyGate.isFinanceName(n.app)) return n.copy(title = n.app, text = HIDDEN)
        if (SafetyGate.isSensitiveText(n.title + " " + n.text)) return n.copy(text = HIDDEN)
        if (n.title.isBlank() && n.text.isBlank()) return null
        return n.copy(title = n.title.take(80), text = n.text.take(160))
    }

    /** Newest first, one entry per key, limited. */
    fun merge(list: List<NotifItem>, add: NotifItem): List<NotifItem> =
        (listOf(add) + list.filterNot { it.key == add.key }).sortedByDescending { it.time }.take(MAX_NOTIFS)

    /** Recently used apps from (pkg, lastUsed, foregroundMs), without ULTRON itself, launchers and system UI. */
    fun recentApps(usage: List<Triple<String, Long, Long>>, exclude: Set<String>, max: Int = 6): List<String> =
        usage.filter { it.third > 0 && it.first !in exclude && !it.first.startsWith("com.android.systemui") }
            .sortedByDescending { it.second }.map { it.first }.distinct().take(max)

    fun remaining(endsAt: Long, now: Long): String {
        val s = ((endsAt - now) / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** Active tasks: timers not yet finished, other tasks from the last 24 h. */
    fun active(tasks: List<TaskItem>, now: Long): List<TaskItem> =
        tasks.filter { if (it.endsAt > 0) it.endsAt > now else now - it.created < 24 * 3600_000L }.sortedByDescending { it.created }

    fun taskLine(t: TaskItem, now: Long): String = when {
        t.endsAt > 0 -> "⏱ ${t.text} · ${remaining(t.endsAt, now)} left"
        else -> "${if (t.kind == "alarm") "⏰" else "📅"} ${t.text}${if (t.verified) " ✓" else ""}"
    }
}
