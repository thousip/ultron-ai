package com.ultron.app.brain

import com.ultron.app.anim.ReplyCategory
import com.ultron.app.brain.BrainRouter.Route
import com.ultron.app.cloud.ChatTurn
import com.ultron.app.cloud.GeminiRequest
import com.ultron.app.cloud.OpenAiRequest
import com.ultron.app.core.ChatMessage
import com.ultron.app.core.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainRouterTest {
    @Test fun theReportedFailureIsRoutedToGemini() {
        // "Explain quantum computing in two simple sentences." has no offline answer (UNKNOWN).
        assertEquals(Route.CLOUD, BrainRouter.route(ReplyCategory.UNKNOWN, cloudOn = true, onlineFirst = true, online = true))
        assertEquals(Route.NEEDS_CLOUD, BrainRouter.route(ReplyCategory.UNKNOWN, cloudOn = false, onlineFirst = true, online = true))
        assertEquals(Route.OFFLINE, BrainRouter.route(ReplyCategory.UNKNOWN, cloudOn = true, onlineFirst = true, online = false))
        assertFalse(BrainRouter.needsCloudText(false).contains("smarter brain"))
    }

    @Test fun jokesGoToGeminiTimeStaysLocal() {
        assertEquals(Route.CLOUD, BrainRouter.route(ReplyCategory.JOKE, cloudOn = true, onlineFirst = true, online = true))
        assertEquals(Route.LOCAL, BrainRouter.route(ReplyCategory.INFO, cloudOn = true, onlineFirst = true, online = true))
        assertEquals(Route.LOCAL, BrainRouter.route(ReplyCategory.JOKE, cloudOn = false, onlineFirst = true, online = true))
        assertEquals(Route.LOCAL, BrainRouter.route(ReplyCategory.JOKE, cloudOn = true, onlineFirst = true, online = false))
    }

    @Test fun failureIsReportedNotHidden() {
        assertEquals("Gemini couldn't answer: no internet connection.", BrainRouter.cloudFailedText("no internet connection", null, false))
        assertTrue(BrainRouter.cloudFailedText("HTTP 503", "Why did…", false).startsWith("Gemini couldn't answer: HTTP 503. My offline reply instead: "))
    }

    @Test fun wakeWordPrefix() {
        assertEquals("what time is it?", BrainRouter.stripWake("Sonu, what time is it?"))
        assertEquals("tell me a joke", BrainRouter.stripWake("hey sonu tell me a joke"))
        assertEquals("", BrainRouter.stripWake("Sonu!"))
        assertEquals("sonar is cool", BrainRouter.stripWake("sonar is cool"))
    }

    @Test fun historyHasOnlyAiTurnsBoundedAndSafe() {
        val m = listOf(
            ChatMessage(Role.USER, "battery?", 1, false), ChatMessage(Role.ULTRON, "82%", 2, false),          // command: not context
            ChatMessage(Role.USER, "Explain quantum computing", 3, false, cloud = true),
            ChatMessage(Role.ULTRON, "Quantum computers use qubits.", 4, false, cloud = true),
            ChatMessage(Role.USER, "my otp is 123456", 5, false, cloud = true),
        )
        assertEquals(listOf(ChatTurn(true, "Explain quantum computing"), ChatTurn(false, "Quantum computers use qubits.")), BrainRouter.history(m, 0))
        assertTrue(BrainRouter.history(m, resetAt = 4).isEmpty())                                           // "new conversation"
        val long = (1..30).map { ChatMessage(if (it % 2 == 1) Role.USER else Role.ULTRON, "t$it", 10L + it, false, true) }
        val h = BrainRouter.history(long, 0, maxTurns = 10)
        assertEquals(10, h.size); assertTrue(h.first().user); assertEquals("t30", h.last().text)
        assertTrue(BrainRouter.history(long, 0, maxTurns = 10, maxChars = 6).size <= 2)
    }

    @Test fun requestsCarryTheConversation() {
        val h = listOf(ChatTurn(true, "Explain quantum computing"), ChatTurn(false, "Qubits can be 0 and 1."))
        val g = GeminiRequest.body("Explain that more simply.", "gemini-3.8-flash", history = h)
        assertTrue(g.contains("""{"role":"user","parts":[{"text":"Explain quantum computing"}]},{"role":"model","parts":[{"text":"Qubits can be 0 and 1."}]},{"role":"user","parts":[{"text":"Explain that more simply."}"""))
        val o = OpenAiRequest.body("Explain that more simply.", "llama", history = h)
        assertTrue(o.contains("""{"role":"assistant","content":"Qubits can be 0 and 1."},{"role":"user","content":"Explain that more simply."}"""))
        assertTrue(GeminiRequest.body("hi").contains(""""contents":[{"role":"user","parts":[{"text":"hi"}]}]"""))
    }
}
