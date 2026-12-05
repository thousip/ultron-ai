# YouTube integration

*2026-12-05 · Code: `ActionExecutor.appSearch`, `GoalRouter`, media agent for playback.*

| Request | What happens | Verified by |
|---|---|---|
| "Search YouTube for Kotlin tutorials" / "find Telugu lo-fi music on YouTube" / "open YouTube and search for …" | `ACTION_SEARCH` with the query, sent to the YouTube app; fallback: the `youtube.com/results` link in the YouTube app; if YouTube isn't installed, the same link in the browser | Launch check (Accessibility sees YouTube, or ULTRON's screen was covered) |
| "Play a tutorial about Arduino on YouTube" | YouTube has no public "play from search", so its **real results** open | Launch check |
| "… and open the best result" | Results open. ULTRON does **not** auto-tap "the best": the top items are often ads/sponsored and "best" is your call. With Accessibility on: "tap <title>" | Tap result (never guesses between equal matches) |
| Pause / play / next while a video plays | Media session controls | State / title change |

Results are YouTube's own; ULTRON makes none up. No YouTube Data API key is used (none is needed for this).

Tests: `AgentGoalsTest.appSearches`, `playBySearch`. Device: DEVICE-TEST-PLAN A-6, A-7 (pending).
