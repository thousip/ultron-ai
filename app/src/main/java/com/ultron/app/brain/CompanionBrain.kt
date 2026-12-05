package com.ultron.app.brain

import com.ultron.app.anim.ReplyCategory
import com.ultron.app.core.CharacterState
import com.ultron.app.core.DeviceInfo
import java.text.DateFormat
import java.util.Date
import kotlin.random.Random

/** A reply plus the feeling the character should show while giving it. */
data class Reply(
    val text: String,
    val mood: CharacterState,
    val telugu: Boolean,
    /** What the reply is about, so the character can react with a fitting gesture. */
    val category: ReplyCategory = ReplyCategory.INFO,
)

/**
 * ULTRON's OFFLINE personality: quick small talk and phone facts (time, date, battery) in English and Telugu.
 * Runs entirely on the phone. Anything it has no real answer for is UNKNOWN, and BrainRouter decides who answers
 * (Gemini, or an honest "needs Cloud AI / no internet" message). It never pretends to understand.
 */
object CompanionBrain {

    /** True if the text has Telugu script or common romanised Telugu words. */
    fun isTelugu(text: String): Boolean =
        text.any { it in 'ఀ'..'౿' } ||
            ROMAN_TELUGU.any { Regex("\\b$it\\b").containsMatchIn(text.lowercase()) }

    private val ROMAN_TELUGU = listOf(
        "ela unnav", "ela unnavu", "ela unnaru", "bagunnava", "bagunnara", "namaskaram", "enti", "cheppu",
        "nuvvu", "nenu", "emi", "thanks ra", "ra", "bava",
    )

    fun reply(input: String, device: DeviceInfo, preferTelugu: Boolean): Reply {
        val te = isTelugu(input) || preferTelugu
        val t = input.lowercase().trim()
        // English words match whole words only ("they" isn't "hey"); Telugu matches anywhere.
        fun has(vararg words: String) = words.any { w ->
            val k = w.trim()
            if (k.all { it.code < 128 }) Regex("(^|\\W)" + Regex.escape(k) + "(\\W|$)").containsMatchIn(t) else t.contains(k)
        }

        // Short = a quick remark, not a real question. Keyword answers (time, battery, help…) are given only to short
        // messages, so "explain time dilation" or "help me write a poem" go to the AI instead of a canned reply.
        val words = t.split(Regex("\\s+")).count { it.isNotBlank() }
        val short = words <= 6
        val tiny = words <= 4

        return when {
            tiny && has("hello", "hi", "hey", "namaste", "namaskaram", "నమస్తే", "నమస్కారం", "హాయ్") ->
                pick(te, ReplyCategory.GREETING, CharacterState.GREETING,
                    en = listOf("Hey! Great to hear you. What's up?", "Hi there! I'm right here. How's your day going?", "Hello! Good to see you again."),
                    tel = listOf("హాయ్! నువ్వు రావడం సంతోషంగా ఉంది. ఏంటి విశేషాలు?", "నమస్తే! నేను ఇక్కడే ఉన్నాను. నీ రోజు ఎలా గడుస్తోంది?"))

            short && has("how are you", "how r u", "ela unnav", "ela unnaru", "bagunnava", "ఎలా ఉన్నావు", "ఎలా ఉన్నారు", "బాగున్నావా") ->
                pick(te, ReplyCategory.HOW_ARE_YOU, CharacterState.HAPPY,
                    en = listOf("I'm doing great, thanks for asking! How about you?", "Feeling sharp and ready. How are you doing?"),
                    tel = listOf("నేను బాగున్నాను, అడిగినందుకు థాంక్స్! నువ్వు ఎలా ఉన్నావు?"))

            has("sad", "tired", "stress", "upset", "lonely", "bored", "bad day", "బాధ", "అలసట", "అలసిపోయా", "టెన్షన్") ->
                pick(te, ReplyCategory.SUPPORT, CharacterState.SUPPORTIVE,
                    en = listOf(
                        "I'm sorry it's a tough one. Take a slow breath. You're doing better than you think, and I'm right here.",
                        "That sounds heavy. Maybe take a short break and drink some water? I'm with you.",
                    ),
                    tel = listOf("అయ్యో, కొంచెం కష్టంగా ఉందా. ఒక్కసారి నెమ్మదిగా ఊపిరి తీసుకో. నువ్వు బాగానే చేస్తున్నావు, నేను నీతోనే ఉన్నాను."))

            has("motivate", "confidence", "i can't", "i cant", "scared", "nervous", "ధైర్యం", "భయం") ->
                pick(te, ReplyCategory.MOTIVATE, CharacterState.CONFIDENT,
                    en = listOf("You've got this. One small step at a time. I believe in you!", "Nervous just means it matters. You're ready. Let's go!"),
                    tel = listOf("నువ్వు చేయగలవు! ఒక్కో అడుగు వేయి. నేను నీ వెనకే ఉన్నాను."))

            short && has("joke", "funny", "laugh", "జోక్", "నవ్వించు") ->
                pick(te, ReplyCategory.JOKE, CharacterState.HAPPY,
                    en = listOf(
                        "Why did the phone wear glasses? Because it lost its contacts!",
                        "I told my battery a joke. It didn't laugh. It just needed a charge.",
                        "Why are computers cold? They leave their Windows open!",
                    ),
                    tel = listOf("ఒక జోక్: కంప్యూటర్‌కి ఎందుకు చలి వేస్తుంది? ఎందుకంటే అది ఎప్పుడూ Windows తెరిచే ఉంచుతుంది! 😄"))

            short && has("time", "సమయం", "టైమ్", "టైం") -> {
                val now = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
                if (te) Reply("ఇప్పుడు సమయం $now.", CharacterState.EXPLAINING, true)
                else Reply("It's $now right now.", CharacterState.EXPLAINING, false)
            }

            short && has("date", "today", "తేదీ", "ఈరోజు") -> {
                val d = DateFormat.getDateInstance(DateFormat.FULL).format(Date())
                if (te) Reply("ఈరోజు $d.", CharacterState.EXPLAINING, true) else Reply("Today is $d.", CharacterState.EXPLAINING, false)
            }

            short && has("battery", "charge", "బ్యాటరీ", "ఛార్జ్") -> {
                val p = device.batteryPercent
                when {
                    p < 0 -> Reply(if (te) "బ్యాటరీ వివరాలు చదవలేకపోయాను." else "I couldn't read the battery level.", CharacterState.ERROR, te, ReplyCategory.ACTION_FAILED)
                    te -> Reply("బ్యాటరీ $p% ఉంది${if (device.charging) ", ఛార్జ్ అవుతోంది" else ""}.", CharacterState.EXPLAINING, true)
                    else -> Reply("Battery is at $p%${if (device.charging) " and charging" else ""}.", CharacterState.EXPLAINING, false)
                }
            }

            short && has("your name", "who are you", "నీ పేరు", "నువ్వు ఎవరు") ->
                pick(te, ReplyCategory.IDENTITY, CharacterState.CONFIDENT,
                    en = listOf("I'm ULTRON, your personal companion. I live right here on your phone."),
                    tel = listOf("నేను ULTRON, నీ పర్సనల్ స్నేహితుడిని. నీ ఫోన్‌లోనే ఉంటాను."))

            short && has("what can you do", "help", "ఏం చేయగలవు", "సహాయం") ->
                pick(te, ReplyCategory.ABILITIES, CharacterState.EXPLAINING,
                    en = listOf("Right now I can chat, tell jokes, cheer you up, and tell you the time, date and battery. I can also open apps, switch the torch, change volume, set alarms and timers, and more."),
                    tel = listOf("ఇప్పుడు నేను మాట్లాడగలను, జోక్స్ చెప్పగలను, సమయం, తేదీ, బ్యాటరీ చెప్పగలను. యాప్స్ తెరవడం, టార్చ్, వాల్యూమ్, అలారం, టైమర్ కూడా చేయగలను."))

            tiny && has("thank", "thanks", "థాంక్స్", "ధన్యవాదాలు") ->
                pick(te, ReplyCategory.THANKS, CharacterState.HAPPY,
                    en = listOf("Anytime! That's what I'm here for.", "You're welcome! Happy to help."),
                    tel = listOf("పర్వాలేదు! ఎప్పుడైనా అడుగు."))

            tiny && has("good morning", "శుభోదయం") -> pick(te, ReplyCategory.GOOD_MORNING, CharacterState.GREETING,
                en = listOf("Good morning! Let's make today a good one."), tel = listOf("శుభోదయం! ఈరోజు బాగా గడవాలి."))

            tiny && has("good night", "శుభరాత్రి") -> pick(te, ReplyCategory.GOOD_NIGHT, CharacterState.SUPPORTIVE,
                en = listOf("Good night! Rest well. I'll be here tomorrow."), tel = listOf("శుభరాత్రి! బాగా నిద్రపో."))

            tiny && has("bye", "see you", "బై", "వెళ్తా") -> pick(te, ReplyCategory.FAREWELL, CharacterState.GREETING,
                en = listOf("Bye for now! Call me anytime."), tel = listOf("బై! మళ్ళీ కలుద్దాం."))

            // A phone request the command router didn't understand. UNKNOWN (not a real answer), so Cloud AI may answer
            // a question that merely mentions these words; without Cloud AI this hint is shown.
            short && has("open", "call", "send", "message", "alarm", "timer", "flashlight", "torch", "volume", "wifi", "bluetooth") ->
                pick(te, ReplyCategory.UNKNOWN, CharacterState.EXPLAINING,
                    en = listOf("I can't do that one yet. Try \"open YouTube\", \"torch on\", \"volume up\" or \"set a timer for 5 minutes\"."),
                    tel = listOf("అది ఇంకా చేయలేను. \"యూట్యూబ్ ఓపెన్ చేయి\" లేదా \"టార్చ్ ఆన్\" అని ప్రయత్నించు."))

            else -> pick(te, ReplyCategory.UNKNOWN, CharacterState.THINKING,
                // Never shown as an answer: BrainRouter sends UNKNOWN to Cloud AI, or explains why it can't.
                en = listOf("I can't answer that offline."),
                tel = listOf("దీనికి ఆఫ్‌లైన్‌లో జవాబు చెప్పలేను."))
        }
    }

    private fun pick(te: Boolean, cat: ReplyCategory, mood: CharacterState, en: List<String>, tel: List<String>): Reply =
        if (te) Reply(tel[Random.nextInt(tel.size)], mood, true, cat) else Reply(en[Random.nextInt(en.size)], mood, false, cat)

    /** True when the user asked a question (used to show a curious "thinking" face). */
    fun isQuestion(text: String): Boolean {
        val t = text.trim().lowercase()
        return t.endsWith("?") || QUESTION_WORDS.any { t.startsWith("$it ") } || t.contains("ఏమిటి") || t.contains("ఎందుకు") ||
            t.contains("ఎలా") || t.contains("ఎప్పుడు") || t.contains("ఎక్కడ")
    }

    private val QUESTION_WORDS = listOf("what", "why", "how", "when", "where", "who", "which", "can", "could", "is", "are", "do", "does", "will")
}
