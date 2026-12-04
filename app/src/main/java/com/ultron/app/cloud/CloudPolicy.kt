package com.ultron.app.cloud

/**
 * Pure rules for cloud AI reliability (Stage 0 fix for Issue A). Unit-tested.
 * - Bounded retries with exponential backoff + jitter, only for temporary errors (429, 408, 5xx, timeouts).
 * - Never retries a rejected key, a bad request or a missing model.
 * - A hard time budget, so ULTRON never hangs: after it, the offline brain answers.
 */
object CloudPolicy {
    const val MAX_RETRIES = 2
    const val DEADLINE_MS = 15_000L
    const val CONNECT_MS = 6_000
    const val READ_MS = 12_000

    /** Transport failures that are not HTTP codes. */
    const val NO_INTERNET = -1
    const val TIMEOUT = -2
    const val CONNECTION = -3

    fun retryable(code: Int) = code == 429 || code == 408 || code in 500..599 || code == TIMEOUT || code == CONNECTION

    /** Same key, another model of the same provider is worth trying after these. Never after a rejected key/bad request. */
    fun tryOtherModel(code: Int) = code == 404 || code == 429 || code in 500..599 || code == TIMEOUT

    /** Another provider (its own key) is worth trying after anything except "no internet" (Gemini also uses 400 for a bad key). */
    fun tryOtherProvider(code: Int) = code != NO_INTERNET

    /** 1 s, 3 s (×3 each time) plus up to 30 % jitter. [rnd] in 0..1. */
    fun backoffMs(attempt: Int, rnd: Double): Long {
        var base = 1000L
        repeat(attempt) { base *= 3 }
        return base + (base * 0.3 * rnd.coerceIn(0.0, 1.0)).toLong()
    }

    /** Honest, specific explanation. [detail] is the provider's own error message (already shortened). */
    fun describe(code: Int, detail: String?, provider: String, model: String): String {
        val d = detail?.takeIf { it.isNotBlank() }?.let { " — \"${it.take(140)}\"" } ?: ""
        return when (code) {
            NO_INTERNET -> "no internet connection"
            TIMEOUT -> "$provider took too long to answer"
            CONNECTION -> "couldn't connect to $provider"
            400 -> "$provider refused the request (HTTP 400)$d"
            401, 403 -> "$provider rejected the API key (HTTP $code). Check or replace the key in Settings$d"
            404 -> "model \"$model\" isn't available on $provider (HTTP 404). Use \"Find models\" in Settings$d"
            408 -> "$provider timed out (HTTP 408)$d"
            429 -> "$provider's free quota or rate limit is used up for now (HTTP 429)$d"
            500 -> "$provider had an internal error (HTTP 500)$d"
            503 -> "$provider is unavailable or overloaded right now (HTTP 503)$d"
            in 500..599 -> "$provider server error (HTTP $code)$d"
            else -> "$provider answered with HTTP $code$d"
        }
    }

    /** Text the provider sent back but cut short / blocked, explained. */
    fun emptyReason(finish: String?, blocked: String?): String = when {
        blocked != null -> "the provider blocked the question ($blocked)"
        finish == "MAX_TOKENS" || finish == "length" -> "the answer ran out of length before any text (the model used its budget thinking)"
        finish == "SAFETY" || finish == "content_filter" -> "the answer was blocked by the provider's safety filter"
        finish == "RECITATION" -> "the answer was blocked (recitation)"
        else -> "the provider gave no answer" + (finish?.let { " (finish reason $it)" } ?: "")
    }
}
