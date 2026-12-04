package com.ultron.app.actions

import com.ultron.app.screen.ScreenRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenRulesTest {
    @Test fun commands() {
        assertEquals(Command.ReadScreen(), CommandRouter.parse("what's on my screen"))
        assertEquals(Command.ReadScreen(), CommandRouter.parse("స్క్రీన్ మీద ఏముంది"))
        assertEquals(Command.ReadScreen(full = true), CommandRouter.parse("read all of it"))
        assertEquals(Command.ForgetScreen, CommandRouter.parse("forget what you read"))
    }

    @Test fun privateTextIsSkippedAndBankingAppsRefused() {
        val s = ScreenRules.snapshot("com.android.chrome", "Chrome",
            listOf("Weather today", "Your OTP is 482913", "Weather today", "  Sunny,   31°C ", "x", "Card 4111 1111 1111 1111"), 0)
        assertEquals(listOf("Weather today", "Sunny, 31°C"), s.lines)
        val b = ScreenRules.snapshot("com.phonepe.app", "PhonePe", listOf("Balance ₹5,000"), 0)
        assertTrue(b.blocked); assertTrue(b.lines.isEmpty())
        assertTrue(ScreenRules.describe(b, false).contains("banking"))
    }

    @Test fun limitsAndFreshness() {
        val s = ScreenRules.snapshot("p", "App", (1..100).map { "line $it" }, 1000)
        assertEquals(ScreenRules.MAX_LINES, s.lines.size)
        assertTrue(ScreenRules.describe(s, false).contains("more lines"))
        assertTrue(ScreenRules.fresh(s, 1000 + ScreenRules.FRESH_MS))
        assertFalse(ScreenRules.fresh(s, 1001 + ScreenRules.FRESH_MS))
        assertFalse(ScreenRules.fresh(null, 0))
    }
}
