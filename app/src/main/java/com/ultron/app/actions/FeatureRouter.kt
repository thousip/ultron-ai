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
        "nevermind", "stop everything", "cancel everything", "ఆపు", "ఆపేయ్", "ఆపండి", "ఆగు", "aapu", "apu",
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
            Regex("^(?:open |show |pull down )(?:the )?notification (?:shade|panel|bar)$|^pull down notifications$").matches(t) -> NavOp.NOTIFICATIONS
            Regex("^(?:open |show )(?:the )?quick settings$").matches(t) -> NavOp.QUICK_SETTINGS
            Regex("^scroll(?: down)?$|^scroll down(?: a bit)?$|^page down$|^కిందకి స్క్రోల్ చేయి$").matches(t) -> NavOp.SCROLL_DOWN
            Regex("^scroll up(?: a bit)?$|^page up$|^పైకి స్క్రోల్ చేయి$").matches(t) -> NavOp.SCROLL_UP
            Regex("^lock (?:the |my )?(?:screen|phone)$").matches(t) -> NavOp.LOCK
            Regex("^(?:take a |take )?screenshot$").matches(t) -> NavOp.SCREENSHOT
            else -> null
        }
        if (op != null) return Command.Nav(op)
        if (has(t, "what can i do here", "what can i tap", "what buttons are here", "what are the options here", "ఇక్కడ ఏమి చేయొచ్చు")) return Command.ScreenActions
        Regex("^(?:tap|click|press|select|touch)(?: on)?(?: the)? (.{1,40}?)(?: button| option| tab)?$").find(t)?.let { return Command.Tap(it.groupValues[1].trim()) }
        Regex("^(.{1,40}?)\\s*(?:నొక్కు|క్లిక్ చేయి|ట్యాప్ చేయి)$").find(t)?.let { return Command.Tap(it.groupValues[1].trim()) }
        Regex("^(?:type|write|enter text|input)\\s+(.{1,300})$").find(t)?.let { return Command.TypeText(it.groupValues[1].trim()) }
        return null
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
