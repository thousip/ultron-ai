package com.ultron.app.actions

/** Recognising real YouTube video results in the app's accessibility tree. Pure Kotlin, unit-tested. */
object YouTubeRules {
    private val ORD = mapOf("first" to 1, "1st" to 1, "second" to 2, "2nd" to 2, "third" to 3, "3rd" to 3, "fourth" to 4, "4th" to 4,
        "fifth" to 5, "5th" to 5, "top" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5)

    fun ordinal(word: String): Int? = ORD[word.trim().lowercase()] ?: word.trim().toIntOrNull()?.takeIf { it in 1..10 }

    /** Ads and sponsored items: never picked as "the result". */
    fun isAd(desc: String) = Regex("(?i)\\b(sponsored|advertisement|promoted)\\b|(^|\\W)ad(\\W|$)|· ad\\b").containsMatchIn(desc)

    /** A video result's description, e.g. "Title - 4 minutes, 2 seconds - Go to channel - X - 1.2M views - 1 year ago - play video". */
    fun isVideoResult(desc: String?): Boolean {
        val d = desc?.trim().orEmpty()
        if (d.length < 12 || isAd(d)) return false
        return Regex("(?i)play video$|\\b[\\d.,]+\\s*[kmb]?\\s+views\\b|\\b\\d+ (?:minutes?|seconds?|hours?)(?:, \\d+ (?:minutes?|seconds?))? -").containsMatchIn(d)
    }

    /** The title part of the description (before the first " - "). */
    fun title(desc: String): String = desc.substringBefore(" - ").trim().take(80)
}
