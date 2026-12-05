package com.ultron.app.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import com.ultron.app.panels.NotifListener
import kotlinx.coroutines.delay

/**
 * Reads and controls Android media sessions (Spotify, YouTube Music, …) — the same API the lock-screen player uses.
 * Android allows this only for apps you gave "Notification access" (ULTRON already asks for it for the Alerts panel).
 * Read on request only; titles are never stored or sent anywhere.
 */
class MediaAgent(private val ctx: Context) {
    /** Active sessions, newest first. Null = no Notification access (Android refuses). */
    fun controllers(): List<MediaController>? = try {
        ctx.getSystemService(MediaSessionManager::class.java)
            ?.getActiveSessions(ComponentName(ctx, NotifListener::class.java))
    } catch (_: SecurityException) { null } catch (_: Exception) { null }

    fun session(c: MediaController): MediaRules.Session {
        val st = when (c.playbackState?.state) {
            PlaybackState.STATE_PLAYING -> MediaRules.State.PLAYING
            PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING -> MediaRules.State.BUFFERING
            PlaybackState.STATE_PAUSED -> MediaRules.State.PAUSED
            PlaybackState.STATE_STOPPED, PlaybackState.STATE_NONE -> MediaRules.State.STOPPED
            else -> MediaRules.State.OTHER
        }
        val md = c.metadata
        val label = try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(c.packageName, 0)).toString() } catch (_: Exception) { c.packageName }
        return MediaRules.Session(
            c.packageName, label, st,
            md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
        )
    }

    fun sessions(): List<MediaRules.Session>? = controllers()?.map { session(it) }

    fun controllerFor(s: MediaRules.Session): MediaController? = controllers()?.firstOrNull { it.packageName == s.pkg }

    /** Polls (bounded) until [ok] holds for the session of [pkg] (any app if null). Returns that session or null. */
    suspend fun waitFor(pkg: String?, timeoutMs: Long, ok: (MediaRules.Session) -> Boolean): MediaRules.Session? {
        val until = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < until) {
            sessions()?.filter { pkg == null || it.pkg == pkg }?.firstOrNull(ok)?.let { return it }
            delay(250)
        }
        return null
    }
}
