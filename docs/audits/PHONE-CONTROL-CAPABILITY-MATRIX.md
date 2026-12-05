# Phone-control capability matrix

*2026-12-05 · branch `fix/ai-brain`. "Unit test" = the phrase is parsed into the right command by an automated test
(it does NOT prove the phone action works). Nothing here has been run on the OPPO A6x yet.*

**Status key:** ✅ code exists and unit-tested · 🆕 added in this fix · 🔒 needs a permission or setting you enable ·
⛔ Android does not allow it for a normal app · 📱 still needs the phone test.

ULTRON uses only normal Android APIs: intents, `AudioManager`, `CameraManager`, and the **ULTRON screen reader**
Accessibility service that you turn on yourself. No root, no shell, no hidden access.

## A. System navigation

| Command (example) | How it works | Needs | Status |
|---|---|---|---|
| "go back" | Accessibility `GLOBAL_ACTION_BACK` | 🔒 Phone control switch + Accessibility | ✅ 📱 |
| "go home" | Accessibility HOME; **🆕 without Accessibility: Android's Home intent** | nothing | ✅ 🆕 📱 |
| "open recent apps" | Accessibility RECENTS | 🔒 | ✅ 📱 |
| "open notifications" 🆕 / "pull down the notification panel" | Accessibility NOTIFICATIONS | 🔒 | ✅ 📱 |
| "open quick settings" | Accessibility QUICK_SETTINGS | 🔒 | ✅ 📱 |
| "lock the screen" | Accessibility LOCK_SCREEN (Android 9+) | 🔒 | ✅ 📱 |
| "take a screenshot" | Accessibility TAKE_SCREENSHOT | 🔒 | ✅ 📱 |
| "open app permissions" / "ULTRON settings" 🆕 | ULTRON's App info page | nothing | 🆕 📱 |

## B. Apps

| Command | How | Status |
|---|---|---|
| "open YouTube / WhatsApp / Chrome / Settings" | Installed launcher apps from `PackageManager`, matched by name (typos allowed), opened with the app's own launch intent. Banking/payment apps are refused. "I couldn't find an app called …" if missing. | ✅ 📱 |
| "open camera / phone / messages / maps / music / gallery / contacts / browser" | 🆕 If no app **label** matches (names differ per phone), Android's **role** intent opens the default app (camera, dialer, SMS, maps…). Only these exact words, so a typo never opens an unrelated app. | 🆕 📱 |

## C. Settings and hardware

| Command | How | Limits | Status |
|---|---|---|---|
| "open Wi-Fi / Bluetooth / location / display / sound / battery / apps settings" | Settings intents (Wi-Fi uses Android's Wi-Fi panel) | ⛔ An app can't switch Wi-Fi, Bluetooth, mobile data, airplane mode or location itself; ULTRON opens the page and says so. | ✅ 📱 |
| "turn on/off the flashlight" | `CameraManager.setTorchMode`, result checked by Android's torch callback | Needs a flash; no permission | ✅ 📱 |
| "increase / decrease / mute volume", "volume 50%" | `AudioManager`, volume read back | Do Not Disturb may block mute | ✅ 📱 |
| alarms, timers | Clock app via `AlarmClock` intents (alarm asks first) | | ✅ 📱 |

## D. Screen (Accessibility)

| Command | How | Safety | Status |
|---|---|---|---|
| "scroll down / up" | `ACTION_SCROLL_*` on the first scrollable node | | ✅ 📱 |
| "tap Settings" | Clicks one visible element whose label matches | Refused in banking/payment apps | ✅ 📱 |
| "what can I do here?" | Lists visible buttons | Read only on request | ✅ 📱 |
| "type hello" | Types into the focused field | **Asks first**; never into password fields | ✅ 📱 |
| "what's on my screen?" | Text you shared with the accessibility **shortcut** | Nothing read continuously; forgotten after 5 min | ✅ 📱 |

Turning it off: Settings → Phone control switch, or Android Settings → Accessibility → ULTRON screen reader → Off.

## E. Notifications

| Command | How | Privacy | Status |
|---|---|---|---|
| "read my notifications", "read my messages", "messages from Ravi" | `NotificationListenerService` you allow | OTP/banking notifications hidden; **never sent to Gemini** (not in AI context) | ✅ 🔒 📱 |
| "hide notifications from Instagram" | Filter list on the phone | | ✅ |

## F. Calls and messages

| Command | How | Status |
|---|---|---|
| "call Amma" | Finds the contact (🔒 Contacts permission, asked once), shows name + number, **you confirm**, then the **dialer opens**: you press Call | ✅ 📱 |
| "message Ravi saying I'm late" / "… on WhatsApp" | Shows recipient + text, **you confirm**, opens SMS/WhatsApp with the text: you press Send | ✅ 📱 |
| "reply to Ravi" → "reply 2" | Suggested replies, same confirm + Send | ✅ 📱 |

ULTRON never presses Call or Send itself.

## G. Media 🆕

| Command | How | Honesty | Status |
|---|---|---|---|
| "pause the music", "stop the music" | Standard media button (as from a headset) via `AudioManager.dispatchMediaKeyEvent` | Checks that playback stopped; if not, says the app didn't accept it | 🆕 📱 |
| "play", "resume the song" | Media PLAY key | Checks that something started playing | 🆕 📱 |
| "next song", "skip", "previous track" | Media NEXT / PREVIOUS keys | Can't be checked: says "sent", not "done" | 🆕 📱 |

## H. Maps 🆕

| Command | How | Status |
|---|---|---|
| "navigate to Charminar", "take me to the nearest petrol bunk" | Opens directions in Google Maps (`google.navigation:`) or any maps app (`geo:`); **you press Start**. ULTRON does not read your location. | 🆕 📱 |
| "where am I?" (current location) | **Not implemented.** Needs the location permission; left out on purpose (not requested). | ⛔ not built |

## I. Safety rules (SafetyGate)

- **Ask first:** calls, messages, alarms, typing, deleting memories/routines/lists, renaming/moving files.
- **Always blocked:** payments, banking apps, UPI, OTPs, PINs, passwords, card numbers, "send ₹500 to …".
- Every action returns an honest result (`ActionResult.verified` is true only when ULTRON read the result back).

## Not possible for a normal Android app (⛔)

Toggling Wi-Fi/Bluetooth/mobile data/airplane/location directly (Android 10+), pressing Call or Send for you
silently, reading other apps' private data, unlocking the phone, acting in banking apps (refused by ULTRON).
