package com.ultron.app.apps

import com.ultron.app.actions.AgentPhase
import com.ultron.app.actions.AliasRules
import com.ultron.app.actions.AppMatcher
import com.ultron.app.actions.AppMatcher.Resolution
import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import com.ultron.app.actions.LaunchRules
import com.ultron.app.actions.LaunchRules.Verdict
import com.ultron.app.actions.SafetyGate
import com.ultron.app.apps.AppLibraryRules.App
import com.ultron.app.diag.LaunchDiag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * App launching and the app library. The app list below is the target phone's real launcher packages (read on the
 * OPPO with `cmd package query-activities`), with their public store names as labels.
 */
class AppLaunchAndLibraryTest {
    private val phone = listOf(
        "YouTube" to "com.google.android.youtube", "YT Music" to "com.google.android.apps.youtube.music", "YT Studio" to "com.google.android.apps.youtube.creator",
        "Spotify" to "com.spotify.music", "WhatsApp" to "com.whatsapp", "WA Business" to "com.whatsapp.w4b", "Instagram" to "com.instagram.android",
        "Edits" to "com.instagram.basel", "ChatGPT" to "com.openai.chatgpt", "Play Store" to "com.android.vending", "App Market" to "com.heytap.market",
        "Files" to "com.google.android.apps.nbu.files", "File Manager" to "com.coloros.filemanager", "Settings" to "com.android.settings",
        "Camera" to "com.oplus.camera", "Chrome" to "com.android.chrome", "Facebook" to "com.facebook.katana", "Facebook Lite" to "com.facebook.lite",
        "Candy Crush Saga" to "com.king.candycrushsaga", "Free Fire" to "com.garena.game.ffi", "PhonePe" to "com.phonepe.app", "Paytm" to "net.one97.paytm",
        "Kotak 811" to "com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge", "Amazon Shopping" to "in.amazon.mShop.android.shopping",
        "Swiggy" to "in.swiggy.android", "Zomato" to "com.application.zomato", "Uber" to "com.ubercab", "Maps" to "com.google.android.apps.maps",
        "Gallery" to "com.coloros.gallery3d", "Calculator" to "com.coloros.calculator", "Claude" to "com.anthropic.claude", "Termux" to "com.termux",
    )
    private fun resolve(said: String): Resolution {
        val c = CommandRouter.parse(said) as Command.OpenApp
        return AppMatcher.resolve(c.name, phone)
    }
    private fun pkgOf(said: String) = (resolve(said) as Resolution.Found).pkg

    // 1–3, 5: discovery-shaped matching, exact names, spoken variants, misspellings
    @Test fun requiredCommandsOpenTheRightApp() {
        assertEquals("com.google.android.youtube", pkgOf("Sonu, open YouTube."))
        assertEquals("com.spotify.music", pkgOf("Open Spotify."))
        assertEquals("com.whatsapp", pkgOf("Launch WhatsApp."))
        assertEquals("com.instagram.android", pkgOf("Open Instagram."))
        assertEquals("com.openai.chatgpt", pkgOf("Open ChatGPT."))
        assertEquals("com.android.vending", pkgOf("Open Google Play Store."))
        assertEquals("com.google.android.apps.nbu.files", pkgOf("Open my files."))
        assertEquals("com.oplus.camera", pkgOf("Open camera."))
        assertEquals(Command.OpenSettings(com.ultron.app.actions.SettingsPage.MAIN), CommandRouter.parse("Open settings."))
        assertEquals(Command.PreviousApp, CommandRouter.parse("Open the app I used before."))
    }

    @Test fun speechVariationsAndTypos() {
        assertEquals("com.google.android.youtube", pkgOf("open you tube"))
        assertEquals("com.whatsapp", pkgOf("open what's app"))
        assertEquals("com.whatsapp", pkgOf("open whats app"))
        assertEquals("com.spotify.music", pkgOf("open spotifi"))
        assertEquals("com.openai.chatgpt", pkgOf("open chat gpt"))
        assertEquals("com.google.android.apps.youtube.music", pkgOf("open youtube music"))
        assertEquals("com.instagram.android", pkgOf("open insta"))
        assertEquals("com.king.candycrushsaga", pkgOf("open candy crush"))
        assertEquals(Resolution.None, AppMatcher.resolve("zzzzapp", phone))
    }

    @Test fun teluguNames() {
        assertEquals("com.google.android.youtube", pkgOf("యూట్యూబ్ ఓపెన్ చేయి"))
        assertEquals("com.spotify.music", pkgOf("స్పాటిఫై తెరువు"))
        assertEquals("com.whatsapp", pkgOf("ఓపెన్ వాట్సాప్"))
    }

    @Test fun aliases() {
        val m = AliasRules.add(emptyMap(), "gram", "instagram")!!
        assertEquals("com.instagram.android", (AppMatcher.resolve(AliasRules.resolve("gram", m), phone) as Resolution.Found).pkg)
    }

    // 6: ambiguous names ask
    @Test fun ambiguousNamesAsk() {
        assertTrue(AppMatcher.resolve("face", phone) is Resolution.Ambiguous || (AppMatcher.resolve("face", phone) as? Resolution.Found)?.label == "Facebook")
        val r = AppMatcher.resolve("yt", listOf("YT Music" to "a", "YT Studio" to "b"))
        assertTrue(r is Resolution.Ambiguous)
        // An exact name beats longer ones.
        assertEquals("com.facebook.katana", pkgOf("open facebook"))
    }

    // Banking apps open on request; money actions stay blocked.
    @Test fun bankingAppsOpenButMoneyActionsStayBlocked() {
        assertEquals(Command.OpenApp("phonepe"), CommandRouter.parse("open phonepe"))
        assertEquals(SafetyGate.Level.SAFE, SafetyGate.level(Command.OpenApp("phonepe")))
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(CommandRouter.parse("open phonepe and pay 500 to ravi")!!))
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(CommandRouter.parse("open my upi pin")!!))
        assertTrue(CommandRouter.parse("send 500 to ravi") is Command.Blocked)
        assertFalse(SafetyGate.isAppOpenOnly("bank balance"))
        assertTrue(SafetyGate.isAppOpenOnly("kotak 811"))
    }

    // 8–9, 20: background restrictions, foreground verification, honest failure reporting
    @Test fun launchVerdicts() {
        val own = "com.ultron.app"; val yt = "com.google.android.youtube"
        assertEquals(Verdict.CONFIRMED, LaunchRules.verdict(true, true, yt, yt, own))          // seen in front (Accessibility or Usage access)
        assertEquals(Verdict.CONFIRMED, LaunchRules.verdict(false, false, yt, yt, own))        // even from the background, if seen
        assertEquals(Verdict.LIKELY, LaunchRules.verdict(true, true, null, yt, own))           // covered, not confirmed which app
        assertEquals(Verdict.BLOCKED, LaunchRules.verdict(true, false, null, yt, own))         // ULTRON stayed in front
        assertEquals(Verdict.BLOCKED, LaunchRules.verdict(true, false, own, yt, own))
        assertEquals(Verdict.UNKNOWN, LaunchRules.verdict(false, false, null, yt, own))        // background, no evidence
        // Only CONFIRMED says "Opened"; nothing claims success without evidence.
        assertEquals("Opened YouTube.", LaunchRules.message(Verdict.CONFIRMED, "YouTube", false).message)
        assertFalse(LaunchRules.message(Verdict.LIKELY, "YouTube", false).verified)
        assertFalse(LaunchRules.message(Verdict.LIKELY, "YouTube", false).message.startsWith("Opened"))
        assertFalse(LaunchRules.message(Verdict.BLOCKED, "YouTube", false).success)
        assertFalse(LaunchRules.message(Verdict.UNKNOWN, "YouTube", false).verified)
    }

    // Diagnostics → App launch: all facts present, secrets removed
    @Test fun launchDiagnostics() {
        LaunchDiag.clear()
        LaunchDiag.command("open youtube my key AIzaSyA1234567890abcdefgh")
        assertFalse(LaunchDiag.lastCommand.contains("AIzaSyA1234567890abcdefgh"))
        LaunchDiag.add(LaunchDiag.Record(1L, "voice/text", LaunchDiag.lastCommand, "youtube", "YouTube", "com.google.android.youtube",
            true, true, false, true, null, "LIKELY", "not confirmed"))
        val lines = LaunchDiag.lines(LaunchDiag.all().first()).joinToString("\n")
        listOf("Recognised app name: youtube", "com.google.android.youtube", "Launch intent: available", "ULTRON in front: yes",
            "Accessibility connected: no", "Android accepted the request: yes", "unknown", "Result: LIKELY").forEach { assertTrue(it, lines.contains(it)) }
        repeat(20) { LaunchDiag.add(LaunchDiag.all().first()) }
        assertEquals(15, LaunchDiag.all().size)
    }

    // 10–12: app search, categories, folders and favourites
    private val apps = phone.map { App(it.first, it.second) }

    @Test fun categories() {
        fun cats(l: String) = AppLibraryRules.autoCategories(apps.first { it.label == l })
        assertTrue("Social" in cats("Instagram"))
        assertTrue("Communication" in cats("WhatsApp"))
        assertTrue("Games" in cats("Candy Crush Saga") && "Games" in cats("Free Fire"))
        assertTrue("Banking" in cats("Kotak 811") && "Finance" in cats("Kotak 811"))
        assertTrue("Finance" in cats("PhonePe"))
        assertTrue("Shopping" in cats("Amazon Shopping"))
        assertTrue("Food & Grocery" in cats("Swiggy"))
        assertTrue("Music" in cats("Spotify") && "Music" in cats("YT Music"))
        assertTrue("Video" in cats("YouTube") && "Entertainment" in cats("YouTube"))
        assertFalse("YT Music is music, not video", "Video" in cats("YT Music"))
        assertTrue("Travel" in cats("Uber") && "Travel" in cats("Maps"))
        assertTrue("Photography" in cats("Camera") && "Photography" in cats("Gallery"))
        assertTrue("Tools" in cats("Calculator") && "Tools" in cats("Files"))
        assertTrue("AI" in cats("ChatGPT") && "AI" in cats("Claude"))
        assertTrue("System" in cats("Settings"))
        // Every app is somewhere, and "All Apps" has everything, A–Z.
        assertTrue(apps.all { AppLibraryRules.autoCategories(it).isNotEmpty() })
        val all = AppLibraryRules.appsIn(AppLibraryRules.ALL, apps, AppLibraryRules.State())
        assertEquals(apps.size, all.size)
        assertEquals(all.map { it.label.lowercase() }.sorted(), all.map { it.label.lowercase() })
    }

    @Test fun search() {
        assertEquals("YouTube", AppLibraryRules.search("youtube", apps).first().label)
        assertEquals(listOf("YouTube", "YT Music", "YT Studio"), AppLibraryRules.search("y", apps).take(3).map { it.label })
        assertTrue(AppLibraryRules.search("music", apps).any { it.label == "Spotify" })   // package words
        assertTrue(AppLibraryRules.search("nothing here", apps).isEmpty())
    }

    @Test fun favouritesFoldersAndOwnCategories() {
        var s = AppLibraryRules.State()
        s = AppLibraryRules.toggleFavourite(s, "com.spotify.music")
        assertEquals(listOf("Spotify"), AppLibraryRules.appsIn(AppLibraryRules.FAVOURITES, apps, s).map { it.label })
        s = AppLibraryRules.moveTo(s, "com.termux", "Productivity")
        assertEquals(setOf("Productivity"), AppLibraryRules.categoriesOf(apps.first { it.pkg == "com.termux" }, s))
        s = AppLibraryRules.createFolder(s, "Daily")!!
        assertNull("duplicate", AppLibraryRules.createFolder(s, "Daily"))
        assertNull("built-in name", AppLibraryRules.createFolder(s, "Games"))
        s = AppLibraryRules.addToFolder(s, "Daily", "com.whatsapp")
        s = AppLibraryRules.addToFolder(s, "Daily", "com.google.android.youtube")
        assertEquals(listOf("WhatsApp", "YouTube"), AppLibraryRules.appsIn("Daily", apps, s).map { it.label })
        s = AppLibraryRules.opened(AppLibraryRules.opened(s, "com.whatsapp"), "com.spotify.music")
        assertEquals(listOf("Spotify", "WhatsApp"), AppLibraryRules.appsIn(AppLibraryRules.RECENT, apps, s).map { it.label })
        assertTrue(AppLibraryRules.bar(apps, s).any { it.first == "Daily" && it.second == 2 })
        // Saved and restored exactly (survives restart).
        assertEquals(s, AppLibraryRules.decode(AppLibraryRules.encode(s)))
        assertEquals(AppLibraryRules.State(), AppLibraryRules.decode(null))
        // Uninstalled apps disappear from your lists.
        val pruned = AppLibraryRules.prune(s, setOf("com.whatsapp"))
        assertEquals(setOf("com.whatsapp"), pruned.folders["Daily"])
        assertTrue(pruned.favourites.isEmpty())
        s = AppLibraryRules.deleteFolder(s, "Daily")
        assertFalse("Daily" in s.folders)
    }

    // Mission 5 phases
    @Test fun phases() {
        assertEquals(AgentPhase.OPENING_APP, AgentPhase.forCommand(Command.OpenApp("youtube")))
        assertEquals(AgentPhase.SEARCHING, AgentPhase.forCommand(Command.AppSearch("youtube", "x")))
        assertEquals(AgentPhase.PLANNING, AgentPhase.forCommand(Command.Chain(listOf(Command.OpenApp("a"), Command.OpenApp("b")))))
        assertTrue(AgentPhase.DONE.terminal && AgentPhase.FAILED.terminal && AgentPhase.CANCELLED.terminal)
        assertFalse(AgentPhase.EXECUTING.terminal)
    }

    // Mission 2 example tasks
    @Test fun exampleTasks() {
        val p = { s: String -> CommandRouter.parse(s) }
        assertEquals(Command.MediaResume("spotify"), p("Open Spotify and play my last paused song."))
        assertEquals(Command.YouTubePlay("telugu romantic songs", 2), p("Open YouTube, search Telugu romantic songs and play the second result."))
        assertEquals(Command.Search("free android development courses"), p("Open Chrome and search for free Android development courses."))
        assertEquals(Command.Chain(listOf(Command.OpenApp("whatsapp"), Command.ReadMessages("ravi"))), p("Open WhatsApp and read Ravi's latest notification."))
        assertEquals(Command.Chain(listOf(Command.OpenApp("instagram"), Command.OpenApp("spotify"))), p("Open Instagram, then return to Spotify."))
        assertEquals(Command.Navigate("petrol station"), p("Find the nearest petrol station and open directions."))
        assertEquals(Command.AppSearch("play store", "whatsapp"), p("Open Play Store and search for WhatsApp."))
        assertEquals(Command.AppSearch("files", "pdf"), p("Open my files and find the latest PDF."))
        assertEquals(Command.ReadNotifications(importantOnly = true), p("Check my notifications and tell me what needs attention."))
        assertEquals(Command.MediaResume(null), p("I want to listen to music"))
        assertEquals(Command.MediaResume(null), p("మ్యూజిక్ వినాలి"))
        assertEquals(Command.OpenApp("youtube"), p("I want to watch YouTube"))
        assertEquals(Command.StopAll, p("stop the routine"))
    }
}
