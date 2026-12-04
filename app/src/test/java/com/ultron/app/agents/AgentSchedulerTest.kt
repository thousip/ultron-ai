package com.ultron.app.agents

import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSchedulerTest {
    private val spec = AgentScheduler.Spec("x", "test agent", Command.PlanDay, everyMs = 60_000, maxRuns = 2, maxRetries = 1)

    @Test fun runsThenFinishes() {
        val s = AgentScheduler()
        val a = s.start(spec, 0).first!!
        assertEquals(listOf(a.id), s.due(0).map { it.id })
        assertTrue(s.due(0).isEmpty())                         // RUNNING: not started twice
        s.report(a.id, true, "ok", 1_000)
        assertTrue(s.due(30_000).isEmpty())
        assertEquals(1, s.due(61_000).size)
        assertEquals(AgentScheduler.State.DONE, s.report(a.id, true, "ok", 62_000)!!.state)
        assertTrue(s.active().isEmpty())
    }

    @Test fun retriesWithBackoffThenStops() {
        val s = AgentScheduler()
        val a = s.start(spec, 0).first!!
        s.due(0); val r1 = s.report(a.id, false, "no internet", 0)!!
        assertEquals(AgentScheduler.State.WAITING, r1.state); assertEquals(30_000L, r1.nextAt)
        s.due(30_000); assertEquals(AgentScheduler.State.FAILED, s.report(a.id, false, "no internet", 30_000)!!.state)
        assertTrue(s.log().first().text.startsWith("stopped after 2 failures"))
        assertEquals(10 * 60_000L, AgentScheduler.backoff(9))
    }

    @Test fun cancellation() {
        val s = AgentScheduler()
        val a = s.start(spec, 0).first!!
        s.start(AgentScheduler.CATALOGUE[0], 0)
        s.due(0)
        assertEquals(2, s.cancelAll(5))
        assertEquals(AgentScheduler.State.CANCELLED, s.report(a.id, true, "late result", 6)!!.state)   // stays cancelled
        assertTrue(s.active().isEmpty())
    }

    @Test fun safetyRules() {
        val s = AgentScheduler()
        assertNotNull(s.start(spec, 0).second.let { s.start(spec, 0).second })   // duplicate refused
        assertFalse(AgentScheduler.allowed(Command.Call("amma")))
        assertFalse(AgentScheduler.allowed(Command.Message("amma", "hi")))
        assertFalse(AgentScheduler.allowed(Command.TypeText("hello")))
        assertFalse(AgentScheduler.allowed(Command.ExpenseUndo))
        assertNull(s.start(spec.copy(key = "y", command = Command.Call("amma")), 0).first)
        assertNull(s.start(spec.copy(key = "z", everyMs = 1000), 0).first)
        AgentScheduler.CATALOGUE.forEach { assertTrue(it.name, AgentScheduler.allowed(it.command)) }
    }

    @Test fun phrases() {
        assertEquals("build watcher", AgentScheduler.find("build")?.name)
        assertEquals("daily briefing", AgentScheduler.find("daily briefing")?.name)
        assertNull(AgentScheduler.find("shell"))
        assertEquals(Command.AgentStart("build"), CommandRouter.parse("start the build agent"))
        assertEquals(Command.AgentStart("notification watcher"), CommandRouter.parse("start notification watcher"))
        assertEquals(Command.AgentStop("build"), CommandRouter.parse("stop the build agent"))
        assertEquals(Command.AgentStopAll, CommandRouter.parse("stop all agents"))
        assertEquals(Command.AgentStatus, CommandRouter.parse("list agents"))
        assertEquals(Command.AgentLog, CommandRouter.parse("agent log"))
    }
}
