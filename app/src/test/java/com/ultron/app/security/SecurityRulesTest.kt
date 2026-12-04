package com.ultron.app.security

import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityRulesTest {
    private fun risk(u: String) = SecurityRules.check(u).risk

    @Test fun links() {
        assertEquals(SecurityRules.Risk.LOW, risk("https://www.google.com/search?q=x"))
        assertEquals(SecurityRules.Risk.LOW, risk("https://onlinesbi.sbi"))
        assertEquals(SecurityRules.Risk.LOW, risk("github.com/thousip/ultron-ai"))
        assertEquals(SecurityRules.Risk.HIGH, risk("http://sbi-kyc-update.xyz/login"))
        assertEquals(SecurityRules.Risk.HIGH, risk("https://paytm-reward.top"))
        assertEquals(SecurityRules.Risk.HIGH, risk("http://192.168.4.20/verify"))
        assertEquals(SecurityRules.Risk.HIGH, risk("https://xn--pypal-4ve.com"))
        assertEquals(SecurityRules.Risk.HIGH, risk("https://amazon.in@evil.example.com/x"))
        assertEquals(SecurityRules.Risk.MEDIUM, risk("https://bit.ly/3abc"))
        assertEquals(SecurityRules.Risk.MEDIUM, risk("http://example.com"))
        assertTrue(SecurityRules.check("http://sbi-kyc-update.xyz").reasons.any { it.contains("isn't sbi.co.in") })
    }

    @Test fun findLinks() {
        assertEquals("example.com/offer", SecurityRules.findLink("check example dot com slash offer"))
        assertEquals("https://bit.ly/3abc", SecurityRules.findLink("Hi! claim now https://bit.ly/3abc thanks"))
        assertEquals(null, SecurityRules.findLink("no link here"))
    }

    @Test fun changes() {
        val old = SecurityRules.decode("Contacts=0;Microphone=1")
        assertEquals(listOf("Contacts: turned ON"), SecurityRules.changes(old, mapOf("Contacts" to true, "Microphone" to true, "New" to true), false))
        assertEquals(mapOf("A" to true, "B" to false), SecurityRules.decode(SecurityRules.encode(mapOf("B" to false, "A" to true))))
    }

    @Test fun phrases() {
        assertEquals(Command.SecurityCheck, CommandRouter.parse("security check"))
        assertEquals(Command.SecurityCheck, CommandRouter.parse("check my permissions"))
        assertEquals(Command.LinkCheck("sbi-kyc.xyz"), CommandRouter.parse("is this link safe sbi-kyc dot xyz"))
        assertEquals(Command.LinkCheck(null), CommandRouter.parse("check the link I copied"))
        assertEquals(Command.SecurityTips, CommandRouter.parse("security tips"))
    }
}
