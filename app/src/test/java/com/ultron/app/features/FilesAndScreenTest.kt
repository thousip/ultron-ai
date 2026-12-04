package com.ultron.app.features

import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import com.ultron.app.actions.SafetyGate
import com.ultron.app.screen.ScreenRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilesRouterTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun phrases() {
        assertEquals(Command.FileFind("budget"), p("find the file budget"))
        assertEquals(Command.FileFind("trip photos"), p("search my files for trip photos"))
        assertEquals(Command.FileCreate("shopping ideas", "rice, dal and oil"), p("create a note called shopping ideas saying rice, dal and oil"))
        assertEquals(Command.FileRead("meeting notes", summarize = true), p("summarize the file meeting notes"))
        assertEquals(Command.FileRead("meeting notes"), p("read the note meeting notes"))
        assertEquals(Command.FileRename("draft", "final plan"), p("rename file draft to final plan"))
        assertEquals(Command.FilesOrganize, p("organize my files"))
        assertEquals(Command.FileReport, p("create a daily report"))
        assertEquals(Command.ScreenExplain, p("explain this screen"))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.FilesOrganize))
        assertTrue(p("create a note called pins saying my otp is 445566") is Command.Blocked)
    }
}

class FileRulesTest {
    @Test fun kinds() {
        assertEquals(FileRules.Kind.IMAGE, FileRules.kind("a.JPG", null))
        assertEquals(FileRules.Kind.DOCUMENT, FileRules.kind("x.pdf", "application/pdf"))
        assertEquals(FileRules.Kind.OTHER, FileRules.kind("x.apk", "application/vnd.android.package-archive"))
        assertTrue(FileRules.readable("n.md", null)); assertTrue(!FileRules.readable("n.pdf", "application/pdf"))
    }

    @Test fun safeNames() {
        assertEquals("shopping ideas.txt", FileRules.safeName("shopping ideas"))
        assertEquals("a b c.txt", FileRules.safeName("a/b\\\\c"))
        assertEquals("plan.md", FileRules.safeName("plan.md"))
        assertNull(FileRules.safeName("..")); assertNull(FileRules.safeName("  "))
    }

    @Test fun matching() {
        val names = listOf("Meeting notes.txt", "meeting.txt", "notes 2025.md", "photo.jpg")
        assertEquals("meeting.txt", FileRules.match("meeting", names).first())
        assertEquals("Meeting notes.txt", FileRules.match("meeting notes", names).first())
        assertTrue(FileRules.match("budget", names).isEmpty())
    }

    @Test fun summary() {
        val text = "ULTRON is a voice assistant. It runs on Android phones. The weather was nice yesterday afternoon. " +
            "ULTRON voice commands work offline on Android. Reminders and lists are stored on the phone. The cat sat on a mat in the hall."
        val s = FileRules.summarize(text, 2)
        assertTrue(s.contains("ULTRON voice commands work offline on Android."))
        assertTrue(!s.contains("cat sat"))
    }
}

class ScreenExplainTest {
    @Test fun kinds() {
        val err = ScreenRules.snapshot("com.app", "Shop", listOf("Something went wrong", "Try again"), 0)
        assertTrue(ScreenRules.explain(err, false).contains("an error message"))
        val login = ScreenRules.snapshot("com.app", "Mail", listOf("Sign in", "Email", "Forgot password?"), 0)
        assertTrue(ScreenRules.explain(login, false).contains("never read or type passwords"))
        val bank = ScreenRules.snapshot("com.phonepe.app", "PhonePe", listOf("Pay"), 0)
        assertTrue(ScreenRules.explain(bank, false).contains("banking"))
    }
}
