package com.ultron.app.actions

/**
 * User-controlled app memory: your own nicknames for apps ("gram" = Instagram) and your preferred music app.
 * Pure Kotlin, unit-tested. Stored on the phone only (Prefs), bounded, editable and deletable by voice.
 */
object AliasRules {
    const val MAX_ALIASES = 30
    private val NAME = "([a-z0-9][a-z0-9 .'+-]{0,30}?)"
    private val MUSIC_APPS = setOf("spotify", "youtube music", "jiosaavn", "gaana", "wynk", "amazon music", "apple music")

    fun parse(t: String): Command? {
        Regex("^(?:my (?:default |preferred |favou?rite )?music app is|use|set my (?:default )?music app to|i (?:use|prefer)) $NAME(?: for music| for songs| as my music app)?$").find(t)?.let {
            val app = it.groupValues[1].trim().removeSuffix(" app")
            val musical = t.startsWith("my ") || t.startsWith("set ") || t.contains("music") || t.contains("songs")
            if (musical && (app in MUSIC_APPS || t.contains("music app"))) return Command.SetMusicApp(app)
        }
        Regex("^when i say $NAME,? (?:open|launch|i mean|that means|it means) (?:the )?$NAME(?: app)?$").find(t)?.let {
            return alias(it.groupValues[1], it.groupValues[2])
        }
        Regex("^$NAME (?:means|is short for|is my name for) (?:the )?$NAME(?: app)?$").find(t)?.takeIf { !t.startsWith("what ") && !t.startsWith("who ") }?.let {
            return alias(it.groupValues[1], it.groupValues[2])
        }
        Regex("^(?:forget|remove|delete) (?:the )?(?:nickname|alias|shortcut) $NAME$").find(t)?.let { return Command.RemoveAlias(it.groupValues[1].trim()) }
        if (Regex("^(?:list|show|what are) (?:my )?(?:app )?(?:nicknames|aliases|shortcuts)$").matches(t)) return Command.ListAliases
        return null
    }

    private fun alias(a: String, app: String): Command? {
        val al = a.trim(); val ap = app.trim()
        if (al.isEmpty() || ap.isEmpty() || al == ap || al.length < 2) return null
        return Command.SetAlias(al, ap)
    }

    /** The app you meant: your nickname resolved, else what you said. */
    fun resolve(name: String, aliases: Map<String, String>): String = aliases[name.trim().lowercase()] ?: name

    /** Adds/replaces one alias, keeping at most [MAX_ALIASES] (oldest dropped). Null = refused (private data). */
    fun add(aliases: Map<String, String>, alias: String, app: String): Map<String, String>? {
        if (SafetyGate.isSensitiveText(alias) || SafetyGate.isSensitiveText(app) || SafetyGate.isFinanceName(app)) return null
        val m = LinkedHashMap(aliases); m.remove(alias.lowercase()); m[alias.lowercase()] = app.lowercase()
        while (m.size > MAX_ALIASES) m.remove(m.keys.first())
        return m
    }

    /** "gram=instagram" lines ↔ map (how Prefs stores them). */
    fun encode(m: Map<String, String>): String = m.entries.joinToString("\n") { "${it.key}=${it.value}" }
    fun decode(s: String?): Map<String, String> = s.orEmpty().lines().mapNotNull { l ->
        val i = l.indexOf('='); if (i <= 0) null else l.substring(0, i) to l.substring(i + 1)
    }.toMap(LinkedHashMap())
}
