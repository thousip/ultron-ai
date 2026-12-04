package com.ultron.app.features

import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioRouterTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun phrases() {
        assertEquals(Command.Research("the charminar"), p("research the Charminar"))
        assertEquals(Command.Research("solar panels"), p("look up solar panels"))
        assertTrue(p("what am I looking at") is Command.CameraLook)
        assertTrue(p("read this label") is Command.CameraLook)
        assertEquals(Command.Translate("good morning", true), p("translate good morning to Telugu"))
        assertEquals(Command.Translate("thank you", true), p("how do you say thank you in telugu"))
        assertEquals(Command.Compose("caption", "my new bike"), p("write a caption about my new bike"))
        assertEquals(Command.Compose("birthday", "amma"), p("write a birthday message for Amma"))
        assertEquals(Command.Compose("poem", "rain"), p("write a poem about rain"))
        assertTrue(p("write a caption about my otp 123456") is Command.Blocked)
        assertTrue(p("write code about kotlin") !is Command.Compose)
    }
}

class StudioRulesTest {
    @Test fun wikipedia() {
        assertEquals("https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=1&srsearch=solar+panels",
            StudioRules.searchUrl("solar panels", false))
        assertEquals("https://en.wikipedia.org/api/rest_v1/page/summary/Solar_panel", StudioRules.summaryUrl("Solar panel", false))
        assertEquals("Solar panel", StudioRules.firstTitle("""{"query":{"searchinfo":{"totalhits":5},"search":[{"ns":0,"title":"Solar panel","pageid":1}]}}"""))
        assertNull(StudioRules.firstTitle("""{"query":{"search":[]}}"""))
        assertNull(StudioRules.extract("""{"type":"disambiguation","extract":"X may refer to:"}"""))
        assertEquals("A solar panel converts light.", StudioRules.extract("""{"type":"standard","extract":"A solar panel converts light."}"""))
        assertEquals("One is here. Two is there.", StudioRules.shorten("One is here. Two is there. Three is far. Four.", 2))
    }

    @Test fun translator() {
        assertEquals("నమస్కారం (namaskāram)", StudioRules.offlineTranslate("Hello!", true))
        assertEquals("Thank you", StudioRules.offlineTranslate("ధన్యవాదాలు", false))
        assertNull(StudioRules.offlineTranslate("the quantum computer", true))
        assertEquals("ధన్యవాదాలు", StudioRules.speakable("ధన్యవాదాలు (dhanyavādālu)"))
    }

    @Test fun content() {
        assertTrue(StudioRules.template("caption", "my new bike").contains("#MyNewBike") || StudioRules.template("caption", "my new bike").contains("#NewBike"))
        assertTrue(StudioRules.contentPrompt("poem", "rain", true).endsWith("Write it in Telugu."))
    }
}
