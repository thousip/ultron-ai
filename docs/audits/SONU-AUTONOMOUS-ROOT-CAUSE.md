# SONU autonomous behaviour: root-cause audit

*2026-12-05 · Audited: `main` at `c2898c5` (v0.13 RC). Installed on the phone: **versionCode 44**, the latest build
(read with `cmd package list packages --show-versioncode`). So the reported problems apply to current code, not an old APK.
Phone permission state couldn't be read from Termux (Android denies `dumpsys`/secure settings to that user).*

## The pipeline (traced in code)

```
"Sonu" (WakeService, Vosk) → WakeBus.wake → UltronViewModel micTap → SpeechInput.onFinal(text)
  → handleUserText(text) → BrainRouter.stripWake → CommandRouter.parse(text)
      ├─ Command  → SafetyGate → runCommand/execute → ActionExecutor / FeatureExecutor → ActionResult → respond (TTS)
      └─ null     → converse() → CompanionBrain / Gemini → respond (TTS)
```
Typed text, mic and wake word all use this one path (verified: `onFinal` → `handleUserText`; no other caller of `converse`).

## Confirmed issues

| # | Issue | Source | Effect | Fix |
|---|---|---|---|---|
| R1 | **Unrecognised phrasings become chat.** The parser is phrase-based; anything it doesn't know goes to Gemini, whose persona says "You cannot control the phone". | `CommandRouter.parse` → `null` → `UltronViewModel.converse`; `GeminiRequest.PERSONA` | The main symptom: "Sonu answers but doesn't do it". Natural or Telugu phrasing ("put on some music", "can you get me to WhatsApp") gets an answer, not an action. | **Intent translator (D21):** for action-like requests the parser misses, Gemini maps the user's own words onto ULTRON's fixed command grammar. The result goes through the same parser + SafetyGate; sensitive steps still ask. Only for text the user typed or said, never notification/screen/web text. |
| R2 | **Multi-part sentences lose context.** "Open YouTube, search X and play the second result": commas aren't split, and "search X" alone means web search. | `CommandRouter.parse` (splits only on "then") | Wrong action or chat | Comma/"and then" chains with **context carry** (a step's app applies to the next "search …"/"play the Nth result"). |
| R3 | **Notifications are never announced.** `NotifListener` stores them for the panel but never speaks. | `panels/NotifListener.kt` `add()` | No "Ravi sent you a WhatsApp message" | `notify/Announcer` (queue, dedupe, quiet hours, in-call deferral, wake-mic handoff) + settings + "read message", "repeat that message". |
| R4 | **No "read it" follow-up, no reply through the notification, can't clear.** | — | — | ReadLastNotification, RepeatNotification, NotifReply via RemoteInput (asks first), ClearNotifications (asks first), "read my Instagram notification", "read the latest message from Amma". |
| R5 | **Calls stop at the dialer.** `dial()` opens `ACTION_DIAL`, so the user presses Call. No call permission. | `ActionExecutor.dial`, manifest | "Call Amma" never calls | `CALL_PHONE` (asked at first call) + `ACTION_CALL` **after the confirm card**. Verified via `AudioManager.mode == IN_CALL`; falls back to the dialer if denied. Plus "find John's number" and "call the last missed caller". |
| R6 | **YouTube "play the 2nd result" not possible.** Results only open; the "…and play the first video" tail was dropped. | `GoalRouter.PICK_TAIL` | Search, then stop | YouTube result picker (Accessibility): recognises video results by their description, skips ads/sponsored, taps the Nth one, and verifies playback via the media session. |
| R7 | **"Return to Spotify" / "previous app" unsupported.** | — | Parsed as an app called "previous app" | App history of verified launches; "switch back", "return to X". |
| R8 | **Phone-control commands answered with setup text.** Back/scroll/tap need the Accessibility service; when it's off, the reply is an instruction. That's correct but looks like "answering". | `FeatureExecutor.control` | Felt as "not executing" | Setup screen lists every permission with a direct button, and status checks are done before acting. On the phone: turn it on (checklist). |
| R9 | Background launch block (fixed in v0.13), media resume (v0.13): kept, regression-tested. | — | — | — |

## Not changed (working, kept)
Wake word (Vosk), speech recognition, TTS, Gemini chat, character UI and animations, signing, data.
