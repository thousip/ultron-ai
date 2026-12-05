package com.ultron.app.media

/**
 * Pure rules for the media agent. Unit-tested. Nothing here touches the phone.
 * A [Session] is what Android's MediaSession reports for one app (title/artist/state), read only when you ask.
 */
object MediaRules {
    enum class State { PLAYING, PAUSED, STOPPED, BUFFERING, OTHER }

    data class Session(val pkg: String, val app: String, val state: State, val title: String?, val artist: String?)

    /** Music apps people name, mapped to their real package ids (used only to FIND an existing session or app). */
    val KNOWN = mapOf(
        "spotify" to "com.spotify.music",
        "youtube music" to "com.google.android.apps.youtube.music",
        "youtube" to "com.google.android.youtube",
        "jiosaavn" to "com.jio.media.jiobeats",
        "gaana" to "com.gaana",
        "wynk" to "com.bsbportal.music",
        "apple music" to "com.apple.android.music",
        "amazon music" to "com.amazon.mp3",
    )

    /** Preferred apps for "play relaxing music" when you didn't name one (first installed wins). */
    val DEFAULT_ORDER = listOf("spotify", "youtube music", "jiosaavn", "gaana", "wynk", "amazon music", "apple music")

    fun packageFor(app: String?): String? = app?.let { KNOWN[it.trim().lowercase()] }

    /**
     * The session to act on. If [pkg] is given, only that app's session. Otherwise the playing one, else the most
     * recent paused one (Android lists sessions newest first).
     */
    fun pick(sessions: List<Session>, pkg: String? = null): Session? {
        val pool = if (pkg != null) sessions.filter { it.pkg == pkg } else sessions
        return pool.firstOrNull { it.state == State.PLAYING || it.state == State.BUFFERING }
            ?: pool.firstOrNull { it.state == State.PAUSED && !it.title.isNullOrBlank() }
            ?: pool.firstOrNull { it.state == State.PAUSED }
            ?: pool.firstOrNull()
    }

    /** "Shape of You by Ed Sheeran" / "Shape of You" / "a track" (never invents a name). */
    fun describe(s: Session?): String {
        val t = s?.title?.takeIf { it.isNotBlank() } ?: return "a track"
        val a = s.artist?.takeIf { it.isNotBlank() }
        return if (a != null) "\"$t\" by $a" else "\"$t\""
    }

    /** True if the track changed (for next/previous verification). */
    fun changed(before: Session?, after: Session?) =
        after != null && (before?.title != after.title || before?.artist != after.artist)

    /** Spoken "what's playing" answer. */
    fun nowPlaying(sessions: List<Session>, te: Boolean): String {
        val s = pick(sessions) ?: return if (te) "ఇప్పుడు ఏ పాటా ప్లే అవ్వడం లేదు." else "Nothing is playing right now, and no app has a paused song."
        val what = describe(s)
        return when (s.state) {
            State.PLAYING, State.BUFFERING -> if (te) "${s.app} లో $what ప్లే అవుతోంది." else "Playing $what in ${s.app}."
            State.PAUSED -> if (te) "${s.app} లో $what పాజ్‌లో ఉంది." else "$what is paused in ${s.app}. Say \"resume\" to continue it."
            else -> if (te) "${s.app} లో ఏదీ ప్లే అవ్వడం లేదు." else "${s.app} has $what loaded, but it isn't playing."
        }
    }
}
