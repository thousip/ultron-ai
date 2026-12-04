package com.ultron.app.actions

/** Finds the installed app you meant ("youtube", "యూట్యూబ్", "whats app"…). Pure Kotlin, unit-tested. */
object AppMatcher {
    private val TELUGU_NAMES = mapOf(
        "యూట్యూబ్" to "youtube", "వాట్సాప్" to "whatsapp", "వాట్సప్" to "whatsapp", "కెమెరా" to "camera", "గ్యాలరీ" to "gallery",
        "ఫోటోలు" to "photos", "ఫోటోస్" to "photos", "సెట్టింగ్స్" to "settings", "క్రోమ్" to "chrome", "ఇన్‌స్టాగ్రామ్" to "instagram",
        "ఇన్స్టాగ్రామ్" to "instagram", "మ్యాప్స్" to "maps", "మెసేజెస్" to "messages", "మెసేజ్" to "messages", "ఫోన్" to "phone",
        "కాలిక్యులేటర్" to "calculator", "క్లాక్" to "clock", "గడియారం" to "clock", "మ్యూజిక్" to "music", "స్పాటిఫై" to "spotify",
        "జీమెయిల్" to "gmail", "ఫేస్‌బుక్" to "facebook", "ఫేస్బుక్" to "facebook", "టెలిగ్రామ్" to "telegram", "కాంటాక్ట్స్" to "contacts",
        "ఫైల్స్" to "files", "ప్లే స్టోర్" to "play store", "క్యాలెండర్" to "calendar", "నోట్స్" to "notes",
    )

    private fun clean(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{Nd}]"), "")

    /** English version of a Telugu app name, if known. */
    fun english(name: String): String = TELUGU_NAMES[name.trim()] ?: name

    /** Returns the best (label, package) for [query] among [apps], or null if nothing is close. */
    fun best(query: String, apps: List<Pair<String, String>>): Pair<String, String>? {
        val q = clean(english(query))
        if (q.isEmpty()) return null
        var best: Pair<String, String>? = null
        var bestScore = 0
        for (app in apps) {
            val l = clean(app.first)
            val score = when {
                l == q -> 100
                l.startsWith(q) -> 80
                q.length >= 3 && l.contains(q) -> 60
                q.length >= 4 && distance(l, q) <= (if (q.length >= 7) 2 else 1) -> 50
                else -> 0
            }
            if (score > bestScore || (score == bestScore && score > 0 && app.first.length < (best?.first?.length ?: Int.MAX_VALUE))) {
                best = app
                bestScore = score
            }
        }
        return best
    }

    /** Edit distance (typos and speech mistakes). */
    fun distance(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]
            d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return d[b.length]
    }
}
