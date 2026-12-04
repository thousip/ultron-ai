package com.ultron.app.screen

import com.ultron.app.screen.AutomationRules.Item
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationRulesTest {
    private val screen = listOf(
        Item("Wi-Fi", true), Item("Wi-Fi calling", true), Item("Bluetooth", true), Item("Battery", true),
        Item("Battery and device care", false), Item("Search settings", true), Item("OTP 482913", false), Item("Pay now", true),
    )

    @Test fun picksTheBestLabel() {
        assertEquals("Wi-Fi", AutomationRules.pick("wifi", screen)?.label)
        assertEquals("Wi-Fi", AutomationRules.pick("wi-fi", screen)?.label)
        assertEquals("Battery", AutomationRules.pick("battery", screen)?.label)
        assertEquals("Search settings", AutomationRules.pick("search", screen)?.label)
        assertNull(AutomationRules.pick("camera", screen))
    }

    @Test fun scores() {
        assertEquals(100, AutomationRules.score("Battery", "battery"))
        assertEquals(60, AutomationRules.score("care", "Battery and device care"))
        assertEquals(0, AutomationRules.score("x", "Battery"))
    }

    @Test fun actionListHidesPrivateAndFinance() {
        val l = AutomationRules.actionList(screen)
        assertTrue("Wi-Fi" in l); assertTrue(l.none { it.contains("OTP") }); assertTrue(l.none { it.contains("Pay") })
        assertTrue("Battery and device care" !in l)   // not clickable
    }

    @Test fun bankingAppsBlocked() {
        assertTrue(AutomationRules.blockedApp("com.phonepe.app", "PhonePe"))
        assertTrue(!AutomationRules.blockedApp("com.android.settings", "Settings"))
    }
}
