package com.ultron.app.actions

import com.ultron.app.media.MediaRules
import com.ultron.app.media.MediaRules.Session
import com.ultron.app.media.MediaRules.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Outcome-oriented requests (GoalRouter) and the media agent's pure rules. */
class AgentGoalsTest {
    private fun p(s: String) = CommandRouter.parse(s)

    // ---------- music goals ----------
    @Test fun resumeLastPausedSong() {
        assertEquals(Command.MediaResume("spotify"), p("Sonu, open Spotify and play my last paused song"))
        assertEquals(Command.MediaResume(null), p("play my last paused song"))
        assertEquals(Command.MediaResume("spotify"), p("Resume Spotify."))
        assertEquals(Command.MediaResume("youtube music"), p("resume yt music"))
        // Plain "resume the song" keeps the simple media key path.
        assertEquals(Command.Media(MediaOp.PLAY), p("resume the song"))
    }

    @Test fun playBySearch() {
        assertEquals(Command.PlaySearch("arijit singh", "spotify"), p("play arijit singh on spotify"))
        assertEquals(Command.PlaySearch("songs by arijit singh", null), p("Play songs by Arijit Singh"))
        assertEquals(Command.PlaySearch("relaxing music", null), p("Play relaxing music."))
        assertEquals(Command.Media(MediaOp.PLAY), p("play music"))
        assertNull("chat, not a song", p("play a game with me"))
        // YouTube has no play-from-search: results open, then the first real video is tapped (YouTubePlay).
        assertEquals(Command.YouTubePlay("a tutorial about arduino", 1), p("play a tutorial about arduino on youtube"))
    }

    @Test fun nowPlayingAndControls() {
        assertEquals(Command.MediaNowPlaying, p("What song is playing?"))
        assertEquals(Command.MediaNowPlaying, p("what's playing"))
        assertEquals(Command.Media(MediaOp.NEXT), p("Skip this song."))
        assertEquals(Command.Media(MediaOp.PREVIOUS), p("Go to the previous track."))
        assertEquals(Command.Media(MediaOp.PAUSE), p("Pause music."))
    }

    // ---------- search inside apps ----------
    @Test fun appSearches() {
        assertEquals(Command.AppSearch("youtube", "telugu lo-fi songs"), p("Open YouTube and search for Telugu lo-fi songs."))
        assertEquals(Command.AppSearch("youtube", "kotlin tutorials"), p("Search YouTube for Kotlin tutorials."))
        assertEquals(Command.AppSearch("youtube", "telugu lo-fi music"), p("find Telugu lo-fi music on YouTube"))
        assertEquals(Command.AppSearch("spotify", "arijit singh"), p("Search for Arijit Singh on Spotify."))
        assertEquals(Command.Search("free android development tools"), p("open chrome and search free android development tools"))
        assertEquals(Command.AppSearch("play store", "notes app"), p("search play store for notes app"))
    }

    @Test fun places() {
        assertEquals(Command.Navigate("petrol station"), p("Find a nearby petrol station and open directions."))
        assertEquals(Command.PlaceSearch("petrol stations"), p("find petrol stations near me"))
        assertEquals(Command.PlaceSearch("hospital"), p("find the nearest hospital"))
    }

    @Test fun messagingAndNotifications() {
        assertEquals(Command.Message("ravi", "hi", true), p("Prepare a WhatsApp message to Ravi saying hi"))
        assertEquals(Command.Message("my friend", "", true), p("Prepare a WhatsApp message to my friend"))
        assertEquals(Command.ReadNotifications(), p("Read my latest notification."))
        // Sending is never silent: messages always need confirmation.
        assertEquals(SafetyGate.Level.CONFIRM, SafetyGate.level(p("Prepare a WhatsApp message to Ravi saying hi")!!))
    }

    @Test fun openAndThenDoSomething() {
        assertEquals(Command.Chain(listOf(Command.OpenApp("youtube"), Command.Nav(NavOp.SCROLL_DOWN))), p("open youtube and scroll down"))
        // "and" inside an app name is not split.
        assertTrue(p("open tom and jerry") is Command.OpenApp)
    }

    @Test fun generalQuestionsStillGoToTheAi() {
        assertNull(p("Explain quantum computing in two simple sentences."))
        assertNull(p("Find me a good Kotlin course"))
    }

    @Test fun sensitiveSearchesBlocked() {
        assertEquals(SafetyGate.Level.BLOCKED, SafetyGate.level(Command.AppSearch("youtube", "my otp 482913 code")))
        assertEquals(SafetyGate.Level.SAFE, SafetyGate.level(Command.AppSearch("youtube", "kotlin")))
    }

    // ---------- media rules ----------
    private val spotifyPaused = Session("com.spotify.music", "Spotify", State.PAUSED, "Tum Hi Ho", "Arijit Singh")
    private val ytPlaying = Session("com.google.android.youtube", "YouTube", State.PLAYING, "Lo-fi mix", null)

    @Test fun pickSessions() {
        assertEquals(ytPlaying, MediaRules.pick(listOf(spotifyPaused, ytPlaying)))                 // playing wins
        assertEquals(spotifyPaused, MediaRules.pick(listOf(spotifyPaused, ytPlaying), "com.spotify.music"))
        assertNull(MediaRules.pick(listOf(ytPlaying), "com.spotify.music"))                        // never another app's song
        assertNull(MediaRules.pick(emptyList()))
    }

    @Test fun describeNeverInventsATitle() {
        assertEquals("\"Tum Hi Ho\" by Arijit Singh", MediaRules.describe(spotifyPaused))
        assertEquals("\"Lo-fi mix\"", MediaRules.describe(ytPlaying))
        assertEquals("a track", MediaRules.describe(spotifyPaused.copy(title = null)))
    }

    @Test fun nowPlayingText() {
        assertTrue(MediaRules.nowPlaying(listOf(spotifyPaused), false).contains("paused in Spotify"))
        assertTrue(MediaRules.nowPlaying(listOf(ytPlaying), false).startsWith("Playing"))
        assertTrue(MediaRules.nowPlaying(emptyList(), false).startsWith("Nothing"))
    }

    @Test fun trackChangeDetection() {
        assertTrue(MediaRules.changed(spotifyPaused, spotifyPaused.copy(title = "Channa Mereya")))
        assertFalse(MediaRules.changed(spotifyPaused, spotifyPaused.copy(state = State.PLAYING)))
        assertFalse(MediaRules.changed(spotifyPaused, null))
    }

    @Test fun knownMusicPackages() {
        assertEquals("com.spotify.music", MediaRules.packageFor("Spotify"))
        assertNull(MediaRules.packageFor("winamp"))
        assertNull(MediaRules.packageFor(null))
    }
}
