package com.ultron.app.wake

/**
 * Pure rules for the "Sonu" wake word (M5). Unit-tested.
 *
 * Honest limitation: the free offline Vosk models do not contain the word "sonu" in their vocabulary
 * (checked in vosk-model-small-en-in-0.4). ULTRON therefore listens only for the closest sounds the model
 * knows ("so new" ≈ so-noo, "sonny") and wakes ONLY when that is the whole utterance, never inside a sentence.
 */
object WakeWord {
    const val MODEL_NAME = "vosk-model-small-en-in-0.4"
    const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
    const val MODEL_SHA256 = "20663dcac4d5cb783a579c54d98339344a688e4ec6e1b4a4b059fd1235454cc7"
    const val MODEL_MB = 38

    private val WAKE = setOf("so new", "sonny")

    /** Vosk grammar: the wake sounds, or "unknown" for everything else. */
    const val GRAMMAR = """["so new", "sonny", "[unk]"]"""

    /** Text of a Vosk result JSON like {"text" : "so new"}. */
    fun text(json: String?): String =
        json?.let { Regex("\"text\"\\s*:\\s*\"([^\"]*)\"").find(it)?.groupValues?.get(1) }?.trim()?.lowercase() ?: ""

    /** True only if the whole utterance is the wake word. */
    fun isWake(json: String?): Boolean = text(json) in WAKE

    /** Safe path inside the model folder for a zip entry, or null (blocks "../" zip-slip tricks). Drops the top folder. */
    fun safeEntry(name: String): String? {
        val parts = name.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (parts.size < 2 || parts.any { it == ".." || it == "." } || name.startsWith("/")) return null
        return parts.drop(1).joinToString("/")
    }

    /** Pause listening to save battery? */
    fun shouldPause(screenOn: Boolean, screenOnly: Boolean, batteryPct: Int, charging: Boolean): Boolean =
        (screenOnly && !screenOn) || (batteryPct in 0..14 && !charging)
}
