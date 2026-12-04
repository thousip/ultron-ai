package com.ultron.app.actions

import com.ultron.app.panels.NotifItem
import com.ultron.app.panels.PanelRules
import com.ultron.app.panels.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelRulesTest {
    private fun n(pkg: String, app: String, title: String, text: String, key: String = pkg + title, time: Long = 1) = NotifItem(key, pkg, app, title, text, time)

    @Test fun privateNotificationsAreHidden() {
        assertEquals(PanelRules.HIDDEN, PanelRules.sanitize(n("com.phonepe.app", "PhonePe", "Paid ₹500", "to Ravi"))!!.text)
        assertEquals(PanelRules.HIDDEN, PanelRules.sanitize(n("com.google.android.apps.messaging", "Messages", "AX-HDFC", "Your OTP is 482913"))!!.text)
        assertEquals(PanelRules.HIDDEN, PanelRules.sanitize(n("com.example.mybank", "My Bank", "Balance", "Rs 10,000"))!!.text)
        assertEquals("See you at 6", PanelRules.sanitize(n("com.whatsapp", "WhatsApp", "Ravi", "See you at 6"))!!.text)
        assertNull(PanelRules.sanitize(n("x", "X", "", "")))
    }

    @Test fun mergeKeepsNewestUniqueAndLimited() {
        var list = emptyList<NotifItem>()
        repeat(40) { list = PanelRules.merge(list, n("p", "P", "t$it", "x", key = "k$it", time = it.toLong())) }
        assertEquals(PanelRules.MAX_NOTIFS, list.size)
        assertEquals("k39", list.first().key)
        list = PanelRules.merge(list, n("p", "P", "updated", "x", key = "k39", time = 100))
        assertEquals(1, list.count { it.key == "k39" })
    }

    @Test fun recentAppsExcludeSelfAndUnused() {
        val usage = listOf(Triple("com.ultron.app", 9L, 5L), Triple("com.whatsapp", 8L, 5L), Triple("com.android.systemui", 7L, 5L),
            Triple("com.google.android.youtube", 6L, 5L), Triple("com.never.used", 10L, 0L))
        assertEquals(listOf("com.whatsapp", "com.google.android.youtube"), PanelRules.recentApps(usage, setOf("com.ultron.app")))
    }

    @Test fun timersCountDownAndExpire() {
        val t = TaskItem(1, "timer", "Timer", 0, endsAt = 90_000)
        assertEquals("1:30", PanelRules.remaining(90_000, 0))
        assertEquals("1:00:00", PanelRules.remaining(3_600_000, 0))
        assertTrue(PanelRules.taskLine(t, 30_000).contains("1:00 left"))
        assertEquals(1, PanelRules.active(listOf(t), 89_000).size)
        assertEquals(0, PanelRules.active(listOf(t), 90_001).size)
        val alarm = TaskItem(2, "alarm", "Alarm 6:30 AM", 0, verified = true)
        assertTrue(PanelRules.taskLine(alarm, 0).endsWith("✓"))
        assertEquals(0, PanelRules.active(listOf(alarm), 25 * 3600_000L).size)
    }
}
