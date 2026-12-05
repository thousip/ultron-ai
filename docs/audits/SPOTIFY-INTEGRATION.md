# Spotify integration

*2026-12-05 · Code: `media/MediaAgent.kt`, `media/MediaRules.kt`, `actions/ActionExecutor.kt` (resume, playSearch, mediaSession, appSearch), `actions/GoalRouter.kt`.*

## Methods investigated

| Method | Use in ULTRON | Why |
|---|---|---|
| Android MediaSession / MediaController | **Used** | Standard API (lock-screen player). Shows the real title, artist and play state, and controls play/pause/skip. Needs **Notification access**, which ULTRON already asks for. No account and no internet needed. |
| Media button key events | **Used as fallback** | When no session exists yet, a Play key makes the last music app resume its last track (like a headset button). |
| `MEDIA_PLAY_FROM_SEARCH` intent | **Used** | Android's standard "play X" request, the one Google Assistant uses. Spotify accepts it. |
| `spotify:search:` deep link | **Used** | Opens Spotify's own search when play-from-search doesn't start playback. |
| Spotify App Remote SDK | **Not used** | Needs a Spotify developer app (client ID + package/SHA fingerprint registration), the SDK AAR and the user's Spotify login. That's an external authorization; see Blockers. |
| Spotify Web API | **Not used** | OAuth login, plus Premium for playback control. Same blocker. |

## "Sonu, open Spotify and play my last paused song"

1. `GoalRouter` → `MediaResume(app = "spotify")`, one goal and not "open app".
2. A Spotify session already exists → `play()` → wait (max 3.5 s) for state PLAYING → "Resumed "Tum Hi Ho" by Arijit Singh in Spotify."
3. No session → open Spotify (checked launch) → wait (max 5 s) for its session → `play()` → verify.
4. Still nothing → send the Play media key → verify through the session (or `isMusicActive` without access).
5. Nothing worked → "I couldn't find a paused song to resume in Spotify. Want something else? Say "play" and a song…"

Every wait is bounded; there are no endless retries. ULTRON never says "playing" without seeing PLAYING. Without Notification access it says it can't see the song.

## Other commands
"what song is playing", "pause music", "skip this song", "previous track" (all checked against the session),
"play Arijit Singh on Spotify", "play relaxing music" (Spotify first if installed), "search Spotify for …".

## Blockers (need you)
- **Notification access** for ULTRON (Alerts panel → Allow), so ULTRON can see and verify songs.
- Library and playlist control by name ("play my Liked Songs") needs the Spotify SDK + your Spotify login + a registered Spotify developer app. That's possible later, but only with your account authorization.

## Tests
Unit: `AgentGoalsTest` (parsing, session choice, track naming, change detection). Device: DEVICE-TEST-PLAN A-1…A-5, A-14 (pending).
