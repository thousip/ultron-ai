package com.ultron.app.features

/** Pure helpers for the smart file manager (Feature 10). Unit-tested. */
object FileRules {
    enum class Kind(val folder: String) { IMAGE("Images"), DOCUMENT("Documents"), AUDIO("Audio"), VIDEO("Video"), OTHER("Other") }

    fun kind(name: String, mime: String?): Kind {
        val m = mime.orEmpty(); val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            m.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic") -> Kind.IMAGE
            m.startsWith("audio/") || ext in setOf("mp3", "m4a", "wav", "ogg", "aac", "opus") -> Kind.AUDIO
            m.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "3gp", "mov") -> Kind.VIDEO
            m.startsWith("text/") || m == "application/pdf" || ext in setOf("txt", "md", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "odt") -> Kind.DOCUMENT
            else -> Kind.OTHER
        }
    }

    /** Files ULTRON can read aloud / summarise (plain text only). */
    fun readable(name: String, mime: String?) = mime?.startsWith("text/") == true || name.substringAfterLast('.', "").lowercase() in setOf("txt", "md", "csv", "log")

    /** A safe file name: no path tricks, no odd characters, ends in .txt unless it has an extension. */
    fun safeName(raw: String): String? {
        val n = raw.trim().replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(60)
        if (n.isEmpty() || n == "." || n == ".." || n.startsWith(".")) return null
        return if (Regex("\\.[a-z0-9]{1,5}$").containsMatchIn(n.lowercase())) n else "$n.txt"
    }

    /** Best match for a spoken file name. */
    fun match(said: String, names: List<String>): List<String> {
        val q = said.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim()
        if (q.isEmpty()) return emptyList()
        val words = q.split(Regex("\\s+"))
        return names.map { n -> n to n.lowercase().substringBeforeLast('.') }
            .map { (n, base) -> n to when { base == q -> 100; base.startsWith(q) -> 80; words.all { base.contains(it) } -> 60; else -> 0 } }
            .filter { it.second > 0 }.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.length }).map { it.first }
    }

    /** Short extractive summary: the sentences with the most frequent meaningful words, in original order. */
    fun summarize(text: String, maxSentences: Int = 3): String {
        val sentences = text.replace(Regex("\\s+"), " ").split(Regex("(?<=[.!?])\\s+")).map { it.trim() }.filter { it.length > 20 }
        if (sentences.size <= maxSentences) return sentences.joinToString(" ").ifEmpty { text.trim().take(300) }
        val stop = setOf("the", "a", "an", "and", "or", "to", "of", "in", "is", "it", "for", "on", "with", "that", "this", "was", "are", "be", "as", "at", "by", "i", "you", "we")
        val freq = sentences.flatMap { s -> s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 && it !in stop } }.groupingBy { it }.eachCount()
        val top = sentences.withIndex().sortedByDescending { (_, s) ->
            s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).sumOf { freq[it] ?: 0 }.toDouble() / (1 + s.length / 80.0)
        }.take(maxSentences).sortedBy { it.index }
        return top.joinToString(" ") { it.value }
    }

    /** Daily report file content. */
    fun report(date: String, plan: String, lists: Map<String, List<String>>, projects: List<String>): String = buildString {
        appendLine("ULTRON report — $date"); appendLine()
        appendLine("Plan"); appendLine(plan); appendLine()
        lists.filterValues { it.isNotEmpty() }.forEach { (name, items) -> appendLine("List: $name"); items.forEach { appendLine("- $it") }; appendLine() }
        if (projects.isNotEmpty()) { appendLine("Projects"); projects.forEach { appendLine("- $it") } }
    }.trimEnd() + "\n"
}
