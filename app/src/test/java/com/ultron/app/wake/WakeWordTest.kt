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

class WakeWordSensitivityTest {
    private val n = WakeWord.Sensitivity.NORMAL

    @Test fun normalAllowsOneShortNoiseBefore() {
        assertTrue(WakeWord.matches("so new", n))
        assertTrue(WakeWord.matches("[unk] so new", n))           // a breath or click before "Sonu"
        assertFalse(WakeWord.matches("[unk] [unk] so new", n))    // end of a longer sentence
        assertFalse(WakeWord.matches("so new [unk]", n))          // "Sonu ..." followed by more words: not alone
        assertFalse(WakeWord.matches("[unk]", n))
        assertFalse(WakeWord.matches("", n))
    }

    @Test fun strictIsTheOldRule() {
        val s = WakeWord.Sensitivity.STRICT
        assertTrue(WakeWord.matches("sonny", s))
        assertFalse(WakeWord.matches("[unk] sonny", s))
        assertFalse(WakeWord.matches("sunny", s))
    }

    @Test fun eagerAddsSoundAlikes() {
        val e = WakeWord.Sensitivity.EAGER
        assertTrue(WakeWord.matches("so knew", e)); assertTrue(WakeWord.matches("sunny", e))
        assertFalse(WakeWord.matches("sunny", n))
    }

    @Test fun grammarListsOnlyPhrasesAndUnknown() {
        assertEquals("[\"so new\", \"sonny\", \"[unk]\"]", WakeWord.grammar(WakeWord.Sensitivity.NORMAL))
        assertEquals(WakeWord.grammar(WakeWord.Sensitivity.STRICT), WakeWord.GRAMMAR)
    }

    @Test fun partialTextIsSeparate() {
        assertEquals("so", WakeWord.partialText("{\"partial\" : \"So\"}"))
        assertEquals("", WakeWord.text("{\"partial\" : \"so new\"}"))
        assertEquals("[unk] so new", WakeWord.text("{\"text\" : \"[unk]  so new\"}"))
    }

    @Test fun modelFileCheck() {
        assertTrue(WakeWord.missingFiles { true }.isEmpty())
        val missing = WakeWord.missingFiles { it != "graph/HCLr.fst" }
        assertEquals(listOf("graph/HCLr.fst"), missing)
        assertEquals(13, WakeWord.REQUIRED_FILES.size)
    }

}
