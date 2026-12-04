package com.ultron.app.features

import com.ultron.app.panels.NotifItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class NotifRulesTest {
    private val now = 10_000_000L
    private val wa = NotifItem("1", "com.whatsapp", "WhatsApp", "Ravi", "Where are you?", now - 60_000)
    private val promo = NotifItem("2", "com.shop", "ShopApp", "Big SALE", "50% off today only", now - 30_000)
    private val call = NotifItem("3", "com.google.android.dialer", "Phone", "Missed call", "Amma", now - 600_000)
    private val news = NotifItem("4", "com.news", "News", "Headline", "Something happened", now - 120_000)

    @Test fun ranksCallsAndMessagesAbovePromotions() {
        val r = NotifRules.ranked(listOf(promo, news, wa, call), now)
        assertEquals(listOf("3", "1", "4", "2"), r.map { it.key })
    }

    @Test fun summaries() {
        val s = NotifRules.summary(listOf(promo, wa, call), now, importantOnly = false, te = false)
        assertTrue(s.startsWith("3 notifications"))
        assertTrue(s.indexOf("Phone") < s.indexOf("WhatsApp"))
        assertEquals("Nothing important right now.", NotifRules.summary(listOf(promo), now, true, false))
        assertTrue(NotifRules.messages(listOf(wa, promo), null, false).contains("Ravi (WhatsApp): Where are you?"))
        assertTrue(NotifRules.messages(listOf(wa), "amma", false).startsWith("No messages from amma"))
    }

    @Test fun hiddenApps() {
        assertEquals(listOf(wa), NotifRules.visible(listOf(wa, promo), setOf("shopapp")))
    }

    @Test fun replies() {
        assertEquals("I'm on my way.", NotifRules.suggestReplies("Where are you?", false).first())
        assertEquals(3, NotifRules.suggestReplies("ok", false).size)
        assertEquals(wa, NotifRules.latestMessage(listOf(wa, news), "ravi"))
        assertNull(NotifRules.latestMessage(listOf(news), null))
    }
}

class SecretaryRulesTest {
    private val now = LocalDateTime.of(2026, 12, 4, 14, 0)

    @Test fun resolvesTimes() {
        assertEquals(LocalDateTime.of(2026, 12, 4, 14, 10), SecretaryRules.resolve(10, null, 0, 0, now))
        assertEquals(LocalDateTime.of(2026, 12, 4, 17, 0), SecretaryRules.resolve(null, 17, 0, 0, now))
        assertEquals(LocalDateTime.of(2026, 12, 5, 9, 0), SecretaryRules.resolve(null, 9, 0, 0, now))     // 9 am already passed → tomorrow
        assertEquals(LocalDateTime.of(2026, 12, 5, 17, 30), SecretaryRules.resolve(null, 17, 30, 1, now))
        assertNull(SecretaryRules.resolve(0, null, 0, 0, now))
        assertNull(SecretaryRules.resolve(null, 25, 0, 0, now))
    }

    @Test fun whenText() {
        assertEquals("today at 5:00 PM", SecretaryRules.whenText(LocalDateTime.of(2026, 12, 4, 17, 0), now))
        assertEquals("tomorrow at 9:00 AM", SecretaryRules.whenText(LocalDateTime.of(2026, 12, 5, 9, 0), now))
    }

    @Test fun plan() {
        val p = SecretaryRules.plan(listOf("medicine" to LocalDateTime.of(2026, 12, 4, 17, 0), "old" to LocalDateTime.of(2026, 12, 4, 9, 0)),
            listOf("book tickets"), "7:00 AM", now, false)
        assertEquals("Reminders today: medicine at 5:00 PM. On your to-do list: book tickets. Next alarm: 7:00 AM.", p)
        assertTrue(SecretaryRules.plan(emptyList(), emptyList(), null, now, false).startsWith("Nothing planned"))
    }
}
