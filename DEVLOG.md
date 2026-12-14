# Dev log

## 2026-12-04: Research session 1

- Inspected the environment: Android 16 (SDK 36), OPPO CPH2823, Ubuntu 26.04 in proot, jadx available, no Android SDK or Gradle.
- Found that `JARVIS_SOURCE` was incomplete. Decompiled the Jarvis app code again from the APK with jadx.
- Decompiled the Rox app code (classes2–4.dex). Analysed its wake word (Vosk), services and phone control.
- No licence found for either app's own code, so we only learn from their ideas.
- Wrote the research, architecture, roadmap, permissions and decisions docs.
- **Not done:** no app code, no build, no on-phone testing.
- Added docs/PROJECT-SUMMARY.md (one-page overview); repo pushed to private GitHub thousip/ultron-ai.
- **Next:** answer D1–D4 in `docs/decisions.md`, then start M0.

## 2026-12-04: Decisions review

- Reviewed all docs. Proposed answers for D1–D4, with pros and cons (`docs/decisions.md`):
  - **D1:** GitHub Actions + a fixed signing key
  - **D2:** "Sonu" with Vosk on the phone
  - **D3:** layered PNGs
  - **D4:** optional Gemini free tier
- Proposed **M1.5**, an early wake-word test, because the wake word is the biggest risk.
- Wrote `docs/M0-plan.md`. **M0 is not started**; it waits for your approval.

## 2026-12-04: M0 build pipeline

- Final decisions D1–D10 recorded; roadmap now M0–M11 in your order.
- Added a minimal Compose app ("Hello ULTRON", **no permissions**) and the GitHub Actions build.
- Created the fixed signing key **on the phone** (`~/ultron-secrets/`, outside the repo). It's uploaded to GitHub secrets, never committed.
- Build fixes:
  - Compose 1.13 requires compiling against **SDK 37.1**. Target stays **36** (Android 16).
  - Needed the `workflow` permission on the GitHub login.
- **Verified:** build #3 is green, and the APK is signed with the ULTRON key (certificate `9A:3F:E9:C9…`).
- **Waiting on you:** install on the phone, update test, key backup.

## 2026-12-04: M1 character home screen

- Roadmap renumbered to your master plan (M0–M10); added `docs/IMPLEMENTATION-PLAN.md`.
- Built M1:
  - your image as the home screen ("scene mode")
  - an animated head ring that differs per state
  - gentle breathing
  - four collapsible panels with real battery, time and app-count data
  - an in-app Photo Picker with private storage
  - optional eye and mouth layers
  - Settings with state previews
- **Verified:**
  - Build #5 is green with no compiler warnings.
  - The APK is signed with the ULTRON key.
  - Your character image is **not** in the repo or the APK.
- **Not verified:** how it looks and runs on the phone. Waiting for your test (`docs/M1-test.md`).

## 2026-12-04: M2 voice + Character Studio

- Push-to-talk with Android SpeechRecognizer: on-device by default, Google online only after an opt-in dialog (top chip changes to "Online speech").
- Offline text-to-speech (offline voices only), mute / replay / stop, tap 🎙 to interrupt.
- Offline English + Telugu companion replies with moods; history saved only in app storage, clear with confirmation; typed chat fallback.
- Character Studio: 3 built-in drawn characters (real expressions + blinking), your private character, local toon filter from a photo, delete, restore default.
- 11 character states. No lip-sync or talking mouth.
- Unit tests for the brain run on every CI build. Builds #7 and #8 green, signed with the ULTRON key, no images bundled.
- **Not done:** on-phone testing (needs you), Telugu phrase check by a native speaker.

## 2026-12-04: Character animation engine (v0.3 test build)

- Cause of the "static photo" problem: image characters were drawn as one rigid picture with no face points.
- New engine (`anim/`): 20 expressions × 20 gestures × 3 energies = 1,137 verified-distinct animations, driven by mood + reply category.
- Your ORIGINAL image is animated by mesh deformation (blink, brows, mouth corners, head, shoulders, body). Hand gestures are shown as animated signs (honest approximation). No lip-sync.
- Studio: live preview, expression/gesture/energy pickers, random reaction, intensity and speed, preview-before-select, face-point editor.
- Checked locally on rendered frames of the private image (frames kept private, not in the repo).
- 36 engine unit tests pass locally. **Not done:** phone test, M3 phone actions (on hold by request).

## 2026-12-04: M3–M10 built (autonomous session)

Each milestone: code → local unit tests → commit → push to main → GitHub Actions build → APK signature checked (cert `9a3fe9c9…`).

| Milestone | Commit | Build | What |
|---|---|---|---|
| M3 offline actions | d0aa884 | #11 ✅ | EN/TE command router, SafetyGate, real Android actions with verified/unverified results |
| M4 optional Gemini | 285d812 | #12 ✅ | Off by default, consent, "☁ Cloud AI" chip, only current text, Keystore-encrypted key |
| M5 "Sonu" wake word | c8fe0f9 | #13 ✅ | Vosk foreground service, model download with SHA-256, screen-off/low-battery pause. "sonu" isn't in the model's vocabulary → matched as "so new"/"sonny" (roadmap step 1) |
| M6 memory | ec7d3d1 | #14 ✅ | Remember / recall / forget (confirmed) / clear, Memory screen; JSON file instead of Room. APK now arm64 only (24 MB) |
| M7 real panels | c58d570 | #15 ✅ | Notification listener (OTP/banking hidden), usage-stats recent apps, tasks with live timers, status |
| M8 calls & messages | 192382c | #16 ✅ | Contact choices, WhatsApp pre-fill, Telugu phrases; manifest test forbids call/SMS-sending permissions |
| M9 screen awareness | 7b5ee2b | #17 ✅ | Accessibility service reads only on the shortcut press; passwords/banking skipped; never to cloud |
| M10 launcher + release | 2c316d7 | #18 ✅ | Disabled-by-default Home alias, app drawer, Home/Back handling, battery-optimization help, local crash log, RELEASE.md |

- Local tests: 76 pass (anim, router, safety, memory, panels, wake word, Gemini request, calls, screen, drawer). CI also runs them on every build.
- Fixed during the session: memory "I'm" capitalisation; "forget what you read" was routed to memory instead of the screen; the wake listener now frees the mic when 🎙 is tapped.
- **Not done:** any phone testing of M3–M10 (needs you); native-speaker check of Telugu phrases; Sonu detection/false-wake/battery measurements.


## 2026-12-04: Overnight run — Build-19 stabilization + the 20 features (autonomous, per your master prompt)

Recovery point: tag `build19-baseline` (384d42f). Every stage: code → local unit tests → commit → push to main → GitHub Actions (tests, build, lint) → APK certificate checked (`9a3fe9c9…`).

| Stage | Commit | Build | What |
|---|---|---|---|
| S1 stabilization | 88483c9 | #20 ✅ | Diagnostics; Cloud AI retries/fallback/backup provider; wake sensitivity, leak fix, model check; speech language check, download progress, error texts |
| CI lint gate | 9e7a3a9 | #21 ✅ | Android lint after the build; errors fail the build; report artifact |
| S5 F01/02/03/17 | 79024d5 | #22 ✅ | "Yes?" after the wake word, hands-free, stop/emergency stop, phone control (accessibility), chains, routines, online-first policy |
| S6 F04/05/13 | ea2aa7c | #23 ✅ | Notification summaries, message reading, reply suggestions, reminders (reboot-safe), lists, day plan |
| S7 F06/10 | 583ad5e | #24 ✅ | Screen explanations; folder-scoped file manager |
| S8 F07/08 | 82973b8 | #25 ✅ | Public-GitHub coding partner, Claude tasks via share sheet; projects (ULTRON, TaajaMandi) |
| S9 F09/11/15/16 | 8896452 | #26 ✅ | Wikipedia research (opt-in), camera vision (per-photo consent), content studio, EN⇄TE translator |
| S10 F12/14/18 | 21e76fe | #27 ✅ | Money notebook, missed calls + call notes, memory search/update, Keystore encryption of personal files |
| S11 F19 | ece45c4 | #28 ✅ | Security check with change detection, offline link checker, tips |
| S12 F20 | 7c191ae | #29 ✅ | Fixed read-only agents: scheduler, retries, log, cancellation |
| S13 docs + RC | (this commit) | #30 | Decisions D11–D17, feature status, phone checklist, release notes, version 0.12 |

- Tests: 163 pure-Kotlin tests pass locally (was 76); CI runs all 176 test methods. Lint: 0 errors, 64 warnings (44 `UseKtx` style hints).
- Not run: offline acoustic wake-word test (Python Vosk install blocked).
- **Not done:** any phone test of v0.12. Nothing here is called working until you test it.

## 2026-12-05 — v0.13: phone-control fix, agent layer, release candidate

| Step | Commit | Build | What |
|---|---|---|---|
| Phone-control fix | cb0f848 | #34 ✅ | Launches reported only with evidence; ambiguity prompts; phrasing fixes; setup checklist |
| Agent layer | 5c87fbc–86772d8 | #38 ✅ | GoalRouter, MediaAgent (MediaSession), play-from-search, in-app/place search, Stop cancels Gemini |
| Adapters + memory | f82c77c | #41 ✅ | Universal in-app search (Accessibility), nicknames, music app, visible plan, screen read in chains (D19, D20) |
| Release prep | release/v0.13 | #43 | Version 0.13, signed release variant, CI signature gate, release notes, short phone checklist |

- Tests: the pure-Kotlin router and rules tests run locally (95, 0 failures); CI runs the whole unit-test suite.
- **Not done:** any phone test of v0.13. No GitHub Release is published until the checklist passes.

## 2026-12-05: v0.14 SONU operator

- Audit: the phone has build 44 installed. Root causes are in docs/audits/SONU-AUTONOMOUS-ROOT-CAUSE.md. The main one: unknown phrasings went to chat.
- Built: notification announcer + follow-ups, confirmed calls (D22), YouTube result picking, TaskPlanner with context, safe retry, switch back, intent translator (D21), notification settings.
- CI #45 green: both APKs `9a3fe9c9`, lint 0 errors. Local: 117 pure-Kotlin tests pass.
- **Not done:** phone tests (docs/PHONE-CHECKLIST-v0.14.md). No GitHub Release.

## 2026-12-05: v0.15 launch repair + app library

- Audit: the phone had build 47 installed; 143 launcher apps on the phone. Root cause and fixes: docs/audits/SONU-APP-LAUNCH-AND-AUTONOMY-REPORT.md.
- One checked launcher for every path, Usage-events confirmation, "Tap to open" fallback, Diagnostics → App launch; matcher fixes; banking apps open on request.
- App library: category bar, search, favourites, recent, folders (saved). Agent phase chip; Tasks panel shows plans.
- CI #48 green (both APKs 9a3fe9c9, lint 0 errors). Local: 130 tests pass. **Not device-tested.**

## 2026-12-14: SONU Core merged + Android bridge (v0.16)

- Merged `overnight-autonomous-implementation` into main (merge commit d5a2b51, no conflicts, no `app/` files touched). Core tests: 54/54 before the merge.
- **Bridge** (`app/.../sonucore/`, `actions/CoreRouter.kt`). The app sends tasks to SONU Core over the localhost HTTP API:
  - submit with an idempotency key; progress polling (shown on screen); the verified result is spoken once (EN/TE)
  - cancel; task history in an encrypted file
  - restart recovery: unfinished tasks are followed again and finished ones are announced
  - offline queue: kept while Core is off, dropped after 24 h
  - diagnostics (Settings and "check core"); the token is stored with Keystore AES-GCM
  - only 127.0.0.1/localhost is accepted; cleartext is allowed only to localhost (network_security_config)
- Core fix: `serve --with-worker` ignored SIGTERM (the worker handler ate it). It now stops the server and the worker. Regression test added (55 tests). Added `deploy/start-api.sh` (makes a private token).
- Tests:
  - 15 bridge unit tests
  - 2 live tests against a real Core server (CI starts Core before the Gradle tests)
  - the same live tests also ran locally (JVM, kotlinc) against Core in proot Ubuntu
- **Not done:** no on-device test yet → `docs/PHONE-CHECKLIST-v0.16.md`.
