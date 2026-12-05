# v0.13 phone checklist (short)

Full plan with every case: [audits/DEVICE-TEST-PLAN.md](audits/DEVICE-TEST-PLAN.md). Write ✅ / ❌ and what ULTRON said.

## Before you start
1. Install the newest green build (43 or later): `ULTRON-buildNN.apk` or the `-release` one, **over** the old app. Android should say "Update".
2. Settings → About shows **0.13.NN** (NN = the build number).
3. Allow **Notification access** (Alerts panel → Allow).
4. Settings → Phone control → **Voice phone control ON**, then turn on **ULTRON screen reader** in Accessibility. If it's greyed out: App info → ⋮ → Allow restricted settings.
5. Settings → Phone control: every line in the checklist should say ✓.

## The 12 must-pass tests
| # | Say | Expected | ✅/❌ | ULTRON said |
|---|---|---|---|---|
| 1 | "Open YouTube" | YouTube opens; "Opened YouTube." | | |
| 2 | "Take me to Settings" | Settings opens | | |
| 3 | "Go back", then "go home" | Back, then the home screen | | |
| 4 | "Turn on flashlight" / "turn off flashlight" | Torch on / off | | |
| 5 | "Increase volume" | Volume up, new % said | | |
| 6 | Pause a Spotify song, then: "open Spotify and play my last paused song" | Same song resumes and is named | | |
| 7 | "What song is playing?" | Real title and artist | | |
| 8 | "Search YouTube for Kotlin tutorials" | YouTube results | | |
| 9 | "Search shoes on Flipkart" (or any shopping app you have) | App opens with "shoes" searched | | |
| 10 | "Find petrol stations near me" | Maps shows results | | |
| 11 | "Prepare a WhatsApp message to <a contact> saying hi" | Confirm card → WhatsApp with "hi"; nothing sent | | |
| 12 | "Explain quantum computing in two simple sentences" | A real Gemini answer | | |

## Update safety
| # | Check | Expected | ✅/❌ |
|---|---|---|---|
| U-1 | Old chat, memories and settings after the update | Still there | |
| U-2 | Wake word "Sonu" still works (if you use it) | As before | |

When all must-pass tests are ✅, say "publish v0.13" and I'll create the GitHub Release from this build.
If any fails: send me a screenshot of Settings → Diagnostics → Phone control.
