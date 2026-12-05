package com.ultron.app.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CallMessageTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun messagesAndWhatsapp() {
        assertEquals(Command.Message("ravi", "i'm on my way", true), p("message ravi on whatsapp saying i'm on my way"))
        assertEquals(Command.Message("amma", "reached home", true), p("whatsapp amma saying reached home"))
        assertEquals(Command.Message("రవి", "నేను లేట్ అవుతాను", false), p("రవికి నేను లేట్ అవుతాను అని మెసేజ్ పంపు"))
        assertEquals(Command.Message("రవి", "నేను వస్తున్నా", true), p("వాట్సాప్‌లో రవికి నేను వస్తున్నా అని మెసేజ్ పంపు"))
        assertEquals(Command.OpenApp("whatsapp"), p("open whatsapp"))
    }

    @Test fun everyCallAndMessageNeedsConfirmation() {
        listOf("call amma", "dial 9876543210", "message ravi saying hi", "whatsapp ravi saying hi").forEach {
            assertEquals(it, SafetyGate.Level.CONFIRM, SafetyGate.level(p(it)!!))
        }
    }

    @Test fun otpsAreNeverForwarded() {
        val c = p("message ravi saying my otp is 482913")
        assertTrue("$c", c is Command.Blocked || SafetyGate.isSensitiveText((c as Command.Message).text))
    }

    @Test fun contactPicking() {
        val found = listOf(
            Contact("Ravi Kumar", "+91 98765 43210"), Contact("Ravi", "98765-43210"), Contact("Ravi Teja", "9000000001"),
            Contact("Kiravi", "9000000002"), Contact("Ravi Office", "040 2345 6789"),
        )
        val picked = ContactRules.pick("ravi", found)
        assertEquals("Ravi", picked.first().name)               // exact name first
        assertEquals(3, picked.size)                             // max 3 choices
        assertEquals(picked.size, picked.map { ContactRules.key(it.number) }.distinct().size) // one per number
        assertEquals("919876543210", ContactRules.whatsappNumber("98765 43210"))
        assertEquals("919876543210", ContactRules.whatsappNumber("+91 98765 43210"))
        assertEquals("919876543210", ContactRules.whatsappNumber("098765 43210"))
    }

    /** ULTRON must never be able to call or send by itself: these permissions must not be in the manifest. */
    @Test fun manifestHasNoSilentCallOrSendPermissions() {
        val f = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }
        val m = f.readText()
        // CALL_PHONE is allowed since the SONU mission (2026-12-05): a call is placed only after your on-screen/voice "yes".
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.Call("amma")))
        listOf("SEND_SMS", "READ_SMS", "RECEIVE_SMS", "ANSWER_PHONE_CALLS", "WRITE_CONTACTS", "MANAGE_EXTERNAL_STORAGE")
            .forEach { assertFalse("$it must not be requested", m.contains("android.permission.$it\"")) }
    }
}
