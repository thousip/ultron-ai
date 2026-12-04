# Implementation plan

*Written 2026-12-04, for the OPPO CPH2823 / A6x 5G, Android 16, ColorOS, arm64.*

## Visual design (from your character reference)

Your reference image is kept privately at `~/ultron-private/` and is **never committed** (decision D6). The design follows it:

| Element | In the app |
|---|---|
| Background | Near-black (`#0A0505`) with a deep-red radial glow and soft diagonal "brush" streaks, drawn in code |
| Character | **Your own image**, picked in the app, centred, with the edges faded into the background |
| Head ring + crown | A glowing red ring that pulses gently, and a crown outline drawn in code (red glow) |
| Panels | 2 on the left + 2 on the right: dark rounded cards with a red glowing border, like the mockup. Tap one to open it full-size; they hide in Idle mode. |
| Accent colours | Red `#FF1E1E`, deep red `#8B0000`, white text, grey secondary text |

## Character states

| State | M1 visual |
|---|---|
| **Idle** | Slow breathing (about 1% scale, 4 s cycle), soft ring glow; panels hidden |
| **Listening** | Brighter ring + sound-wave bars |
| **Thinking** | Rotating arc segments on the ring |
| **Speaking** | Ring pulses at speech rhythm, and a light "jaw" pulse on the character. **Not real lip-sync** until mouth layers exist. |
| **Working** | Progress sweep around the ring + action label |

**Blinking needs an eye-closed layer.** With a single image, ULTRON can't blink. The code supports optional `eyes_closed` and `mouth_open` layers, so real blinking and mouth movement switch on automatically once those images are added.

## Code structure

```
app/src/main/java/com/ultron/app/
  MainActivity.kt
  ui/theme/          colours, theme
  ui/home/           HomeScreen, CharacterStage, Panels, StateEffects
  ui/settings/       character picker, privacy, permissions
  character/         CharacterRepository (private storage, layers)
  core/              UltronState, UltronViewModel
  voice/     (M2)    SpeechInput, SpeechOutput
  brain/     (M3/M4) Router, Intents, GeminiClient (optional)
  actions/   (M3)    ActionExecutor, ActionResult, SafetyGate, Blocklist
  wakeword/  (M5)    WakeWordService (Vosk)
  memory/    (M6)    Room database
  panels/    (M7)    notification listener, usage stats
```

## Key technical choices

| Need | Choice | Why |
|---|---|---|
| UI | Jetpack Compose + Material 3 | Already set up in M0 |
| Character image | Android Photo Picker → copied to app-private storage | No storage permission; never leaves the phone |
| Character cut-out (optional) | **Needs your approval:** ML Kit Subject Segmentation (free, on-device, Google Play services) | The image has no transparent background |
| Speech input | Android `SpeechRecognizer` (`en-IN`, `te-IN`) | Free; Telugu support is tested at M2 |
| Speech output | Android `TextToSpeech` | Free; the Telugu voice is checked at M2 |
| Wake word | Vosk (Apache-2.0), on the phone | D2 |
| Cloud AI | Gemini REST API, user key, off by default | D4, D7, D8. Terms and limits are re-checked before M4. |
| Memory | Room (SQLite) | Local, inspectable, deletable |
| Settings | DataStore | Local |
| Builds | GitHub Actions + fixed signing key | D1 |

## Safety rules in code

- Every action returns `ActionResult(success, verified, message)`. ULTRON speaks from that, never from a guess.
- The `SafetyGate` sorts every action into one of three levels:
  - **Safe** (torch, timer): runs immediately
  - **Confirm** (call, SMS, delete): you must confirm
  - **Blocked** (payments, banking, OTPs, passwords): never runs
- Payment and banking packages and OTP-like text are blocked or redacted. They're never sent to the cloud.

## What needs your approval

1. **M0 phone test results** and confirmation that your key is backed up (blocks marking M0 done).
2. **Cut-out method:** ML Kit on the phone (needs Google Play services, a free proprietary library) **or** a cut-out you make yourself.
3. **Eye and mouth layers:** real blinking and lip-sync need these images. Provide them later; the app works without them.
