package com.ultron.app.actions

/**
 * Offline command router: turns what you said (English or Telugu) into a [Command], or null for normal chat.
 * Pure Kotlin with no internet and no AI. It never runs text as code or shell commands; it only matches phrases.
 */
object CommandRouter {

    fun parse(raw: String): Command? {
        val t = normalise(raw)
        if (t.isEmpty()) return null
        FeatureRouter.control(t)?.let { return it }
        FeatureRouter.routines(t)?.let { return it }
        // SONU Core first: its objectives may contain "and"/"then", which must not be split into phone-command chains.
        CoreRouter.parse(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        AliasRules.parse(t)?.let { return it }
        // YouTube "search X and play the 2nd result" before GoalRouter (which would only open the results).
        OperatorRouter.youtube(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        GoalRouter.parse(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        // "open YouTube and scroll down": two commands joined with "and", when both halves are commands.
        Regex("^(.+?) and (?:then )?(.+)$").find(t)?.takeIf { t.startsWith("open ") || t.startsWith("launch ") }?.let { m ->
            val a = parseOne(m.groupValues[1]); val b = parseOne(m.groupValues[2])
            if (a != null && b != null && a !is Command.Chain && b !is Command.Chain) return Command.Chain(listOf(a, b))
        }
        // Multi-step plans with context: "open YouTube, search X and play the second result".
        TaskPlanner.plan(t) { parseStep(it) }?.let { return it }
        if (t.contains("then") || t.contains("after that") || t.contains("తర్వాత")) FeatureRouter.chain(t) { parseOne(it) }?.let { return it }
        return parseOne(t)
    }

    /** One step of a plan: goals ("play my last paused song") and single commands, no chains. */
    private fun parseStep(t: String): Command? {
        val s = t.trim()
        if (s.isEmpty()) return null
        OperatorRouter.youtube(s)?.let { return it }
        GoalRouter.parse(s)?.let { return it }
        return parseOne(s)
    }

    /** One command from normalised text (no chains). */
    private fun parseOne(t: String): Command? {
        if (t.isEmpty()) return null
        // Payments, banking, OTPs, passwords: always blocked, before anything else.
        screen(t)?.let { return it }   // before memory: "forget what you read" is about the screen
        OperatorRouter.parse(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        GuardRouter.parse(t)?.let { return it }
        AgentRouter.parse(t)?.let { return it }   // "is this link safe …" must not be blocked for mentioning a bank
        LifeRouter.memory(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        memory(t)?.let { return if (it is Command.Remember && SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        // Decision D11: writing down a reminder or list item that MENTIONS money ("pay rent") is allowed;
        // secrets (OTPs, passwords, card numbers) are not. Payment ACTIONS stay blocked below.
        // D11: money RECORDS are parsed before the payment block ("spent 200 on food"); "pay 200 to Ravi" never matches here.
        LifeRouter.finance(t)?.let { return it }
        SecretaryRouter.secretary(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        // "open PhonePe" opens the app you chose (nothing is read or done inside it); "pay 500 to Ravi" stays blocked.
        (openApp(t) as? Command.OpenApp)?.takeIf { SafetyGate.isFinanceName(it.name) && SafetyGate.isAppOpenOnly(it.name) }?.let { return it }
        if (SafetyGate.isBlockedRequest(t) && looksLikeRequest(t)) return Command.Blocked("payments, banking, OTPs and passwords")

        LifeRouter.calls(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        FilesRouter.parse(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        WorkRouter.parse(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        StudioRouter.parse(t)?.let { return if (SafetyGate.level(it) == SafetyGate.Level.BLOCKED) Command.Blocked("private data") else it }
        FeatureRouter.nav(t)?.let { return it }   // "tap Wi-Fi" is a tap, not "open Wi-Fi settings"
        SecretaryRouter.notifications(t)?.let { return it }
        torch(t)?.let { return it }
        volume(t)?.let { return it }
        timer(t)?.let { return it }
        alarm(t)?.let { return it }
        if (has(t, "ultron settings", "ultron app settings", "ultron permissions", "app permissions", "your permissions", "ultron app info")) return Command.OpenSettings(SettingsPage.ULTRON)
        settings(t)?.let { return it }
        status(t)?.let { return it }
        clipboard(t)?.let { return it }
        calendar(t)?.let { return it }
        callOrMessage(t)?.let { return it }
        search(t)?.let { return it }
        openApp(t)?.let { return it }
        return null
    }

    // ---------- helpers ----------
    private val FILLER = Regex("^(?:(?:hey |hi |ok |okay )?(?:ultron|sonu)[, ]+)?(?:please |pls |can you |could you |will you |would you |kindly )*")

    fun normalise(s: String) = s.lowercase().trim()
        .replace(Regex("[!.?,]+$"), "")
        .replace(Regex("\\s+"), " ")
        .replace(FILLER, "")
        .removeSuffix(" please")
        .trim()

    private fun has(t: String, vararg words: String) = words.any { w ->
        if (w.all { it.code < 128 }) Regex("(^|[^a-z])" + Regex.escape(w) + "([^a-z]|$)").containsMatchIn(t) else t.contains(w)
    }

    private fun looksLikeRequest(t: String) = has(
        t, "open", "send", "pay", "transfer", "read", "tell", "show", "what", "share", "copy", "enter", "type", "give",
        "చెప్పు", "పంపు", "ఓపెన్", "చూపించు", "చదువు",
    ) || t.split(" ").size <= 4

    private val TE_OPEN = listOf("ఓపెన్ చేయి", "ఓపెన్ చెయ్యి", "ఓపెన్ చేయండి", "ఓపెన్", "తెరువు", "తెరవండి", "open cheyyi", "open chey")

    // ---------- memory (M6) ----------
    private fun memory(t: String): Command? {
        if (Regex("^(?:forget|delete|erase|clear) (?:everything|all(?: your)? memor(?:y|ies)|all you know|your memory)").containsMatchIn(t) ||
            has(t, "అన్నీ మర్చిపో", "మొత్తం మర్చిపో")) return Command.ForgetAll
        if (Regex("^(?:what do you remember|what do you know about me|show (?:me )?(?:your |my )?memor(?:y|ies)|list (?:your |my )?memor(?:y|ies))").containsMatchIn(t) ||
            has(t, "నీకు ఏం గుర్తుంది", "ఏమి గుర్తుంది", "నా గురించి ఏం తెలుసు")) return Command.ListMemories
        Regex("^(?:forget|delete the memory|delete memory|remove the memory)\\s+(?:about\\s+|that\\s+)?(.+)$").find(t)?.let { return Command.Forget(it.groupValues[1].trim()) }
        Regex("^(.+?)\\s*(?:గురించి)?\\s*మర్చిపో$").find(t)?.let { return Command.Forget(it.groupValues[1].trim()) }
        Regex("^(?:remember|don't forget|note|make a note)(?: that)?\\s*[:,]?\\s+(.{3,})$").find(t)?.let { return Command.Remember(it.groupValues[1].trim()) }
        Regex("^(.{3,}?)\\s*(?:అని)?\\s*(?:గుర్తుంచుకో|గుర్తు పెట్టుకో|గుర్తుపెట్టుకో)$").find(t)?.let { return Command.Remember(it.groupValues[1].trim()) }
        return null
    }

    // ---------- screen awareness (M9) ----------
    private fun screen(t: String): Command? = when {
        has(t, "forget the screen", "forget my screen", "forget what you read", "clear the screen read") -> Command.ForgetScreen
        has(t, "read all of it", "read the whole screen", "read everything on my screen") -> Command.ReadScreen(full = true)
        has(t, "what's on my screen", "whats on my screen", "what is on my screen", "read my screen", "read the screen", "what do you see on my screen",
            "స్క్రీన్ మీద ఏముంది", "స్క్రీన్‌పై ఏముంది", "స్క్రీన్ చదువు") -> Command.ReadScreen()
        else -> null
    }

    // ---------- torch ----------
    private fun torch(t: String): Command? {
        if (!has(t, "torch", "flashlight", "flash light", "flash", "టార్చ్", "ఫ్లాష్", "లైట్")) return null
        if (has(t, "light") && !has(t, "flash", "torch") && !has(t, "turn", "switch", "on", "off")) return null
        val off = has(t, "off", "ఆఫ్", "ఆపు", "ఆపేయి", "disable", "stop")
        val on = has(t, "on", "ఆన్", "వేయి", "enable", "start") || !off
        return Command.Torch(on && !off)
    }

    // ---------- volume ----------
    private fun volume(t: String): Command? {
        if (!has(t, "volume", "sound", "louder", "quieter", "mute", "unmute", "వాల్యూమ్", "సౌండ్", "శబ్దం")) return null
        if (has(t, "settings", "సెట్టింగ్స్")) return null
        val pct = Regex("(\\d{1,3})\\s*(%|percent|శాతం)?").find(t)?.groupValues?.get(1)?.toIntOrNull()
        return when {
            has(t, "unmute", "అన్‌మ్యూట్") -> Command.Volume(VolumeOp.UNMUTE)
            has(t, "mute", "silent", "మ్యూట్") -> Command.Volume(VolumeOp.MUTE)
            has(t, "max", "maximum", "full", "ఫుల్") -> Command.Volume(VolumeOp.MAX)
            pct != null && pct in 0..100 -> Command.Volume(VolumeOp.SET, pct)
            has(t, "up", "increase", "raise", "louder", "more", "పెంచు", "పెంచండి", "ఎక్కువ") -> Command.Volume(VolumeOp.UP)
            has(t, "down", "decrease", "lower", "reduce", "quieter", "less", "తగ్గించు", "తగ్గించండి", "తక్కువ") -> Command.Volume(VolumeOp.DOWN)
            else -> null
        }
    }

    // ---------- numbers ----------
    private val NUM = mapOf(
        "a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8,
        "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "fifteen" to 15, "twenty" to 20, "twenty five" to 25,
        "thirty" to 30, "forty" to 40, "forty five" to 45, "fifty" to 50, "sixty" to 60, "ninety" to 90,
        "ఒక" to 1, "ఒకటి" to 1, "రెండు" to 2, "మూడు" to 3, "నాలుగు" to 4, "ఐదు" to 5, "ఆరు" to 6, "ఏడు" to 7, "ఎనిమిది" to 8,
        "తొమ్మిది" to 9, "పది" to 10, "పదిహేను" to 15, "ఇరవై" to 20, "ముప్పై" to 30, "నలభై" to 40, "యాభై" to 50, "అరవై" to 60,
    )
    private val NUM_WORDS = NUM.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    private fun num(s: String): Int? = s.trim().toIntOrNull() ?: NUM[s.trim()]

    // ---------- timer ----------
    private fun timer(t: String): Command? {
        if (!has(t, "timer", "countdown", "టైమర్")) return null
        if (has(t, "half an hour", "అరగంట")) return Command.Timer(30 * 60)
        val unit = "(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s|గంటలు|గంట|గంటల|నిమిషాలు|నిమిషాల|నిమిషం|సెకన్లు|సెకన్ల|సెకను)"
        var total = 0
        Regex("(\\d+|$NUM_WORDS)\\s*$unit(?![a-z])").findAll(t).forEach { m ->
            val n = num(m.groupValues[1]) ?: return@forEach
            val u = m.groupValues[2]
            total += when {
                u.startsWith("h") || u.startsWith("గంట") -> n * 3600
                u.startsWith("m") || u.startsWith("నిమి") -> n * 60
                else -> n
            }
        }
        if (total == 0) Regex("(\\d+)").find(t)?.groupValues?.get(1)?.toIntOrNull()?.let { total = it * 60 } // "timer 5" = minutes
        return if (total in 1..(24 * 3600)) Command.Timer(total) else null
    }

    // ---------- alarm ----------
    private fun alarm(t: String): Command? {
        if (!has(t, "alarm", "wake me", "అలారం", "అలారమ్", "లేపు")) return null
        val m = Regex("(\\d{1,2})(?:[:. ](\\d{2}))?\\s*(a\\.?\\s?m\\.?|p\\.?\\s?m\\.?)?").find(t) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val ap = m.groupValues[3].replace(Regex("[.\\s]"), "")
        val pm = ap == "pm" || has(t, "evening", "night", "afternoon", "tonight", "సాయంత్రం", "రాత్రి", "మధ్యాహ్నం")
        val am = ap == "am" || has(t, "morning", "ఉదయం", "పొద్దున", "తెల్లవారు")
        if (h > 23 || min > 59) return null
        if (h <= 12) {
            if (pm && h < 12) h += 12
            if (am && h == 12) h = 0
        }
        val label = Regex("(?:called|named|for|to) ([a-z ]{3,30})$").find(t)?.groupValues?.get(1)?.takeIf { !it.contains(Regex("\\d|am|pm")) }
        return Command.Alarm(h, min, label?.trim())
    }

    // ---------- settings ----------
    private fun settings(t: String): Command? {
        val wantsSettings = has(t, "settings", "setting", "సెట్టింగ్స్", "సెట్టింగ్")
        val toggle = has(t, "turn on", "turn off", "switch on", "switch off", "enable", "disable", "ఆన్", "ఆఫ్")
        val page = when {
            has(t, "wifi", "wi-fi", "wi fi", "వైఫై") -> SettingsPage.WIFI
            has(t, "bluetooth", "బ్లూటూత్") -> SettingsPage.BLUETOOTH
            has(t, "mobile data", "data", "internet", "డేటా") && (wantsSettings || toggle) -> SettingsPage.MOBILE_DATA
            has(t, "airplane", "aeroplane", "flight mode") -> SettingsPage.AIRPLANE
            has(t, "location", "gps", "లొకేషన్") && (wantsSettings || toggle) -> SettingsPage.LOCATION
            has(t, "display", "brightness", "బ్రైట్‌నెస్") && (wantsSettings || toggle || has(t, "open", "change")) -> SettingsPage.DISPLAY
            has(t, "sound settings", "ringtone") -> SettingsPage.SOUND
            has(t, "battery settings", "battery saver") -> SettingsPage.BATTERY
            has(t, "notification settings") -> SettingsPage.NOTIFICATIONS
            has(t, "app settings", "apps settings") -> SettingsPage.APPS
            wantsSettings && (has(t, "open", "show", "go to") || t == "settings" || t.contains("ఓపెన్")) -> SettingsPage.MAIN
            else -> null
        } ?: return null
        return Command.OpenSettings(page)
    }

    // ---------- device status ----------
    private fun status(t: String): Command? = when {
        has(t, "storage", "space left", "free space", "memory left", "స్టోరేజ్") -> Command.Status(StatusKind.STORAGE)
        has(t, "android version", "which android", "os version", "ఆండ్రాయిడ్ వెర్షన్") -> Command.Status(StatusKind.ANDROID)
        has(t, "device status", "phone status", "system status", "ఫోన్ స్టేటస్") -> Command.Status(StatusKind.ALL)
        else -> null
    }

    // ---------- clipboard & share ----------
    private fun clipboard(t: String): Command? = when {
        has(t, "clipboard", "క్లిప్‌బోర్డ్") && has(t, "read", "what", "show", "tell", "చదువు", "ఏముంది") -> Command.ReadClipboard
        has(t, "copy that", "copy it", "copy this", "copy your answer", "copy the answer", "copy last reply", "copy reply", "కాపీ") ->
            Command.CopyLastReply
        has(t, "share that", "share it", "share this", "share your answer", "share the answer", "share reply", "షేర్") ->
            Command.ShareLastReply
        else -> null
    }

    // ---------- calendar ----------
    private fun calendar(t: String): Command? {
        if (!has(t, "calendar", "event", "meeting", "క్యాలెండర్")) return null
        Regex("(?:add|create|new|schedule|put)\\s+(?:an?\\s+)?(?:event|meeting|reminder)?\\s*(?:called|named|for|about)?\\s*(.*?)\\s*(?:to|in|on)?\\s*(?:my\\s+)?(?:calendar)?$")
            .find(t)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() && has(t, "add", "create", "new", "schedule", "put") }
            ?.let { return Command.CalendarAdd(it.replaceFirstChar { c -> c.uppercase() }) }
        if (has(t, "add", "create", "schedule")) return Command.CalendarAdd("")
        return if (has(t, "calendar", "క్యాలెండర్")) Command.CalendarOpen else null
    }

    // ---------- calls and messages (M8: always confirmed, you press Call/Send yourself) ----------
    private fun callOrMessage(raw0: String): Command? {
        // "… on whatsapp" / "whatsapp ravi saying hi" → WhatsApp, otherwise SMS.
        // "prepare / draft / write a WhatsApp message to Ravi …" = "message Ravi … on WhatsApp".
        val raw = raw0.replace(Regex("^(?:prepare|draft|write|compose|create|send)\\s+(?:a\\s+)?(?:new\\s+)?(whatsapp\\s+)?(message|text|msg|sms)\\b"), "$2")
            .let { if (Regex("^(?:prepare|draft|write|compose|create|send)\\s+(?:a\\s+)?(?:new\\s+)?whatsapp\\s+(?:message|text|msg)").containsMatchIn(raw0)) "$it on whatsapp" else it }
        val wa = Regex("(^whatsapp |\\s+(?:on|via|in|through) whatsapp\\b|వాట్సాప్‌లో |వాట్సాప్ లో )").containsMatchIn(raw)
        val t = raw.replace(Regex("\\s+(?:on|via|in|through) whatsapp\\b"), "").replace(Regex("^whatsapp "), "message ")
            .replace("వాట్సాప్‌లో ", "").replace("వాట్సాప్ లో ", "")
        fun msg(who: String, text: String) = Command.Message(who.trim(), text.trim(), wa)
        // Telugu: "రవికి నేను లేట్ అవుతాను అని మెసేజ్ పంపు"
        Regex("^(\\S+?)(?:కి|కు)\\s+(.+?)\\s+అని\\s+(?:మెసేజ్|మెసేజ్‌|సందేశం|message)\\s*(?:పంపు|పెట్టు|చేయి|పంపండి)$").find(t)?.let {
            return msg(it.groupValues[1], it.groupValues[2])
        }
        Regex("^(?:call|phone|dial|ring)\\s+(.+)$").find(t)?.let { return Command.Call(it.groupValues[1].removePrefix("to ").trim()) }
        Regex("^(.+?)\\s*(?:కి|కు)?\\s*(?:కాల్ చేయి|కాల్ చెయ్యి|ఫోన్ చేయి|call cheyyi|call chey)$").find(t)?.let { return Command.Call(it.groupValues[1].trim()) }
        Regex("^(?:send\\s+)?(?:a\\s+)?(?:message|text|sms|msg)\\s+(?:to\\s+)?(\\S+(?:\\s\\S+)?)\\s+(?:saying|that|:)\\s*(.+)$").find(t)?.let {
            return msg(it.groupValues[1], it.groupValues[2])
        }
        // No text yet: "message Ravi" / "prepare a message to my friend" → opens the draft empty; you type and press Send.
        Regex("^(?:message|text|sms|msg)\\s+(?:to\\s+)?((?:my\\s+)?\\S+)$").find(t)?.let { return msg(it.groupValues[1], "") }
        Regex("^(?:text|message|tell)\\s+(\\S+)\\s+(?:that\\s+)?(.+)$").find(t)?.takeIf { has(t, "text", "message") }?.let {
            return msg(it.groupValues[1], it.groupValues[2])
        }
        return null
    }

    // ---------- search ----------
    private fun search(t: String): Command? {
        Regex("^(?:search(?: for| the web for| google for)?|google|look up|find online)\\s+(.+)$").find(t)?.let { return Command.Search(it.groupValues[1]) }
        Regex("^(.+?)\\s*(?:గురించి)?\\s*(?:వెతుకు|వెతకండి|సెర్చ్ చేయి|సెర్చ్ చెయ్యి|search cheyyi)$").find(t)?.let { return Command.Search(it.groupValues[1]) }
        return null
    }

    // ---------- open app ----------
    /** Words people add around an app name that are not part of it: "open YouTube for me now". */
    private val APP_TAIL = Regex("(?:\\s+(?:app|application|for me|now|right now|quickly|real quick|please|pls|ya|yaar))+$")

    /** The app name inside "open … app for me", or null if nothing is left. */
    fun appName(raw: String): String? = (" " + raw.trim().replace(Regex("^(?:what'?s|what) app\\b"), "whatsapp")).replace(APP_TAIL, "").trim().removePrefix("the ").removePrefix("my ").trim().takeIf { it.isNotEmpty() }

    private val OPEN_VERBS = "open|launch|start|run|go to|switch to|bring up|pull up|fire up|load"
    private val TE_OPEN_PREFIX = listOf("ఓపెన్ చేయి", "ఓపెన్", "తెరువు", "తెరవండి")
    private val TE_OPEN_SUFFIX = TE_OPEN + listOf("open karo", "open kar", "kholo", "open cheyyandi", "ఓపెన్ చేయండి", "ఓపెన్ చెయ్యండి")

    private fun openApp(t: String): Command? {
        // "open YouTube", "launch the camera app for me", "I want to open WhatsApp", "open up Chrome".
        Regex("^(?:i want to |i wanna |i'd like to |i would like to |let me |help me |just |go ahead and )?(?:$OPEN_VERBS)(?: up)?\\s+(.+)$").find(t)?.let { m ->
            return appName(m.groupValues[1])?.let { Command.OpenApp(it) }
        }
        for (v in TE_OPEN_SUFFIX) {
            if (t.endsWith(v)) {
                val name = t.removeSuffix(v).trim().removeSuffix("ని").removeSuffix(" యాప్").trim()
                appName(name)?.let { return Command.OpenApp(it) }
            }
        }
        // Telugu word order spoken the English way: "ఓపెన్ యూట్యూబ్".
        for (v in TE_OPEN_PREFIX) {
            if (t.startsWith("$v ")) appName(t.removePrefix(v).trim().removeSuffix(" యాప్"))?.let { return Command.OpenApp(it) }
        }
        return null
    }
}
