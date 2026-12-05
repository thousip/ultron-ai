package com.ultron.app.cloud

import com.ultron.app.actions.SafetyGate

/**
 * Pure helpers for the optional Gemini cloud AI (M4). Unit-tested.
 * Decision D18 (replaces D7): the current text plus the last few Cloud AI turns of THIS conversation (BrainRouter.history)
 * are sent — never audio, phone-command results, memory, notifications, contacts or screen.
 */
object GeminiRequest {
    const val DEFAULT_MODEL = "gemini-flash-latest"
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
    const val MAX_CHARS = 1000

    /** Room for "thinking" models: thinking tokens count against this cap, and 300 could leave no text (audit A2). */
    const val MAX_OUTPUT_TOKENS = 1024

    const val PERSONA =
        "You are ULTRON, a friendly, honest AI companion inside an Android app. Reply briefly (1-4 short sentences), " +
            "warmly and plainly, suitable to be spoken aloud. If the user writes in Telugu, reply in Telugu. " +
            "You cannot control the phone; never claim you did something on the phone. Never ask for passwords, OTPs or bank details."

    fun validModel(m: String) = Regex("^[a-z0-9][a-z0-9.\\-]{2,60}$").matches(m.trim())

    fun endpoint(model: String): String = BASE + (if (validModel(model)) model.trim() else DEFAULT_MODEL) + ":generateContent"

    /** Why a text must NOT be sent to the cloud, or null if it may be sent. */
    fun refuseReason(text: String): String? = when {
        text.isBlank() -> "is empty"
        text.length > MAX_CHARS -> "is too long (over $MAX_CHARS characters)"
        SafetyGate.isBlockedRequest(text) || SafetyGate.isSensitiveText(text) -> "looks private (payments, OTP, password or card)"
        Regex("(?<!\\d)(?:\\+?91[ -]?)?[6-9]\\d{9}(?!\\d)").containsMatchIn(text) -> "contains a phone number"
        Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+").containsMatchIn(text) -> "contains an email address"
        else -> null
    }

    fun escape(s: String): String = buildString {
        for (c in s) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c.code < 0x20 -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
    }

    /**
     * [history]: earlier turns of THIS conversation (user / model), oldest first — see BrainRouter.history.
     * [imageJpegB64]: one photo YOU took and approved (Feature 11), sent inline; otherwise text only.
     */
    fun body(text: String, model: String = DEFAULT_MODEL, system: String = PERSONA, imageJpegB64: String? = null, history: List<ChatTurn> = emptyList()): String =
        """{"systemInstruction":{"parts":[{"text":"${escape(system)}"}]},""" +
            """"contents":[""" + history.joinToString("") { """{"role":"${if (it.user) "user" else "model"}","parts":[{"text":"${escape(it.text)}"}]},""" } +
            """{"role":"user","parts":[{"text":"${escape(text.trim())}"}""" +
            (imageJpegB64?.let { """,{"inline_data":{"mime_type":"image/jpeg","data":"$it"}}""" } ?: "") + """]}],""" +
            """"generationConfig":{"maxOutputTokens":$MAX_OUTPUT_TOKENS,"temperature":0.7${thinking(model)}}}"""

    /** Gemini 2.5 Flash / Flash-Lite can switch thinking off (budget 0). Other models keep their default. */
    fun thinking(model: String): String =
        if (Regex("^gemini-2\\.5-flash(-lite)?$").matches(model.trim())) ""","thinkingConfig":{"thinkingBudget":0}""" else ""

    /** Why the first candidate ended, e.g. STOP, MAX_TOKENS, SAFETY. */
    fun finishReason(json: String): String? = stringValue(json, "finishReason")

    /** Set when the whole prompt was blocked. */
    fun blockReason(json: String): String? = json.indexOf("\"promptFeedback\"").takeIf { it >= 0 }?.let { stringValue(json, "blockReason", it) }

    /** Model ids from GET /models that can answer questions (support generateContent). */
    fun parseModels(json: String): List<String> {
        val out = mutableListOf<String>()
        val re = Regex("\"name\"\\s*:\\s*\"models/([^\"]+)\"")
        val all = re.findAll(json).toList()
        all.forEachIndexed { i, m ->
            val end = if (i + 1 < all.size) all[i + 1].range.first else json.length
            if (json.substring(m.range.last, end).contains("\"generateContent\"")) out += m.groupValues[1]
        }
        return out
    }

    /** Reads the first JSON string value of [key] at or after [from]. Handles escapes, including \uXXXX. */
    fun stringValue(json: String, key: String, from: Int = 0): String? {
        val m = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"").find(json, from) ?: return null
        val sb = StringBuilder()
        var i = m.range.last + 1
        while (i < json.length) {
            val c = json[i]
            when {
                c == '"' -> return sb.toString()
                c == '\\' && i + 1 < json.length -> {
                    when (val e = json[i + 1]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b')
                        'f' -> sb.append('\u000c'); '/' -> sb.append('/')
                        'u' -> { sb.append(json.substring(i + 2, minOf(i + 6, json.length)).toIntOrNull(16)?.toChar() ?: '?'); i += 4 }
                        else -> sb.append(e)
                    }
                    i += 2
                    continue
                }
                else -> sb.append(c)
            }
            i++
        }
        return null
    }

    /** All "text" parts of the first candidate joined, or null. */
    fun replyText(json: String): String? {
        val cand = json.indexOf("\"candidates\"")
        if (cand < 0) return null
        val end = json.indexOf("\"finishReason\"", cand).let { if (it < 0) json.length else it }
        val parts = mutableListOf<String>()
        var from = cand
        while (true) {
            val m = Regex("\"text\"\\s*:\\s*\"").find(json, from) ?: break
            if (m.range.first > end) break
            stringValue(json, "text", m.range.first)?.let { parts += it }
            from = m.range.last + 1
        }
        return parts.joinToString("").trim().takeIf { it.isNotEmpty() }
    }

    fun errorText(json: String): String? = json.indexOf("\"error\"").takeIf { it >= 0 }?.let { stringValue(json, "message", it) }

    /** Make the reply safe to show/speak: trimmed, no markdown stars/hashes, limited length. */
    fun clean(reply: String): String = reply.replace(Regex("[*#`_]{1,3}"), "").replace(Regex("\n{3,}"), "\n\n").trim().take(1200)
}

/** One earlier message in a Cloud AI conversation. */
data class ChatTurn(val user: Boolean, val text: String)
