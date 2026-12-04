package com.ultron.app.memory

/** One thing you asked ULTRON to remember. Stored only on this phone, never sent to Cloud AI (D7). */
data class MemoryItem(val id: Long, val text: String, val created: Long)

/** Pure rules for local memory (M6). Unit-tested. */
object MemoryRules {
    const val MAX_ITEMS = 500
    const val MAX_CHARS = 300

    private val STOP = setOf(
        "the", "a", "an", "is", "are", "was", "my", "your", "i", "me", "you", "what", "whats", "what's", "where", "when", "who",
        "which", "do", "does", "did", "of", "to", "in", "on", "at", "for", "and", "it", "that", "this", "remember", "about",
        "tell", "know", "u", "please", "ultron", "sonu", "am", "be", "have", "has", "can", "kept", "put",
        "నా", "నీకు", "ఏమిటి", "ఏంటి", "ఎక్కడ", "గురించి", "గుర్తుందా",
    )

    fun keywords(s: String): Set<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{Nd}']+")).map { it.trim('\'') }.filter { it.length > 1 && it !in STOP }
            .map { if (it.length > 4 && it.endsWith("s")) it.dropLast(1) else it }.toSet()

    /** "my car is at level 2" → "your car is at level 2" (so ULTRON can say it back to you). */
    fun toYou(s: String): String {
        val map = mapOf("i" to "you", "i'm" to "you're", "im" to "you're", "my" to "your", "me" to "you", "mine" to "yours", "myself" to "yourself", "am" to "are")
        return s.split(" ").joinToString(" ") { w ->
            val lw = w.lowercase()
            map[lw] ?: w   // lowercase: it is said in the middle of "You told me: …"
        }.trim()
    }

    /** Clean what you said into a memory sentence. */
    fun clean(s: String): String = s.trim().removeSuffix(".").removePrefix("that ").removePrefix("about ").trim().take(MAX_CHARS)

    /** Memories that match a question or a "forget …" request, best first. */
    fun search(query: String, items: List<MemoryItem>): List<MemoryItem> {
        val q = keywords(query)
        if (q.isEmpty()) return emptyList()
        return items.map { it to keywords(it.text).count { k -> k in q } }
            .filter { it.second > 0 }.sortedWith(compareByDescending<Pair<MemoryItem, Int>> { it.second }.thenByDescending { it.first.created })
            .map { it.first }
    }

    /** Offline answer from memory, or null if nothing fits. */
    fun answer(question: String, items: List<MemoryItem>, te: Boolean): String? {
        val q = keywords(question)
        val hits = search(question, items).filter { m -> keywords(m.text).count { it in q } >= minOf(2, q.size) }
        if (hits.isEmpty()) return null
        val best = hits.take(2).joinToString(te.let { if (it) " మరియు " else " Also, " }) { toYou(it.text) }
        return if (te) "నువ్వు నాకు చెప్పావు: $best." else "You told me: $best."
    }
}
