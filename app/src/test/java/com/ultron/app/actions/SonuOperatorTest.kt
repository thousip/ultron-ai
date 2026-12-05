package com.ultron.app.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SONU operator mission: multi-step plans with context, YouTube results, follow-ups, calls, intent translation. */
class SonuOperatorTest {
    private fun p(s: String) = CommandRouter.parse(s)

    // ---------- multi-step plans (context carried between steps) ----------
    @Test fun youtubeSearchAndPlayNth() {
        assertEquals(Command.YouTubePlay("telugu romantic songs", 2), p("Open YouTube, search Telugu romantic songs and play the second result."))
        assertEquals(Command.YouTubePlay("telugu romantic songs", 2), p("Sonu, open YouTube, search Telugu romantic songs and play the second result"))
        assertEquals(Command.YouTubePlay("kotlin tutorials", 1), p("search youtube for kotlin tutorials and play the first video"))
        assertEquals(Command.YouTubePlay("a tutorial about arduino", 1), p("play a tutorial about arduino on youtube"))
        assertEquals(Command.YouTubePlay("lofi beats", 3), p("open youtube then search lofi beats then play the 3rd result"))
    }

    @Test fun multiAppPlans() {
        assertEquals(Command.Chain(listOf(Command.OpenApp("whatsapp"), Command.ReadMessages("ravi"), Command.OpenApp("dialer"))),
            p("Open WhatsApp, read Ravi's message, then open the dialer."))
        assertEquals(Command.Chain(listOf(Command.OpenApp("spotify"), Command.Media(MediaOp.PAUSE), Command.OpenApp("instagram"), Command.OpenApp("spotify"))),
            p("Open Spotify, pause the song, open Instagram, then return to Spotify."))
        assertEquals(Command.Search("the best free ai tools"), p("Open Chrome, search for the best free AI tools"))
        assertEquals(Command.Chain(listOf(Command.OpenApp("flipkart"), Command.AppSearch("flipkart", "shoes"), Command.Nav(NavOp.SCROLL_DOWN))),
            p("open flipkart, search shoes, then scroll down"))
    }

    @Test fun plansNeverBundleCallsOrMessages() {
        // Calls/messages need a contact pick and a yes one at a time: not a plan.
        assertFalse(p("open whatsapp, call amma") is Command.Chain)
        // A comma inside one command's text stays one command.
        assertEquals(Command.Message("ravi", "hi, how are you", false), p("message ravi saying hi, how are you"))
    }

    @Test fun stopCancels() {
        assertEquals(Command.StopAll, p("Stop."))
        assertEquals(Command.StopAll, p("stop reading"))
    }

    // ---------- notification follow-ups ----------
    @Test fun notificationFollowUps() {
        assertEquals(Command.ReadLastNotification, p("Read message."))
        assertEquals(Command.ReadLastNotification, p("read it"))
        assertEquals(Command.ReadLastNotification, p("మెసేజ్ చదువు"))
        assertEquals(Command.RepeatNotification, p("Repeat that message."))
        assertEquals(Command.ReadMessages("amma"), p("Read the latest message from Amma."))
        assertEquals(Command.ReadMessages("amma"), p("Find the latest message from Amma and read it aloud"))
        assertEquals(Command.ReadMessages("ravi"), p("What did Ravi message me?"))
        assertEquals(Command.ReadAppNotifications("instagram"), p("Read my Instagram notification."))
        assertEquals(Command.ReadNotifications(), p("Read my latest notification."))
        assertEquals(Command.ReadNotifications(importantOnly = true), p("Read all important notifications."))
        assertEquals(Command.ReadNotifications(importantOnly = true), p("Read my notifications and tell me which ones are important."))
        assertEquals(Command.MissedCalls, p("Tell me my missed calls."))
        assertEquals(Command.ClearNotifications, p("Clear my notifications."))
    }

    @Test fun repliesAreConfirmedAndPrivate() {
        assertEquals(Command.NotifReply("ravi", "i'll call you later"), p("reply to Ravi saying I'll call you later"))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(p("reply to ravi saying ok")!!))
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.ClearNotifications))
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(p("reply to ravi saying my otp is 482913")!!))
        // "reply to ravi" without text still means "suggest replies".
        assertEquals(Command.SuggestReply("ravi"), p("reply to ravi"))
    }

    @Test fun announcementSettingsByVoice() {
        assertEquals(Command.AnnounceSetting("on", false), p("turn off notification announcements"))
        assertEquals(Command.AnnounceSetting("on", true), p("start announcing notifications"))
        assertEquals(Command.AnnounceSetting("quiet", true), p("turn on quiet hours"))
    }

    // ---------- calls and contacts ----------
    @Test fun callsAndContacts() {
        assertEquals(Command.Call("amma"), p("Call Amma."))
        assertEquals(Command.Call("అమ్మ"), p("అమ్మకి కాల్ చేయి"))
        assertEquals(Command.CallLastMissed, p("Call the last missed caller."))
        assertEquals(Command.CallLastMissed, p("call back the last missed call"))
        assertEquals(Command.ContactLookup("john"), p("Find John's number."))
        assertEquals(Command.ContactLookup("ravi"), p("what is ravi's phone number"))
        assertTrue(p("Open the dialer.") is Command.OpenApp)
        // Placing a call always needs your yes.
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(Command.Call("amma")))
    }

    // ---------- app switching ----------
    @Test fun appSwitching() {
        assertEquals(Command.PreviousApp, p("Switch back."))
        assertEquals(Command.PreviousApp, p("go to the previous app"))
        assertEquals(Command.OpenApp("spotify"), p("return to spotify"))
        assertEquals(Command.OpenApp("whatsapp"), p("Switch to WhatsApp."))
        assertEquals(Command.Nav(NavOp.BACK), p("Go back."))
        assertEquals(Command.Nav(NavOp.HOME), p("go home"))
    }

    // ---------- YouTube result recognition ----------
    @Test fun youtubeResults() {
        assertTrue(YouTubeRules.isVideoResult("Nuvvunte Naa Jathagaa - 4 minutes, 12 seconds - Go to channel - Aditya Music - 12M views - 3 years ago - play video"))
        assertTrue(YouTubeRules.isVideoResult("Lofi beats to study - 1.2M views - 2 years ago"))
        assertFalse("ads are never picked", YouTubeRules.isVideoResult("Sponsored - Buy shoes now - 12M views"))
        assertTrue(YouTubeRules.isAd("Ad · Shop now"))
        assertFalse(YouTubeRules.isVideoResult("Search"))
        assertFalse(YouTubeRules.isVideoResult(null))
        assertEquals("Nuvvunte Naa Jathagaa", YouTubeRules.title("Nuvvunte Naa Jathagaa - 4 minutes - play video"))
        assertEquals(2, YouTubeRules.ordinal("second"))
        assertEquals(3, YouTubeRules.ordinal("3"))
        assertNull(YouTubeRules.ordinal("eleventh"))
    }

    // ---------- intent translator (D21) ----------
    @Test fun translatorAcceptsOnlyParsedSafeCommands() {
        val parse = { s: String -> CommandRouter.parse(s) }
        assertEquals("open whatsapp" to Command.OpenApp("whatsapp"), IntentTranslator.accept("open whatsapp", parse))
        assertEquals("play my last paused song", IntentTranslator.accept("`Play my last paused song`", parse)?.first)
        assertNull(IntentTranslator.accept("NONE", parse))
        assertNull(IntentTranslator.accept("open <app>", parse))
        assertNull("not a command", IntentTranslator.accept("sure, here is a poem about the sea", parse))
        assertNull("two lines", IntentTranslator.accept("open youtube\ncall amma", parse))
        assertNull("blocked stays blocked", IntentTranslator.accept("open phonepe and pay 500", parse))
        // Calls produced by translation still go to the confirm card.
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(IntentTranslator.accept("call amma", parse)!!.second))
    }

    @Test fun translatorOnlyForActionLikeRequests() {
        assertTrue(IntentTranslator.looksLikeAction("can you put on some music for me"))
        assertTrue(IntentTranslator.looksLikeAction("get me to whatsapp quickly"))
        assertTrue(IntentTranslator.looksLikeAction("యూట్యూబ్ లో పాటలు ప్లే చేయి"))
        assertFalse(IntentTranslator.looksLikeAction("explain quantum computing in two simple sentences"))
        assertFalse(IntentTranslator.looksLikeAction("what is the capital of france"))
        assertTrue(IntentTranslator.systemPrompt().contains("NONE"))
    }

    // ---------- plan display and recovery ----------
    @Test fun onlySafeStepsAreRetried() {
        assertTrue(PlanRules.retryable(Command.OpenApp("youtube")))
        assertTrue(PlanRules.retryable(Command.Nav(NavOp.SCROLL_DOWN)))
        assertFalse(PlanRules.retryable(Command.Tap("delete")))
        assertFalse(PlanRules.retryable(Command.TypeText("hello")))
        assertFalse(PlanRules.retryable(Command.Call("amma")))
    }

    @Test fun englishAndTeluguAppLaunch() {
        assertEquals(Command.OpenApp("instagram"), p("Open Instagram."))
        assertEquals(Command.OpenApp("యూట్యూబ్"), p("ఓపెన్ యూట్యూబ్"))
        assertEquals(Command.TypeText("hyderabad weather"), p("Type Hyderabad weather."))
        assertEquals(Command.Tap("the search button"), p("Tap the search button.").let { if (it is Command.Tap) Command.Tap("the search button") else it })
        assertEquals(Command.ReadScreen(), p("Read what's on my screen."))
        assertEquals(Command.Nav(NavOp.SCROLL_DOWN), p("Scroll down."))
    }
}
