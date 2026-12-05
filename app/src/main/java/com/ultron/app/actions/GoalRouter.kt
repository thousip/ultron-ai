package com.ultron.app.actions

/**
 * Outcome-oriented requests (the agent layer above single commands). Pure Kotlin, unit-tested.
 * "open Spotify and play my last paused song" is ONE goal (resume playback in Spotify), not "open an app and stop".
 * Input is already normalised by [CommandRouter.normalise].
 */
object GoalRouter {
    private val MUSIC_APPS = "spotify|youtube music|yt music|jiosaavn|saavn|gaana|wynk|apple music|amazon music"
    private const val SEARCH_APPS = "youtube|spotify|play store|google play|chrome|google|the web|web|internet|maps|google maps|youtube music"

    private fun app(raw: String?) = raw?.trim()?.removePrefix("the ")?.takeIf { it.isNotEmpty() }?.let {
        when (it) { "yt music" -> "youtube music"; "saavn" -> "jiosaavn"; "google play" -> "play store"; else -> it }
    }

    /** "… and open the best result" → ULTRON opens the real results and lets you pick (it never guesses "best"). */
    private val PICK_TAIL = Regex(" (?:and|then) (?:open|play|show|pick)(?: me)? (?:the |a )?(?:best|first|top|most relevant)?(?: relevant| matching)? ?(?:result|video|one|link)s?$")

    fun parse(t0: String): Command? {
        val t = t0.replace(PICK_TAIL, "")
        // ---- now playing ----
        if (Regex("^(?:what(?:'s| is)?|which) (?:song|track|music)(?: is)?(?: this| playing| playing now| on)?$|^what(?:'s| is) playing(?: now| right now)?$|^(?:who|what) (?:is )?(?:this song|singing)$|^ఏ పాట (?:ప్లే అవుతోంది|వస్తోంది)$").matches(t))
            return Command.MediaNowPlaying

        // ---- latest notification ----
        if (Regex("^(?:read|tell me|show|check|what(?:'s| is| are)) (?:me )?(?:my |the )?(?:latest|last|newest|recent|new) notifications?$").matches(t))
            return Command.ReadNotifications()

        // ---- resume last paused ----
        val opener = "(?:open (?:up )?($MUSIC_APPS)(?: app)? (?:and|then|&) )?"
        Regex("^$opener(?:play|resume|continue|start)(?: playing)? (?:my |the )?(?:last|previous(?:ly)?|recent(?:ly)?)? ?(?:paused|played|stopped)? ?(?:song|track|music|playlist|playback)(?: again)?(?: (?:on|in) ($MUSIC_APPS))?$")
            .find(t)?.takeIf { Regex("last|paused|previous|recent|again").containsMatchIn(t) || it.groupValues[1].isNotEmpty() || it.groupValues[2].isNotEmpty() }
            ?.let { return Command.MediaResume(app(it.groupValues[1].ifEmpty { it.groupValues[2] })) }
        Regex("^(?:resume|continue|unpause) ($MUSIC_APPS)$|^(?:play|resume) (?:on )?($MUSIC_APPS)$").find(t)
            ?.let { return Command.MediaResume(app(it.groupValues[1].ifEmpty { it.groupValues[2] })) }
        if (t in setOf("చివరి పాట ప్లే చేయి", "ఆపిన పాట ప్లే చేయి", "మ్యూజిక్ కొనసాగించు")) return Command.MediaResume(null)

        // ---- files: "open my files and find the latest PDF" → search your Files app for that type ----
        Regex("^open (?:my |the )?(files|file manager|my files)(?: app)? (?:and |then |& )?(?:find|show|search for|look for|search)(?: me)? (?:the |my )?(?:latest|newest|recent|last)? ?(pdf|document|photo|video|download|apk|audio)s?$").find(t)
            ?.let { return Command.AppSearch("files", it.groupValues[2]) }

        // ---- search inside an app ----
        Regex("^(?:open (?:up )?($SEARCH_APPS)(?: app)? (?:and|then|&) )(?:search|look|find)(?: for| up)? (.{2,100})$").find(t)
            ?.let { return search(it.groupValues[1], it.groupValues[2]) }
        Regex("^(?:search|look up|find|look for)(?: for)? (.{2,100}?) (?:on|in|using) ($SEARCH_APPS)$").find(t)
            ?.let { return search(it.groupValues[2], it.groupValues[1]) }
        Regex("^(?:search|look up)(?: on| in)? ($SEARCH_APPS)(?: for)? (.{2,100})$").find(t)
            ?.let { return search(it.groupValues[1], it.groupValues[2]) }
        Regex("^($SEARCH_APPS) (?:search|lo search|లో వెతుకు) (.{2,100})$").find(t)
            ?.let { return search(it.groupValues[1], it.groupValues[2]) }

        // ---- search inside ANY other app (Accessibility adapter): "search shoes on Flipkart", "open Zomato and search pizza" ----
        val anyApp = "([a-z0-9][a-z0-9 .+-]{1,25}?)"
        Regex("^open (?:up )?$anyApp(?: app)? (?:and|then|&) (?:search|look|find)(?: for| up)? (.{2,100})$").find(t)
            ?.let { return search(it.groupValues[1], it.groupValues[2]) }
        Regex("^(?:search|look up|look for|find)(?: for)? (.{2,100}?) (?:on (?:the )?$anyApp(?: app)?|in (?:the )?$anyApp app)$").find(t)
            ?.let { return search(it.groupValues[2].ifEmpty { it.groupValues[3] }, it.groupValues[1]) }

        // ---- play something by search ----
        Regex("^(?:open (?:up )?($MUSIC_APPS|youtube)(?: app)? (?:and|then|&) )?play (.{2,100}?)(?: (?:on|in|using) ($MUSIC_APPS|youtube))?$").find(t)?.let { m ->
            val what = m.groupValues[2].trim()
            if (Regex("^(?:the |a |some )?(?:music|song|songs|video|media|audio)$").matches(what)) return null   // plain "play music" = media key
            val where = app(m.groupValues[1].ifEmpty { m.groupValues[3] })
            // Without an app named, only music-sounding requests ("play a game with me" is chat, not a song).
            if (where == null && !Regex("\\b(?:songs?|music|album|playlist|track|tracks|by|lo-?fi|radio|podcast|hits|bhajans?|ghazals?|melod(?:y|ies)|beats|jazz|rock|pop|classical|instrumental)\\b").containsMatchIn(what)) return null
            if (where == "youtube") return Command.AppSearch("youtube", what)   // YouTube has no play-from-search: open results
            return Command.PlaySearch(what.removePrefix("me ").removePrefix("some "), where)
        }

        // ---- places ----
        Regex("^(?:find|show|search for|look for|where is|where's)(?: me)?(?: the| a| an)? (?:nearest |closest |nearby )(.{2,60}?)(?: near me| nearby| around me| around here)?( and (?:open |get |give me |start )?(?:directions|navigation|navigate(?: there)?))?$").find(t)
            ?.let { return if (it.groupValues[2].isNotEmpty()) Command.Navigate(it.groupValues[1].trim()) else Command.PlaceSearch(it.groupValues[1].trim()) }
        Regex("^(?:find|show|search for|look for)(?: me)?(?: the| a| an| some)? (.{2,60}?) (?:near me|nearby|around me|around here)( and (?:open |get |give me |start )?(?:directions|navigation|navigate(?: there)?))?$").find(t)
            ?.let { return if (it.groupValues[2].isNotEmpty()) Command.Navigate(it.groupValues[1].trim()) else Command.PlaceSearch(it.groupValues[1].trim()) }
        return null
    }

    private fun search(rawApp: String, q: String): Command {
        val a = app(rawApp)!!
        val query = q.trim().removeSuffix(" for me").trim()
        return when (a) {
            "chrome", "google", "the web", "web", "internet" -> Command.Search(query)
            "maps", "google maps" -> Command.PlaceSearch(query)
            else -> Command.AppSearch(a, query)
        }
    }
}
