package com.ultron.app.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phone-control phrases from the device test plan parse to structured commands (offline, no AI). */
class PhoneControlPhrasesTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun navigation() {
        assertEquals(Command.Nav(NavOp.BACK), p("Go back."))
        assertEquals(Command.Nav(NavOp.BACK), p("Sonu, go back"))
        assertEquals(Command.Nav(NavOp.HOME), p("go home"))
        assertEquals(Command.Nav(NavOp.RECENTS), p("open recent apps"))
        assertEquals(Command.Nav(NavOp.NOTIFICATIONS), p("open notifications"))
        assertEquals(Command.Nav(NavOp.QUICK_SETTINGS), p("open quick settings"))
    }

    @Test fun mediaKeys() {
        assertEquals(Command.Media(MediaOp.PAUSE), p("pause the music"))
        assertEquals(Command.Media(MediaOp.PAUSE), p("stop the music"))
        assertEquals(Command.Media(MediaOp.PLAY), p("play"))
        assertEquals(Command.Media(MediaOp.PLAY), p("resume the song"))
        assertEquals(Command.Media(MediaOp.NEXT), p("next song"))
        assertEquals(Command.Media(MediaOp.NEXT), p("skip"))
        assertEquals(Command.Media(MediaOp.PREVIOUS), p("previous track"))
        // Not media keys:
        assertNotEquals(Command.Media(MediaOp.PLAY), p("play a game with me"))
    }

    @Test fun directions() {
        assertEquals(Command.Navigate("charminar"), p("Navigate to Charminar"))
        assertEquals(Command.Navigate("the nearest petrol bunk"), p("take me to the nearest petrol bunk"))
    }

    @Test fun stopSpeakingStopsEverything() {
        assertEquals(Command.StopAll, p("Stop speaking."))
        assertEquals(Command.StopAll, p("stop"))
    }

    @Test fun settingsAndApps() {
        assertEquals(Command.OpenSettings(SettingsPage.WIFI), p("Open Wi-Fi settings"))
        assertEquals(Command.OpenSettings(SettingsPage.ULTRON), p("open app permissions"))
        assertEquals(Command.Torch(true), p("Turn on the flashlight."))
        assertEquals(Command.Volume(VolumeOp.UP), p("Increase volume."))
        for (a in listOf("youtube", "whatsapp", "settings", "camera", "chrome", "maps", "phone", "messages"))
            assertTrue(a, p("open $a").let { it == Command.OpenApp(a) || it == Command.OpenSettings(SettingsPage.MAIN) })
    }

    @Test fun safety() {
        assertEquals(SafetyGate.Level.SAFE, SafetyGate.level(Command.Media(MediaOp.NEXT)))
        assertEquals(SafetyGate.Level.SAFE, SafetyGate.level(Command.Navigate("charminar")))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.Call("amma")))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.Message("ravi", "hi", whatsapp = true)))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.TypeText("hello")))
    }
}
