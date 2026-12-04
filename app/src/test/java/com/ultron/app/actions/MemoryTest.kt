package com.ultron.app.actions

import com.ultron.app.memory.MemoryItem
import com.ultron.app.memory.MemoryRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun memoryCommands() {
        assertEquals(Command.Remember("my car is parked at level 2"), p("remember that my car is parked at level 2"))
        assertEquals(Command.Remember("to buy milk"), p("don't forget to buy milk"))
        assertEquals(Command.Remember("అమ్మ పుట్టినరోజు మే 5"), p("అమ్మ పుట్టినరోజు మే 5 అని గుర్తుంచుకో"))
        assertEquals(Command.ListMemories, p("what do you remember"))
        assertEquals(Command.Forget("my car"), p("forget about my car"))
        assertEquals(Command.ForgetAll, p("forget everything"))
        assertEquals(Command.ForgetAll, p("అన్నీ మర్చిపో"))
    }

    @Test fun deletionNeedsConfirmationAndSecretsAreNotRemembered() {
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.ForgetAll))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.Forget("car")))
        assertEquals(SafetyGate.Level.SAFE, SafetyGate.level(Command.Remember("my car is at level 2")))
        listOf("remember my password is tiger123", "remember my atm pin is 4455", "remember the otp 123456").forEach {
            assertTrue(it, p(it) is Command.Blocked)
        }
    }

    private val items = listOf(
        MemoryItem(1, "my car is parked at level 2", 1),
        MemoryItem(2, "my favourite colour is red", 2),
        MemoryItem(3, "amma's birthday is on 5 May", 3),
    )

    @Test fun answersFromMemory() {
        assertEquals("You told me: your car is parked at level 2.", MemoryRules.answer("where is my car parked", items, false))
        assertEquals("You told me: your favourite colour is red.", MemoryRules.answer("what is my favourite colour", items, false))
        assertTrue(MemoryRules.answer("when is amma's birthday", items, false)!!.contains("5 May"))
        assertNull(MemoryRules.answer("tell me a joke", items, false))
        assertNull(MemoryRules.answer("what is the capital of france", items, false))
        assertEquals(listOf(1L), MemoryRules.search("my car", items).map { it.id })
    }

    @Test fun pronouns() {
        assertEquals("you're going to Delhi", MemoryRules.toYou("I'm going to Delhi"))
        assertEquals("your keys are in the drawer", MemoryRules.toYou("my keys are in the drawer"))
    }
}
