package com.ultron.app.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandRouterTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun openApps() {
        assertEquals(Command.OpenApp("youtube"), p("Open YouTube"))
        assertEquals(Command.OpenApp("whatsapp"), p("ultron, please launch WhatsApp"))
        assertEquals(Command.OpenApp("camera"), p("open the camera app"))
        assertEquals(Command.OpenApp("యూట్యూబ్"), p("యూట్యూబ్ ఓపెన్ చేయి"))
        assertEquals(Command.OpenApp("youtube"), p("youtube open cheyyi"))
    }

    @Test fun torch() {
        assertEquals(Command.Torch(true), p("turn on the torch"))
        assertEquals(Command.Torch(false), p("flashlight off"))
        assertEquals(Command.Torch(true), p("టార్చ్ ఆన్ చేయి"))
        assertEquals(Command.Torch(false), p("లైట్ ఆఫ్"))
        assertNull(p("the light outside is nice"))
    }

    @Test fun volume() {
        assertEquals(Command.Volume(VolumeOp.UP), p("volume up"))
        assertEquals(Command.Volume(VolumeOp.DOWN), p("make it quieter"))
        assertEquals(Command.Volume(VolumeOp.SET, 40), p("set volume to 40 percent"))
        assertEquals(Command.Volume(VolumeOp.MUTE), p("mute the sound"))
        assertEquals(Command.Volume(VolumeOp.UP), p("వాల్యూమ్ పెంచు"))
        assertNull(p("that sounds great"))
    }

    @Test fun timers() {
        assertEquals(Command.Timer(300), p("set a timer for 5 minutes"))
        assertEquals(Command.Timer(90), p("timer 1 minute 30 seconds"))
        assertEquals(Command.Timer(5400), p("set a timer for one hour 30 minutes"))
        assertEquals(Command.Timer(1800), p("timer for half an hour"))
        assertEquals(Command.Timer(600), p("10 నిమిషాల టైమర్ పెట్టు"))
    }

    @Test fun alarms() {
        assertEquals(Command.Alarm(6, 30, null), p("set an alarm for 6:30 am"))
        assertEquals(Command.Alarm(19, 0, null), p("alarm at 7 pm"))
        assertEquals(Command.Alarm(7, 15, null), p("wake me up at 7.15"))
        assertEquals(Command.Alarm(6, 0, null), p("ఉదయం 6 గంటలకు అలారం పెట్టు"))
        assertEquals(Command.Alarm(21, 0, null), p("రాత్రి 9 కి అలారం"))
        assertEquals(Command.Alarm(0, 0, null), p("alarm at 12 am"))
    }

    @Test fun settingsPages() {
        assertEquals(Command.OpenSettings(SettingsPage.WIFI), p("turn on wifi"))
        assertEquals(Command.OpenSettings(SettingsPage.BLUETOOTH), p("open bluetooth settings"))
        assertEquals(Command.OpenSettings(SettingsPage.MAIN), p("open settings"))
        assertEquals(Command.OpenSettings(SettingsPage.WIFI), p("వైఫై ఆన్ చేయి"))
    }

    @Test fun statusSearchCalendarClipboard() {
        assertEquals(Command.Status(StatusKind.STORAGE), p("how much storage is left"))
        assertEquals(Command.Status(StatusKind.ANDROID), p("which android version is this"))
        assertEquals(Command.Search("weather in hyderabad"), p("search for weather in hyderabad"))
        assertEquals(Command.Search("biryani recipe"), p("biryani recipe వెతుకు"))
        assertEquals(Command.CalendarOpen, p("open my calendar"))
        assertEquals(Command.CalendarAdd("Team meeting"), p("add team meeting to my calendar"))
        assertEquals(Command.CopyLastReply, p("copy that"))
        assertEquals(Command.ReadClipboard, p("what's in my clipboard"))
        assertEquals(Command.ShareLastReply, p("share your answer"))
    }

    @Test fun callsAndMessagesAreParsed() {
        assertEquals(Command.Call("amma"), p("call amma"))
        assertEquals(Command.Call("అమ్మ"), p("అమ్మ కి కాల్ చేయి"))
        assertEquals(Command.Message("ravi", "i will be late"), p("send a message to ravi saying i will be late"))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(p("call amma")!!))
    }

    @Test fun financeAndSecretsAreBlocked() {
        // Since 2026-12-05 opening a banking app you name is allowed ("open phonepe"); money actions and secrets are not.
        listOf("open phonepe", "open google pay").forEach { assertEquals(SafetyGate.Level.SAFE, SafetyGate.level(p(it)!!)) }
        listOf("pay 500 to ravi", "send money to amma", "read my otp", "what is my password", "open phonepe and pay 500 to ravi", "my upi pin").forEach {
            val c = p(it)
            assertTrue("$it -> $c", c is Command.Blocked || (c != null && SafetyGate.level(c) == SafetyGate.Level.BLOCKED))
        }
        assertTrue(SafetyGate.isFinancePackage("com.phonepe.app"))
        assertTrue(SafetyGate.isFinancePackage("com.example.mybank"))
        assertTrue(SafetyGate.isSensitiveText("Your OTP is 482913"))
        assertTrue(SafetyGate.isSensitiveText("Use code 4829 to verify"))
        assertTrue(SafetyGate.isSensitiveText("4111 1111 1111 1111"))
    }

    @Test fun normalChatIsNotACommand() {
        listOf("hello", "how are you", "tell me a joke", "i am sad", "what time is it", "thank you", "i'm open to ideas", "bye")
            .forEach { assertNull(it, p(it)) }
    }
}
