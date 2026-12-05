# ULTRON v0.13 — release candidate (build #43 or newer)

**Status: release candidate, NOT phone-tested.** It becomes a release only after the [v0.13 phone checklist](PHONE-CHECKLIST-v0.13.md) passes and you approve it. No GitHub Release has been published.

## Which APK to install
| Artifact | File | Use |
|---|---|---|
| **ultron-apk** | `ULTRON-buildNN.apk` | Default. Same kind of build as every earlier test build. |
| **ultron-apk-release** | `ULTRON-buildNN-release.apk` | Optional: release-optimised, so the UI and animations run faster. Same key and same package, so it also installs as an **update**. |

Both are signed with the ULTRON key (certificate SHA-256 `9a3fe9c9…`). CI now **fails** if either APK has any other signature. Install over the old app: don't uninstall, so your data stays.

## Fixed
- **"Open YouTube" didn't open apps reliably.** ULTRON said "Opening YouTube" even when Android silently blocked the launch. It now opens apps from its visible screen and says "Opened" only with evidence; otherwise it explains why. Details: [PHONE-CONTROL-BUG-REPORT](audits/PHONE-CONTROL-BUG-REPORT.md).
- "Take me to Settings" opened map directions; "open YouTube for me", "I want to open YouTube" and "ఓపెన్ యూట్యూబ్" weren't understood.
- **Stop** now also cancels a Gemini answer that is still loading.

## New: the agent layer
- **Music (Spotify, YouTube Music and others):** "open Spotify and play my last paused song", "what song is playing", "skip", "previous track", "play Arijit Singh on Spotify", "play relaxing music". Results are checked through Android's media session, and the real song is named. Needs **Notification access**.
- **Search inside apps:** YouTube, Spotify, YouTube Music and Play Store directly. **Any app with a search box** ("search shoes on Flipkart") with Phone control + screen reader ON.
- **Maps:** "find petrol stations near me", "find a nearby petrol station and open directions".
- **Messaging:** "prepare a WhatsApp message to Ravi saying hi" (you still press Send).
- **Your app memory:** nicknames ("when I say gram, open Instagram") and preferred music app ("my music app is Spotify").
- **Visible plan** for multi-step requests (✓ ▶ ✗ in the Status panel). Chains like "open Settings then read the screen".
- **Safer taps:** never guesses between two matching buttons; delete/send/buy/call buttons need your "yes".
- **Setup checklist** (Settings → Phone control) and **Diagnostics → Phone control**.

## Privacy and safety
- No new permissions. Notification access (already optional) is now also used to see and check songs; song titles are never stored or sent.
- Gemini never chooses phone actions (D19). The screen is read only when you ask (D20).
- Unchanged: never sends messages, calls, pays or types passwords by itself; banking apps are blocked.

## Not included (honest)
Spotify playlists or Liked Songs by name (needs a Spotify developer app and your login), reading and summarising many web pages, Maps travel times, and tapping unlabelled icons.

## Build facts
Version `0.13.<build>`, package `com.ultron.app`, arm64-v8a. CI: unit tests, debug + release APKs, Android lint (0 errors), signature gate.
Docs: [capability matrix](audits/APP-CAPABILITY-MATRIX.md), [device test plan](audits/DEVICE-TEST-PLAN.md), [implementation report](audits/IMPLEMENTATION-REPORT.md).
