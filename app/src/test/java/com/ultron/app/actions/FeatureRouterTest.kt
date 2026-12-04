package com.ultron.app.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceControlRouterTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun stopAndEmergency() {
        assertEquals(Command.StopAll, p("Stop"))
        assertEquals(Command.StopAll, p("Sonu, stop talking!"))
        assertEquals(Command.StopAll, p("ఆపు"))
        assertEquals(Command.EmergencyStop, p("Emergency stop"))
        assertTrue(p("stop the timer") !is Command.StopAll)   // only the whole phrase stops everything
    }

    @Test fun handsFree() {
        assertEquals(Command.HandsFree(true), p("hands free mode"))
        assertEquals(Command.HandsFree(true), p("turn on conversation mode"))
        assertEquals(Command.HandsFree(false), p("turn off hands-free"))
        assertEquals(Command.HandsFree(false), p("hands free off"))
    }
}

class PhoneControlRouterTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun navigation() {
        assertEquals(Command.Nav(NavOp.BACK), p("go back"))
        assertEquals(Command.Nav(NavOp.HOME), p("go home"))
        assertEquals(Command.Nav(NavOp.RECENTS), p("show recent apps"))
        assertEquals(Command.Nav(NavOp.SCROLL_DOWN), p("scroll down"))
        assertEquals(Command.Nav(NavOp.SCROLL_UP), p("scroll up"))
        assertEquals(Command.Nav(NavOp.NOTIFICATIONS), p("open the notification panel"))
        assertEquals(Command.Nav(NavOp.LOCK), p("lock the screen"))
        assertEquals(Command.ScreenActions, p("what can I do here?"))
    }

    @Test fun tapAndType() {
        assertEquals(Command.Tap("wi-fi"), p("tap on Wi-Fi"))
        assertEquals(Command.Tap("search"), p("click the search button"))
        assertEquals(Command.TypeText("hello amma"), p("type hello amma"))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.TypeText("hello")))
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(Command.TypeText("my password is abc")))
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(Command.Tap("pay now")))
    }

    @Test fun chains() {
        val c = p("open settings then scroll down then tap battery") as Command.Chain
        assertEquals(3, c.steps.size)
        assertTrue(c.steps[0] is Command.OpenApp || c.steps[0] is Command.OpenSettings)
        assertEquals(Command.Tap("battery"), c.steps[2])
        // Not every part is a command: no chain, normal text.
        assertTrue(p("message amma saying i will eat then sleep") is Command.Message)
        // A chain is as strict as its strictest step.
        val pay = CommandRouter.parse("open youtube then tap pay now") as Command.Chain
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(pay))
        val typ = CommandRouter.parse("open whatsapp then type hello") as Command.Chain
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(typ))
    }

    @Test fun routines() {
        assertEquals(Command.RoutineSave("morning", "open news then scroll down"), p("save routine morning: open news then scroll down"))
        assertEquals(Command.RoutineRun("morning"), p("run morning routine"))
        assertEquals(Command.RoutineRun("night mode"), p("run routine night mode"))
        assertEquals(Command.RoutineList, p("list my routines"))
        assertEquals(Command.RoutineDelete("morning"), p("delete routine morning"))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.RoutineDelete("x")))
    }

    @Test fun oldCommandsStillWork() {
        assertTrue(p("turn on the torch") is Command.Torch)
        assertTrue(p("open youtube") is Command.OpenApp)
        assertNull(p("how are you"))
    }
}
