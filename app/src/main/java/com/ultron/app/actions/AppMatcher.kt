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

    /**
     * Core apps whose label differs between phones (OPPO "Phone" vs "Dialer"…). They are opened by their Android role
     * (dialer, camera, SMS…) unless an app with exactly that name is installed. Value = role key used by the executor.
     */
    val CORE_ROLES = mapOf(
        "camera" to "camera", "phone" to "dialer", "dialer" to "dialer", "dialler" to "dialer", "phone app" to "dialer",
        "messages" to "messaging", "messaging" to "messaging", "sms" to "messaging", "text messages" to "messaging",
        "browser" to "browser", "internet" to "browser", "web browser" to "browser",
        "maps" to "maps", "map" to "maps", "google maps" to "maps",
        "music" to "music", "music player" to "music",
        "gallery" to "gallery", "photos" to "gallery",
        "contacts" to "contacts",
        "settings" to "settings",
    )

    /** Words that are certainly app names, so "take me to youtube" opens the app, not map directions. */
    val KNOWN_APP_WORDS = CORE_ROLES.keys + setOf(
        "youtube", "whatsapp", "instagram", "chrome", "gmail", "play store", "files", "calendar", "clock", "calculator",
        "spotify", "facebook", "telegram", "notes", "youtube music",
    )

    private fun clean(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{Nd}]"), "")

    /** English version of a Telugu app name, if known. */
    fun english(name: String): String = TELUGU_NAMES[name.trim()] ?: name

    /** The role key for a core app word ("phone" → "dialer"), or null. */
    fun coreRole(name: String): String? = CORE_ROLES[english(name).trim().lowercase()]

    /** How well an app label matches what you said (0 = not at all). */
    fun score(query: String, label: String): Int {
        val q = clean(english(query))
        val l = clean(label)
        if (q.isEmpty() || l.isEmpty()) return 0
        return when {
            l == q -> 100
            l.startsWith(q) -> 80
            q.length >= 3 && l.contains(q) -> 60
            q.length >= 4 && distance(l, q) <= (if (q.length >= 7) 2 else 1) -> 50
            else -> 0
        }
    }

    /** Result of looking up an app name among installed launcher apps (label, package). */
    sealed interface Resolution {
        /** One clear app. [exact] = the label is exactly what you said. */
        data class Found(val label: String, val pkg: String, val exact: Boolean) : Resolution
        /** Several apps match equally well: ULTRON must ask which one, never guess. */
        data class Ambiguous(val options: List<Pair<String, String>>) : Resolution
        data object None : Resolution
    }

    /**
     * Picks the app you meant. Exact name wins; otherwise the single best match. If two or more DIFFERENT apps match
     * equally well (e.g. "you" → YouTube, YouTube Music), it returns [Resolution.Ambiguous] so ULTRON asks.
     */
    fun resolve(query: String, apps: List<Pair<String, String>>): Resolution {
        val scored = apps.distinctBy { it.second }.map { it to score(query, it.first) }.filter { it.second > 0 }
        if (scored.isEmpty()) return Resolution.None
        val top = scored.maxOf { it.second }
        val best = scored.filter { it.second == top }.map { it.first }
        if (best.size == 1) return Resolution.Found(best[0].first, best[0].second, top == 100)
        // Same score: if one label is clearly the shortest (e.g. "YouTube" vs "YouTube Kids" for a prefix) it is still
        // ambiguous, because the user may have meant either. Ask.
        return Resolution.Ambiguous(best.sortedBy { it.first.length }.take(4))
    }

    /** Returns the best (label, package) for [query] among [apps], or null if nothing is close. Kept for older callers. */
    fun best(query: String, apps: List<Pair<String, String>>): Pair<String, String>? = when (val r = resolve(query, apps)) {
        is Resolution.Found -> r.label to r.pkg
        is Resolution.Ambiguous -> r.options.first()
        Resolution.None -> null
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
