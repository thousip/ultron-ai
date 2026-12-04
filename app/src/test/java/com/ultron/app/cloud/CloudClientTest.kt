package com.ultron.app.cloud

import com.ultron.app.diag.DiagLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Retry / fallback behaviour against a fake server (no network). */
class CloudClientTest {
    private var clock = 0L
    private val calls = mutableListOf<String>()
    private val sleeps = mutableListOf<Long>()

    private fun client(vararg answers: CloudClient.Resp) = CloudClient(
        http = object : CloudClient.Http {
            var i = 0
            override fun request(method: String, url: String, headers: Map<String, String>, body: String?, connectMs: Int, readMs: Int): CloudClient.Resp {
                calls += "$method $url"
                clock += 200
                return answers[minOf(i++, answers.size - 1)]
            }
        },
        sleep = { sleeps += it; clock += it }, now = { clock }, rnd = { 0.0 },
    )

    private val ok = CloudClient.Resp(200, """{"candidates":[{"content":{"parts":[{"text":"Hello there"}]},"finishReason":"STOP"}]}""")
    private val busy = CloudClient.Resp(503, """{"error":{"code":503,"message":"The model is overloaded. Please try again later.","status":"UNAVAILABLE"}}""")
    private val badKey = CloudClient.Resp(400, """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}""")
    private val gem = CloudTarget(ProviderKind.GEMINI, "gemini-2.5-flash", "k1")
    private val groq = CloudTarget(ProviderKind.GROQ, "llama-x", "k2")

    @Before fun reset() { DiagLog.clear() }

    @Test fun retriesA503ThenSucceeds() {
        val r = client(busy, ok).ask("hi", listOf(gem))
        assertTrue(r is CloudClient.Result.Ok)
        assertEquals(2, calls.size)
        assertEquals(listOf(1000L), sleeps)
    }

    @Test fun boundedRetriesThenHonestMessageWithGoogleText() {
        val r = client(busy).ask("hi", listOf(gem)) as CloudClient.Result.Err
        assertEquals(3, calls.size)                       // 1 try + 2 retries, never more
        assertEquals(listOf(1000L, 3000L), sleeps)
        assertEquals(503, r.code)
        assertTrue(r.message.contains("overloaded"))
        assertTrue(r.message.contains("503"))
        assertTrue(DiagLog.entries(DiagLog.Cat.CLOUD).any { it.text.contains("UNAVAILABLE") })
    }

    @Test fun neverRetriesARejectedKey() {
        val r = client(badKey).ask("hi", listOf(gem, gem.copy(model = "gemini-2.5-flash-lite"))) as CloudClient.Result.Err
        assertEquals(1, calls.size)                       // no retry, and the same key isn't tried on another model
        assertTrue(r.message.contains("API key not valid"))
    }

    @Test fun rejectedGeminiKeyStillTriesTheBackupProvider() {
        val r = client(badKey, CloudClient.Resp(200, """{"choices":[{"message":{"role":"assistant","content":"Hi from Groq"},"finish_reason":"stop"}]}"""))
            .ask("hi", listOf(gem, gem.copy(model = "gemini-2.5-flash-lite"), groq))
        assertEquals("Hi from Groq", (r as CloudClient.Result.Ok).text)
        assertTrue(calls[1].contains("api.groq.com"))
    }

    @Test fun overloadedModelFallsBackToTheOtherModel() {
        val r = client(busy, busy, busy, ok).ask("hi", listOf(gem, gem.copy(model = "gemini-2.5-flash-lite")))
        assertTrue(r is CloudClient.Result.Ok)
        assertTrue(calls[3].contains("gemini-2.5-flash-lite:generateContent"))
    }

    @Test fun noInternetStopsImmediately() {
        val r = client(CloudClient.Resp(CloudPolicy.NO_INTERNET, "")).ask("hi", listOf(gem, groq)) as CloudClient.Result.Err
        assertEquals(1, calls.size)
        assertEquals("no internet connection", r.message)
    }

    @Test fun staysInsideTheTimeBudget() {
        val slow = CloudClient(
            http = object : CloudClient.Http {
                override fun request(method: String, url: String, headers: Map<String, String>, body: String?, connectMs: Int, readMs: Int): CloudClient.Resp {
                    assertTrue(readMs <= CloudPolicy.READ_MS); clock += readMs.toLong(); return CloudClient.Resp(CloudPolicy.TIMEOUT, "")
                }
            }, sleep = { clock += it }, now = { clock }, rnd = { 1.0 },
        )
        slow.ask("hi", listOf(gem, groq))
        assertTrue("took $clock ms", clock <= CloudPolicy.DEADLINE_MS + 500)
    }

    @Test fun emptyAnswerFromLengthCutIsExplained() {
        val cut = CloudClient.Resp(200, """{"candidates":[{"content":{"role":"model"},"finishReason":"MAX_TOKENS"}]}""")
        val r = client(cut).ask("hi", listOf(gem)) as CloudClient.Result.Err
        assertTrue(r.message.contains("ran out of length"))
    }

    @Test fun keyIsSentOnlyInHeaders() {
        var seen = ""
        CloudClient(http = object : CloudClient.Http {
            override fun request(method: String, url: String, headers: Map<String, String>, body: String?, connectMs: Int, readMs: Int): CloudClient.Resp {
                seen = url + body; assertEquals("k1", headers["x-goog-api-key"]); return ok
            }
        }, sleep = {}).ask("hi", listOf(gem))
        assertFalse(seen.contains("k1"))
    }

    @Test fun listsModels() {
        val json = """{"models":[{"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent","countTokens"]},""" +
            """{"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]},""" +
            """{"name":"models/gemini-2.5-flash-lite","supportedGenerationMethods":["generateContent"]}]}"""
        val (m, err) = client(CloudClient.Resp(200, json)).listModels(ProviderKind.GEMINI, "k")
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"), m)
        assertEquals(null, err)
        val (or, _) = client(CloudClient.Resp(200, """{"data":[{"id":"a/b:free"},{"id":"c/d"}]}""")).listModels(ProviderKind.OPENROUTER, "k")
        assertEquals(listOf("a/b:free"), or)
    }
}

class ProvidersTest {
    @Test fun routeOrderAndDedupe() {
        val g = CloudTarget(ProviderKind.GEMINI, "gemini-2.5-flash", "k")
        val r = Providers.route(g, "gemini-2.5-flash-lite", CloudTarget(ProviderKind.GROQ, "mx", "k2"))
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "mx"), r.map { it.model })
        assertEquals(1, Providers.route(g, "gemini-2.5-flash", null).size)
        assertEquals(1, Providers.route(g, null, CloudTarget(ProviderKind.GROQ, "m", "")).size)   // backup without key skipped
        assertTrue(Providers.route(null, "x", null).isEmpty())
    }

    @Test fun picksNewestStableFlash() {
        val live = listOf("gemini-2.0-flash", "gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-3.0-flash-preview", "gemini-flash-latest", "gemini-2.5-pro")
        assertEquals("gemini-2.5-flash", Providers.pickStableGemini(live))
        assertEquals("gemini-2.5-flash-lite", Providers.pickStableGemini(live, lite = true))
        assertEquals(null, Providers.pickStableGemini(listOf("gemini-flash-latest")))
        assertTrue(Providers.isMovingAlias("gemini-flash-latest"))
        assertFalse(Providers.isMovingAlias("gemini-2.5-flash"))
    }

    @Test fun policy() {
        assertTrue(CloudPolicy.retryable(503)); assertTrue(CloudPolicy.retryable(429)); assertFalse(CloudPolicy.retryable(400))
        assertFalse(CloudPolicy.retryable(401)); assertFalse(CloudPolicy.retryable(404))
        assertEquals(1000L, CloudPolicy.backoffMs(0, 0.0)); assertEquals(3900L, CloudPolicy.backoffMs(1, 1.0))
    }

    @Test fun thinkingBudgetOnlyWhereSupported() {
        assertTrue(GeminiRequest.body("hi", "gemini-2.5-flash").contains("\"thinkingBudget\":0"))
        assertFalse(GeminiRequest.body("hi", "gemini-2.5-pro").contains("thinking"))
        assertTrue(GeminiRequest.body("hi", "gemini-flash-latest").contains("\"maxOutputTokens\":1024"))
    }

    @Test fun openAiFormat() {
        val b = OpenAiRequest.body("hi \"x\"", "llama")
        assertTrue(b.contains("\"model\":\"llama\"")); assertTrue(b.contains("hi \\\"x\\\""))
        assertEquals("yo", OpenAiRequest.replyText("""{"choices":[{"index":0,"message":{"role":"assistant","content":"yo"},"finish_reason":"stop"}]}"""))
    }
}
