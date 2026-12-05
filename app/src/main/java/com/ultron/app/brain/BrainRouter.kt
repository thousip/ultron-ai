package com.ultron.app.brain

import com.ultron.app.anim.ReplyCategory
import com.ultron.app.cloud.ChatTurn
import com.ultron.app.cloud.GeminiRequest
import com.ultron.app.core.ChatMessage
import com.ultron.app.core.Role

/**
 * One decision for every chat input (typed, mic, wake word): who answers a message that is NOT a phone command.
 * Pure Kotlin, unit-tested. Root-cause fix for "My smarter brain arrives later": the offline brain's "I don't know"
 * reply is never shown as if it were an answer, and a Cloud AI failure is reported, not hidden.
 */
object BrainRouter {
    enum class Route {
        /** The offline brain has a real answer the phone gives best (time, battery, greeting…). */
        LOCAL,
        /** Ask Gemini (or the backup provider). */
        CLOUD,
        /** Cloud AI is off or has no key: explain how to turn it on. */
        NEEDS_CLOUD,
        /** Cloud AI is on, but there is no internet. */
        OFFLINE,
    }

    fun route(offline: ReplyCategory, cloudOn: Boolean, onlineFirst: Boolean, online: Boolean): Route {
        val wantsCloud = ConversationPolicy.askCloud(cloudOn, onlineFirst, offline)
        return when {
            wantsCloud && online -> Route.CLOUD
            wantsCloud && offline == ReplyCategory.UNKNOWN -> Route.OFFLINE
            wantsCloud -> Route.LOCAL                               // offline answer exists (e.g. a joke): use it, say why
            offline == ReplyCategory.UNKNOWN -> Route.NEEDS_CLOUD
            else -> Route.LOCAL
        }
    }

    /** [hasKey]: a Gemini key is saved but Cloud AI was switched off, so the fix is the switch, not a new key. */
    fun needsCloudText(te: Boolean, hasKey: Boolean = false) = when {
        te && hasKey -> "ఈ ప్రశ్నకు Gemini కావాలి, కానీ Cloud AI ఆఫ్‌లో ఉంది. Settings → Cloud AI లో ఆన్ చేసి మళ్ళీ అడుగు."
        te -> "ఈ ప్రశ్నకు ఆఫ్‌లైన్‌లో జవాబు చెప్పలేను. Settings → Cloud AI లో నీ ఉచిత Gemini కీ సేవ్ చేస్తే నేను Gemini తో జవాబిస్తాను."
        hasKey -> "That question needs Gemini, but Cloud AI is switched off. Turn it on in Settings → Cloud AI, then ask again. " +
            "Phone commands like \"what time is it\" or \"open YouTube\" work without it."
        else -> "I can't answer that offline. General questions need Cloud AI: save your free Gemini key in Settings → Cloud AI " +
            "(it turns on automatically), then ask again. Phone commands like \"what time is it\" or \"open YouTube\" work without it."
    }

    fun offlineText(te: Boolean) = if (te)
        "ఇంటర్నెట్ లేదు, కాబట్టి Gemini ని అడగలేను. ఆఫ్‌లైన్ కమాండ్స్ (సమయం, టార్చ్, యాప్ ఓపెన్) పనిచేస్తాయి."
    else "There's no internet connection, so I can't ask Gemini. Offline commands (time, torch, volume, open apps) still work. Ask again when you're online."

    fun cloudFailedText(error: String, offlineAnswer: String?, te: Boolean): String {
        val head = if (te) "Gemini జవాబు ఇవ్వలేకపోయింది: $error." else "Gemini couldn't answer: $error."
        return if (offlineAnswer == null) head else head + (if (te) " ఆఫ్‌లైన్ జవాబు: " else " My offline reply instead: ") + offlineAnswer
    }

    /** A question that Cloud AI may not receive (phone number, OTP…): say so plainly instead of answering offline. */
    fun notSentText(reason: String, te: Boolean) = if (te)
        "ఇది Gemini కి పంపలేదు: $reason. ప్రైవేట్ వివరాలు లేకుండా మళ్ళీ అడుగు."
    else "I didn't send that to Gemini because it $reason. Ask again without the private details."

    /** "Sonu, what time is it?" typed or heard → "what time is it?". Returns "" if only the wake word was said. */
    fun stripWake(text: String): String =
        text.trim().replace(Regex("^(?i)(?:hey |ok |okay |hi )?(?:sonu|సోను)\\b[\\s,.!:;-]*"), "").trim()

    /** Conversation history for Cloud AI: only earlier AI exchanges (never command results, memory, notifications or
     *  screen text), after the last "new conversation", nothing sensitive, bounded by turns and characters. */
    fun history(messages: List<ChatMessage>, resetAt: Long, maxTurns: Int = 10, maxChars: Int = 6000): List<ChatTurn> {
        val turns = messages.filter { it.cloud && it.time > resetAt && GeminiRequest.refuseReason(it.text) == null }
            .map { ChatTurn(it.role == Role.USER, it.text.take(1500)) }
            .takeLast(maxTurns)
        // Keep the newest turns within the character budget, and start with a user turn (Gemini expects that).
        val out = ArrayDeque<ChatTurn>(); var chars = 0
        for (t in turns.asReversed()) { if (chars + t.text.length > maxChars) break; out.addFirst(t); chars += t.text.length }
        while (out.isNotEmpty() && !out.first().user) out.removeFirst()
        // A question whose answer failed has no reply: leave it out, so turns alternate user / model.
        return out.filterIndexed { i, t -> !t.user || out.getOrNull(i + 1)?.user == false }
    }
}
