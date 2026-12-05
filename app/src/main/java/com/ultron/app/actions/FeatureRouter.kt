package com.ultron.app.actions

/**
 * Offline parser for the newer voice features (Features 01–20). Pure Kotlin, unit-tested, no AI, no shell:
 * it only matches phrases. [CommandRouter.parse] calls it; text is already normalised (lower case, no filler).
 */
object FeatureRouter {
    private fun has(t: String, vararg words: String) = words.any { w ->
        if (w.all { it.code < 128 }) Regex("(^|[^a-z])" + Regex.escape(w) + "([^a-z]|$)").containsMatchIn(t) else t.contains(w)
    }

    // ---------- voice control ----------
    private val STOP = setOf(
        "stop", "cancel", "stop it", "stop talking", "stop listening", "be quiet", "quiet", "shut up", "enough", "never mind",
        "nevermind", "stop everything", "cancel everything", "stop speaking", "stop the voice", "stop reading", "stop announcing", "stop reading notifications", "be silent", "shut up please", "ఆపు", "ఆపేయ్", "ఆపండి", "ఆగు", "aapu", "apu",
    )

    fun control(t: String): Command? = when {
        t in setOf("emergency stop", "emergency", "stop all automation", "kill switch") || has(t, "అత్యవసర స్టాప్") -> Command.EmergencyStop
        t in STOP -> Command.StopAll
        Regex("^(?:turn |switch )?(?:on |start )?(?:hands[- ]?free|conversation mode|continuous (?:conversation|listening))(?: mode)?(?: on)?$").matches(t) -> Command.HandsFree(true)
        Regex("^(?:turn |switch )?(?:off |stop |end )(?:hands[- ]?free|conversation mode|continuous (?:conversation|listening))(?: mode)?$").matches(t) ||
            Regex("^(?:hands[- ]?free|conversation mode)(?: mode)? off$").matches(t) -> Command.HandsFree(false)
        else -> null
    }

    // ---------- phone control (Accessibility) ----------
    fun nav(t: String): Command? {
        val op = when {
            Regex("^(?:go |press )?back$|^go back$|^press back$|^వెనక్కి(?: వెళ్ళు)?$").matches(t) -> NavOp.BACK
            Regex("^(?:go |press )?home$|^go to (?:the )?home ?screen$|^హోమ్$").matches(t) -> NavOp.HOME
            Regex("^(?:show |open )?(?:the )?recent(?:s| apps)$|^switch apps$").matches(t) -> NavOp.RECENTS
            Regex("^(?:open |show |pull down )(?:the )?notification (?:shade|panel|bar)$|^pull down (?:the )?notifications$|^open (?:the |my )?notifications$").matches(t) -> NavOp.NOTIFICATIONS
            Regex("^(?:open |show )(?:the )?quick settings$").matches(t) -> NavOp.QUICK_SETTINGS
            Regex("^scroll(?: down)?$|^scroll down(?: a bit)?$|^page down$|^కిందకి స్క్రోల్ చేయి$").matches(t) -> NavOp.SCROLL_DOWN
            Regex("^scroll up(?: a bit)?$|^page up$|^పైకి స్క్రోల్ చేయి$").matches(t) -> NavOp.SCROLL_UP
            Regex("^lock (?:the |my )?(?:screen|phone)$").matches(t) -> NavOp.LOCK
            Regex("^(?:take a |take )?screenshot$").matches(t) -> NavOp.SCREENSHOT
            else -> null
        }
        if (op != null) return Command.Nav(op)
        media(t)?.let { return it }
        // "take me to Settings / YouTube" is an app, not map directions.
        Regex("^(?:take me|bring me|go) (?:to|into) (?:the |my )?(.{2,40}?)$").find(t)?.let { m ->
            val d = m.groupValues[1]
            if (Regex("(?:^| )settings?$").containsMatchIn(d)) return CommandRouter.parse("open $d") ?: Command.OpenSettings(SettingsPage.MAIN)
            val name = CommandRouter.appName(d) ?: d
            if (d.endsWith(" app") || AppMatcher.english(name).lowercase() in AppMatcher.KNOWN_APP_WORDS) return Command.OpenApp(name)
        }
        Regex("^(?:navigate|directions|get directions|give me directions|take me|drive|route me)(?: me)? to (.{2,80})$").find(t)?.let { return Command.Navigate(it.groupValues[1].trim()) }
        Regex("^(.{2,80}?)\\s*(?:కి|కు) (?:దారి చూపించు|నావిగేట్ చేయి|వెళ్ళాలి)$").find(t)?.let { return Command.Navigate(it.groupValues[1].trim()) }
        if (has(t, "what can i do here", "what can i tap", "what buttons are here", "what are the options here", "ఇక్కడ ఏమి చేయొచ్చు")) return Command.ScreenActions
        Regex("^(?:tap|click|press|select|touch)(?: on)?(?: the)? (.{1,40}?)(?: button| option| tab)?$").find(t)?.let { return Command.Tap(it.groupValues[1].trim()) }
        Regex("^(.{1,40}?)\\s*(?:నొక్కు|క్లిక్ చేయి|ట్యాప్ చేయి)$").find(t)?.let { return Command.Tap(it.groupValues[1].trim()) }
        Regex("^(?:type|write|enter text|input)\\s+(.{1,300})$").find(t)?.let { return Command.TypeText(it.groupValues[1].trim()) }
        return null
    }

    /** "pause the music", "next song", "play" — only short, clear media phrases (so "play a game" isn't one). */
    fun media(t: String): Command? {
        val m = "(?: the)?(?: music| song| track| video| media| audio)?"
        val op = when {
            Regex("^(?:play|resume)$m$|^(?:resume|continue)(?: the)? (?:music|song|video|playback)$").matches(t) -> MediaOp.PLAY
            Regex("^(?:pause|stop)(?: the)? (?:music|song|track|video|media|audio|playback)$|^pause$").matches(t) -> MediaOp.PAUSE
            Regex("^(?:next|skip)(?: the)?(?: song| track| video)?$|^(?:play )?(?:the )?next (?:song|track|video)$|^skip (?:this )?(?:song|track)$").matches(t) -> MediaOp.NEXT
            Regex("^(?:previous|last|go back a)(?: song| track| video)?$|^(?:go |skip )?(?:back )?to (?:the )?previous (?:song|track|video)$|^(?:play )?(?:the )?previous (?:song|track|video)$").matches(t) -> MediaOp.PREVIOUS
            Regex("^(?:play ?/ ?pause|toggle (?:the )?(?:music|playback))$").matches(t) -> MediaOp.PLAY_PAUSE
            t in setOf("పాట ఆపు", "మ్యూజిక్ ఆపు") -> MediaOp.PAUSE
            t in setOf("పాట ప్లే చేయి", "మ్యూజిక్ ప్లే చేయి") -> MediaOp.PLAY
            t in setOf("తర్వాతి పాట", "నెక్స్ట్ పాట") -> MediaOp.NEXT
            else -> null
        }
        return op?.let { Command.Media(it) }
    }

    fun routines(t: String): Command? {
        Regex("^(?:save|create|make|add) (?:a )?routine (?:called |named )?([a-z0-9 ]{2,30}?)\\s*[:,]\\s*(.+)$").find(t)?.let {
            return Command.RoutineSave(it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        Regex("^(?:run|start|do|play) (?:the )?(?:routine )?([a-z0-9 ]{2,30}?) routine$|^(?:run|start|do) (?:the )?routine (?:called |named )?([a-z0-9 ]{2,30})$").find(t)?.let {
            return Command.RoutineRun((it.groupValues[1].ifEmpty { it.groupValues[2] }).trim())
        }
        if (Regex("^(?:list|show|what are)(?: my)? routines$").matches(t)) return Command.RoutineList
        Regex("^(?:delete|remove) (?:the )?routine (?:called |named )?([a-z0-9 ]{2,30})$").find(t)?.let { return Command.RoutineDelete(it.groupValues[1].trim()) }
        return null
    }

    /** "open settings then scroll down then tap wifi" → steps. Null unless EVERY part is a command. Max 8 steps. */
    fun chain(t: String, parseOne: (String) -> Command?): Command? {
        val parts = t.split(Regex("\\s*(?:,\\s*)?(?:\\band then\\b|\\bthen\\b|\\bafter that\\b|తర్వాత)\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2 || parts.size > 8) return null
        val steps = parts.map { p -> parseOne(p) ?: return null }
        // Calls/messages need you to pick the contact and press Call/Send yourself; control words act alone.
        if (steps.any {
                it is Command.Chain || it is Command.RoutineSave || it is Command.RoutineRun || it is Command.Call || it is Command.Message ||
                    it is Command.StopAll || it is Command.EmergencyStop || it is Command.HandsFree
            }) return null
        return Command.Chain(steps)
    }
}

/** Phrases for notifications, messages and the secretary (Features 04/05/13). */
object SecretaryRouter {
    private val NUMS = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "ten" to 10, "fifteen" to 15, "twenty" to 20,
        "thirty" to 30, "forty five" to 45, "half an" to 30, "an" to 1, "a" to 1)

    fun notifications(t: String): Command? {
        if (Regex("^(?:read|check|show|what are|any|summari[sz]e|tell me)(?: me)?(?: my| the)? (?:important |new |latest )?notifications\\??$|^(?:do i have|any) (?:new )?notifications$|^what did i miss$|^నోటిఫికేషన్లు (?:చదువు|చెప్పు)$").matches(t))
            return Command.ReadNotifications(importantOnly = t.contains("important") || t == "what did i miss")
        if (Regex("^(?:read|check|summari[sz]e|any|show)(?: me)?(?: my)? (?:new )?(?:messages|chats|whatsapp messages|texts)$|^మెసేజ్‌?లు (?:చదువు|చెప్పు)$").matches(t))
            return Command.ReadMessages()
        Regex("^(?:read|what did|what's|whats)(?: the)? (?:messages? from|(.+?) (?:say|send|write))\\s*(.*)$").find(t)?.let {
            val who = it.groupValues[1].ifEmpty { it.groupValues[2] }.trim()
            if (who.isNotEmpty()) return Command.ReadMessages(who)
        }
        Regex("^(?:suggest|draft|give me) (?:a )?repl(?:y|ies)(?: (?:to|for) (.+))?$|^(?:how should i|what should i) reply(?: to (.+))?$|^reply to (.+)$").find(t)?.let {
            val who = it.groupValues.drop(1).firstOrNull { g -> g.isNotBlank() }?.trim()
            return Command.SuggestReply(who)
        }
        Regex("^(?:reply|option|send reply|use reply|choose) (?:number )?(1|2|3|one|two|three)$").find(t)?.let {
            return Command.PickReply(mapOf("one" to 1, "two" to 2, "three" to 3)[it.groupValues[1]] ?: it.groupValues[1].toInt())
        }
        Regex("^(?:hide|mute|ignore|filter out) (?:notifications|alerts) from (.+)$").find(t)?.let { return Command.NotifFilter(it.groupValues[1].trim(), true) }
        Regex("^(?:show|unmute|stop ignoring|allow) (?:notifications|alerts) from (.+)$").find(t)?.let { return Command.NotifFilter(it.groupValues[1].trim(), false) }
        return null
    }

    private fun n(s: String): Int? = s.trim().toIntOrNull() ?: NUMS[s.trim()]

    fun secretary(t: String): Command? {
        if (Regex("^(?:plan my day|what(?:'s| is) (?:my|on my) (?:day|schedule|agenda)(?: today)?|my (?:day|schedule|agenda)(?: today)?|daily plan|నా రోజు ప్లాన్(?: చెప్పు)?)$").matches(t)) return Command.PlanDay
        if (Regex("^(?:what are |list |show )?(?:my )?reminders$|^what (?:are my|reminders do i have)(?: reminders)?$").matches(t)) return Command.ReminderList
        // remind me in 10 minutes to X / remind me to X in 10 minutes
        Regex("^remind me (?:in|after) (\\d+|[a-z ]+?) (minutes?|mins?|hours?|hrs?) (?:to |that |about )?(.+)$").find(t)?.let { m ->
            val k = n(m.groupValues[1]) ?: return null
            return Command.ReminderAdd(m.groupValues[3].trim(), inMinutes = if (m.groupValues[2].startsWith("h")) k * 60 else k)
        }
        Regex("^remind me (?:to |that |about )?(.+?) (?:in|after) (\\d+|[a-z ]+?) (minutes?|mins?|hours?|hrs?)$").find(t)?.let { m ->
            val k = n(m.groupValues[2]) ?: return null
            return Command.ReminderAdd(m.groupValues[1].trim(), inMinutes = if (m.groupValues[3].startsWith("h")) k * 60 else k)
        }
        // remind me [tomorrow] at 5 pm to X / remind me to X [tomorrow] at 5:30 pm
        val time = "(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?"
        Regex("^remind me (tomorrow |today )?at $time (?:tomorrow )?(?:to |that |about )?(.+)$").find(t)?.let { m ->
            return at(m.groupValues[5], m.groupValues[2], m.groupValues[3], m.groupValues[4], m.groupValues[1].trim() == "tomorrow" || t.contains(" tomorrow "))
        }
        Regex("^remind me (?:to |that |about )?(.+?) (tomorrow )?at $time( tomorrow)?$").find(t)?.let { m ->
            return at(m.groupValues[1], m.groupValues[3], m.groupValues[4], m.groupValues[5], m.groupValues[2].isNotBlank() || m.groupValues[6].isNotBlank())
        }
        // lists
        Regex("^add (.+?) to (?:my |the )?(.+?) list$").find(t)?.let { return Command.ListAdd(listName(it.groupValues[2]), it.groupValues[1].trim()) }
        Regex("^add (.+?) to (?:my )?(?:to ?do|todo|tasks)$").find(t)?.let { return Command.ListAdd("to-do", it.groupValues[1].trim()) }
        Regex("^(?:what(?:'s| is) on|read|show|what's in) (?:my |the )?(.+?) list$").find(t)?.let { return Command.ListShow(listName(it.groupValues[1])) }
        if (Regex("^(?:what(?:'s| is) on |read |show )?(?:my )?(?:to ?do(?: list)?|todo(?: list)?|tasks)$").matches(t)) return Command.ListShow("to-do")
        Regex("^(?:remove|delete|cross off|tick off) (.+?) from (?:my |the )?(.+?) list$").find(t)?.let { return Command.ListRemove(listName(it.groupValues[2]), it.groupValues[1].trim()) }
        Regex("^(?:mark|tick off|check off) (.+?)(?: as)? (?:done|complete|completed|finished)$").find(t)?.let { return Command.ListRemove("to-do", it.groupValues[1].trim()) }
        Regex("^(?:clear|empty|delete) (?:my |the )?(.+?) list$").find(t)?.let { return Command.ListClear(listName(it.groupValues[1])) }
        return null
    }

    private fun listName(s: String) = s.trim().let { if (it in setOf("to do", "todo", "to-do", "task", "tasks")) "to-do" else it }

    private fun at(text: String, h: String, m: String, ap: String, tomorrow: Boolean): Command? {
        var hour = h.toIntOrNull() ?: return null
        val min = m.toIntOrNull() ?: 0
        val a = ap.replace(".", "")
        if (hour > 23 || min > 59) return null
        if (a == "pm" && hour < 12) hour += 12
        if (a == "am" && hour == 12) hour = 0
        return Command.ReminderAdd(text.trim(), hour = hour, minute = min, dayOffset = if (tomorrow) 1 else 0)
    }
}

/** Phrases for screen intelligence and files (Features 06/10). */
object FilesRouter {
    fun parse(t: String): Command? {
        if (Regex("^(?:explain|help me with) (?:this|the|my) screen$|^what should i do (?:here|on this screen|next)$|^what is this screen$|^ఈ స్క్రీన్ (?:ఏమిటి|వివరించు)$").matches(t)) return Command.ScreenExplain
        Regex("^(?:find|search for|search|look for|where is) (?:the |my )?(?:file|document|doc|files|documents)(?: called| named| for)? (.+)$").find(t)?.let { return Command.FileFind(it.groupValues[1].trim()) }
        Regex("^(?:search|find in) (?:my )?files (?:for )?(.+)$").find(t)?.let { return Command.FileFind(it.groupValues[1].trim()) }
        Regex("^(?:create|make|write|save) (?:a |an )?(?:note|document|doc|file|text file)(?: called| named| titled)? (.+?)(?: saying| with| that says|:) (.+)$").find(t)?.let {
            return Command.FileCreate(it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        Regex("^(summari[sz]e|read) (?:the |my )?(?:file|document|doc|note)(?: called| named)? (.+)$").find(t)?.let {
            return Command.FileRead(it.groupValues[2].trim(), summarize = it.groupValues[1].startsWith("summ"))
        }
        Regex("^rename (?:the )?(?:file|document|doc|note)? ?(.+?) (?:to|as) (.+)$").find(t)?.let { return Command.FileRename(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        if (Regex("^(?:organi[sz]e|sort|tidy up|clean up) (?:my |the )?(?:files|folder|ultron folder)$").matches(t)) return Command.FilesOrganize
        if (Regex("^(?:create|make|write|save) (?:a |my )?(?:daily )?report$").matches(t)) return Command.FileReport
        return null
    }
}

/** Phrases for projects and the coding partner (Features 07/08). */
object WorkRouter {
    fun parse(t: String): Command? {
        // coding partner
        if (Regex("^(?:check |what(?:'s| is) )?(?:the )?(?:latest |last )?build(?: status)?$|^is the build (?:passing|green|ok|broken|failing)$|^(?:did|has) the build (?:pass|fail|finish)(?:ed)?$|^ci status$").matches(t)) return Command.DevStatus(DevWhat.BUILD)
        if (Regex("^(?:what(?:'s| is) )?(?:the )?(?:latest|last) commit$|^what changed last$").matches(t)) return Command.DevStatus(DevWhat.COMMIT)
        if (Regex("^(?:how many |any |show |list )?(?:open )?issues$|^(?:check )?(?:the )?github issues$").matches(t)) return Command.DevStatus(DevWhat.ISSUES)
        if (Regex("^(?:how many |any |show |list )?(?:open )?pull requests$|^(?:any )?prs$").matches(t)) return Command.DevStatus(DevWhat.PULLS)
        if (Regex("^(?:watch|monitor|follow) (?:the )?build$|^tell me when the build (?:is done|finishes)$").matches(t)) return Command.DevWatchBuild
        Regex("^(?:explain|debug|diagnose|help me fix|how do i fix) (?:this |the )?(?:error|bug|crash|exception)[:,]? (.+)$").find(t)?.let { return Command.DevAsk("Explain this error and how to fix it: " + it.groupValues[1]) }
        Regex("^(?:write|generate|suggest) (?:a |some )?(?:unit )?tests? (?:for|of) (.+)$").find(t)?.let { return Command.DevAsk("Suggest short unit tests (Kotlin, JUnit) for: " + it.groupValues[1]) }
        Regex("^(?:review|check) (?:this |my )?code[:,]? (.+)$").find(t)?.let { return Command.DevAsk("Review this code briefly and name real problems only: " + it.groupValues[1]) }
        Regex("^(?:claude|coding) task[:,]? (.+)$|^(?:create|make|add) (?:a )?(?:claude|coding) task(?: to)? (.+)$").find(t)?.let {
            return Command.DevTask((it.groupValues[1].ifEmpty { it.groupValues[2] }).trim())
        }
        // projects
        Regex("^(?:create|start|new|add) (?:a )?(?:new )?project (?:called |named )?(.+)$").find(t)?.let { return Command.ProjectAdd(it.groupValues[1].trim()) }
        if (Regex("^(?:list|show|what are)(?: my| the)? projects$").matches(t)) return Command.ProjectList
        Regex("^add (?:a )?(note|task|milestone) (?:to|for|in) (?:the )?(?:project )?(.+?)(?: project)? (?:saying|that says|that|:) (.+)$").find(t)?.let {
            return Command.ProjectItem(it.groupValues[2].trim(), it.groupValues[1], it.groupValues[3].trim())
        }
        Regex("^add (?:a )?(note|task|milestone) (.+?) to (?:the )?(.+?) project$").find(t)?.let {
            return Command.ProjectItem(it.groupValues[3].trim(), it.groupValues[1], it.groupValues[2].trim())
        }
        Regex("^(?:mark|complete|finish|tick off) (?:the )?task (.+?)(?: as)?(?: done| complete| finished)? (?:in|for|on) (?:the )?(?:project )?(.+?)(?: project)?$").find(t)?.let {
            return Command.ProjectTaskDone(it.groupValues[2].trim(), it.groupValues[1].trim())
        }
        Regex("^set (?:the )?(.+?)(?: project)? deadline (?:to|for|on|as) (.+)$|^(?:the )?(.+?)(?: project)? deadline is (.+)$").find(t)?.let {
            val g = it.groupValues
            return if (g[1].isNotEmpty()) Command.ProjectDeadline(g[1].trim(), g[2].trim()) else Command.ProjectDeadline(g[3].trim(), g[4].trim())
        }
        Regex("^how(?: is|'s) (?:the )?(?:project )?(.+?)(?: project)? going$|^(?:project |progress )report(?: (?:for|on) (.+))?$|^(?:report on|progress (?:of|on)|status of) (?:the )?(?:project )?(.+?)(?: project)?$|^(.+?) project (?:progress|status|report)$").find(t)?.let {
            val name = it.groupValues.drop(1).firstOrNull { g -> g.isNotBlank() }?.trim()
            return Command.ProjectReport(name)
        }
        return null
    }
}

/** Phrases for research, camera, content and translation (Features 09/11/15/16). */
object StudioRouter {
    private val KINDS = mapOf(
        "caption" to "caption", "instagram caption" to "caption", "post" to "post", "social media post" to "post", "tweet" to "post",
        "poem" to "poem", "short poem" to "poem", "story" to "story", "short story" to "story", "email" to "email", "mail" to "email",
        "message" to "wish", "wish" to "wish", "greeting" to "wish", "birthday wish" to "birthday", "birthday message" to "birthday",
        "product description" to "product", "description" to "product", "slogan" to "slogan", "tagline" to "slogan", "joke" to "joke",
    )

    fun parse(t: String): Command? {
        Regex("^(?:research|look up|search wikipedia for|wikipedia|find information (?:about|on)|tell me facts about)(?: about)? (.+)$").find(t)?.let { return Command.Research(it.groupValues[1].trim()) }
        if (Regex("^(?:what am i looking at|what is this(?: thing)?|look at this|use the camera|what do you see|identify this)$").matches(t)) return Command.CameraLook("What is in this photo? Answer in 2–3 short sentences.")
        if (Regex("^(?:read|read out) (?:this|the) (?:text|label|sign|page|board)(?: with the camera)?$").matches(t)) return Command.CameraLook("Read the text in this photo exactly, then give a one-line summary.")
        Regex("^(?:translate|say) (.+?) (?:in|into|to) (telugu|english)$").find(t)?.let { return Command.Translate(it.groupValues[1].trim(), it.groupValues[2] == "telugu") }
        Regex("^how do (?:you|i) say (.+?) in (telugu|english)$").find(t)?.let { return Command.Translate(it.groupValues[1].trim(), it.groupValues[2] == "telugu") }
        Regex("^(?:తెలుగులో|telugulo) (.+)$").find(t)?.let { return Command.Translate(it.groupValues[1].trim(), true) }
        Regex("^(?:write|make|create|compose|give me) (?:a |an |me a |me an )?(.+?) (?:about|for|on) (.+)$").find(t)?.let { m ->
            val kind = KINDS[m.groupValues[1].trim()] ?: return@let
            return Command.Compose(kind, m.groupValues[2].trim())
        }
        return null
    }
}

/** Phrases for finance, calls and memory (Features 12/14/18). Strict patterns: "pay X to Y" is NOT matched (stays blocked). */
object LifeRouter {
    private const val AMT = "((?:₹|rs\\.? ?|inr )?\\d[\\d,]*(?:\\.\\d+)?(?: ?(?:k|thousand|lakhs?|lac|crores?))?(?: ?(?:rupees?|rs|bucks))?)"

    fun finance(t: String): Command? {
        Regex("^(?:i )?(?:spent|paid|spend) $AMT (?:on|for) (.+)$").find(t)?.let { m ->
            val a = com.ultron.app.features.FinanceRules.amount(m.groupValues[1]) ?: return null
            return Command.ExpenseAdd(a, com.ultron.app.features.FinanceRules.category(m.groupValues[2]), m.groupValues[2].trim().take(60))
        }
        Regex("^(?:add |log |record )?(?:an )?expense(?: of)? $AMT(?: (?:on|for))? (.+)$").find(t)?.let { m ->
            val a = com.ultron.app.features.FinanceRules.amount(m.groupValues[1]) ?: return null
            return Command.ExpenseAdd(a, com.ultron.app.features.FinanceRules.category(m.groupValues[2]), m.groupValues[2].trim().take(60))
        }
        Regex("^(?:i )?(?:received|got|earned) $AMT (?:from|as) (.+)$").find(t)?.let { m ->
            val a = com.ultron.app.features.FinanceRules.amount(m.groupValues[1]) ?: return null
            return Command.IncomeAdd(a, m.groupValues[2].trim().take(40))
        }
        Regex("^(?:add |log |record )?income(?: of)? $AMT(?: from)? (.+)$").find(t)?.let { m ->
            val a = com.ultron.app.features.FinanceRules.amount(m.groupValues[1]) ?: return null
            return Command.IncomeAdd(a, m.groupValues[2].trim().take(40))
        }
        Regex("^set (?:my |a )?(?:(.+?) )?budget (?:to |of |at )?$AMT(?: (?:a|per) month)?$").find(t)?.let { m ->
            val a = com.ultron.app.features.FinanceRules.amount(m.groupValues[2]) ?: return null
            val c = m.groupValues[1].trim().removePrefix("monthly").trim().ifEmpty { null }
            return Command.BudgetSet(a, c?.let { com.ultron.app.features.FinanceRules.category(it) })
        }
        Regex("^how much (?:did i|have i) (?:spend|spent)(?: (today|this week|this month))?$|^(?:my )?(?:spending|expenses?|finance) (?:summary|report)(?: (?:for )?(today|this week|this month))?$|^(?:my )?(?:expenses?|spending) (today|this week|this month)$").find(t)?.let { m ->
            val p = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: "this month"
            return Command.FinanceSummary(p.removePrefix("this ").let { if (it == "today") "today" else it })
        }
        Regex("^(?:calculate |what(?:'s| is) (?:the |my )?)?emi (?:for|on) $AMT (?:at|@) (\\d+(?:\\.\\d+)?) ?(?:%|percent|per cent)(?: interest)? (?:for|over) (\\d+) (years?|months?)$").find(t)?.let { m ->
            val a = com.ultron.app.features.FinanceRules.amount(m.groupValues[1]) ?: return null
            val n = m.groupValues[3].toInt().let { if (m.groupValues[4].startsWith("year")) it * 12 else it }
            if (n !in 1..480) return null
            return Command.EmiCalc(a, m.groupValues[2].toDouble(), n)
        }
        if (Regex("^(?:delete|remove|undo) (?:the |my )?last (?:expense|entry|income)$").matches(t)) return Command.ExpenseUndo
        return null
    }

    fun calls(t: String): Command? {
        if (Regex("^(?:any |did i (?:have|get) any |read |show |check )?missed calls?$|^who (?:called|rang) me$|^did anyone call(?: me)?$").matches(t)) return Command.MissedCalls
        Regex("^(?:add |make |save )?(?:a )?call note (?:for|about|with) (.+?)(?: saying|:|,) (.+)$").find(t)?.let { return Command.CallNote(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        Regex("^(?:read |show |what are )?(?:my )?call notes (?:for|about|with) (.+)$").find(t)?.let { return Command.CallNotesRead(it.groupValues[1].trim()) }
        return null
    }

    fun memory(t: String): Command? {
        Regex("^(?:search|find in|look in) (?:my |your )?memor(?:y|ies) (?:for |about )?(.+)$|^what do you remember about (.+)$").find(t)?.let {
            return Command.MemorySearch(it.groupValues.drop(1).first { g -> g.isNotEmpty() }.trim())
        }
        Regex("^(?:update|change|correct) (?:my |the )?memory (?:about |of )?(.+?) (?:to|so it says|:) (.+)$").find(t)?.let {
            return Command.MemoryUpdate(it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        return null
    }
}

/** Phrases for the security guardian (Feature 19). */
object GuardRouter {
    fun parse(t: String): Command? {
        if (Regex("^(?:run (?:a )?)?security check$|^check (?:my |ultron's |your )?(?:permissions|access|security)$|^(?:what|which) permissions (?:do you|does ultron) have$|^privacy check$").matches(t)) return Command.SecurityCheck
        if (Regex("^(?:check|scan) (?:the )?(?:link|url) i copied$|^is the (?:link|url) i copied safe$|^check (?:my )?clipboard(?: link)?$").matches(t)) return Command.LinkCheck(null)
        Regex("^(?:is this (?:link|url|website|site) safe|check (?:this |the )?(?:link|url|website|site)|is (.+?) safe)[:,]? ?(.*)$").find(t)?.let { m ->
            val rest = (m.groupValues[1] + " " + m.groupValues[2]).trim()
            val link = com.ultron.app.security.SecurityRules.findLink(rest) ?: return if (rest.isEmpty()) Command.LinkCheck(null) else null
            return Command.LinkCheck(link)
        }
        if (Regex("^(?:security|safety|scam|privacy) tips$|^how (?:can|do) i stay safe(?: online)?$").matches(t)) return Command.SecurityTips
        return null
    }
}

/** Phrases for agents (Feature 20). */
object AgentRouter {
    fun parse(t: String): Command? {
        if (Regex("^(?:stop|cancel|end) all (?:the )?agents$").matches(t)) return Command.AgentStopAll
        if (Regex("^(?:list|show)(?: my| the| all)? agents$|^agent status$|^(?:which|what) agents are running$").matches(t)) return Command.AgentStatus
        if (Regex("^(?:show |read )?(?:the )?agent (?:log|history)$").matches(t)) return Command.AgentLog
        Regex("^(?:start|run|turn on) (?:the )?(.+?) agent$|^start (?:the )?agent (.+)$|^start (?:the )?(.+? (?:watcher|reporter|briefing))$").find(t)?.let {
            return Command.AgentStart(it.groupValues.drop(1).first { g -> g.isNotEmpty() }.trim())
        }
        Regex("^(?:stop|cancel|turn off) (?:the )?(.+?) agent$|^(?:stop|cancel) (?:the )?agent (.+)$|^(?:stop|cancel) (?:the )?(.+? (?:watcher|reporter|briefing))$").find(t)?.let {
            return Command.AgentStop(it.groupValues.drop(1).first { g -> g.isNotEmpty() }.trim())
        }
        return null
    }
}
