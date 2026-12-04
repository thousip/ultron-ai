package com.ultron.app.features

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Personal finance notebook (Feature 14). Pure Kotlin, unit-tested.
 * It only RECORDS what you tell it. It never pays, transfers, reads bank SMS or opens banking apps.
 */
object FinanceRules {
    data class Entry(val id: Long, val amount: Long, val category: String, val note: String, val income: Boolean, val time: Long)

    /** "500", "1,200", "₹2k", "rs 300", "5 thousand", "2.5 lakh", "1 crore". Whole rupees. */
    fun amount(raw: String): Long? {
        val t = raw.lowercase().replace(",", "").replace("₹", " ").replace(Regex("\\b(?:rs\\.?|inr|rupees?|bucks)\\b"), " ").trim()
        val m = Regex("^(\\d+(?:\\.\\d+)?)\\s*(k|thousand|lakh|lakhs|lac|crore|crores)?$").find(t.replace(Regex("\\s+"), " ")) ?: return null
        val n = m.groupValues[1].toDouble()
        val mult = when (m.groupValues[2]) { "k", "thousand" -> 1_000.0; "lakh", "lakhs", "lac" -> 100_000.0; "crore", "crores" -> 10_000_000.0; else -> 1.0 }
        val v = (n * mult).roundToLong()
        return v.takeIf { it in 1..10_000_000_000 }
    }

    private val CATS = linkedMapOf(
        "food" to listOf("food", "lunch", "dinner", "breakfast", "snacks", "restaurant", "swiggy", "zomato", "tea", "coffee", "biryani"),
        "groceries" to listOf("groceries", "grocery", "vegetables", "milk", "rice", "kirana", "fruits"),
        "transport" to listOf("petrol", "diesel", "fuel", "bus", "auto", "taxi", "uber", "ola", "train", "metro", "travel", "transport", "rapido"),
        "bills" to listOf("electricity", "water bill", "bill", "bills", "recharge", "wifi", "internet", "rent", "gas"),
        "shopping" to listOf("shopping", "clothes", "shoes", "amazon", "flipkart", "dress"),
        "health" to listOf("medicine", "medicines", "doctor", "hospital", "pharmacy", "health"),
        "education" to listOf("books", "course", "fees", "school", "college", "education"),
        "entertainment" to listOf("movie", "movies", "netflix", "games", "entertainment"),
    )

    fun category(raw: String): String {
        val t = raw.lowercase().trim()
        CATS.forEach { (c, words) -> if (c == t || words.any { w -> Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(t) }) return c }
        return t.split(Regex("\\s+")).firstOrNull { it.length > 2 }?.take(20) ?: "other"
    }

    fun rupees(v: Long): String {
        val s = v.toString()
        if (s.length <= 3) return "₹$s"
        val last3 = s.takeLast(3); var rest = s.dropLast(3)
        val parts = mutableListOf<String>()
        while (rest.length > 2) { parts.add(0, rest.takeLast(2)); rest = rest.dropLast(2) }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return "₹" + parts.joinToString(",") + "," + last3
    }

    /** Start of the period (inclusive) in local time. */
    fun since(period: String, today: LocalDate): LocalDate = when (period) {
        "today" -> today
        "week" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        else -> today.withDayOfMonth(1)
    }

    private fun day(t: Long, zone: ZoneId) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()

    fun summary(entries: List<Entry>, period: String, today: LocalDate, zone: ZoneId, budgets: Map<String, Long>, te: Boolean): String {
        val from = since(period, today)
        val inP = entries.filter { !day(it.time, zone).isBefore(from) }
        val spent = inP.filter { !it.income }
        val total = spent.sumOf { it.amount }
        val income = inP.filter { it.income }.sumOf { it.amount }
        val label = when (period) { "today" -> if (te) "ఈ రోజు" else "today"; "week" -> if (te) "ఈ వారం" else "this week"; else -> if (te) "ఈ నెల" else "this month" }
        if (spent.isEmpty() && income == 0L) return if (te) "$label ఖర్చులు ఏవీ నమోదు కాలేదు." else "Nothing recorded $label."
        val byCat = spent.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.amount } }.entries.sortedByDescending { it.value }
        val parts = mutableListOf(if (te) "$label ఖర్చు ${rupees(total)}" else "You spent ${rupees(total)} $label")
        if (byCat.isNotEmpty()) parts += (if (te) "ఎక్కువ: " else "Top: ") + byCat.take(3).joinToString(", ") { "${it.key} ${rupees(it.value)}" }
        if (income > 0) parts += if (te) "ఆదాయం ${rupees(income)}" else "Income ${rupees(income)}"
        if (period == "month") budgetNotes(spent, budgets, te).let { if (it.isNotEmpty()) parts += it }
        return parts.joinToString(". ") + "."
    }

    /** Budget status for this month's spending. [budgets] key "" = overall. */
    fun budgetNotes(monthSpent: List<Entry>, budgets: Map<String, Long>, te: Boolean): String = budgets.entries.sortedBy { it.key }.mapNotNull { (cat, limit) ->
        val used = if (cat.isEmpty()) monthSpent.sumOf { it.amount } else monthSpent.filter { it.category == cat }.sumOf { it.amount }
        val name = cat.ifEmpty { if (te) "మొత్తం" else "overall" }
        val pct = if (limit == 0L) 0 else (used * 100 / limit).toInt()
        when {
            used > limit -> if (te) "$name బడ్జెట్ ${rupees(used - limit)} మించింది" else "$name budget is over by ${rupees(used - limit)}"
            pct >= 80 -> if (te) "$name బడ్జెట్ $pct% వాడారు" else "$name budget $pct% used, ${rupees(limit - used)} left"
            else -> null
        }
    }.joinToString(". ")

    /** Standard reducing-balance EMI. Returns monthly EMI, total interest. */
    fun emi(principal: Long, ratePct: Double, months: Int): Pair<Long, Long> {
        require(principal > 0 && months > 0 && ratePct >= 0)
        val r = ratePct / 12 / 100
        val e = if (r == 0.0) principal.toDouble() / months else principal * r * (1 + r).pow(months) / ((1 + r).pow(months) - 1)
        val emi = e.roundToLong()
        return emi to (emi * months - principal)
    }
}
