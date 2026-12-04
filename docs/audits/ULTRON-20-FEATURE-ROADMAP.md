# ULTRON: 20-module roadmap

> **Important — source of this list.** The request mentions "the 20 planned modules". **No list of 20 modules exists in this repository, the docs, DEVLOG or earlier session notes** (searched 2026-12-04).
> The table below is a **proposed** split of ULTRON into 20 modules. It is derived only from the agreed roadmap (M0–M10, decisions D1–D10) and from the code that already exists. Module 20 is new and comes from this audit.
> **It is not approved.** Please confirm it, or replace it with your own list of 20 modules.

## 1. The 20 modules (proposed)

| # | Module | Milestone | Code today | State |
|---|---|---|---|---|
| 1 | Build, signing and update pipeline | M0 | `.github/workflows/build.yml`, `app/build.gradle.kts` | Working |
| 2 | Character home screen and panels UI | M1 | `ui/home/*` | Approved (M1) |
| 3 | Character animation engine | v0.3 | `anim/*`, `ui/home/CharacterStage.kt` | Built, phone test pending |
| 4 | Character Studio and face rig | v0.3 | `ui/studio/*`, `character/*`, `anim/Rig.kt` | Built, phone test pending |
| 5 | Speech input (STT) | M2 | `voice/SpeechInput.kt`, `voice/VoiceCheck.kt` | **Issue C** |
| 6 | Speech output (TTS) | M2 | `voice/SpeechOutput.kt` | Approved (M2) |
| 7 | Conversation and offline brain | M2 | `brain/CompanionBrain.kt`, `conversation/*` | Approved (M2) |
| 8 | Offline command router (EN/TE) | M3 | `actions/CommandRouter.kt`, `AppMatcher.kt` | Built |
| 9 | Safety gate and action executor | M3 | `actions/SafetyGate.kt`, `ActionExecutor.kt`, `Confirm.kt` | Built |
| 10 | Cloud AI client (Gemini) | M4 | `cloud/GeminiClient.kt`, `GeminiRequest.kt` | **Issue A** |
| 11 | Secret storage | M4 | `cloud/SecretStore.kt` | Built |
| 12 | Wake-word engine | M5 | `wake/WakeWord.kt`, `WakeModel.kt` | **Issue B** |
| 13 | Microphone foreground service and battery care | M5 | `wake/WakeService.kt`, `WakeBus.kt` | Built; leak B2 |
| 14 | Local memory | M6 | `memory/*`, `ui/settings/MemoryScreen.kt` | Built |
| 15 | Notifications panel | M7 | `panels/NotifListener.kt` | Built |
| 16 | Recent apps, tasks and progress panels | M7 | `panels/PanelSource.kt`, `PanelRules.kt`, `TaskStore.kt` | Built |
| 17 | Call and message assistance | M8 | `actions/ContactRules.kt`, `ActionExecutor` (dial/SMS/WhatsApp) | Built |
| 18 | Consent-based screen awareness | M9 | `screen/*` | Built |
| 19 | Launcher mode and app drawer | M10 | `launcher/LauncherMode.kt`, `DrawerRules.kt`, `ui/home/AppDrawer.kt` | Built |
| 20 | **Diagnostics and self-test** (new) | — | Partly: `CrashLog`, Voice check | **Proposed by this audit** |

## 2. Dependencies

```
1 Build ─────────────────────────────────────────────── everything
2 Home UI ── 3 Animation ── 4 Studio
5 STT ──┬── 7 Conversation ── 8 Router ── 9 Safety/Executor ──┬── 14 Memory
6 TTS ──┘          │                                          ├── 16 Tasks/progress
                   └── 10 Cloud AI ── 11 Secrets              ├── 17 Calls/messages
12 Wake word ── 13 Mic service ── 5 STT (hands over the mic)  └── 18 Screen awareness
15 Notifications ── 16 Panels ── 2 Home UI
19 Launcher ── 2 Home UI, 13 (background reliability)
20 Diagnostics ── 5, 10, 12, 13 (reads their state; changes nothing)
```

## 3. Implementation stages

| Stage | Modules | Goal |
|---|---|---|
| S0 Evidence | 20 | See what really happens on the phone (wake hypotheses, voice errors, API responses) |
| S1 Voice core | 5, 6, 13 | Push-to-talk reliable in EN; TE either working or clearly explained |
| S2 Wake word | 12, 13 | Meets the WW-4/WW-5 acceptance criteria, or a measured decision for fallback step 2/3 |
| S3 Cloud AI | 10, 11 | Retry/backoff, model fallback, clear errors, no empty answers |
| S4 Regression | 2–4, 7–9, 14–19 | All M1–M10 checklists pass |
| S5 Release | 1 | Stable build, release notes |

## 4. Technical requirements (per module group)

| Modules | Requirements |
|---|---|
| 5, 6 | Android `SpeechRecognizer` (on-device by default, online only with consent); `checkRecognitionSupport` before listening; `triggerModelDownload` with a listener (API 34+); TTS offline voices |
| 12, 13 | Vosk `0.3.75`, model `vosk-model-small-en-in-0.4` (SHA-256 checked); FGS type `microphone`, started only from the visible app; one AudioRecord owner at a time (handshake with 5); close native objects |
| 10, 11 | Gemini `generateContent` (v1beta); key in the Android Keystore (AES-GCM); backoff for 429/5xx; pinned default model; output budget suitable for thinking models |
| 8, 9, 17 | Pure-Kotlin parsing; Safe / Confirm / Blocked; no shell, no AI-generated actions |
| 15, 16, 18 | User-granted special access only; data in memory only; OTP/banking filtering |
| 19 | Home alias disabled by default; recovery path documented |
| 20 | In-memory ring buffers; no audio, no keys, no message contents stored |

## 5. Testing requirements

- Every pure-Kotlin rule file has unit tests that run locally and in GitHub Actions (today: 76 tests).
- Every Android-facing change has a phone checklist item in [BUILD-19-TEST-PLAN.md](BUILD-19-TEST-PLAN.md) or `docs/Mx-test.md`.
- A module counts as done only when the GitHub build is green, the APK is signed with the ULTRON key, **and** the user confirms the phone test.

## 6. Security and permission boundaries

| Module | Permission / access | Boundary |
|---|---|---|
| 5, 12, 13 | RECORD_AUDIO, FOREGROUND_SERVICE_MICROPHONE | Wake-word audio never leaves the phone; never stored |
| 10 | INTERNET | Only the current request text (D7); key never in Git/APK/logs (D8); off by default (D4) |
| 15 | Notification access (user-granted) | In memory only; OTP/banking hidden |
| 16 | Usage access (user-granted) | Read on the phone only |
| 17 | READ_CONTACTS | No CALL_PHONE / SEND_SMS; the user presses Call/Send (enforced by a unit test) |
| 18 | Accessibility (user-granted) | Reads only on the shortcut press; passwords/banking skipped; never sent to the cloud |
| 19 | Home role (user-chosen) | Off by default; easy way back |
| 20 | None | Never records audio, keys, message text or screen text |
| All | — | Payments, banking, OTPs and passwords are always blocked |
