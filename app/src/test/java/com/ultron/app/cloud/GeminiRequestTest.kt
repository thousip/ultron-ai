package com.ultron.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiRequestTest {
    @Test fun privateTextIsNeverSent() {
        listOf(
            "my otp is 482913", "what is my password", "card 4111 1111 1111 1111", "pay 500 to ravi",
            "call 9876543210 for me", "email me at someone@example.com", "",
        ).forEach { assertNotNull(it, GeminiRequest.refuseReason(it)) }
        assertNotNull(GeminiRequest.refuseReason("a".repeat(GeminiRequest.MAX_CHARS + 1)))
        listOf("why is the sky blue", "explain black holes simply", "ఆకాశం ఎందుకు నీలం").forEach { assertNull(it, GeminiRequest.refuseReason(it)) }
    }

    @Test fun bodyContainsOnlyTheCurrentMessage() {
        val b = GeminiRequest.body("He said \"hi\"\nthen left \\ ok")
        assertTrue(b.contains("He said \\\"hi\\\"\\nthen left \\\\ ok"))
        assertEquals(1, Regex("\"role\":\"user\"").findAll(b).count())   // exactly one message, no history
        assertFalse(b.contains("model\""))
    }

    @Test fun endpointAndModelValidation() {
        assertTrue(GeminiRequest.endpoint("gemini-2.5-flash").endsWith("/models/gemini-2.5-flash:generateContent"))
        assertTrue(GeminiRequest.endpoint("../../evil?x=").contains(GeminiRequest.DEFAULT_MODEL))
        assertFalse(GeminiRequest.validModel("a b"))
    }

    @Test fun parsesReplies() {
        val ok = """{"candidates":[{"content":{"parts":[{"text":"Hello \"friend\"\n"},{"text":"హాయి!"}],"role":"model"},"finishReason":"STOP"}],"usageMetadata":{"text":"x"}}"""
        assertEquals("Hello \"friend\"\nహాయి!", GeminiRequest.replyText(ok))
        assertNull(GeminiRequest.replyText("""{"candidates":[{"finishReason":"SAFETY"}]}"""))
        assertEquals("API key not valid.", GeminiRequest.errorText("""{"error":{"code":400,"message":"API key not valid.","status":"INVALID_ARGUMENT"}}"""))
        assertEquals("Use bold here", GeminiRequest.clean("**Use** bold here"))
    }
}
