# M5 phone test checklist: offline wake word "Sonu" (version 0.6.x)

Honest limitation: the free offline Vosk model has no word "Sonu". ULTRON listens for the closest sounds it knows
("so new" / "sonny") and wakes only when that is said ON ITS OWN. Say "Sonu" clearly, then pause.

| # | Do | Expected |
|---|---|---|
| 1 | Settings → Wake word → Download (Wi-Fi) | Progress %, then "Wake model installed and checked ✓" |
| 2 | Tap "Wake word: OFF" | Mic permission (if not yet), notifications permission (Android 13+). Notification "ULTRON wake word — Listening…"; top bar "👂 Sonu"; Android's green mic dot |
| 3 | ULTRON open, say "Sonu" | ULTRON starts listening (LISTENING animation). Say "open YouTube" → works |
| 4 | Say a sentence containing "so new" | Should NOT wake (write down false wakes) |
| 5 | Go to the home screen of the phone, say "Sonu" | "Heard Sonu — tap to talk" notification; tapping opens ULTRON listening |
| 6 | Screen off for 1 minute | Notification says "Paused while the screen is off"; no green mic dot when screen is back… then resumes |
| 7 | Settings: "Listen only while screen is on: NO" | Keeps listening with screen off (more battery) |
| 8 | Battery below 15 % (not charging) | "Paused: battery below 15 %" |
| 9 | Notification "Stop" button | Listening stops; chip disappears |
| 10 | Reopen ULTRON after closing it (wake was ON) | Listening restarts automatically |
| 11 | Leave it on for 1 hour | Note battery % used (Settings → Battery → ULTRON) |
| 12 | Delete wake model | Wake word off, model removed |

Not possible on Android 14+: starting the microphone service after a reboot by itself. Open ULTRON once after rebooting.
