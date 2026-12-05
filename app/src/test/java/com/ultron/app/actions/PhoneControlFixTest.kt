package com.ultron.app.actions

import com.ultron.app.screen.AccessStatus
import com.ultron.app.screen.AutomationRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Regression tests for the phone-control bug fix (docs/audits/PHONE-CONTROL-BUG-REPORT.md). */
class PhoneControlFixTest {
    private fun p(s: String) = CommandRouter.parse(s)

    private val apps = listOf(
        "YouTube" to "com.google.android.youtube", "YouTube Music" to "com.google.android.apps.youtube.music",
        "YouTube Kids" to "com.google.android.apps.youtube.kids", "WhatsApp" to "com.whatsapp", "WhatsApp Business" to "com.whatsapp.w4b",
        "Instagram" to "com.instagram.android", "Chrome" to "com.android.chrome", "Phone Clone" to "com.coloros.backuprestore",
        "Phone Manager" to "com.coloros.phonemanager", "Camera" to "com.oplus.camera", "Settings" to "com.android.settings",
    )

    // ---------- command parsing ----------
    @Test fun openVariantsAllBecomeOpenApp() {
        for (s in listOf("Open YouTube.", "Launch YouTube.", "Start YouTube.", "Can you open YouTube?", "open YouTube for me",
            "please open youtube now", "I want to open YouTube", "open up YouTube", "open the YouTube app", "switch to YouTube",
            "bring up YouTube", "Ultron, open YouTube", "youtube open karo", "ఓపెన్ యూట్యూబ్", "యూట్యూబ్ ఓపెన్ చేయి"))
            assertEquals(s, "youtube", AppMatcher.english((p(s) as Command.OpenApp).name))
    }

    @Test fun takeMeToAnAppOrSettingsIsNotMapDirections() {
        assertEquals(Command.OpenSettings(SettingsPage.MAIN), p("Take me to Settings."))
        assertEquals(Command.OpenSettings(SettingsPage.BLUETOOTH), p("take me to bluetooth settings"))
        assertEquals(Command.OpenApp("youtube"), p("take me to YouTube"))
        assertEquals(Command.OpenApp("camera"), p("Open the camera."))
        assertTrue(p("take me to Charminar") is Command.Navigate)
    }

    @Test fun phoneTasksParse() {
        assertEquals(Command.Nav(NavOp.BACK), p("Go back."))
        assertEquals(Command.Nav(NavOp.HOME), p("Go home."))
        assertEquals(Command.Torch(true), p("Turn on flashlight."))
        assertEquals(Command.Volume(VolumeOp.UP), p("Increase volume."))
        assertEquals(Command.OpenSettings(SettingsPage.BLUETOOTH), p("Open Bluetooth settings."))
        assertEquals(Command.Nav(NavOp.SCROLL_DOWN), p("Scroll down."))
        assertEquals(Command.Nav(NavOp.RECENTS), p("show recent apps"))
        assertEquals(Command.Nav(NavOp.QUICK_SETTINGS), p("open quick settings"))
        assertEquals(Command.OpenSettings(SettingsPage.WIFI), p("open wifi settings"))
        assertEquals(Command.OpenSettings(SettingsPage.LOCATION), p("open location settings"))
        assertEquals(Command.OpenSettings(SettingsPage.BATTERY), p("open battery settings"))
        assertEquals(Command.OpenSettings(SettingsPage.DISPLAY), p("open display settings"))
        assertEquals(Command.Media(MediaOp.NEXT), p("next song"))
        assertEquals(Command.OpenApp("dialer"), p("open dialer"))
        assertEquals(Command.OpenApp("contacts"), p("open contacts"))
    }

    @Test fun appNameDropsFillerWords() {
        assertEquals("youtube", CommandRouter.appName("the youtube app for me"))
        assertEquals("google maps", CommandRouter.appName("google maps now"))
        assertEquals(null, CommandRouter.appName("app"))
    }

    // ---------- app resolution ----------
    @Test fun installedAppResolvesExactly() {
        assertEquals(AppMatcher.Resolution.Found("YouTube", "com.google.android.youtube", true), AppMatcher.resolve("youtube", apps))
        assertEquals("com.whatsapp", (AppMatcher.resolve("whatsapp", apps) as AppMatcher.Resolution.Found).pkg)
        assertEquals("com.instagram.android", (AppMatcher.resolve("instagaram", apps) as AppMatcher.Resolution.Found).pkg) // speech typo
        assertEquals("com.google.android.youtube", (AppMatcher.resolve("యూట్యూబ్", apps) as AppMatcher.Resolution.Found).pkg)
    }

    @Test fun missingAppIsNone() {
        assertEquals(AppMatcher.Resolution.None, AppMatcher.resolve("snapchat", apps))
        assertEquals(AppMatcher.Resolution.None, AppMatcher.resolve("youtube", emptyList()))   // package visibility hid everything
    }

    @Test fun multipleMatchesAskInsteadOfGuessing() {
        val r = AppMatcher.resolve("you", apps)
        assertTrue(r is AppMatcher.Resolution.Ambiguous)
        assertEquals(listOf("YouTube", "YouTube Kids", "YouTube Music"), (r as AppMatcher.Resolution.Ambiguous).options.map { it.first })
        // Two installs with the same label (e.g. a cloned app) are also ambiguous.
        assertTrue(AppMatcher.resolve("chrome", apps + ("Chrome" to "com.chrome.beta")) is AppMatcher.Resolution.Ambiguous)
    }

    @Test fun coreWordsUseRolesNotLookalikes() {
        assertEquals("dialer", AppMatcher.coreRole("phone"))
        assertEquals("camera", AppMatcher.coreRole("కెమెరా"))
        assertEquals("messaging", AppMatcher.coreRole("messages"))
        // "phone" is not exactly an installed label here, so the executor uses the dialer role, never "Phone Clone".
        assertFalse((AppMatcher.resolve("phone", apps) as? AppMatcher.Resolution.Found)?.exact ?: false)
        assertEquals(null, AppMatcher.coreRole("youtube"))
    }

    // ---------- honest launch reporting ----------
    private val own = "com.ultron.app"

    @Test fun launchVerdictsNeedEvidence() {
        val yt = "com.google.android.youtube"
        assertEquals(LaunchRules.Verdict.CONFIRMED, LaunchRules.verdict(true, true, yt, yt, own))
        assertEquals(LaunchRules.Verdict.LIKELY, LaunchRules.verdict(true, true, null, yt, own))
        assertEquals(LaunchRules.Verdict.BLOCKED, LaunchRules.verdict(true, false, null, yt, own))        // nothing covered ULTRON
        assertEquals(LaunchRules.Verdict.BLOCKED, LaunchRules.verdict(true, false, own, yt, own))         // a11y sees ULTRON still in front
        assertEquals(LaunchRules.Verdict.UNKNOWN, LaunchRules.verdict(false, false, null, yt, own))       // background, can't check
        assertEquals(LaunchRules.Verdict.CONFIRMED, LaunchRules.verdict(false, false, "com.android.dialer", null, own))
        assertEquals(LaunchRules.Verdict.UNKNOWN, LaunchRules.verdict(false, false, own, null, own))
    }

    @Test fun onlyEvidenceSaysOpened() {
        for (v in LaunchRules.Verdict.entries) {
            val r = LaunchRules.message(v, "YouTube", false)
            val saysOpened = r.message.startsWith("Opened")
            // Only CONFIRMED (the app was seen in front) says "Opened"; LIKELY says "Opening" and is not marked verified.
            assertEquals(v.name, v == LaunchRules.Verdict.CONFIRMED, saysOpened)
            if (v == LaunchRules.Verdict.BLOCKED) assertFalse(r.success)
            if (v == LaunchRules.Verdict.UNKNOWN) assertFalse(r.verified)
        }
    }

    // ---------- accessibility ----------
    @Test fun accessibilityStatus() {
        val cls = "com.ultron.app.screen.ScreenReaderService"
        assertTrue(AccessStatus.listed("com.other/.X:com.ultron.app/com.ultron.app.screen.ScreenReaderService", own, cls))
        assertTrue(AccessStatus.listed("com.ultron.app/.screen.ScreenReaderService", own, cls))
        assertFalse(AccessStatus.listed("com.other/.X", own, cls))
        assertFalse(AccessStatus.listed(null, own, cls))
        assertEquals(AccessStatus.State.ON_NOT_CONNECTED, AccessStatus.state(listed = true, connected = false))
        assertEquals(AccessStatus.State.OFF, AccessStatus.state(listed = false, connected = false))
        assertEquals(AccessStatus.State.CONNECTED, AccessStatus.state(listed = true, connected = true))
    }

    @Test fun ambiguousTapsAreNotGuessed() {
        val items = listOf(AutomationRules.Item("OK", true), AutomationRules.Item("OK", true), AutomationRules.Item("Wi-Fi", true))
        assertTrue(AutomationRules.choose("ok", items) is AutomationRules.Choice.Many)
        assertEquals(AutomationRules.Choice.One(2), AutomationRules.choose("wifi", items))
        assertEquals(AutomationRules.Choice.None, AutomationRules.choose("bluetooth", items))
        // A label shown twice, but only one copy can be tapped: not ambiguous.
        assertEquals(AutomationRules.Choice.One(1), AutomationRules.choose("ok", listOf(AutomationRules.Item("OK", false), AutomationRules.Item("OK", true))))
    }

    @Test fun riskyTapsNeedConfirmation() {
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.Tap("delete")))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.Tap("send")))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.Tap("uninstall")))
        assertEquals(SafetyGate.Level.SAFE, SafetyGate.level(Command.Tap("wi-fi")))
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(Command.Tap("pay now")))
        assertTrue(Confirm.describe(Command.Tap("delete"), null, false) { h, m -> "$h:$m" }.first.contains("delete"))
    }

    @Test fun bankingAppsOpenOnlyOnRequest() {
        // Opening is your choice; acting inside (pay, read OTPs) stays blocked.
        assertEquals(SafetyGate.Level.SAFE, SafetyGate.level(p("open phonepe")!!))
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(p("pay 500 to ravi")!!))
    }

    // ---------- package visibility (Android 11+) ----------
    @Test fun manifestCanSeeLauncherApps() {
        val f = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }
        val queries = f.readText().substringAfter("<queries>").substringBefore("</queries>")
        assertTrue(queries.contains("android.intent.action.MAIN") && queries.contains("android.intent.category.LAUNCHER"))
        assertFalse("no broad QUERY_ALL_PACKAGES", f.readText().contains("QUERY_ALL_PACKAGES"))
    }

    @Test fun diagnosticsHaveAPhoneCategory() {
        com.ultron.app.diag.DiagLog.add(com.ultron.app.diag.DiagLog.Cat.PHONE, "launch com.google.android.youtube: LIKELY")
        assertNotNull(com.ultron.app.diag.DiagLog.entries(com.ultron.app.diag.DiagLog.Cat.PHONE).firstOrNull())
    }
}
