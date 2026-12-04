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

**Update (v0.3):** blinking and expressions now come from mesh deformation of your single image (face points in Character Studio), so no eye layer is needed. No lip-sync, as agreed.

## Code structure (as built, v0.11)

```
app/src/main/java/com/ultron/app/
  MainActivity.kt          single activity (singleTask); Home alias for launcher mode
  core/                    UltronState, UltronViewModel, Prefs, CharacterState, AppEvents
  ui/home/                 HomeScreen, CharacterStage, Panels, Overlays, VectorCharacters, AppDrawer
  ui/settings/             SettingsScreen, MemoryScreen      ui/studio/  CharacterStudio
  ui/conversation/         chat screen                       ui/theme/   colours
  anim/                    animation engine (pure Kotlin, unit-tested): Pose, Expressions, Gestures, Library, Controller, MeshWarp, Rig
  character/               CharacterRepository, ToonFilter
  conversation/            ConversationStore (JSON)
  voice/                   SpeechInput, SpeechOutput, VoiceCheck              (M2)
  brain/                   CompanionBrain (offline replies)                   (M2)
  actions/                 CommandRouter, SafetyGate, ActionExecutor, Confirm, AppMatcher, ContactRules   (M3, M6, M8, M9)
  cloud/                   GeminiRequest, GeminiClient, SecretStore            (M4)
  wake/                    WakeWord, WakeModel, WakeService, WakeBus           (M5)
  memory/                  MemoryRules, MemoryStore (JSON)                     (M6)
  panels/                  NotifListener, PanelSource, PanelRules, TaskStore   (M7)
  screen/                  ScreenReaderService, ScreenRules                    (M9)
  launcher/                LauncherMode, DrawerRules, CrashLog                 (M10)
```

Pure-Kotlin rule files (`*Rules`, `CommandRouter`, `SafetyGate`, `anim/`) hold the decisions and are unit-tested;
the Android files only call Android APIs.

## Key technical choices

| Need | Choice | Why |
|---|---|---|
| UI | Jetpack Compose + Material 3 | Already set up in M0 |
| Character image | Android Photo Picker → copied to app-private storage | No storage permission; never leaves the phone |
| Character cut-out (optional) | **Needs your approval:** ML Kit Subject Segmentation (free, on-device, Google Play services) | The image has no transparent background |
| Speech input | Android `SpeechRecognizer` (`en-IN`, `te-IN`) | Free; Telugu support is tested at M2 |
| Speech output | Android `TextToSpeech` | Free; the Telugu voice is checked at M2 |
| Wake word | Vosk (Apache-2.0) `vosk-android 0.3.75` + `vosk-model-small-en-in-0.4` (downloaded in the app after consent, SHA-256 checked) | D2. APK ships arm64-v8a only to stay small |
| Cloud AI | Gemini REST API (`generateContent`, plain HttpURLConnection), user key encrypted with Android Keystore, off by default, model name editable (default `gemini-flash-latest`) | D4, D7, D8. Asked only when the offline brain and memory have no answer |
| Memory | **Built as:** a small JSON file in private storage (planned: Room) | Local, inspectable, deletable; a few hundred notes need no database, and no extra dependency |
| Settings | **Built as:** SharedPreferences (planned: DataStore) | Local; already used since M1, simple and synchronous |
| Builds | GitHub Actions + fixed signing key | D1 |

## Safety rules in code

- Every action returns `ActionResult(success, verified, message)`. ULTRON speaks from that, never from a guess.
- The `SafetyGate` sorts every action into one of three levels:
  - **Safe** (torch, timer): runs immediately
  - **Confirm** (call, SMS, delete): you must confirm
  - **Blocked** (payments, banking, OTPs, passwords): never runs
- Payment and banking packages and OTP-like text are blocked or redacted. They're never sent to the cloud.

## How each feature stays safe (as built)

| Feature | Safe level | What protects you |
|---|---|---|
| Open app, torch, volume, settings, status, search, clipboard, share, timer, calendar | Safe | Real Android APIs; result read back where Android allows (torch callback, volume, clipboard, next alarm); otherwise ULTRON says it couldn't check |
| Alarm | Confirm | Dialog first; then checked against Android's next alarm |
| Call / SMS / WhatsApp | Confirm | Opens dialer / SMS / WhatsApp pre-filled; **you** press Call/Send. No CALL_PHONE / SEND_SMS permission (a unit test enforces this) |
| Forget / delete memories | Confirm | Dialog first; deletion verified by reading the file back |
| Payments, banking, OTPs, passwords | Blocked | Never opened, remembered, forwarded, read aloud or sent to the cloud |
| Cloud AI | Off by default | Consent dialog, "☁ Cloud AI" chip, only current text, private-looking text never sent |
| Wake word | Off by default | On-phone only, notification + "👂 Sonu" chip, pauses with screen off / low battery |
| Notifications, recent apps | Your Android grant | In memory only; OTP/banking hidden |
| Screen reading | Your Accessibility grant | Only when you press the shortcut; passwords/banking skipped; "👁 Screen" chip; never to cloud |
| Launcher mode | Off by default | You choose Home app in Android; easy way back |

ULTRON never runs shell commands, and nothing an AI writes is ever executed: Gemini replies are only shown and spoken.

## What needs your approval

1. **M0 phone test results** and confirmation that your key is backed up (blocks marking M0 done).
2. **Cut-out method:** ML Kit on the phone (needs Google Play services, a free proprietary library) **or** a cut-out you make yourself.
3. **Eye and mouth layers:** real blinking and lip-sync need these images. Provide them later; the app works without them.

## v0.12 stages (2026-12-04)

The 20 features were built in stages S1, S5–S13 (one commit each; see [DEVLOG](../DEVLOG.md)). Pattern used by every feature:
a pure-Kotlin parser (`actions/FeatureRouter.kt`) and rules file (unit-tested locally and in CI) → a `Command` → `SafetyGate`
(SAFE / CONFIRM / BLOCKED) → `features/FeatureExecutor.kt` or the view model for steps that need the UI (camera, share sheet,
Cloud AI). Status per feature: [audits/ULTRON-20-FEATURE-ROADMAP.md](audits/ULTRON-20-FEATURE-ROADMAP.md).

