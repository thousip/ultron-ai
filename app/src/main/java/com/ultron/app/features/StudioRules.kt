package com.ultron.app.features

import com.ultron.app.cloud.GeminiRequest
import java.net.URLEncoder

/** Research, content and translation helpers (Features 09/15/16). Pure Kotlin, unit-tested. */
object StudioRules {
    // ---------- Feature 09: Wikipedia ----------
    fun wikiHost(te: Boolean) = if (te) "te.wikipedia.org" else "en.wikipedia.org"
    fun searchUrl(topic: String, te: Boolean) = "https://${wikiHost(te)}/w/api.php?action=query&list=search&format=json&srlimit=1&srsearch=" +
        URLEncoder.encode(topic.take(120), "UTF-8")
    fun summaryUrl(title: String, te: Boolean) = "https://${wikiHost(te)}/api/rest_v1/page/summary/" +
        URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
    fun pageUrl(title: String, te: Boolean) = "https://${wikiHost(te)}/wiki/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")

    fun firstTitle(searchJson: String): String? {
        val i = searchJson.indexOf("\"search\"").takeIf { it >= 0 } ?: return null
        return GeminiRequest.stringValue(searchJson, "title", i)
    }

    /** Disambiguation pages and empty extracts are not answers. */
    fun extract(summaryJson: String): String? {
        if (GeminiRequest.stringValue(summaryJson, "type") == "disambiguation") return null
        return GeminiRequest.stringValue(summaryJson, "extract")?.trim()?.ifEmpty { null }
    }

    /** First [n] sentences, at most ~400 characters, for speaking. */
    fun shorten(text: String, n: Int = 3): String {
        val s = text.replace(Regex("\\s+"), " ").split(Regex("(?<=[.!?।])\\s+(?=[A-Z\\p{IsTelugu}\"(])")).take(n).joinToString(" ")
        return if (s.length <= 420) s else s.take(417).substringBeforeLast(' ') + "…"
    }

    // ---------- Feature 15: content studio ----------
    const val CONTENT_PERSONA = "You are a friendly writing assistant. Write exactly what is asked, ready to copy, in plain text " +
        "without markdown or quotes. Keep it short (under 90 words unless a story or email needs more). Never include personal data."

    fun contentPrompt(kind: String, topic: String, te: Boolean): String {
        val what = when (kind) {
            "caption" -> "a catchy social media caption with 2–3 hashtags"
            "post" -> "a short social media post"
            "poem" -> "a short 6–8 line poem"
            "story" -> "a very short story (about 120 words)"
            "email" -> "a short polite email with a subject line"
            "birthday" -> "a warm birthday message"
            "wish" -> "a warm short greeting message"
            "product" -> "a short product description (3 sentences)"
            "slogan" -> "three short slogan ideas, one per line"
            "joke" -> "one clean, friendly joke"
            else -> "a short piece of writing"
        }
        return "Write $what about: $topic." + if (te) " Write it in Telugu." else ""
    }

    /** Offline fallback: simple but usable templates. */
    fun template(kind: String, topic: String): String {
        val t = topic.trim().replaceFirstChar { it.uppercase() }
        val tag = "#" + topic.split(Regex("\\s+")).filter { it.length > 2 }.take(2).joinToString("") { w -> w.replaceFirstChar { it.uppercase() } }
            .replace(Regex("[^\\p{L}\\p{N}#]"), "")
        return when (kind) {
            "caption" -> "$t — moments like this make the day. ✨ $tag #GoodVibes"
            "post" -> "Today's thought: $t. Small steps every day add up to big changes. What do you think? $tag"
            "poem" -> "$t, quiet and bright,\nyou fill the day with gentle light.\nIn every step and every turn,\nthere's always something new to learn."
            "story" -> "Once, in a small town, someone set out to understand $topic. Each day brought a little lesson, " +
                "a little failure and a little hope. By the end of the year they hadn't just learned about $topic — they had learned about themselves."
            "email" -> "Subject: $t\n\nHello,\n\nI'm writing about $topic. Could we find a time to discuss it this week?\n\nThank you,\n"
            "birthday" -> "Happy birthday, ${topic.trim()}! Wishing you health, happiness and a wonderful year ahead. 🎉"
            "wish" -> "Warm wishes for $topic! Have a wonderful day. 😊"
            "product" -> "$t is made to make your day easier. Simple to use, built to last and great value. Try it today."
            "slogan" -> "$t — made for you.\nThink $topic, think better.\n$t: every day, every way."
            "joke" -> "Why did $topic join the gym? It wanted to work on its core features!"
            else -> t
        }
    }

    // ---------- Feature 16: translator ----------
    const val TRANSLATE_PERSONA = "You are a translator between English and Telugu. Reply with ONLY the translation in the target " +
        "language's own script, then on a new line a simple pronunciation in Latin letters if the target is Telugu. No explanations."

    fun translatePrompt(text: String, toTelugu: Boolean) = "Translate into ${if (toTelugu) "Telugu" else "English"}: $text"

    /** Small offline phrasebook (used when Cloud AI is off or there is no internet). */
    val PHRASES = listOf(
        "hello" to "నమస్కారం (namaskāram)", "how are you" to "మీరు ఎలా ఉన్నారు? (mīru elā unnāru?)",
        "i am fine" to "నేను బాగున్నాను (nēnu bāgunnānu)", "thank you" to "ధన్యవాదాలు (dhanyavādālu)",
        "please" to "దయచేసి (dayachēsi)", "sorry" to "క్షమించండి (kṣamin̄caṇḍi)", "yes" to "అవును (avunu)", "no" to "కాదు (kādu)",
        "good morning" to "శుభోదయం (śubhōdayaṁ)", "good night" to "శుభ రాత్రి (śubha rātri)", "welcome" to "స్వాగతం (svāgataṁ)",
        "what is your name" to "మీ పేరు ఏమిటి? (mī pēru ēmiṭi?)", "my name is" to "నా పేరు (nā pēru)",
        "where is the bus stand" to "బస్ స్టాండ్ ఎక్కడ ఉంది? (bas sṭāṇḍ ekkaḍa undi?)", "how much is this" to "ఇది ఎంత? (idi enta?)",
        "i don't understand" to "నాకు అర్థం కాలేదు (nāku arthaṁ kālēdu)", "help" to "సహాయం (sahāyaṁ)", "water" to "నీళ్ళు (nīḷḷu)",
        "food" to "భోజనం (bhōjanaṁ)", "come here" to "ఇక్కడికి రా (ikkaḍiki rā)", "wait" to "ఆగండి (āgaṇḍi)",
        "i love you" to "నేను నిన్ను ప్రేమిస్తున్నాను (nēnu ninnu prēmistunnānu)", "happy birthday" to "పుట్టినరోజు శుభాకాంక్షలు (puṭṭinarōju śubhākāṅkṣalu)",
        "see you tomorrow" to "రేపు కలుద్దాం (rēpu kaluddāṁ)", "let's go" to "వెళ్దాం (veḷdāṁ)", "very good" to "చాలా బాగుంది (cālā bāgundi)",
        "i am hungry" to "నాకు ఆకలిగా ఉంది (nāku ākaligā undi)", "call me" to "నాకు ఫోన్ చేయి (nāku phōn cēyi)",
        "good" to "బాగుంది (bāgundi)", "today" to "ఈ రోజు (ī rōju)", "tomorrow" to "రేపు (rēpu)", "friend" to "స్నేహితుడు (snēhituḍu)",
    )

    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N} ']"), " ").replace(Regex("\\s+"), " ").trim()

    fun offlineTranslate(text: String, toTelugu: Boolean): String? {
        val q = norm(text)
        return if (toTelugu) PHRASES.firstOrNull { it.first == q }?.second
        else PHRASES.firstOrNull { norm(it.second.substringBefore(" (")) == q }?.first?.replaceFirstChar { it.uppercase() }
    }

    /** Text for speaking: the Telugu script part only (TTS reads the pronunciation badly). */
    fun speakable(translation: String) = translation.substringBefore(" (").lineSequence().first().trim()
}
