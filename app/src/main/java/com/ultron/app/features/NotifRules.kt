package com.ultron.app.features

import com.ultron.app.panels.NotifItem

/**
 * Notification intelligence (Features 04/13). Pure Kotlin, unit-tested. Works only on notifications YOU allowed
 * ULTRON to see; OTPs and banking were already removed by PanelRules.sanitize. Nothing is sent anywhere.
 */
object NotifRules {
    val MESSAGING = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging",
        "org.telegram.messenger", "org.thoughtcrime.securesms", "com.instagram.android", "com.facebook.orca", "com.oplus.mms",
        "com.coloros.mms", "com.google.android.gm",
    )
    private val CALLS = setOf("com.google.android.dialer", "com.android.dialer", "com.android.incallui", "com.oplus.dialer", "com.coloros.dialer")
    private val URGENT = Regex("(?i)\\b(urgent|asap|important|emergency|call me|deadline|meeting|reminder|today|now)\\b")
    private val PROMO = Regex("(?i)(\\boffer\\b|\\bsale\\b|% off|cashback|\\bdeal\\b|discount|coupon|limited time|win |free gift|subscribe)")

    fun isMessage(n: NotifItem) = n.pkg in MESSAGING
    fun isCall(n: NotifItem) = n.pkg in CALLS || Regex("(?i)missed call").containsMatchIn(n.title + " " + n.text)

    /** Higher = more important. */
    fun priority(n: NotifItem, now: Long): Int {
        var p = 0
        if (isCall(n)) p += 50
        if (isMessage(n)) p += 40
        if (URGENT.containsMatchIn(n.title + " " + n.text)) p += 25
        if (PROMO.containsMatchIn(n.title + " " + n.text)) p -= 40
        val ageMin = ((now - n.time) / 60_000).coerceAtLeast(0)
        p -= (ageMin / 30).toInt().coerceAtMost(30)
        return p
    }

    fun visible(items: List<NotifItem>, hidden: Set<String>): List<NotifItem> =
        items.filter { n -> hidden.none { h -> n.app.equals(h, true) || n.pkg.contains(h.replace(" ", ""), true) } }

    fun ranked(items: List<NotifItem>, now: Long) = items.sortedByDescending { priority(it, now) }

    private fun line(n: NotifItem) = buildString {
        append(n.app)
        if (n.title.isNotBlank()) append(", ").append(n.title.take(40))
        if (n.text.isNotBlank()) append(": ").append(n.text.take(90))
    }

    /** What ULTRON says for "read my notifications". */
    fun summary(items: List<NotifItem>, now: Long, importantOnly: Boolean, te: Boolean, max: Int = 4): String {
        val r = ranked(items, now).let { l -> if (importantOnly) l.filter { priority(it, now) >= 25 } else l }
        if (r.isEmpty()) return if (te) "ముఖ్యమైన నోటిఫికేషన్లు ఏమీ లేవు." else if (importantOnly) "Nothing important right now." else "You have no notifications."
        val top = r.take(max).joinToString(". ") { line(it) }
        val more = r.size - minOf(max, r.size)
        return if (te) "${r.size} నోటిఫికేషన్లు. ముఖ్యమైనవి: $top" + (if (more > 0) ". ఇంకా $more." else ".")
        else "${r.size} notification${if (r.size == 1) "" else "s"}. ${if (importantOnly) "Important" else "Most important"}: $top" + (if (more > 0) ". And $more more." else ".")
    }

    /** Messages grouped by who sent them (title). [from] filters by name. */
    fun messages(items: List<NotifItem>, from: String?, te: Boolean): String {
        val msgs = items.filter { isMessage(it) && (from == null || it.title.contains(from, true)) }.sortedByDescending { it.time }
        if (msgs.isEmpty()) return if (te) "మెసేజ్‌లు ఏమీ లేవు." else if (from != null) "No messages from $from in your notifications." else "No new messages in your notifications."
        val groups = msgs.groupBy { it.title.ifBlank { it.app } }.entries.take(4)
        val body = groups.joinToString(". ") { (who, l) ->
            "$who (${l.first().app})" + (if (l.size > 1) ", ${l.size} messages, latest" else "") + ": ${l.first().text.take(100)}"
        }
        return if (te) "మెసేజ్‌లు: $body." else "Messages: $body."
    }

    /** Latest message to reply to (from [who] if given). */
    fun latestMessage(items: List<NotifItem>, who: String?): NotifItem? =
        items.filter { isMessage(it) && (who == null || it.title.contains(who, true)) }.maxByOrNull { it.time }

    /** Three short reply drafts. YOU choose one; ULTRON only fills it in, you press Send. */
    fun suggestReplies(text: String, te: Boolean): List<String> {
        val t = text.lowercase()
        return when {
            te -> listOf("సరే 👍", "తర్వాత మాట్లాడతాను.", "ఇప్పుడే చూస్తాను.")
            Regex("\\b(where are you|where r u|coming|reached|on the way)\\b").containsMatchIn(t) -> listOf("I'm on my way.", "Reaching in 10 minutes.", "I'll call you when I reach.")
            Regex("\\b(call me|can you call|call back)\\b").containsMatchIn(t) -> listOf("I'll call you in a few minutes.", "Busy now, will call you later.", "Can we text instead?")
            Regex("\\b(thanks|thank you|thx)\\b").containsMatchIn(t) -> listOf("You're welcome! 😊", "Anytime!", "No problem.")
            Regex("\\b(hi|hello|hey|good morning|good night)\\b").containsMatchIn(t) -> listOf("Hi! How are you?", "Hello! 😊", "Hey, what's up?")
            t.contains("?") -> listOf("Yes, sure.", "Sorry, not today.", "Let me check and tell you.")
            else -> listOf("Okay 👍", "Got it, thanks.", "I'll reply properly soon.")
        }
    }

    /** Feature 12: missed calls from the dialer's notifications (newest first). No call log permission is used. */
    fun missedCalls(items: List<NotifItem>, now: Long, te: Boolean): String {
        val calls = items.filter { isCall(it) && Regex("(?i)missed|మిస్").containsMatchIn(it.title + " " + it.text) }.sortedByDescending { it.time }
        if (calls.isEmpty()) return if (te) "మిస్డ్ కాల్స్ లేవు (నోటిఫికేషన్లలో)." else "No missed-call notifications."
        val who = calls.take(4).joinToString(", ") { n ->
            val name = n.text.substringAfter("from ", n.text).ifBlank { n.title }.trim().take(40)
            val mins = ((now - n.time) / 60_000).coerceAtLeast(0)
            val ago = when { mins < 1 -> if (te) "ఇప్పుడే" else "just now"; mins < 60 -> if (te) "$mins ని. క్రితం" else "$mins min ago"
                mins < 1440 -> if (te) "${mins / 60} గం. క్రితం" else "${mins / 60} h ago"; else -> if (te) "${mins / 1440} రోజుల క్రితం" else "${mins / 1440} days ago" }
            "$name ($ago)"
        }
        return if (te) "మిస్డ్ కాల్స్: $who. తిరిగి కాల్ చేయాలంటే \"call <పేరు>\" అను." else
            "Missed calls: $who. Say \"call <name>\" to call back — you'll confirm and press Call yourself."
    }
}
