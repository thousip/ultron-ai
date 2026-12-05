package com.ultron.app.actions

/**
 * D21: when the offline parser doesn't understand an action request, Gemini may TRANSLATE the user's own words into
 * one of ULTRON's fixed command phrases. Pure Kotlin, unit-tested.
 * - Only for text the user typed or said (never notification, screen, web or file text).
 * - The answer is just a phrase. It goes through the SAME CommandRouter + SafetyGate; confirm steps still ask.
 * - Anything that doesn't parse, or is blocked, is ignored and the message is answered as normal chat.
 */
object IntentTranslator {
    /** Cheap pre-check: does this look like an instruction to DO something on the phone? */
    fun looksLikeAction(t: String): Boolean {
        val s = t.lowercase()
        if (s.length > 300 || s.isBlank()) return false
        if (Regex("^(?:what|why|who|how|when|where|explain|tell me about|define|is|are|do you|can you explain|write|translate)\\b").containsMatchIn(s) &&
            !Regex("\\b(open|play|call|search|turn|set|send|message|read|go|show|launch|start|pause|stop|skip|volume|flashlight|torch|tap|scroll|type|navigate|directions|remind)\\b").containsMatchIn(s)) return false
        return Regex("\\b(open|launch|start|play|put on|pause|resume|skip|next|previous|call|dial|ring|message|text|whatsapp|send|reply|read|search|find|look up|turn|switch|set|increase|decrease|raise|lower|mute|volume|brightness|flashlight|torch|wifi|bluetooth|go to|go back|take me|navigate|directions|show me|tap|click|press|scroll|type|remind|alarm|timer|notification|song|music|video)\\b").containsMatchIn(s) ||
            Regex("(చేయి|చెయ్యి|పెట్టు|ఓపెన్|తెరువు|ప్లే|కాల్|పంపు|చదువు|వెతుకు|ఆపు|పెంచు|తగ్గించు)").containsMatchIn(s)
    }

    /** The fixed grammar Gemini may answer with (examples of every supported form). */
    val GRAMMAR = listOf(
        "open <app>", "search <app> for <query>", "search <query> on <app>", "play <song or artist> on <app>", "play my last paused song",
        "open youtube, search <query> and play the <n>th result", "what song is playing", "pause music", "next song", "previous song",
        "call <contact>", "message <contact> saying <text>", "message <contact> on whatsapp saying <text>", "find <contact>'s number",
        "read my notifications", "read the latest message from <name>", "read my <app> notification", "reply to <name> saying <text>",
        "turn on flashlight", "turn off flashlight", "increase volume", "decrease volume", "set volume to <n> percent",
        "open wifi settings", "open bluetooth settings", "open settings", "go back", "go home", "show recent apps", "scroll down", "scroll up",
        "tap <label>", "type <text>", "read the screen", "switch back", "navigate to <place>", "find <place> near me",
        "set an alarm for <time>", "set a timer for <n> minutes", "remind me in <n> minutes to <task>", "take a screenshot",
        "<step> then <step>",
    )

    fun systemPrompt(): String =
        "You convert a phone user's request into ONE line in ULTRON's command language, in English. " +
            "Allowed forms (replace <…>):\n" + GRAMMAR.joinToString("\n") +
            "\nRules: keep names, numbers and texts exactly as the user said them (translate Telugu to English except names). " +
            "Never add a recipient, number, message or step the user didn't ask for. If the request is not a phone action, " +
            "or you are unsure, answer exactly NONE. Answer with the command line only."

    /** Cleans Gemini's answer; null = not usable (NONE, multi-line, too long, or not a command ULTRON parses). */
    fun accept(answer: String?, parse: (String) -> Command?): Pair<String, Command>? {
        val line = answer?.trim()?.removeSurrounding("`")?.removeSurrounding("\"")?.trim()?.lowercase() ?: return null
        if (line.isEmpty() || line == "none" || line.contains('\n') || line.length > 200 || line.contains("<")) return null
        val cmd = parse(line) ?: return null
        if (cmd is Command.Blocked || SafetyGate.level(cmd) == SafetyGate.Level.BLOCKED) return null
        return line to cmd
    }
}
