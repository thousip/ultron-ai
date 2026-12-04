package com.ultron.app.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretaryRouterTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun reminders() {
        assertEquals(Command.ReminderAdd("drink water", inMinutes = 10), p("remind me in 10 minutes to drink water"))
        assertEquals(Command.ReminderAdd("call amma", inMinutes = 120), p("Remind me to call Amma in 2 hours"))
        assertEquals(Command.ReminderAdd("take medicine", hour = 17, minute = 0), p("remind me at 5 pm to take medicine"))
        assertEquals(Command.ReminderAdd("submit the report", hour = 9, minute = 30, dayOffset = 1), p("remind me tomorrow at 9:30 am to submit the report"))
        assertEquals(Command.ReminderAdd("go to the gym", hour = 18, minute = 15), p("remind me to go to the gym at 6:15 pm"))
        assertEquals(Command.ReminderList, p("what are my reminders"))
        assertEquals(Command.PlanDay, p("plan my day"))
        assertEquals(Command.PlanDay, p("what's on my schedule today"))
    }

    @Test fun privateRemindersBlocked() {
        assertTrue(p("remind me in 5 minutes that my otp is 482913") is Command.Blocked)
        assertEquals(Command.ReminderAdd("pay rent", hour = 10, minute = 0), p("remind me to pay rent at 10 am"))   // D11
    }

    @Test fun lists() {
        assertEquals(Command.ListAdd("shopping", "milk"), p("add milk to my shopping list"))
        assertEquals(Command.ListAdd("to-do", "pay electricity bill"), p("add pay electricity bill to my to do list"))   // D11
        assertTrue(p("pay the electricity bill") is Command.Blocked)                                                   // the action itself stays blocked
        assertTrue(p("add my password abc123 to my notes list") is Command.Blocked)
        assertEquals(Command.ListAdd("to-do", "book tickets"), p("add book tickets to my todo"))
        assertEquals(Command.ListShow("shopping"), p("what's on my shopping list"))
        assertEquals(Command.ListShow("to-do"), p("read my to do list"))
        assertEquals(Command.ListRemove("shopping", "milk"), p("remove milk from my shopping list"))
        assertEquals(Command.ListRemove("to-do", "book tickets"), p("mark book tickets as done"))
        assertEquals(Command.ListClear("shopping"), p("clear my shopping list"))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.ListClear("x")))
    }

    @Test fun notificationsAndReplies() {
        assertEquals(Command.ReadNotifications(), p("read my notifications"))
        assertEquals(Command.ReadNotifications(true), p("read my important notifications"))
        assertEquals(Command.ReadNotifications(true), p("what did I miss"))
        assertEquals(Command.ReadMessages(), p("read my messages"))
        assertEquals(Command.ReadMessages("ravi"), p("read messages from Ravi"))
        assertEquals(Command.ReadMessages("ravi"), p("what did Ravi say"))
        assertEquals(Command.SuggestReply("ravi"), p("reply to Ravi"))
        assertEquals(Command.SuggestReply(null), p("suggest a reply"))
        assertEquals(Command.PickReply(2), p("reply 2"))
        assertEquals(Command.PickReply(1), p("option one"))
        assertEquals(Command.NotifFilter("instagram", true), p("hide notifications from Instagram"))
        assertEquals(Command.NotifFilter("instagram", false), p("show notifications from instagram"))
    }
}
