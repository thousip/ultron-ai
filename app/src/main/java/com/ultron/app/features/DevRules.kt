package com.ultron.app.features

import com.ultron.app.cloud.GeminiRequest

/**
 * Coding partner (Feature 07): reads PUBLIC GitHub information about your repository with GitHub's REST API.
 * No token is used or stored in the app (a token in an APK can be extracted). Pure parsing, unit-tested.
 */
object DevRules {
    const val DEFAULT_REPO = "thousip/ultron-ai"
    fun validRepo(r: String) = Regex("^[A-Za-z0-9-]{1,39}/[A-Za-z0-9._-]{1,100}$").matches(r.trim())
    fun api(repo: String, path: String) = "https://api.github.com/repos/${repo.trim()}/$path"

    data class Run(val number: Int, val status: String, val conclusion: String?, val title: String, val url: String, val created: String)

    fun latestRun(json: String): Run? {
        val i = json.indexOf("\"workflow_runs\"").takeIf { it >= 0 } ?: return null
        val num = Regex("\"run_number\"\\s*:\\s*(\\d+)").find(json, i)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val status = GeminiRequest.stringValue(json, "status", i) ?: "unknown"
        val concl = Regex("\"conclusion\"\\s*:\\s*(null|\"([^\"]*)\")").find(json, i)?.groupValues?.get(2)?.ifEmpty { null }
        val title = GeminiRequest.stringValue(json, "display_title", i) ?: GeminiRequest.stringValue(json, "message", i) ?: ""
        val url = GeminiRequest.stringValue(json, "html_url", i) ?: ""
        val created = GeminiRequest.stringValue(json, "created_at", i) ?: ""
        return Run(num, status, concl, title.lineSequence().first(), url, created)
    }

    fun runText(r: Run): String = when {
        r.status != "completed" -> "Build #${r.number} is ${r.status.replace('_', ' ')}: \"${r.title.take(80)}\"."
        r.conclusion == "success" -> "Build #${r.number} passed ✓: \"${r.title.take(80)}\"."
        else -> "Build #${r.number} finished with ${r.conclusion ?: "no result"}: \"${r.title.take(80)}\". Details: ${r.url}"
    }

    fun latestCommit(json: String): String? {
        val sha = GeminiRequest.stringValue(json, "sha") ?: return null
        val msg = GeminiRequest.stringValue(json, "message", json.indexOf("\"commit\"").coerceAtLeast(0)) ?: ""
        val date = GeminiRequest.stringValue(json, "date", json.indexOf("\"author\"").coerceAtLeast(0)) ?: ""
        return "Latest commit ${sha.take(7)}" + (if (date.isNotEmpty()) " (${date.take(10)})" else "") + ": \"${msg.lineSequence().first().take(100)}\"."
    }

    /** Count of open issues (GitHub lists pull requests in /issues too; they're excluded). */
    fun countIssues(json: String): Pair<Int, List<String>> {
        val objs = splitTop(json)
        val issues = objs.filter { !it.contains("\"pull_request\"") }
        return issues.size to issues.mapNotNull { GeminiRequest.stringValue(it, "title") }.take(3)
    }

    fun countPulls(json: String): Pair<Int, List<String>> {
        val objs = splitTop(json)
        return objs.size to objs.mapNotNull { GeminiRequest.stringValue(it, "title") }.take(3)
    }

    /** Splits a top-level JSON array into its object texts (good enough for GitHub's lists). */
    fun splitTop(json: String): List<String> {
        val out = mutableListOf<String>()
        var depth = 0; var start = -1; var inStr = false; var esc = false
        for ((i, c) in json.withIndex()) {
            if (inStr) { if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false; continue }
            when (c) {
                '"' -> inStr = true
                '{' -> { if (depth == 1) start = i; depth++ }
                '}' -> { depth--; if (depth == 1 && start >= 0) { out += json.substring(start, i + 1); start = -1 } }
                '[' -> if (depth == 0) depth = 1 else depth++
                ']' -> depth--
            }
        }
        return out
    }

    /** The text handed to Claude Code (via Android's share sheet). */
    fun claudeTask(repo: String, text: String) =
        "Task for Claude Code in repository $repo (branch main):\n$text\n\nFollow the repo's rules: tests first, no secrets in Git, never force-push."

    const val DEV_PERSONA = "You are a concise senior Android/Kotlin engineer helping the user debug and test code. " +
        "Answer in at most 6 short sentences, plain text, no markdown. Never ask for passwords, keys or tokens."
}
