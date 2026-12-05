# v0.15 phone checklist: OPPO A6x · Android 16 · ColorOS

**Status: NOT DEVICE-TESTED.** Each line below must be done on the phone. Write ✅ / ❌ and what SONU said.
After every failure, open Settings → Diagnostics → **App launch** and screenshot the newest entry.

## Before you start
1. Install the newest green build (48 or later) **over** the current app: `ULTRON-buildNN.apk` or the `-release` one. Don't uninstall.
2. Settings → About shows **0.15.NN**.
3. Recommended for launch confirmation: Apps panel → **Allow usage access**, and/or Settings → Phone control → screen reader ON.
   Without them SONU can only say "Opening…", not "Opened".

## Critical (from the mission)
| # | Do | Expected | ✅/❌ | Diagnostics result |
|---|---|---|---|---|
| L-1 | Tap the **All Apps** chip in the new bar, then tap **YouTube** | YouTube opens | | |
| L-2 | Say "Sonu, open YouTube" | YouTube opens; SONU says "Opened YouTube" (or "Opening" without Usage access) | | |
| L-3 | Say "Sonu, open Spotify" | Spotify opens | | |
| L-4 | Say "Sonu, open WhatsApp" | WhatsApp (not Business) opens | | |
| L-5 | ULTRON on screen, type "open instagram" | Instagram opens | | |
| L-6 | ULTRON in the **background**, say "Sonu" (wake word), then "open YouTube" | Opens, or a **"Tap to open YouTube"** notification appears and tapping it opens YouTube | | |
| L-7 | Open Chrome yourself, come back to ULTRON, say "open the app I used before" | Chrome opens | | |
| L-8 | In the library, type "spo" in the search box | Spotify shows; tap → opens | | |
| L-9 | Tap the **Music** chip → tap an app | It opens | | |
| L-10 | Long-press WhatsApp → Add to favourites; tap the **Favourites** chip → tap it | Opens; the favourite is still there after a phone restart | | |
| L-11 | "+ New folder" → "Daily" → long-press 2 apps → Add to "Daily"; restart the phone | The folder keeps both apps | | |
| L-12 | "Open Instagram, then return to Spotify" | Plan shows 2 steps in the Tasks panel; both apps open in turn | | |
| L-13 | Start "open youtube, search lofi and play the second result", say/tap **Stop** | Stops; the chip shows "Cancelled" | | |
| L-14 | Get a WhatsApp message | "You received a WhatsApp message from …" | | |

## More launch checks
| # | Say | Expected | ✅/❌ |
|---|---|---|---|
| M-1 | "Open Google Play Store" | Play Store | |
| M-2 | "Open ChatGPT" / "Open my files" / "Open camera" / "Open settings" | Each opens | |
| M-3 | "Open YouTube Music" | YT Music | |
| M-4 | "Open PhonePe" | PhonePe opens (you chose it); "pay 500 to Ravi" is still refused | |
| M-5 | "యూట్యూబ్ ఓపెన్ చేయి" | YouTube | |
| M-6 | "Open face" | SONU asks: Facebook or Facebook Lite | |
| M-7 | "I want to listen to music" | Your music resumes and the song is named | |
| M-8 | "Open my files and find the latest PDF" | Files opens with "pdf" searched | |

## If launches fail
Send the Diagnostics → App launch screenshot. The result tells us which case it is:
- **BLOCKED**: ColorOS blocked it while ULTRON was in front. Check Phone Manager → Privacy → App launch / associated launch for ULTRON.
- **UNKNOWN**: ULTRON was in the background; use the "Tap to open" notification.
- **REFUSED**: Android refused the start (the reason is in Diagnostics → Phone control).
- **NOT_FOUND** / **AMBIGUOUS**: a naming problem. Tell me the app's exact name.
