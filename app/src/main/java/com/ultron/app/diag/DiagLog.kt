package com.ultron.app.diag

/**
 * In-memory diagnostics (Settings → Diagnostics). Pure Kotlin, unit-tested.
 * Privacy: kept in RAM only (gone when the app closes), never written to disk, never sent anywhere.
 * Every line is passed through [redact] so API keys, tokens, OTP-like codes, phone numbers and emails never appear.
 * Callers must log technical facts only (codes, states, what the WAKE model heard) — never message or screen text.
 */
object DiagLog {
    enum class Cat(val label: String, val max: Int) { WAKE("Wake word", 10), VOICE("Voice", 20), CLOUD("Cloud AI", 10), SYSTEM("System", 20), PHONE("Phone control", 20), CORE("SONU Core", 15) }
    data class Entry(val time: Long, val cat: Cat, val text: String)

    private val lists = Cat.entries.associateWith { ArrayDeque<Entry>() }
    /** Bumps on every change so the screen knows to refresh. */
    @Volatile var version = 0
        private set

    var clock: () -> Long = { System.currentTimeMillis() }

    fun add(cat: Cat, text: String) {
        val e = Entry(clock(), cat, redact(text).take(240))
        synchronized(lists) {
            val q = lists.getValue(cat)
            q.addLast(e)
            while (q.size > cat.max) q.removeFirst()
            version++
        }
    }

    /** Newest first. */
    fun entries(cat: Cat): List<Entry> = synchronized(lists) { lists.getValue(cat).reversed() }

    fun clear() = synchronized(lists) { lists.values.forEach { it.clear() }; version++ }

    private val SECRET = Regex("(?i)(?<![A-Za-z0-9_])(AIza[0-9A-Za-z_\\-]{10,}|sk-[0-9A-Za-z_\\-]{10,}|gsk_[0-9A-Za-z]{10,}|ghp_[0-9A-Za-z]{10,}|bearer\\s+\\S+)")
    private val EMAIL = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+")
    private val DIGITS = Regex("(?<![\\d.])\\+?\\d[\\d -]{3,}\\d(?![\\d.])")

    /** Removes secrets, emails and long digit runs (OTPs, phone/card numbers). HTTP codes like 503 stay. */
    fun redact(s: String): String = s.replace(SECRET, "[secret]").replace(EMAIL, "[email]").replace(DIGITS, "[number]")
}
