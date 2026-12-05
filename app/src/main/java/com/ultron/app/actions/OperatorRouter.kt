package com.ultron.app.actions

/**
 * Phrases for the SONU operator commands (notification follow-ups, replies, contacts, previous app, YouTube results,
 * announcement settings). Pure Kotlin, unit-tested. Input is already normalised by [CommandRouter.normalise].
 */
object OperatorRouter {
    private const val ORD = "first|1st|second|2nd|third|3rd|fourth|4th|fifth|5th|top|one|two|three|four|five|\\d"

    fun parse(t: String): Command? {
        // ---- the notification SONU just announced ----
        if (Regex("^(?:read|open|play)(?: me)? (?:it|that|this|the message|that message|this message|message|the notification|that notification)(?: (?:aloud|out|out loud|again))?$|^what does it say$|^what did (?:he|she|they) (?:say|send)$|^(?:ఆ )?మెసేజ్ చదువు$|^అది చదువు$|^చదువు$").matches(t))
            return Command.ReadLastNotification
        if (Regex("^(?:repeat|say again|read again)(?: that| the)? (?:message|notification)(?: again)?$|^repeat that message$|^మళ్ళీ చదువు$").matches(t))
            return Command.RepeatNotification
        if (Regex("^(?:clear|dismiss|remove|delete)(?: all)?(?: of)?(?: my| the)? notifications$|^నోటిఫికేషన్లు (?:క్లియర్ చేయి|తీసేయి)$").matches(t))
            return Command.ClearNotifications
        if (Regex("^(?:tell me|read|show|what are|give me)(?: me)? (?:my |the )?missed calls$").matches(t)) return Command.MissedCalls
        if (Regex("^(?:check|read|go through) (?:my |the )?notifications and tell me (?:what|which (?:ones|notifications)?) (?:needs?|need) (?:my )?attention$|^what needs my attention$|^anything (?:important|urgent)$|^what(?:'s| is) important$").matches(t))
            return Command.ReadNotifications(importantOnly = true)
        // Stop the running plan/routine (same as "stop").
        if (Regex("^(?:stop|cancel|abort|end)(?: the| this| my| that)? (?:routine|task|plan|steps)$").matches(t)) return Command.StopAll
        // Goals: "I want to listen to music" → resume / start music in your music app, and check it plays.
        if (Regex("^(?:i want to|i wanna|i'd like to|let me|let's) (?:listen to|hear|play) (?:some )?(?:music|songs?)$|^put on (?:some )?(?:music|songs?)$|^play some (?:music|songs?)$|^(?:i need|give me) (?:some )?music$|^(?:మ్యూజిక్|పాటలు) (?:వినాలి|పెట్టు|వినిపించు)$").matches(t))
            return Command.MediaResume(null)
        // "I want to watch YouTube" / "let me check Instagram" → open that app (only for names that are certainly apps).
        Regex("^(?:i want to|i wanna|let me|i'd like to) (?:watch|use|check|see|scroll|browse) (?:my )?(.+?)(?: app)?$").find(t)?.let { m ->
            val name = m.groupValues[1].trim()
            if (name in AppMatcher.KNOWN_APP_WORDS || name in setOf("netflix", "hotstar", "prime video", "reels", "snapchat", "linkedin", "twitter", "x")) return Command.OpenApp(if (name == "reels") "instagram" else name)
        }
        if (Regex("^read (?:all )?(?:my |the )?important notifications$|^read my notifications and tell me which (?:ones )?are important$|^which notifications are important$").matches(t))
            return Command.ReadNotifications(importantOnly = true)

        // ---- messages from someone ----
        Regex("^(?:find |read |check )?(?:me )?(?:the |my )?(?:latest|last|newest|recent|new) (?:message|messages|text|whatsapp message) from (.+?)(?: and read it(?: aloud| out| out loud)?)?(?: aloud| out loud)?$").find(t)
            ?.let { return Command.ReadMessages(who(it.groupValues[1])) }
        Regex("^(?:find |read |check )?(.+?)'s (?:latest |last |new )?(?:message|messages|text|whatsapp message|notification|notifications)(?: and read it(?: aloud| out)?)?(?: aloud)?$").find(t)
            ?.let { return Command.ReadMessages(who(it.groupValues[1])) }
        Regex("^what did (.+?) (?:message|text|send|whatsapp)(?: me)?$|^what (?:message|messages) did (.+?) send(?: me)?$").find(t)
            ?.let { return Command.ReadMessages(who(it.groupValues[1].ifEmpty { it.groupValues[2] })) }
        Regex("^read (?:my |the )?(?:latest |last |new )?([a-z][a-z .]{1,20}?) notifications?$").find(t)
            ?.takeIf { it.groupValues[1].trim() !in setOf("latest", "last", "new", "all", "important", "my") }
            ?.let { return Command.ReadAppNotifications(it.groupValues[1].trim()) }

        // ---- reply through the notification (confirmed first) ----
        Regex("^(?:reply|respond|answer) to (.+?) (?:saying|with|that) (.+)$").find(t)
            ?.let { return Command.NotifReply(who(it.groupValues[1]), it.groupValues[2].trim()) }
        Regex("^(?:reply|respond)(?: back)? (?:saying|with) (.+)$").find(t)?.let { return Command.NotifReply(null, it.groupValues[1].trim()) }

        // ---- contacts and calls ----
        Regex("^(?:find|what(?:'s| is)|tell me|get|show me|look up)(?: me)? (.+?)'s (?:phone )?number$|^(?:find|look up|show)(?: the)? (?:phone )?number (?:of|for) (.+)$|^(.+?)(?: యొక్క)? నంబర్ (?:చెప్పు|ఏంటి|వెతుకు)$").find(t)
            ?.let { return Command.ContactLookup(who(it.groupValues.drop(1).first { g -> g.isNotEmpty() })) }
        if (Regex("^(?:call|ring|phone|dial)(?: back)? (?:the )?(?:last|latest|most recent) (?:missed )?(?:caller|missed call|person who called(?: me)?|number that called(?: me)?)$|^call back the last missed call$|^return (?:the|my) last (?:missed )?call$|^call (?:him|her|them) back$").matches(t))
            return Command.CallLastMissed

        // ---- previous app ----
        if (Regex("^(?:open|go to|switch to|launch|reopen)(?: the| my)? (?:app|one) (?:that )?i (?:was )?(?:used|using|opened|had open|was in)(?: before| earlier| last| just now)?$|^(?:open|reopen)(?: my| the)? (?:last|previous|recent) (?:used )?app$|^(?:switch|jump|flip) back$|^(?:switch|go|jump|flip) back to the (?:previous|last|other) app$|^(?:open |go to |switch to |return to )?(?:the )?(?:previous|last|other) app$|^return to the (?:previous|last) app$").matches(t))
            return Command.PreviousApp
        Regex("^(?:return|go back|switch back|come back) to (?:the )?(.+?)(?: app)?$").find(t)
            ?.takeIf { it.groupValues[1] !in setOf("home", "home screen", "previous app", "last app", "start") }
            ?.let { return Command.OpenApp(it.groupValues[1].trim()) }

        // ---- YouTube: search and play the Nth real result ----
        youtube(t)?.let { return it }

        // ---- announcement settings ----
        Regex("^(?:turn |switch )?(on|off) (?:notification |message )?announcements?$|^(?:turn |switch )(on|off) (?:notification |message )?announcements?$|^(?:turn |switch )(on|off) (?:announcing|announce) notifications$").find(t)
            ?.let { return Command.AnnounceSetting("on", it.groupValues.drop(1).first { g -> g.isNotEmpty() } == "on") }
        Regex("^(start|stop) announcing (?:my )?(?:notifications|messages)$|^(announce|don't announce|do not announce) (?:my )?(?:notifications|messages)$").find(t)?.let {
            val w = it.groupValues[1].ifEmpty { it.groupValues[2] }
            return Command.AnnounceSetting("on", w == "start" || w == "announce")
        }
        Regex("^(?:turn |switch )?(on|off) (?:message |notification )?previews?$|^(?:turn |switch )(on|off) (?:message |notification )?previews?$").find(t)
            ?.let { return Command.AnnounceSetting("preview", it.groupValues.drop(1).first { g -> g.isNotEmpty() } == "on") }
        Regex("^(?:turn |switch )?(on|off) quiet hours$|^(?:turn |switch )(on|off) quiet hours$").find(t)
            ?.let { return Command.AnnounceSetting("quiet", it.groupValues.drop(1).first { g -> g.isNotEmpty() } == "on") }
        Regex("^(?:announce |read )?only important notifications$|^announce only important(?: ones| notifications)?$").find(t)
            ?.let { return Command.AnnounceSetting("important", true) }
        return null
    }

    fun youtube(t: String): Command? {
        val tail = "(?:,? (?:and |then |and then )?(?:play|open|tap|start|show)(?: me)? (?:the )?($ORD)(?: one| result| video| search result)?)"
        Regex("^(?:open (?:up )?youtube,? (?:and |then )?)?(?:search|look up|find)(?: youtube)?(?: for)? (.{2,100}?)(?: on youtube)?$tail$").find(t)
            ?.takeIf { t.contains("youtube") }
            ?.let { return Command.YouTubePlay(it.groupValues[1].trim(), YouTubeRules.ordinal(it.groupValues[2]) ?: 1) }
        Regex("^(?:open youtube,? (?:and |then )?)?play (?:the )?($ORD) (?:result|video) (?:for|of) (.{2,100}?)(?: on youtube)?$").find(t)
            ?.takeIf { t.contains("youtube") }
            ?.let { return Command.YouTubePlay(it.groupValues[2].trim(), YouTubeRules.ordinal(it.groupValues[1]) ?: 1) }
        Regex("^(?:open youtube,? (?:and |then )?)?play (.{2,100}?) (?:on|in) youtube$|^open youtube,? (?:and |then )?play (.{2,100})$").find(t)
            ?.let { return Command.YouTubePlay(it.groupValues[1].ifEmpty { it.groupValues[2] }.trim(), 1) }
        return null
    }

    /** "the nth result" alone (inside a plan, after a YouTube search). */
    fun pickNth(t: String): Int? = Regex("^(?:and )?(?:play|open|tap|start|show)(?: me)? (?:the )?($ORD)(?: one| result| video| search result)$").find(t)
        ?.let { YouTubeRules.ordinal(it.groupValues[1]) }

    private fun who(s: String) = s.trim().removePrefix("my ").removePrefix("the ").trim()
}

/**
 * Multi-step requests: "open YouTube, search Telugu songs and play the second result".
 * Splits on commas / "then" / "and", parses each part, and carries the context (which app is open) to the next part.
 * Returns null unless EVERY part is a command (so ordinary sentences with commas stay one command or chat).
 */
object TaskPlanner {
    private val SPLIT = Regex("\\s*,\\s*(?:and then |then |and )?|\\s+and then\\s+|\\s+then\\s+|\\s+after that\\s+|\\s*తర్వాత\\s*")
    private const val MAX_STEPS = 8

    fun plan(t: String, parseOne: (String) -> Command?): Command? {
        if (!(t.contains(",") || Regex("\\bthen\\b|after that|తర్వాత").containsMatchIn(t))) return null
        val parts = t.split(SPLIT).map { it.trim() }.filter { it.isNotEmpty() }.flatMap { splitAnd(it, parseOne) }
        if (parts.size < 2 || parts.size > MAX_STEPS) return null
        val steps = mutableListOf<Command>()
        var app: String? = null
        for (p in parts) {
            val c = contextual(p, app, steps.lastOrNull()) ?: parseOne(p) ?: return null
            // "open YouTube" followed by a YouTube search/play: the search opens YouTube itself.
            if (c is Command.YouTubePlay && steps.lastOrNull() is Command.AppSearch && (steps.last() as Command.AppSearch).app == "youtube") steps.removeAt(steps.lastIndex)
            if (steps.lastOrNull().let { it is Command.OpenApp && opensSameApp(it.name, c) }) steps.removeAt(steps.lastIndex)
            steps += c
            app = appOf(c) ?: app
        }
        if (steps.size == 1) return steps[0]
        // Calls, messages and replies need a contact pick and your "yes" one at a time; control words act alone.
        if (steps.any { it is Command.Chain || it is Command.Call || it is Command.Message || it is Command.NotifReply || it is Command.CallLastMissed ||
                it is Command.StopAll || it is Command.EmergencyStop || it is Command.HandsFree || it is Command.RoutineSave || it is Command.RoutineRun }) return null
        return Command.Chain(steps)
    }

    /** "search X and play the second result" → two parts, only when both halves are commands. */
    private fun splitAnd(p: String, parseOne: (String) -> Command?): List<String> {
        val m = Regex("^(.+?) and (.+)$").find(p) ?: return listOf(p)
        val (a, b) = m.destructured
        if (OperatorRouter.pickNth(b) != null) return listOf(a, b)
        return if (parseOne(p) == null && parseOne(a) != null && parseOne(b) != null) listOf(a, b) else listOf(p)
    }

    private fun contextual(p: String, app: String?, prev: Command?): Command? {
        // "play the second result" after a YouTube search
        OperatorRouter.pickNth(p)?.let { n ->
            if (prev is Command.AppSearch && prev.app == "youtube") return Command.YouTubePlay(prev.query, n)
            if (prev is Command.YouTubePlay) return prev.copy(n = n)
        }
        if (app == null) return null
        // "search X" inside the app that is open
        Regex("^(?:search|look up|find|look for)(?: for)? (.{2,100})$").find(p)?.let {
            val q = it.groupValues[1]
            if (Regex(" (?:on|in) [a-z]").containsMatchIn(q)) return null
            return GoalRouter.parse("search $q on $app") ?: Command.AppSearch(app, q)
        }
        // "read Ravi's message" inside WhatsApp etc. is already a command; "play X" inside a music app:
        Regex("^play (.{2,100})$").find(p)?.takeIf { app in setOf("spotify", "youtube music", "jiosaavn", "gaana", "wynk") && OperatorRouter.pickNth(p) == null }
            ?.let { return GoalRouter.parse("play ${it.groupValues[1]} on $app") }
        return null
    }

    private fun appOf(c: Command): String? = when (c) {
        is Command.OpenApp -> c.name
        is Command.AppSearch -> c.app
        is Command.YouTubePlay -> "youtube"
        is Command.MediaResume -> c.app
        is Command.PlaySearch -> c.app
        else -> null
    }

    private fun opensSameApp(name: String, c: Command): Boolean = when (c) {
        is Command.AppSearch -> c.app == name && c.app in setOf("youtube", "spotify", "youtube music", "play store")
        is Command.YouTubePlay -> name == "youtube"
        is Command.MediaResume -> c.app == name
        is Command.PlaySearch -> c.app == name
        is Command.Search -> name in setOf("chrome", "google", "browser")
        else -> false
    }
}
