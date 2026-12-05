package com.ultron.app.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMatcherConfirmTest {
    private val apps = listOf(
        "YouTube" to "com.google.android.youtube", "YouTube Music" to "com.google.android.apps.youtube.music",
        "WhatsApp" to "com.whatsapp", "Camera" to "com.oplus.camera", "Chrome" to "com.android.chrome",
        "Calculator" to "com.coloros.calculator", "PhonePe" to "com.phonepe.app",
    )

    @Test fun findsApps() {
        assertEquals("com.google.android.youtube", AppMatcher.best("youtube", apps)?.second)
        assertEquals("com.google.android.apps.youtube.music", AppMatcher.best("youtube music", apps)?.second)
        assertEquals("com.whatsapp", AppMatcher.best("whats app", apps)?.second)
        assertEquals("com.whatsapp", AppMatcher.best("watsapp", apps)?.second)          // speech/typo
        assertEquals("com.whatsapp", AppMatcher.best("వాట్సాప్", apps)?.second)          // Telugu name
        assertEquals("com.oplus.camera", AppMatcher.best("cam", apps)?.second)
        assertNull(AppMatcher.best("instagram", apps))
    }

    @Test fun paymentAppsAreBlockedEvenIfFound() {
        val (label, pkg) = AppMatcher.best("phone pe", apps)!!
        assertTrue(SafetyGate.isFinancePackage(pkg) || SafetyGate.isFinanceName(label))
    }

    @Test fun yesAndNo() {
        listOf("yes", "Yes!", "okay", "sure, do it", "అవును", "సరే").forEach { assertTrue(it, Confirm.isYes(it)) }
        listOf("no", "cancel", "don't", "వద్దు", "no, stop").forEach { assertTrue(it, Confirm.isNo(it)); assertFalse(it, Confirm.isYes(it)) }
        assertFalse(Confirm.isYes("tell me a joke"))
    }

    @Test fun confirmationTextIsClear() {
        val t = { h: Int, m: Int -> "%d:%02d".format(h, m) }
        val (title, detail) = Confirm.describe(Command.Call("amma"), Contact("Amma", "+911234567890"), false, t)
        assertEquals("Call Amma", title)
        assertTrue(detail.contains("only because you say yes") && detail.contains("+911234567890"))
        val (mt, md) = Confirm.describe(Command.Message("ravi", "late"), Contact("Ravi", "999"), false, t)
        assertTrue(mt.contains("Ravi") && md.contains("YOU press Send") && md.contains("\"late\""))
        assertEquals("Set an alarm for 6:30", Confirm.describe(Command.Alarm(6, 30), null, false, t).first)
    }
}
