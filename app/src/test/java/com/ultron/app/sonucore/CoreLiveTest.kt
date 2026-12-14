package com.ultron.app.sonucore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The real bridge against a RUNNING SONU Core server (not a fake). Skipped unless SONU_CORE_URL and SONU_API_TOKEN are set;
 * CI starts Core (core/sonu.sh serve --with-worker) before the Android tests and sets both.
 */
class CoreLiveTest {
    private val url = System.getenv("SONU_CORE_URL").orEmpty()
    private val token = System.getenv("SONU_API_TOKEN").orEmpty()

    private fun client(tok: String = token) = CoreClient(url, { tok }, UrlCoreHttp())

    private fun waitDone(c: CoreClient, id: String, ms: Long = 60_000): CoreTask {
        val until = System.currentTimeMillis() + ms
        var last: CoreTask? = null
        while (System.currentTimeMillis() < until) {
            val r = c.task(id)
            assertTrue("poll failed: $r", r is CoreResult.Ok)
            last = (r as CoreResult.Ok).value
            if (last.terminal) return last
            Thread.sleep(300)
        }
        throw AssertionError("task $id not finished: $last")
    }

    @Test fun liveRoundTrip() {
        assumeTrue("no live SONU Core configured", url.isNotEmpty() && token.isNotEmpty())
        val c = client()
        assertTrue(c.diagnose().all { it.ok })
        assertEquals(CoreErr.UNAUTHORIZED, (client("wrong-" + "x".repeat(30)).task("000000000000") as CoreResult.Err).kind)
        assertTrue(c.ensureProject(CoreRules.PROJECT) is CoreResult.Ok)

        // submit → progress → verified result
        val key = CoreRules.newKey(System.currentTimeMillis())
        val id = (c.submit(CoreRules.PROJECT, "create a file notes/bridge.txt with hello from ultron then remember that the bridge works", key) as CoreResult.Ok).value
        // the same idempotency key (a retry after a lost reply / restart) returns the same task, not a duplicate
        assertEquals(CoreResult.Ok(id), c.submit(CoreRules.PROJECT, "create a file notes/bridge.txt with hello from ultron then remember that the bridge works", key))
        val t = waitDone(c, id)
        assertEquals("succeeded", t.status)
        assertTrue(t.checksTotal > 0 && t.checksPassed == t.checksTotal)
        val entry = CoreRules.merge(CoreRules.Entry(key, t.objective, false, 0L), t, 1L)
        assertTrue(entry.reply, entry.reply.startsWith("Done ✓"))
        println("LIVE reply: " + entry.reply)

        // cancellation of a finished task is refused; unknown task is NOT_FOUND
        assertEquals(CoreResult.Ok(false), c.cancel(id))
        assertEquals(CoreErr.NOT_FOUND, (c.task("000000000000") as CoreResult.Err).kind)
    }

    @Test fun liveCancel() {
        assumeTrue("no live SONU Core configured", url.isNotEmpty() && token.isNotEmpty())
        val c = client()
        c.ensureProject(CoreRules.PROJECT)
        val id = (c.submit(CoreRules.PROJECT, "remember that cancel test " + System.nanoTime() + " exists", CoreRules.newKey(System.currentTimeMillis())) as CoreResult.Ok).value
        val r = c.cancel(id)   // may already have finished on a fast machine; both answers are valid
        assertTrue(r is CoreResult.Ok)
        val t = waitDone(c, id)
        if ((r as CoreResult.Ok).value) assertEquals("cancelled", t.status) else assertTrue(t.terminal)
        println("LIVE cancel: cancelled=${r.value} status=${t.status}")
    }
}
