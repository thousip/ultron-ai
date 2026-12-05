package com.ultron.app.actions

import com.ultron.app.screen.AutomationRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** App memory (nicknames, music app), the universal in-app search adapter, and the visible task plan. */
class AgentMemoryAndAdaptersTest {
    private fun p(s: String) = CommandRouter.parse(s)

    // ---------- app memory ----------
    @Test fun musicAppPreference() {
        assertEquals(Command.SetMusicApp("spotify"), p("My music app is Spotify."))
        assertEquals(Command.SetMusicApp("spotify"), p("use spotify for music"))
        assertEquals(Command.SetMusicApp("youtube music"), p("set my music app to youtube music"))
        assertEquals(Command.Torch(true), p("use the torch"))   // "use …" alone is not a music setting
    }

    @Test fun nicknames() {
        assertEquals(Command.SetAlias("gram", "instagram"), p("When I say gram, open Instagram"))
        assertEquals(Command.SetAlias("gram", "instagram"), p("gram means instagram"))
        assertEquals(Command.RemoveAlias("gram"), p("remove nickname gram"))
        assertEquals(Command.ListAliases, p("list my nicknames"))
        assertNull(p("what means love"))
    }

    @Test fun nicknameStoreIsBoundedEditableAndPrivate() {
        var m: Map<String, String> = emptyMap()
        for (i in 1..40) m = AliasRules.add(m, "app$i", "youtube")!!
        assertEquals(AliasRules.MAX_ALIASES, m.size)
        assertFalse("oldest dropped", m.containsKey("app1"))
        m = AliasRules.add(m, "gram", "Instagram")!!
        assertEquals("instagram", AliasRules.resolve("Gram", m))
        assertEquals("youtube", AliasRules.resolve("youtube", m))          // unknown names pass through
        assertNull("finance apps refused", AliasRules.add(m, "money", "phonepe"))
        assertNull("secrets refused", AliasRules.add(m, "my password", "notes"))
        assertEquals(m, AliasRules.decode(AliasRules.encode(m)))
        assertTrue(AliasRules.decode(null).isEmpty())
    }

    // ---------- universal in-app search ----------
    @Test fun searchInsideAnyApp() {
        assertEquals(Command.AppSearch("flipkart", "shoes"), p("search shoes on Flipkart"))
        assertEquals(Command.AppSearch("zomato", "pizza"), p("open Zomato and search pizza"))
        assertEquals(Command.AppSearch("swiggy", "biryani"), p("look up biryani in the Swiggy app"))
        assertEquals(Command.Search("kotlin courses"), p("search for kotlin courses"))   // no app → web
        assertEquals(Command.Search("hello"), p("search hello on google"))
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(p("search loans on phonepe")!!))
    }

    @Test fun searchControlDetection() {
        assertTrue(AutomationRules.isSearchControl("Search", null))
        assertTrue(AutomationRules.isSearchControl("Search YouTube", null))
        assertTrue(AutomationRules.isSearchControl(null, "com.flipkart:id/search_button"))
        assertTrue(AutomationRules.isSearchControl(null, "com.app:id/searchBar".lowercase()))
        assertFalse(AutomationRules.isSearchControl("Clear search history", null))
        assertFalse(AutomationRules.isSearchControl("Research paper", null))
        assertFalse(AutomationRules.isSearchControl("Home", "com.app:id/home"))
    }

    // ---------- task plan ----------
    @Test fun planLines() {
        val steps = listOf(Command.OpenApp("youtube"), Command.Nav(NavOp.SCROLL_DOWN), Command.Tap("battery"))
        assertEquals(listOf("✓ Opening youtube", "▶ Scroll down", "· Tapping \"battery\""), PlanRules.lines(steps, 1))
        assertEquals(listOf("✓ Opening youtube", "✗ Scroll down", "· Tapping \"battery\""), PlanRules.lines(steps, 1, failedAt = 1))
        assertTrue(PlanRules.lines(steps, 3).all { it.startsWith("✓") })
    }
}
