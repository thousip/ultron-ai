package com.ultron.app.cloud

/**
 * Free-tier AI providers ULTRON can use (Feature 02 / Stage S4). Pure Kotlin, unit-tested.
 * Free quotas and model lists change at any time; ULTRON never claims a provider is free forever and
 * lets you read the live model list ("Find models"). Each provider uses YOUR key, stored encrypted on the phone.
 */
enum class ProviderKind(val label: String, val base: String, val keyHint: String, val keyUrl: String, val openAi: Boolean) {
    GEMINI("Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "Gemini API key", "aistudio.google.com → Get API key", false),
    GROQ("Groq", "https://api.groq.com/openai/v1", "Groq API key", "console.groq.com → API Keys", true),
    OPENROUTER("OpenRouter (free models only)", "https://openrouter.ai/api/v1", "OpenRouter API key", "openrouter.ai → Keys", true);

    /** Secret-store name of this provider's key ("gemini" keeps the old M4 key working). */
    val secretName get() = name.lowercase()
}

/** One place to send a question: provider + model + key. */
data class CloudTarget(val kind: ProviderKind, val model: String, val key: String)

object Providers {
    fun validModel(m: String) = Regex("^[A-Za-z0-9][A-Za-z0-9._:/\\-]{1,90}$").matches(m.trim())

    /**
     * The order ULTRON tries: your main provider + model, its fallback model, then the backup provider.
     * Duplicates and empty models are skipped.
     */
    fun route(main: CloudTarget?, fallbackModel: String?, backup: CloudTarget?): List<CloudTarget> {
        val out = mutableListOf<CloudTarget>()
        fun add(t: CloudTarget?) { if (t != null && validModel(t.model) && t.key.isNotBlank() && out.none { it.kind == t.kind && it.model == t.model }) out += t }
        add(main)
        if (main != null && !fallbackModel.isNullOrBlank()) add(main.copy(model = fallbackModel.trim()))
        add(backup)
        return out
    }

    /** OpenRouter: only models marked free (":free"); others may cost money. Other providers: all listed models. */
    fun freeOnly(kind: ProviderKind, models: List<String>): List<String> =
        if (kind == ProviderKind.OPENROUTER) models.filter { it.endsWith(":free") } else models

    /**
     * Best STABLE Gemini Flash model from the live list: "gemini-X.Y-flash" (no preview/exp/latest alias), newest version.
     * [lite] picks "gemini-X.Y-flash-lite" instead (a good fallback).
     */
    fun pickStableGemini(models: List<String>, lite: Boolean = false): String? {
        val re = if (lite) Regex("^gemini-(\\d+(?:\\.\\d+)?)-flash-lite$") else Regex("^gemini-(\\d+(?:\\.\\d+)?)-flash$")
        return models.mapNotNull { m -> re.find(m)?.let { m to it.groupValues[1].toDouble() } }.maxByOrNull { it.second }?.first
    }

    fun isMovingAlias(model: String) = model.endsWith("-latest") || model.contains("preview") || model.contains("-exp")
}
