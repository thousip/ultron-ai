package com.ultron.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechErrorsTest {
    @Test fun everyAndroidCodeHasClearText() {
        for (code in 1..15) {
            val t = SpeechErrors.describe(code, "English", online = false)
            assertFalse("code $code", t.contains("(code"))
            assertTrue(SpeechErrors.name(code) != "UNKNOWN")
        }
        assertEquals("Speech recognition error (code 99).", SpeechErrors.describe(99, "English", false))
    }

    @Test fun messagesNameTheLanguageAndMode() {
        assertTrue(SpeechErrors.describe(SpeechErrors.LANGUAGE_UNAVAILABLE, "Telugu", false).contains("Telugu"))
        assertTrue(SpeechErrors.describe(SpeechErrors.LANGUAGE_NOT_SUPPORTED, "Telugu", false).contains("online recognition"))
        assertFalse(SpeechErrors.describe(SpeechErrors.LANGUAGE_NOT_SUPPORTED, "Telugu", true).contains("allow online"))
        assertTrue(SpeechErrors.describe(SpeechErrors.NETWORK, "English", true).contains("internet"))
    }

    @Test fun onlyTransientErrorsRetry() {
        assertTrue(SpeechErrors.retryable(SpeechErrors.RECOGNIZER_BUSY))
        assertFalse(SpeechErrors.retryable(SpeechErrors.NO_MATCH))
        assertFalse(SpeechErrors.retryable(SpeechErrors.INSUFFICIENT_PERMISSIONS))
    }
}
