package com.ultron.app.notify

import com.ultron.app.notify.AnnounceRules.Kind
import com.ultron.app.notify.AnnounceRules.Settings
import com.ultron.app.panels.NotifItem
import com.ultron.app.panels.PanelRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What SONU says when a notification arrives, duplicates, quiet hours, privacy. */
class AnnounceRulesTest {
    private val now = 1_000_000_000L
    private fun n(pkg: String, app: String, title: String, text: String, key: String = "k$title") = NotifItem(key, pkg, app, title, text, now)
    private val wa = n("com.whatsapp", "WhatsApp", "Ravi", "Are you coming?")
    private val insta = n("com.instagram.android", "Instagram", "priya_23", "liked your photo")
    private val otp = PanelRules.sanitize(n("com.google.android.apps.messaging", "Messages", "VM-HDFCBK", "Your OTP is 482913"))!!
    private val missed = n("com.google.android.dialer", "Phone", "Missed call", "Amma")
    private val reminder = n("com.google.android.calendar", "Calendar", "Team meeting", "at 5 pm")

    @Test fun kinds() {
        assertEquals(Kind.MESSAGE, AnnounceRules.kind(wa))
        assertEquals(Kind.CALL, AnnounceRules.kind(missed))
        assertEquals(Kind.REMINDER, AnnounceRules.kind(reminder))
        assertEquals(Kind.MESSAGE, AnnounceRules.kind(insta))
        assertEquals(Kind.OTHER, AnnounceRules.kind(n("com.flipkart.android", "Flipkart", "Order shipped", "Your order is on the way")))
    }

    @Test fun announcementTexts() {
        val s = Settings()
        assertEquals("You received a WhatsApp message from Ravi. Say \"read it\" to hear it.", AnnounceRules.text(wa, s, false))
        assertEquals("Missed call from Amma.", AnnounceRules.text(missed, s, false))
        assertEquals("You received a Flipkart notification: Order shipped.", AnnounceRules.text(n("com.flipkart.android", "Flipkart", "Order shipped", "x"), s, false))
        assertTrue(AnnounceRules.text(wa, s, true).contains("Ravi"))
        // Sender name off: no name. Preview on: the text is read.
        assertEquals("You received a WhatsApp message. Say \"read it\" to hear it.", AnnounceRules.text(wa, s.copy(sender = false), false))
        assertEquals("You received a WhatsApp message from Ravi: Are you coming?", AnnounceRules.text(wa, s.copy(preview = true), false))
        // Never starts with the wake word.
        assertFalse(AnnounceRules.text(n("com.whatsapp", "WhatsApp", "Sonu", "hi"), s, false).startsWith("Sonu"))
    }

    @Test fun articles() {
        assertEquals("You received an Instagram message from priya_23. Say \"read it\" to hear it.", AnnounceRules.text(insta, Settings(), false))
    }

    @Test fun privacyCodesAndBanksAreNeverRead() {
        val s = Settings(preview = true)
        assertEquals("You received a private notification from Messages.", AnnounceRules.text(otp, s, false))
        assertFalse(AnnounceRules.text(otp, s, false).contains("482913"))
        assertFalse(AnnounceRules.readOut(otp, false).contains("482913"))
        assertTrue(AnnounceRules.readOut(otp, false).contains("private"))
    }

    @Test fun readOut() {
        assertEquals("Ravi on WhatsApp says: Are you coming?", AnnounceRules.readOut(wa, false))
        assertTrue(AnnounceRules.readOut(null, false).startsWith("There's no"))
    }

    @Test fun duplicatesAreAnnouncedOnce() {
        val recent = mapOf(AnnounceRules.fingerprint(wa) to now - 5_000)
        assertFalse(AnnounceRules.shouldAnnounce(wa.copy(text = "2 new messages"), Settings(), 12, now, recent))
        assertTrue("after the window", AnnounceRules.shouldAnnounce(wa, Settings(), 12, now + 120_000, recent))
        assertTrue("another sender", AnnounceRules.shouldAnnounce(wa.copy(title = "Amma"), Settings(), 12, now, recent))
    }

    @Test fun settingsQuietHoursImportantOnly() {
        assertFalse(AnnounceRules.shouldAnnounce(wa, Settings(on = false), 12, now, emptyMap()))
        val quiet = Settings(quiet = true, quietFrom = 22, quietTo = 7)
        assertFalse(AnnounceRules.shouldAnnounce(wa, quiet, 23, now, emptyMap()))
        assertFalse(AnnounceRules.shouldAnnounce(wa, quiet, 3, now, emptyMap()))
        assertTrue(AnnounceRules.shouldAnnounce(wa, quiet, 12, now, emptyMap()))
        val promo = n("com.shop", "Shop", "Big sale", "50% off today only")
        assertFalse(AnnounceRules.shouldAnnounce(promo, Settings(importantOnly = true), 12, now, emptyMap()))
        assertTrue(AnnounceRules.shouldAnnounce(wa, Settings(importantOnly = true), 12, now, emptyMap()))
        assertFalse("empty", AnnounceRules.shouldAnnounce(n("a", "A", "", ""), Settings(), 12, now, emptyMap()))
    }

    @Test fun missedCaller() {
        assertEquals("Amma", AnnounceRules.caller(missed))
        assertEquals("Ravi", AnnounceRules.caller(n("com.oplus.dialer", "Phone", "Ravi", "Missed call")))
        assertEquals("+91 98765 43210", AnnounceRules.caller(n("com.android.dialer", "Phone", "Missed call", "+91 98765 43210")))
        assertNull(AnnounceRules.caller(n("com.android.dialer", "Phone", "2 missed calls", "")))
    }
}
