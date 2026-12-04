package com.ultron.app.actions

/** Pure contact rules for M8 (unit-tested). ULTRON only PREPARES calls/messages; you press Call / Send. */
object ContactRules {
    /** Last 10 digits identify a number (ignores +91, spaces, dashes). */
    fun key(number: String) = number.filter { it.isDigit() }.takeLast(10)

    /** Best matches for what you said: exact name, then starts-with, then contains. One entry per number, max 3. */
    fun pick(query: String, found: List<Contact>): List<Contact> {
        val q = query.trim().lowercase()
        fun rank(c: Contact): Int {
            val n = c.name.lowercase()
            return when {
                n == q -> 0
                n.startsWith("$q ") || n.startsWith(q) -> 1
                n.split(" ").any { it == q } -> 2
                else -> 3
            }
        }
        return found.filter { key(it.number).length >= 3 }.sortedWith(compareBy<Contact>({ rank(it) }, { it.name.length }))
            .distinctBy { key(it.number) }.take(3)
    }

    /** Number for a WhatsApp link: digits only, with India's 91 added to plain 10-digit mobile numbers. */
    fun whatsappNumber(number: String): String {
        val d = number.filter { it.isDigit() }.trimStart('0')
        return if (d.length == 10) "91$d" else d
    }
}
