package com.ultron.app.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordTest {
    @Test fun wakesOnlyOnTheWholeWord() {
        assertTrue(WakeWord.isWake("{\n  \"text\" : \"so new\"\n}"))
        assertTrue(WakeWord.isWake("{\"text\":\"sonny\"}"))
        assertFalse(WakeWord.isWake("{\"text\" : \"[unk] so new\"}"))   // inside a sentence: ignored
        assertFalse(WakeWord.isWake("{\"text\" : \"\"}"))
        assertFalse(WakeWord.isWake("{\"text\" : \"[unk]\"}"))
        assertFalse(WakeWord.isWake(null))
        assertFalse(WakeWord.isWake("{\"partial\" : \"so new\"}"))      // partial results never wake
    }

    @Test fun grammarIsTiny() {
        assertEquals(3, Regex("\"[^\"]+\"").findAll(WakeWord.GRAMMAR).count())
    }

    @Test fun zipEntriesCannotEscape() {
        assertEquals("am/final.mdl", WakeWord.safeEntry("vosk-model-small-en-in-0.4/am/final.mdl"))
        assertNull(WakeWord.safeEntry("vosk/../../evil.so"))
        assertNull(WakeWord.safeEntry("/abs/path"))
        assertNull(WakeWord.safeEntry("toplevel-only"))
    }

    @Test fun batteryCare() {
        assertTrue(WakeWord.shouldPause(screenOn = false, screenOnly = true, batteryPct = 80, charging = false))
        assertFalse(WakeWord.shouldPause(screenOn = false, screenOnly = false, batteryPct = 80, charging = false))
        assertTrue(WakeWord.shouldPause(screenOn = true, screenOnly = true, batteryPct = 10, charging = false))
        assertFalse(WakeWord.shouldPause(screenOn = true, screenOnly = true, batteryPct = 10, charging = true))
        assertFalse(WakeWord.shouldPause(screenOn = true, screenOnly = true, batteryPct = 50, charging = false))
    }
}
