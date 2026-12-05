package com.ultron.app.brain

import com.ultron.app.actions.CommandRouter
import com.ultron.app.anim.ReplyCategory
import com.ultron.app.brain.BrainRouter.Route
import com.ultron.app.cloud.ChatTurn
import com.ultron.app.cloud.CloudClient
import com.ultron.app.cloud.CloudTarget
import com.ultron.app.cloud.ProviderKind
import com.ultron.app.core.DeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The whole decision path for a chat message, as UltronViewModel.handleUserText runs it:
 * CommandRouter (phone command?) → CompanionBrain (real offline answer?) → BrainRouter (who answers).
 * Regression tests for the reported failure "Explain quantum computing…" → "My smarter brain arrives later".
 */
class BrainPipelineTest {
    private val device = DeviceInfo(batteryPercent = 76, charging = false, installedApps = 40, time = "10:00")

    /** Where a message ends up with Cloud AI ON, online, "online first" (the defaults once a key is saved). */
    private fun routeOf(text: String, cloudOn: Boolean = true, online: Boolean = true): Any {
        val t = BrainRouter.stripWake(text)
        CommandRouter.parse(t)?.let { return it }
        return BrainRouter.route(CompanionBrain.reply(t, device, false).category, cloudOn, onlineFirst = true, online = online)
    }

    @Test fun theReportedQuestionReachesGemini() {
        assertEquals(Route.CLOUD, routeOf("Explain quantum computing in two simple sentences."))
        assertEquals(Route.CLOUD, routeOf("Sonu, explain quantum computing."))
        assertEquals(Route.CLOUD, routeOf("Explain that more simply."))
    }

    @Test fun jokesAreAskedFromTheAi() {
        assertEquals(Route.CLOUD, routeOf("Tell me a funny joke."))
        assertEquals(Route.CLOUD, routeOf("Sonu, tell me a joke."))
    }

    @Test fun timeStaysOfflineEvenWithCloudOn() {
        assertEquals(Route.LOCAL, routeOf("What time is it?"))
        assertEquals(Route.LOCAL, routeOf("Sonu, what time is it?"))
        assertEquals(Route.LOCAL, routeOf("What time is it?", cloudOn = false, online = false))
    }

    @Test fun keywordsInsideRealQuestionsDontTriggerCannedReplies() {
        // Before: "time" → the clock, "help" → the abilities list, "charge" → battery, "call" → "can't do that yet".
        for (q in listOf(
            "Explain time dilation in simple words for a student",
            "help me write a short poem about the monsoon rain",
            "what is electric charge and why does it matter in physics",
            "how do I call a function in kotlin with named arguments",
            "hi, can you explain how vaccines train the immune system",
        )) assertEquals(q, ReplyCategory.UNKNOWN, CompanionBrain.reply(q, device, false).category)
    }

    @Test fun withoutCloudTheAnswerIsHonestNotCanned() {
        assertEquals(Route.NEEDS_CLOUD, routeOf("Explain quantum computing in two simple sentences.", cloudOn = false))
        assertEquals(Route.OFFLINE, routeOf("Explain quantum computing in two simple sentences.", online = false))
        for (te in listOf(false, true)) for (s in listOf(BrainRouter.needsCloudText(te), BrainRouter.offlineText(te))) {
            assertFalse(s.contains("smarter brain")); assertFalse(s.contains("joke"))
        }
        assertFalse(CompanionBrain.reply("purple elephants dancing", device, false).text.contains("smarter brain"))
    }

    @Test fun phoneCommandsNeverGoToTheAi() {
        for (c in listOf("Open YouTube", "Sonu, go back", "turn on the flashlight", "increase volume", "open wifi settings", "stop speaking"))
            assertTrue(c, routeOf(c) is com.ultron.app.actions.Command)
    }

    @Test fun wakeWordOnlyIsNotAQuestion() {
        assertEquals("", BrainRouter.stripWake("Sonu"))
        assertEquals("", BrainRouter.stripWake("hey Sonu!"))
        assertNull(CommandRouter.parse(BrainRouter.stripWake("Sonu")))
    }

    @Test fun privateQuestionsExplainWhyTheyWerentSent() {
        assertEquals("I didn't send that to Gemini because it contains a phone number. Ask again without the private details.",
            BrainRouter.notSentText("contains a phone number", false))
    }

    @Test fun failedTurnIsLeftOutOfContext() {
        val m = listOf(
            com.ultron.app.core.ChatMessage(com.ultron.app.core.Role.USER, "q1", 1, false, cloud = true),   // its answer failed
            com.ultron.app.core.ChatMessage(com.ultron.app.core.Role.ULTRON, "Gemini couldn't answer: HTTP 503.", 2, false),
            com.ultron.app.core.ChatMessage(com.ultron.app.core.Role.USER, "q2", 3, false, cloud = true),
            com.ultron.app.core.ChatMessage(com.ultron.app.core.Role.ULTRON, "a2", 4, false, cloud = true),
        )
        assertEquals(listOf(ChatTurn(true, "q2"), ChatTurn(false, "a2")), BrainRouter.history(m, 0))
    }

    @Test fun contextIsActuallySentToGemini() {
        var sent = ""
        val c = CloudClient(http = object : CloudClient.Http {
            override fun request(method: String, url: String, headers: Map<String, String>, body: String?, connectMs: Int, readMs: Int): CloudClient.Resp {
                sent = body.orEmpty()
                return CloudClient.Resp(200, """{"candidates":[{"content":{"parts":[{"text":"Simpler: qubits."}]},"finishReason":"STOP"}]}""")
            }
        }, sleep = {}, now = { 0L }, rnd = { 0.0 })
        val r = c.ask("Explain that more simply.", listOf(CloudTarget(ProviderKind.GEMINI, "gemini-flash-latest", "SECRET-KEY-123")),
            history = listOf(ChatTurn(true, "Explain quantum computing"), ChatTurn(false, "Qubits can be 0 and 1 at once.")))
        assertEquals(CloudClient.Result.Ok("Simpler: qubits.", "Google Gemini · gemini-flash-latest"), r)
        assertTrue(sent.contains("Qubits can be 0 and 1 at once."))
        assertFalse(sent.contains("SECRET-KEY-123"))
    }
}
