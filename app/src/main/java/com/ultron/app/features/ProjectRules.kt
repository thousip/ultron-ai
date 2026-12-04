package com.ultron.app.features

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Projects (Feature 08). Pure Kotlin, unit-tested. */
object ProjectRules {
    data class Item(val text: String, val done: Boolean = false, val time: Long = 0)
    data class Project(
        val name: String,
        val notes: List<Item> = emptyList(),
        val tasks: List<Item> = emptyList(),
        val milestones: List<Item> = emptyList(),
        val deadline: String? = null,   // ISO yyyy-mm-dd
    )

    /** The user's two named projects exist from the start. */
    val DEFAULTS = listOf("ULTRON", "TaajaMandi")

    /** Finds a project by a spoken name ("taaja mandi" → "TaajaMandi"). */
    fun find(name: String, all: List<Project>): Project? {
        val q = squash(name)
        if (q.isEmpty()) return null
        return all.firstOrNull { squash(it.name) == q } ?: all.firstOrNull { squash(it.name).startsWith(q) || q.startsWith(squash(it.name)) }
    }

    fun squash(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /** "20 december", "december 20", "dec 20 2027", "2026-12-20", "tomorrow", "in 10 days". Future dates only. */
    fun parseDate(raw: String, today: LocalDate): LocalDate? {
        val t = raw.lowercase().trim().replace(Regex("(\\d)(st|nd|rd|th)\\b"), "$1").replace(",", "")
        if (t == "today") return today
        if (t == "tomorrow") return today.plusDays(1)
        Regex("^in (\\d{1,3}) (day|days|week|weeks)$").find(t)?.let { m ->
            val n = m.groupValues[1].toLong(); return if (m.groupValues[2].startsWith("w")) today.plusWeeks(n) else today.plusDays(n)
        }
        Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").find(t)?.let { return try { LocalDate.parse(t) } catch (_: Exception) { null } }
        val m1 = Regex("^(\\d{1,2}) ([a-z]+)(?: (\\d{4}))?$").find(t)
        val m2 = Regex("^([a-z]+) (\\d{1,2})(?: (\\d{4}))?$").find(t)
        val (d, mon, y) = when {
            m1 != null -> Triple(m1.groupValues[1], m1.groupValues[2], m1.groupValues[3])
            m2 != null -> Triple(m2.groupValues[2], m2.groupValues[1], m2.groupValues[3])
            else -> return null
        }
        val month = MONTHS.indexOfFirst { mon.startsWith(it) } + 1
        if (month == 0) return null
        return try {
            var date = LocalDate.of(y.toIntOrNull() ?: today.year, month, d.toInt())
            if (y.isEmpty() && date.isBefore(today)) date = date.plusYears(1)
            date
        } catch (_: Exception) { null }
    }

    private val SHOW = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

    /** Spoken progress report. */
    fun report(p: Project, today: LocalDate, te: Boolean): String {
        val done = p.tasks.count { it.done }
        val total = p.tasks.size
        val pct = if (total == 0) 0 else done * 100 / total
        val open = p.tasks.filter { !it.done }.take(3).joinToString(", ") { it.text }
        val ms = p.milestones.filter { !it.done }
        val parts = mutableListOf<String>()
        parts += if (total == 0) (if (te) "${p.name}: ఇంకా టాస్క్‌లు లేవు" else "${p.name}: no tasks yet")
        else (if (te) "${p.name}: $total లో $done టాస్క్‌లు పూర్తి ($pct%)" else "${p.name}: $done of $total tasks done ($pct%)")
        if (open.isNotEmpty()) parts += (if (te) "తర్వాత: " else "Next: ") + open
        if (ms.isNotEmpty()) parts += (if (te) "మైల్‌స్టోన్లు మిగిలినవి: " else "Milestones left: ") + ms.joinToString(", ") { it.text }
        p.deadline?.let { iso ->
            try {
                val d = LocalDate.parse(iso)
                val left = ChronoUnit.DAYS.between(today, d)
                parts += if (te) "గడువు ${d.format(SHOW)} ($left రోజులు)" else when {
                    left < 0 -> "Deadline ${d.format(SHOW)} passed ${-left} days ago"
                    left == 0L -> "Deadline is today"
                    else -> "Deadline ${d.format(SHOW)}, $left days left"
                }
            } catch (_: Exception) {}
        }
        p.notes.lastOrNull()?.let { parts += (if (te) "చివరి నోట్: " else "Latest note: ") + it.text.take(120) }
        return parts.joinToString(". ") + "."
    }

    /** One line per project for the daily report file. */
    fun line(p: Project, today: LocalDate): String = report(p, today, false)
}
