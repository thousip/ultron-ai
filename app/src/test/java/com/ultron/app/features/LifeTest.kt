package com.ultron.app.features

import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import com.ultron.app.actions.SafetyGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class LifeRouterTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun finance() {
        assertEquals(Command.ExpenseAdd(200, "groceries", "groceries"), p("I spent 200 on groceries"))
        assertEquals(Command.ExpenseAdd(1500, "transport", "petrol"), p("spent ₹1,500 for petrol"))
        assertEquals(Command.ExpenseAdd(2000, "food", "biryani party"), p("paid 2k for biryani party"))
        assertEquals(Command.ExpenseAdd(300, "food", "lunch"), p("add expense 300 rupees for lunch"))
        assertEquals(Command.IncomeAdd(30000, "salary"), p("received 30,000 from salary"))
        assertEquals(Command.BudgetSet(10000, null), p("set my budget to 10000"))
        assertEquals(Command.BudgetSet(3000, "food"), p("set food budget to 3000"))
        assertEquals(Command.FinanceSummary("month"), p("how much did I spend this month"))
        assertEquals(Command.FinanceSummary("today"), p("how much did I spend today"))
        assertEquals(Command.FinanceSummary("week"), p("spending summary this week"))
        assertEquals(Command.EmiCalc(500000, 9.0, 60), p("emi for 5 lakh at 9 percent for 5 years"))
        assertEquals(Command.ExpenseUndo, p("delete the last expense"))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.ExpenseUndo))
        // payments stay blocked
        p("pay 500 to Ravi").let { assertTrue(it.toString(), it is Command.Blocked) }
        p("send 2000 rupees to amma on phonepe").let { assertTrue(it.toString(), it is Command.Blocked) }
        p("transfer 10000 to my account").let { assertTrue(it.toString(), it is Command.Blocked) }
    }

    @Test fun callsAndMemory() {
        assertEquals(Command.MissedCalls, p("any missed calls"))
        assertEquals(Command.MissedCalls, p("who called me"))
        assertEquals(Command.CallNote("ravi", "send the quote by friday"), p("call note for Ravi: send the quote by friday"))
        assertEquals(Command.CallNotesRead("ravi"), p("call notes for Ravi"))
        assertEquals(Command.MemorySearch("my bike"), p("what do you remember about my bike"))
        assertEquals(Command.MemorySearch("passport"), p("search my memory for passport"))
        assertEquals(Command.MemoryUpdate("parking", "level 3 slot 12"), p("update memory about parking to level 3 slot 12"))
        assertTrue(p("update memory about bank to my password is abc") is Command.Blocked)
    }
}

class FinanceRulesTest {
    @Test fun amounts() {
        assertEquals(1200L, FinanceRules.amount("1,200"))
        assertEquals(2000L, FinanceRules.amount("₹2k"))
        assertEquals(250000L, FinanceRules.amount("2.5 lakh"))
        assertEquals(300L, FinanceRules.amount("rs 300"))
        assertNull(FinanceRules.amount("abc")); assertNull(FinanceRules.amount("0"))
        assertEquals("₹1,23,45,678", FinanceRules.rupees(12345678)); assertEquals("₹999", FinanceRules.rupees(999))
    }

    @Test fun emi() {
        val (e, interest) = FinanceRules.emi(500000, 9.0, 60)
        assertEquals(10379L, e); assertEquals(122740L, interest)
        assertEquals(1000L to 0L, FinanceRules.emi(12000, 0.0, 12))
    }

    @Test fun summary() {
        val z = ZoneOffset.UTC
        val today = LocalDate.of(2026, 12, 4)
        fun t(d: Int) = LocalDate.of(2026, 12, d).atStartOfDay(z).toInstant().toEpochMilli() + 3_600_000
        val e = listOf(
            FinanceRules.Entry(1, 500, "food", "", false, t(1)), FinanceRules.Entry(2, 9000, "bills", "", false, t(2)),
            FinanceRules.Entry(3, 200, "food", "", false, t(4)), FinanceRules.Entry(4, 30000, "salary", "", true, t(1)),
            FinanceRules.Entry(5, 999, "food", "", false, LocalDate.of(2026, 11, 30).atStartOfDay(z).toInstant().toEpochMilli()),
        )
        assertEquals("You spent ₹9,700 this month. Top: bills ₹9,000, food ₹700. Income ₹30,000. overall budget is over by ₹ 0".substring(0, 10),
            FinanceRules.summary(e, "month", today, z, emptyMap(), false).substring(0, 10))
        assertEquals("You spent ₹9,700 this month. Top: bills ₹9,000, food ₹700. Income ₹30,000. overall budget 97% used, ₹300 left.",
            FinanceRules.summary(e, "month", today, z, mapOf("" to 10000L), false))
        assertEquals("You spent ₹200 today. Top: food ₹200.", FinanceRules.summary(e, "today", today, z, emptyMap(), false))
        assertEquals("food budget is over by ₹200", FinanceRules.budgetNotes(e.take(3), mapOf("food" to 500L), false))
        assertEquals("Nothing recorded today.", FinanceRules.summary(emptyList(), "today", today, z, emptyMap(), false))
    }
}

class MissedCallsTest {
    @Test fun summary() {
        val now = 10_000_000L
        val items = listOf(
            com.ultron.app.panels.NotifItem("1", "com.google.android.dialer", "Phone", "Missed call", "Ravi", now - 5 * 60_000),
            com.ultron.app.panels.NotifItem("2", "com.whatsapp", "WhatsApp", "Amma", "Hi", now),
        )
        assertEquals("Missed calls: Ravi (5 min ago). Say \"call <name>\" to call back — you'll confirm and press Call yourself.",
            NotifRules.missedCalls(items, now, false))
        assertEquals("No missed-call notifications.", NotifRules.missedCalls(items.drop(1), now, false))
    }
}
