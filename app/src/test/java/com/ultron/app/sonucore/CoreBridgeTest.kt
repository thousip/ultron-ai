package com.ultron.app.sonucore

import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The SONU Core bridge: JSON, addresses, phrases (EN + TE), words, history, and the client against a fake server. */
class CoreBridgeTest {
    /** A real GET /v1/tasks/<id> reply captured from SONU Core (core/sonu/api.py) on 2026-12-14. */
    private val realTask = """{"id": "916b44c1ab65", "project_id": "23ff2b75cd", "objective": "create a file notes/a.txt with hello then remember that notes exist", "status": "succeeded", "idempotency_key": null, "error": null, "replans": 0, "created_at": 1797265290.3679633, "updated_at": 1797265290.9852674, "finished_at": 1797265290.9852674, "result": {"intent": "write_file+remember", "strategy": "template:write_file+remember", "steps": [{"step": "p1w", "agent": "file", "title": "Write notes/a.txt", "summary": "1 action(s) completed", "untrusted": false}, {"step": "p2m", "agent": "memory", "title": "Remember a fact", "summary": "1 action(s) completed", "untrusted": false}], "verification": {"level": "full", "checks": [{"type": "file_contains", "passed": true, "detail": "notes/a.txt contains expected text"}, {"type": "memory_has", "passed": true, "detail": "memory 'fact:notes-exist' v1"}]}}, "intents": [{"intent": "write_file", "text": "create a file notes/a.txt with hello"}, {"intent": "remember", "text": "remember that notes exist"}], "subtasks": [{"id": "4ddc52de1eff", "seq": 1, "kind": "plan", "agent": "planning", "title": "Plan the objective", "status": "succeeded", "attempts": 1, "error": null}, {"id": "462a7fe5f403", "seq": 2, "kind": "step", "agent": "file", "title": "Write notes/a.txt", "status": "succeeded", "attempts": 1, "error": null}, {"id": "4eb5b6e5fd32", "seq": 3, "kind": "step", "agent": "memory", "title": "Remember a fact", "status": "succeeded", "attempts": 1, "error": null}, {"id": "e71fb66b760c", "seq": 4, "kind": "verify", "agent": "testing", "title": "Verify the outcome", "status": "succeeded", "attempts": 1, "error": null}, {"id": "75e3df5716ab", "seq": 5, "kind": "learn", "agent": "memory", "title": "Record what was learned", "status": "succeeded", "attempts": 1, "error": null}]}"""

    // ---------- JSON ----------
    @Test fun parsesRealCoreTask() {
        val t = CoreRules.parseTask(MiniJson.parse(realTask) as Map<*, *>)!!
        assertEquals("916b44c1ab65", t.id)
        assertEquals("succeeded", t.status)
        assertTrue(t.terminal)
        assertEquals(listOf("Write notes/a.txt", "Remember a fact"), t.resultTitles)
        assertEquals(2, t.checksPassed); assertEquals(2, t.checksTotal); assertEquals("full", t.verifyLevel)
        assertEquals(listOf(1, 2, 3, 4, 5), t.steps.map { it.seq })
        assertEquals(2, t.steps.count { it.kind == "step" })
        val en = CoreRules.finalText(t, false)
        assertTrue(en, en.startsWith("Done ✓") && en.contains("Write notes/a.txt; Remember a fact") && en.contains("2 of 2 checks"))
        assertTrue(CoreRules.finalText(t, true).startsWith("పూర్తయింది ✓"))
    }

    @Test fun jsonRoundTripAndEscapes() {
        val v = mapOf("a" to "x\"y\\z\nతెలుగు", "n" to 3, "b" to true, "l" to listOf(1.5, null))
        val back = MiniJson.parse(MiniJson.write(v)) as Map<*, *>
        assertEquals("x\"y\\z\nతెలుగు", back["a"]); assertEquals(3.0, back["n"]); assertEquals(true, back["b"]); assertEquals(listOf(1.5, null), back["l"])
        assertEquals("é", MiniJson.parse("\"\\u00e9\""))
    }

    @Test(expected = MiniJson.ParseError::class) fun rejectsBrokenJson() { MiniJson.parse("{\"a\": 1") }
    @Test(expected = MiniJson.ParseError::class) fun rejectsTrailing() { MiniJson.parse("{} x") }

    // ---------- addresses: only this phone ----------
    @Test fun onlyLocalhostAllowed() {
        assertEquals("http://127.0.0.1:8765", CoreRules.normalizeUrl("http://127.0.0.1:8765"))
        assertEquals("http://localhost:9000", CoreRules.normalizeUrl(" HTTP://LocalHost:9000/ "))
        assertEquals("http://[::1]:8765", CoreRules.normalizeUrl("http://[::1]:8765"))
        assertNull(CoreRules.normalizeUrl("http://192.168.1.5:8765"))
        assertNull(CoreRules.normalizeUrl("http://127.0.0.1.evil.com:8765"))
        assertNull(CoreRules.normalizeUrl("http://user@127.0.0.1:8765"))
        assertNull(CoreRules.normalizeUrl("https://127.0.0.1:8765"))
        assertNull(CoreRules.normalizeUrl("http://127.0.0.1:8765/v1/x"))
        assertNull(CoreRules.normalizeUrl("http://127.0.0.1:99999"))
        assertTrue(CoreRules.validTaskId("916b44c1ab65")); assertFalse(CoreRules.validTaskId("../../etc"))
    }

    // ---------- phrases ----------
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun englishPhrases() {
        assertEquals(Command.CoreRun("research godavari river"), p("core: research Godavari river"))
        assertEquals(Command.CoreRun("research godavari river"), p("Sonu, core task research Godavari river"))
        // "and" / "then" stay inside the objective (not split into phone-command chains)
        assertEquals(Command.CoreRun("create a file notes/a.txt with hello then remember that notes exist"),
            p("core: create a file notes/a.txt with hello then remember that notes exist"))
        assertEquals(Command.CoreRun("open notes and summarize them"), p("ask core to open notes and summarize them"))
        assertEquals(Command.CoreStatus, p("core status"))
        assertEquals(Command.CoreStatus, p("core task status"))
        assertEquals(Command.CoreStatus, p("is the core task done?"))
        assertEquals(Command.CoreCancel, p("cancel the core task"))
        assertEquals(Command.CoreHistory, p("core history"))
        assertEquals(Command.CoreHistory, p("show my core tasks"))
        assertEquals(Command.CoreCheck, p("check core"))
        assertEquals(Command.CoreCheck, p("is core running"))
    }

    @Test fun teluguPhrases() {
        assertEquals(Command.CoreRun("గోదావరి నది గురించి పరిశోధించు"), p("కోర్ పని గోదావరి నది గురించి పరిశోధించు"))
        assertEquals(Command.CoreRun("నోట్స్ సేవ్ చేయి"), p("కోర్ కి నోట్స్ సేవ్ చేయి"))
        assertEquals(Command.CoreStatus, p("కోర్ పని ఎలా ఉంది"))
        assertEquals(Command.CoreCancel, p("కోర్ పని ఆపు"))
        assertEquals(Command.CoreHistory, p("కోర్ పనులు"))
        assertEquals(Command.CoreCheck, p("కోర్ తనిఖీ"))
    }

    @Test fun secretsAndPaymentsBlocked() {
        assertTrue(p("core: send my otp 123456 to ravi") is Command.Blocked)
        assertTrue(p("core: transfer 500 rupees to ravi") is Command.Blocked)
    }

    @Test fun otherCommandsUnchanged() {
        assertFalse(p("open youtube") is Command.CoreRun)
        assertFalse(p("build status") is Command.CoreRun)
    }

    // ---------- progress words ----------
    private fun step(seq: Int, kind: String, status: String, title: String = "s$seq") = CoreStep(seq, kind, "a", title, status, 1, null)

    @Test fun progress() {
        val planning = CoreTask("aaaaaaaaaaaa", "x", "planning", null, listOf(step(1, "plan", "running")))
        assertEquals("SONU Core is planning…", CoreRules.progressText(planning, false))
        val running = CoreTask("aaaaaaaaaaaa", "x", "running", null, listOf(step(1, "plan", "succeeded"),
            step(2, "step", "succeeded", "Read"), step(3, "step", "running", "Write notes"), step(4, "step", "blocked", "Remember")))
        assertEquals("Working: step 2 of 3 — Write notes", CoreRules.progressText(running, false))
        assertEquals("పని జరుగుతోంది: 3 లో 2 వ దశ — Write notes", CoreRules.progressText(running, true))
        val failed = running.copy(status = "failed", error = "tool web.fetch (denied)")
        assertEquals("SONU Core couldn't finish: tool web.fetch (denied)", CoreRules.finalText(failed, false))
    }

    // ---------- history (restart recovery) ----------
    @Test fun historyRoundTripAndMerge() {
        val e = CoreRules.Entry("ultron-k1", "research x", true, 1000L)
        val decoded = CoreRules.decode(CoreRules.encode(listOf(e)))
        assertEquals(listOf(e), decoded)
        assertFalse(decoded[0].finished)
        val t = CoreRules.parseTask(MiniJson.parse(realTask) as Map<*, *>)!!
        val m = CoreRules.merge(e, t, 2000L)
        assertEquals("916b44c1ab65", m.taskId); assertEquals("succeeded", m.status); assertTrue(m.finished)
        assertTrue(m.reply.startsWith("పూర్తయింది"))
        assertEquals(listOf(m), CoreRules.decode(CoreRules.encode(listOf(m))))
        assertEquals(emptyList<CoreRules.Entry>(), CoreRules.decode("not json"))
        assertEquals(CoreRules.MAX_HISTORY, CoreRules.decode(CoreRules.encode((1..80).map { e.copy(key = "k$it") })).size)
    }

    @Test fun keptTaskExpiresAfterADay() {
        val e = CoreRules.Entry("k", "x", false, 0L)
        assertEquals(CoreRules.QUEUED, CoreRules.expire(e, CoreRules.LOCAL_QUEUE_MS - 1).status)
        assertEquals(CoreRules.EXPIRED, CoreRules.expire(e, CoreRules.LOCAL_QUEUE_MS + 1).status)
        assertTrue(CoreRules.expire(e, CoreRules.LOCAL_QUEUE_MS + 1).finished)
    }

    // ---------- client against a fake server ----------
    private class Fake(val reply: (String, String, Map<String, String>, String?) -> CoreHttp.Resp) : CoreHttp {
        val calls = ArrayList<Triple<String, String, Map<String, String>>>()
        override fun request(method: String, url: String, headers: Map<String, String>, body: String?): CoreHttp.Resp {
            calls += Triple(method, url, headers); return reply(method, url, headers, body)
        }
    }

    @Test fun clientSendsTokenAndIdempotencyKey() {
        var sent: String? = null
        val f = Fake { _, url, _, body -> sent = body; if (url.endsWith("/v1/objectives")) CoreHttp.Resp(202, "{\"task_id\": \"916b44c1ab65\"}") else CoreHttp.Resp(404, "") }
        val c = CoreClient("http://127.0.0.1:8765", { "t".repeat(30) }, f)
        assertEquals(CoreResult.Ok("916b44c1ab65"), c.submit("ultron-app", "say \"hi\"", "ultron-k1"))
        assertEquals("Bearer " + "t".repeat(30), f.calls.single().third["Authorization"])
        val body = MiniJson.parse(sent!!) as Map<*, *>
        assertEquals("say \"hi\"", body["objective"]); assertEquals("ultron-k1", body["idempotency_key"])
    }

    @Test fun clientErrors() {
        fun c(code: Int, body: String = "", token: String? = "t".repeat(30), url: String = "http://127.0.0.1:8765") =
            CoreClient(url, { token }, Fake { _, _, _, _ -> CoreHttp.Resp(code, body) })
        assertEquals(CoreErr.NOT_RUNNING, (c(CoreHttp.REFUSED).task("916b44c1ab65") as CoreResult.Err).kind)
        assertEquals(CoreErr.TIMEOUT, (c(CoreHttp.TIMEOUT).task("916b44c1ab65") as CoreResult.Err).kind)
        assertEquals(CoreErr.UNAUTHORIZED, (c(401).task("916b44c1ab65") as CoreResult.Err).kind)
        assertEquals(CoreErr.NOT_FOUND, (c(404).task("916b44c1ab65") as CoreResult.Err).kind)
        assertEquals(CoreResult.Err(CoreErr.REJECTED, "unknown or archived project"), c(400, "{\"error\": \"unknown or archived project\"}").submit("p", "x", "k"))
        assertEquals(CoreErr.SERVER, (c(500).task("916b44c1ab65") as CoreResult.Err).kind)
        assertEquals(CoreErr.BAD_RESPONSE, (c(200, "<html>").task("916b44c1ab65") as CoreResult.Err).kind)
        assertEquals(CoreErr.NOT_CONFIGURED, (c(200, token = null).task("916b44c1ab65") as CoreResult.Err).kind)
        // never contacts another machine with the token
        val f = Fake { _, _, _, _ -> CoreHttp.Resp(200, "{}") }
        assertEquals(CoreErr.NOT_LOCAL, (CoreClient("http://10.0.0.2:8765", { "t".repeat(30) }, f).task("916b44c1ab65") as CoreResult.Err).kind)
        assertTrue(f.calls.isEmpty())
        // a bad id never reaches the URL
        assertEquals(CoreErr.REJECTED, (c(200).task("../health") as CoreResult.Err).kind)
    }

    @Test fun healthNeedsNoTokenAndDiagnoseStops() {
        val f = Fake { _, url, h, _ -> if (url.endsWith("/v1/health")) CoreHttp.Resp(200, "{\"ok\": true}") else if (h["Authorization"] == "Bearer " + "g".repeat(30)) CoreHttp.Resp(200, "[]") else CoreHttp.Resp(401, "") }
        val noToken = CoreClient("http://127.0.0.1:8765", { null }, f).diagnose()
        assertEquals(listOf(true, true, false), noToken.map { it.ok })
        val bad = CoreClient("http://127.0.0.1:8765", { "b".repeat(30) }, f).diagnose()
        assertEquals(listOf(true, true, true, false), bad.map { it.ok })
        val good = CoreClient("http://127.0.0.1:8765", { "g".repeat(30) }, f).diagnose()
        assertTrue(good.all { it.ok })
        assertTrue(CoreRules.diagText(good, false).startsWith("SONU Core connection is fine"))
        val down = CoreClient("http://127.0.0.1:8765", { null }, Fake { _, _, _, _ -> CoreHttp.Resp(CoreHttp.REFUSED, "") }).diagnose()
        assertEquals(listOf(true, false), down.map { it.ok })
    }
}
