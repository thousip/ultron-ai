package com.ultron.app.sonucore

/** Pure rules for the SONU Core bridge: addresses, parsing, the words ULTRON says (English + Telugu), task history. */
object CoreRules {
    const val DEFAULT_URL = "http://127.0.0.1:8765"
    const val PROJECT = "ultron-app"
    val TERMINAL = setOf("succeeded", "failed", "cancelled")
    /** Local-only states of a history entry (never reported by Core). */
    const val QUEUED = "queued_local"
    const val EXPIRED = "expired"
    const val MAX_HISTORY = 50
    const val LOCAL_QUEUE_MS = 24 * 60 * 60_000L

    data class Check(val name: String, val ok: Boolean, val detail: String)

    fun validTaskId(id: String) = Regex("[0-9a-f]{12}").matches(id)

    /** Returns "http://host:port" if [url] points at this phone; null for anything else (other hosts, https, paths, users). */
    fun normalizeUrl(url: String): String? {
        val m = Regex("^http://(127\\.0\\.0\\.1|localhost|\\[::1])(?::(\\d{1,5}))?/?$").find(url.trim().lowercase()) ?: return null
        val port = m.groupValues[2].ifEmpty { "80" }.toInt()
        if (port !in 1..65535) return null
        return "http://${m.groupValues[1]}:$port"
    }

    fun parseTask(m: Map<*, *>): CoreTask? {
        val id = m.str("id") ?: return null
        val status = m.str("status") ?: return null
        val steps = m.list("subtasks").mapNotNull { it as? Map<*, *> }.map {
            CoreStep(it.int("seq"), it.str("kind").orEmpty(), it.str("agent").orEmpty(), it.str("title").orEmpty(),
                it.str("status").orEmpty(), it.int("attempts"), it.str("error"))
        }.sortedBy { it.seq }
        val result = m.obj("result")
        val titles = result?.list("steps")?.mapNotNull { (it as? Map<*, *>)?.str("title") } ?: emptyList()
        val ver = result?.obj("verification")
        val checks = ver?.list("checks")?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        return CoreTask(id, m.str("objective").orEmpty(), status, m.str("error"), steps, titles,
            checks.count { it["passed"] == true }, checks.size, ver?.str("level"))
    }

    // ------------------------------------------------------------------ words

    /** "step 2 of 3 — Write notes/a.txt" from the work steps (planning and learning steps are not counted). */
    fun progressText(t: CoreTask, te: Boolean): String {
        val work = t.steps.filter { it.kind == "step" }
        if (t.status == "planning" || work.isEmpty()) return if (te) "SONU Core ప్లాన్ చేస్తోంది…" else "SONU Core is planning…"
        val done = work.count { it.status == "succeeded" }
        val current = work.firstOrNull { it.status == "running" } ?: work.firstOrNull { it.status !in setOf("succeeded", "cancelled", "dead") }
        val n = (done + if (current != null) 1 else 0).coerceAtMost(work.size)
        val what = current?.title ?: if (t.status == "verifying") (if (te) "ఫలితం తనిఖీ" else "checking the result") else ""
        return if (te) "పని జరుగుతోంది: ${work.size} లో $n వ దశ" + (if (what.isNotEmpty()) " — $what" else "")
        else "Working: step $n of ${work.size}" + (if (what.isNotEmpty()) " — $what" else "")
    }

    fun finalText(t: CoreTask, te: Boolean): String = when (t.status) {
        "succeeded" -> {
            val steps = t.resultTitles.take(5).joinToString("; ")
            val checks = if (t.checksTotal > 0) (if (te) " తనిఖీలు: ${t.checksTotal} లో ${t.checksPassed} సరిగ్గా ఉన్నాయి." else " Verified: ${t.checksPassed} of ${t.checksTotal} checks passed.") else ""
            if (te) "పూర్తయింది ✓ \"${t.objective.take(80)}\"." + (if (steps.isNotEmpty()) " దశలు: $steps." else "") + checks
            else "Done ✓ \"${t.objective.take(80)}\"." + (if (steps.isNotEmpty()) " Steps: $steps." else "") + checks
        }
        "failed" -> (if (te) "SONU Core పూర్తి చేయలేకపోయింది: " else "SONU Core couldn't finish: ") + (t.error ?: "no reason given").take(200)
        "cancelled" -> if (te) "SONU Core పని రద్దు అయింది." else "The SONU Core task was cancelled."
        else -> progressText(t, te)
    }

    fun errText(e: CoreErr, te: Boolean, detail: String = ""): String = when (e) {
        CoreErr.NOT_CONFIGURED -> if (te) "SONU Core టోకెన్ సేవ్ చేయలేదు. సెట్టింగ్స్ → SONU Core లో పెట్టు." else "SONU Core's access token isn't saved. Open Settings → SONU Core and paste it."
        CoreErr.NOT_LOCAL -> if (te) "Core చిరునామా ఈ ఫోన్ (127.0.0.1) మాత్రమే అయి ఉండాలి." else "The Core address must be this phone (http://127.0.0.1:port)."
        CoreErr.NOT_RUNNING -> if (te) "SONU Core నడవడం లేదు. Termux లో దాన్ని ప్రారంభించు." else "SONU Core isn't running. Start it in Termux (see Settings → SONU Core)."
        CoreErr.TIMEOUT -> if (te) "SONU Core సమయానికి స్పందించలేదు." else "SONU Core didn't answer in time."
        CoreErr.UNAUTHORIZED -> if (te) "SONU Core టోకెన్‌ను తిరస్కరించింది. సెట్టింగ్స్ లో చూడు." else "SONU Core refused the token. Check it in Settings → SONU Core."
        CoreErr.NOT_FOUND -> if (te) "ఆ పని SONU Core కి తెలియదు." else "SONU Core doesn't know that task."
        CoreErr.REJECTED -> (if (te) "SONU Core ఒప్పుకోలేదు" else "SONU Core refused it") + (if (detail.isNotEmpty()) ": $detail" else ".")
        CoreErr.SERVER -> if (te) "SONU Core లో లోపం వచ్చింది." else "SONU Core had an internal error."
        CoreErr.BAD_RESPONSE -> if (te) "SONU Core జవాబు అర్థం కాలేదు." else "SONU Core sent a reply I couldn't read."
    }

    fun diagText(checks: List<Check>, te: Boolean): String {
        val failed = checks.firstOrNull { !it.ok }
        val lines = checks.joinToString(". ") { (if (it.ok) "✓ " else "✗ ") + it.name + ": " + it.detail }
        return if (failed == null) (if (te) "SONU Core కనెక్షన్ బాగుంది. " else "SONU Core connection is fine. ") + lines
        else (if (te) "SONU Core కనెక్షన్ సమస్య. " else "SONU Core connection problem. ") + lines
    }

    // ------------------------------------------------------------------ history (persisted, survives restarts)

    /** One task you gave SONU Core. [key] is the stable local id and the idempotency key; [taskId] is set once Core accepted it. */
    data class Entry(
        val key: String,
        val objective: String,
        val te: Boolean,
        val createdAt: Long,
        val taskId: String? = null,
        val status: String = QUEUED,
        val progress: String = "",
        val reply: String = "",
        val announced: Boolean = false,
        val updatedAt: Long = createdAt,
    ) {
        val finished get() = status in TERMINAL || status == EXPIRED
    }

    fun newKey(now: Long, rnd: java.util.Random = java.util.Random()) = "ultron-" + now.toString(36) + "-" + Integer.toHexString(rnd.nextInt(0x1000000))

    fun encode(list: List<Entry>): String = MiniJson.write(list.takeLast(MAX_HISTORY).map {
        mapOf("key" to it.key, "objective" to it.objective, "te" to it.te, "created" to it.createdAt, "task" to it.taskId,
            "status" to it.status, "progress" to it.progress, "reply" to it.reply, "announced" to it.announced, "updated" to it.updatedAt)
    })

    fun decode(json: String?): List<Entry> = try {
        (MiniJson.parse(json ?: "[]") as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.mapNotNull { m ->
            val key = m.str("key") ?: return@mapNotNull null
            val created = (m["created"] as? Number)?.toLong() ?: 0L
            Entry(key, m.str("objective").orEmpty(), m["te"] == true, created, m.str("task")?.takeIf(::validTaskId),
                m.str("status") ?: QUEUED, m.str("progress").orEmpty(), m.str("reply").orEmpty(), m["announced"] == true,
                (m["updated"] as? Number)?.toLong() ?: created)
        }
    } catch (_: Exception) { emptyList() }

    /** Applies what Core reported to a history entry. */
    fun merge(e: Entry, t: CoreTask, now: Long): Entry =
        e.copy(taskId = t.id, status = t.status, progress = progressText(t, e.te), reply = if (t.terminal) finalText(t, e.te) else e.reply, updatedAt = now)

    /** A task that never reached Core (Core was off) is dropped after a day instead of running much later by surprise. */
    fun expire(e: Entry, now: Long): Entry =
        if (e.status == QUEUED && now - e.createdAt > LOCAL_QUEUE_MS) e.copy(status = EXPIRED, reply = if (e.te) "SONU Core ఒక రోజులో అందుబాటులోకి రాలేదు; పని వదిలేశాను." else "SONU Core wasn't reachable for a day, so I dropped the task.", updatedAt = now) else e

    fun historyText(list: List<Entry>, te: Boolean): String {
        if (list.isEmpty()) return if (te) "SONU Core కి ఇంకా పనులు ఇవ్వలేదు." else "You haven't given SONU Core any tasks yet."
        return list.takeLast(5).reversed().joinToString(". ") { "\"${it.objective.take(50)}\": ${statusWord(it.status, te)}" }
    }

    fun statusWord(s: String, te: Boolean): String = when (s) {
        "succeeded" -> if (te) "పూర్తయింది" else "done"
        "failed" -> if (te) "విఫలమైంది" else "failed"
        "cancelled" -> if (te) "రద్దు" else "cancelled"
        QUEUED -> if (te) "Core కోసం వేచి ఉంది" else "waiting for Core"
        EXPIRED -> if (te) "వదిలేశాను" else "dropped"
        "planning" -> if (te) "ప్లాన్ అవుతోంది" else "planning"
        "verifying" -> if (te) "తనిఖీ అవుతోంది" else "verifying"
        else -> if (te) "జరుగుతోంది" else "running"
    }

    /** How long to wait before the next poll: fast while work runs, slower while Core is unreachable. */
    fun pollDelayMs(coreReachable: Boolean, anyRunning: Boolean) = when {
        !coreReachable -> 15_000L
        anyRunning -> 2_000L
        else -> 5_000L
    }
}
