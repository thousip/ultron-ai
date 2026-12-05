package com.ultron.app.cloud

/** Request/response format of OpenAI-compatible free providers (Groq, OpenRouter). Pure Kotlin, unit-tested. D18 applies. */
object OpenAiRequest {
    fun endpoint(kind: ProviderKind) = kind.base + "/chat/completions"
    fun modelsEndpoint(kind: ProviderKind) = kind.base + "/models"

    fun body(text: String, model: String, system: String = GeminiRequest.PERSONA, history: List<ChatTurn> = emptyList()): String =
        """{"model":"${GeminiRequest.escape(model.trim())}","messages":[""" +
            """{"role":"system","content":"${GeminiRequest.escape(system)}"},""" +
            history.joinToString("") { """{"role":"${if (it.user) "user" else "assistant"}","content":"${GeminiRequest.escape(it.text)}"},""" } +
            """{"role":"user","content":"${GeminiRequest.escape(text.trim())}"}],""" +
            """"max_tokens":${GeminiRequest.MAX_OUTPUT_TOKENS},"temperature":0.7}"""

    fun replyText(json: String): String? {
        val c = json.indexOf("\"choices\"").takeIf { it >= 0 } ?: return null
        val msg = json.indexOf("\"message\"", c).takeIf { it >= 0 } ?: return null
        return GeminiRequest.stringValue(json, "content", msg)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun finishReason(json: String): String? = GeminiRequest.stringValue(json, "finish_reason")

    /** Ids from GET /models ({"data":[{"id":"…"}]}). */
    fun parseModels(json: String): List<String> =
        Regex("\"id\"\\s*:\\s*\"([^\"]+)\"").findAll(json).map { it.groupValues[1] }.distinct().toList()
}
