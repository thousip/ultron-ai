package com.ultron.app.features

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Reminders and lists (Feature 05). Pure Kotlin, unit-tested. */
object SecretaryRules {
    data class Reminder(val id: Long, val text: String, val at: Long, val done: Boolean = false)

    /**
     * When a reminder should fire. "at 5 pm" that has already passed today means tomorrow.
     * Returns null for impossible times.
     */
    fun resolve(inMinutes: Int?, hour: Int?, minute: Int, dayOffset: Int, now: LocalDateTime): LocalDateTime? {
        if (inMinutes != null) return if (inMinutes in 1..7 * 24 * 60) now.plusMinutes(inMinutes.toLong()).withSecond(0).withNano(0) else null
        if (hour == null || hour !in 0..23 || minute !in 0..59) return null
        var t = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0).plusDays(dayOffset.toLong())
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t
    }

    private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.US)

    fun whenText(at: LocalDateTime, now: LocalDateTime): String = when (at.toLocalDate()) {
        now.toLocalDate() -> "today at ${at.format(TIME)}"
        now.toLocalDate().plusDays(1) -> "tomorrow at ${at.format(TIME)}"
        else -> at.format(DAY)
    }

    /** Spoken day plan from reminders, to-do items and the next alarm. */
    fun plan(reminders: List<Pair<String, LocalDateTime>>, todo: List<String>, nextAlarm: String?, now: LocalDateTime, te: Boolean): String {
        val today = reminders.filter { it.second.toLocalDate() == now.toLocalDate() && it.second.isAfter(now) }.sortedBy { it.second }
        val parts = mutableListOf<String>()
        if (today.isNotEmpty()) parts += (if (te) "ఈరోజు రిమైండర్లు: " else "Reminders today: ") +
            today.joinToString(", ") { "${it.first} at ${it.second.format(TIME)}" }
        if (todo.isNotEmpty()) parts += (if (te) "చేయాల్సినవి: " else "On your to-do list: ") + todo.take(6).joinToString(", ") +
            (if (todo.size > 6) (if (te) " ఇంకా ${todo.size - 6}" else " and ${todo.size - 6} more") else "")
        nextAlarm?.let { parts += (if (te) "తర్వాతి అలారం: " else "Next alarm: ") + it }
        if (parts.isEmpty()) return if (te) "ఈరోజు ప్లాన్‌లో ఏమీ లేవు. \"remind me…\" లేదా \"add … to my to do list\" అని చెప్పు." else
            "Nothing planned yet. Say \"remind me at 5 pm to …\" or \"add … to my to-do list\"."
        return parts.joinToString(". ") + "."
    }
}
