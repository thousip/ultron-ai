package com.ultron.app.diag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DiagLogTest {
    @Before fun reset() { DiagLog.clear(); DiagLog.clock = { 1000L } }

    @Test fun keepsOnlyTheNewestEntriesPerCategory() {
        repeat(15) { DiagLog.add(DiagLog.Cat.WAKE, "heard $it") }
        val e = DiagLog.entries(DiagLog.Cat.WAKE)
        assertEquals(10, e.size)
        assertEquals("heard 14", e.first().text)   // newest first
        assertEquals("heard 5", e.last().text)
        assertTrue(DiagLog.entries(DiagLog.Cat.CLOUD).isEmpty())
    }

    @Test fun redactsKeysTokensAndNumbers() {
        val r = DiagLog.redact("key AIzaSyA1234567890abcdefgh sk-abcdefghijklmnop gsk_ABCDEFGHIJKL ghp_abcdefghijkl Bearer xyz.123")
        assertFalse(r.contains("AIza")); assertFalse(r.contains("sk-a")); assertFalse(r.contains("gsk_")); assertFalse(r.contains("ghp_")); assertFalse(r.contains("xyz"))
        assertEquals("otp [number] call [number] mail [email]", DiagLog.redact("otp 482913 call +91 98765 43210 mail a.b@c.com"))
    }

    @Test fun wordsThatContainKeyPrefixesStay() {
        assertEquals("task-scheduler-failed in desk-management-app", DiagLog.redact("task-scheduler-failed in desk-management-app"))
    }

    @Test fun keepsHttpCodesAndShortNumbers() {
        assertEquals("HTTP 503 after 2 tries, 1.5 s", DiagLog.redact("HTTP 503 after 2 tries, 1.5 s"))
    }

    @Test fun addRedactsAndTruncates() {
        DiagLog.add(DiagLog.Cat.CLOUD, "key AIzaSyA1234567890abcdefgh " + "x".repeat(500))
        val t = DiagLog.entries(DiagLog.Cat.CLOUD).single().text
        assertFalse(t.contains("AIza")); assertTrue(t.length <= 240)
    }

    @Test fun versionChanges() {
        val v = DiagLog.version
        DiagLog.add(DiagLog.Cat.SYSTEM, "x")
        assertTrue(DiagLog.version > v)
    }
}
