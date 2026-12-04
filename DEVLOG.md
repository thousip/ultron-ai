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

