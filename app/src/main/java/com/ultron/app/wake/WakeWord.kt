package com.ultron.app.wake

/**
 * Pure rules for the "Sonu" wake word (M5 / Feature 01). Unit-tested.
 *
 * Honest limitation: the free offline Vosk model has no word "sonu" in its vocabulary
 * (checked in vosk-model-small-en-in-0.4: "so", "new", "sonny", "knew", "soon" exist; "sonu" doesn't).
 * ULTRON therefore listens for the closest sounds the model knows. You still SAY "Sonu"; the wake word is never changed.
 */
object WakeWord {
    const val MODEL_NAME = "vosk-model-small-en-in-0.4"
    const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
    const val MODEL_SHA256 = "20663dcac4d5cb783a579c54d98339344a688e4ec6e1b4a4b059fd1235454cc7"
    const val MODEL_MB = 38

    /** Every file the Vosk model needs (from the official zip). The model counts as installed only if all exist. */
    val REQUIRED_FILES = listOf(
        "am/final.mdl", "conf/model.conf", "conf/mfcc.conf",
        "graph/Gr.fst", "graph/HCLr.fst", "graph/disambig_tid.int", "graph/phones/word_boundary.int",
        "ivector/final.dubm", "ivector/final.ie", "ivector/final.mat", "ivector/global_cmvn.stats",
        "ivector/online_cmvn.conf", "ivector/splice.conf",
    )

    fun missingFiles(exists: (String) -> Boolean): List<String> = REQUIRED_FILES.filterNot(exists)

    /** How eager the detector is. */
    enum class Sensitivity(val label: String, val phrases: List<String>, val leadingUnk: Int) {
        STRICT("Strict", listOf("so new", "sonny"), 0),
        NORMAL("Normal", listOf("so new", "sonny"), 1),
        EAGER("Eager", listOf("so new", "sonny", "so knew", "sunny"), 1),
    }

    /** Vosk grammar: the wake sounds, or "unknown" for everything else. All words exist in the model. */
    fun grammar(s: Sensitivity): String = (s.phrases + "[unk]").joinToString(", ", "[", "]") { "\"$it\"" }

    /** Old fixed grammar (Strict), kept for compatibility. */
    val GRAMMAR = grammar(Sensitivity.STRICT)

    /** Text of a FINAL Vosk result JSON like {"text" : "so new"}. Partial results ({"partial": …}) give "". */
    fun text(json: String?): String = field(json, "text")

    /** Text of a partial Vosk result (shown in Diagnostics only; partials never wake). */
    fun partialText(json: String?): String = field(json, "partial")

    private fun field(json: String?, key: String): String =
        json?.let { Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(it)?.groupValues?.get(1) }
            ?.trim()?.lowercase()?.replace(Regex("\\s+"), " ") ?: ""

    /**
     * True if the utterance is the wake word on its own. A short noise before it (Vosk writes "[unk]")
     * is allowed up to the sensitivity's limit; anything after it, or a wake sound inside a longer sentence, is rejected.
     */
    fun matches(text: String, s: Sensitivity = Sensitivity.NORMAL): Boolean {
        var t = text.trim()
        var unk = 0
        while (t.startsWith("[unk]")) { t = t.removePrefix("[unk]").trim(); unk++ }
        return unk <= s.leadingUnk && t in s.phrases
    }

    fun isWake(json: String?, s: Sensitivity = Sensitivity.STRICT): Boolean = matches(text(json), s)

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
