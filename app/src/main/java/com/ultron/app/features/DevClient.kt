package com.ultron.app.features

import com.ultron.app.actions.DevWhat
import com.ultron.app.cloud.CloudClient
import com.ultron.app.cloud.CloudPolicy
import com.ultron.app.diag.DiagLog

/** Public GitHub REST calls for the coding partner (Feature 07). Blocking: call from a background thread. No token. */
class DevClient(private val http: CloudClient.Http = CloudClient.UrlHttp()) {
    private val headers = mapOf("Accept" to "application/vnd.github+json", "User-Agent" to "ULTRON-Android")

    private fun get(url: String): Pair<Int, String> {
        val r = http.request("GET", url, headers, null, CloudPolicy.CONNECT_MS, CloudPolicy.READ_MS)
        DiagLog.add(DiagLog.Cat.CLOUD, "GitHub ${url.substringAfter("/repos/").substringBefore("?")}: ${if (r.code > 0) "HTTP ${r.code}" else "no connection"}")
        return r.code to r.body
    }

    fun latestRun(repo: String): Pair<DevRules.Run?, String?> {
        val (code, body) = get(DevRules.api(repo, "actions/runs?per_page=1"))
        if (code != 200) return null to err(code)
        return DevRules.latestRun(body) to null
    }

    fun status(repo: String, what: DevWhat): String {
        return when (what) {
            DevWhat.BUILD -> latestRun(repo).let { (r, e) -> e ?: r?.let { DevRules.runText(it) } ?: "No builds found for $repo." }
            DevWhat.COMMIT -> get(DevRules.api(repo, "commits?per_page=1")).let { (c, b) -> if (c != 200) err(c) else DevRules.latestCommit(b) ?: "No commits found." }
            DevWhat.ISSUES -> get(DevRules.api(repo, "issues?state=open&per_page=50")).let { (c, b) ->
                if (c != 200) err(c) else DevRules.countIssues(b).let { (n, t) -> if (n == 0) "No open issues in $repo." else "$n open issue${if (n == 1) "" else "s"}: ${t.joinToString("; ")}." }
            }
            DevWhat.PULLS -> get(DevRules.api(repo, "pulls?state=open&per_page=50")).let { (c, b) ->
                if (c != 200) err(c) else DevRules.countPulls(b).let { (n, t) -> if (n == 0) "No open pull requests." else "$n open pull request${if (n == 1) "" else "s"}: ${t.joinToString("; ")}." }
            }
        }
    }

    private fun err(code: Int) = when (code) {
        CloudPolicy.NO_INTERNET -> "No internet connection."
        404 -> "GitHub can't find that repository (it must be public). Check it in Settings → Coding partner."
        403, 429 -> "GitHub's free hourly limit is used up for now (60 requests per hour without a token). Try later."
        else -> "GitHub answered with ${if (code > 0) "HTTP $code" else "a connection error"}."
    }
}
