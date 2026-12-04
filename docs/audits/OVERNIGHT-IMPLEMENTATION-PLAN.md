# Overnight implementation plan

> **Status (2026-12-04): approved by your master prompt and carried out.** Steps 1–7 are in commit 88483c9 (build #20); the CI lint gate in 9e7a3a9 (#21); the 20 features in stages S5–S12 (builds #22–#29); docs and the v0.12 release candidate in S13 (#30). Step 5's matching rule was chosen **before** your WW-6 data (see [AUDIT-STATUS.md](AUDIT-STATUS.md)). Nothing is phone-tested yet. One deviation from §5: the workflow file was changed once, to add Android lint (no signing or secret changes).

*Based on [BUILD-19-STABILIZATION-AUDIT.md](BUILD-19-STABILIZATION-AUDIT.md).*

## 1. Proposed sequence

| Step | Change | Files | Fixes | Unit tests to add |
|---|---|---|---|---|
| 1 | **Diagnostics screen** (Settings → Diagnostics): last 10 wake-word results, last 20 voice errors, last 5 Cloud AI responses (status, Google message, model, latency). In memory only; no audio, keys or message text | new `diag/DiagLog.kt`; small hooks in `WakeService`, `SpeechInput`, `GeminiClient`; `SettingsScreen` | Evidence for B, C, A | Ring-buffer limits; redaction (no key, no text) |
| 2 | Speech: `checkRecognitionSupport` before listening; download with `ModelDownloadListener`; clear text for all error codes | `voice/SpeechInput.kt`, `VoiceCheck.kt`, `UltronViewModel.kt` | C | Error-code → text mapping (pure function) |
| 3 | Mic handshake: the service reports "mic released" before push-to-talk starts (replaces the 250 ms delay) | `wake/WakeBus.kt`, `WakeService.kt`, `UltronViewModel.micTap()` | C/B conflict | State-machine test (pure) |
| 4 | Close `Recognizer` in `stopMic()`; post the notification only on status change | `wake/WakeService.kt` | B2, B3 | — (Android-only; phone test WW-11) |
| 5 | Wake matching: accept stable partial results; configurable sound-alike phrases from the model vocabulary | `wake/WakeWord.kt`, `WakeService.kt` | B | `WakeWordTest` extended (partials, phrase list) |
| 6 | Gemini: show Google's message for all codes; retry 429/5xx up to 2× with backoff; user-selectable fallback model; pinned default; thinking/output budget | `cloud/GeminiClient.kt`, `GeminiRequest.kt`, settings | A, A2 | Backoff schedule, retry decision, body contains the budget |
| 7 | Model check: verify all required wake-model files; "Re-download" on load failure | `wake/WakeModel.kt` | D2 | File-list check (pure) |
| 8 | Docs and checklists updated with the real results | `docs/*` | — | — |

Steps 1–3 come first because they make the remaining problems measurable. **Step 5's exact matching rule is decided only after the user's diagnostics from step 1.**

## 2. Dependency graph

```
Step 1 Diagnostics ──┬──> Step 2 Speech ──> Step 3 Mic handshake ──┐
                     ├──> Step 5 Wake matching (needs WW-6 data) ───┤
                     └──> Step 6 Gemini ─────────────────────────────┤
Step 4 Leak fix (independent) ───────────────────────────────────────┤
Step 7 Model check (independent) ────────────────────────────────────┴──> Step 8 Docs ──> Release candidate
```

## 3. Build and test strategy

- **Local:** run all pure-Kotlin unit tests with kotlinc + JUnit before every commit (today 76 tests). The count only goes up.
- **CI:** the unchanged `build.yml` runs `gradle testDebugUnitTest assembleDebug` on every push to `main`. No Gradle, signing or secret changes are planned.
- **APK check after every build:** the v2 signature is valid and the certificate SHA-256 starts `9a3fe9c9`; package `com.ultron.app`; versionCode > the installed one; arm64-v8a.
- **One logical fix per commit**, so any step can be reverted alone.
- **Phone tests** from [BUILD-19-TEST-PLAN.md](BUILD-19-TEST-PLAN.md) after the night's builds. Nothing is called "fixed" until it passes on the phone.

## 4. Error recovery requirements (for the new code)

| Situation | Required behaviour |
|---|---|
| Gemini 429/5xx | ≤ 2 retries with backoff, then Google's message + offline answer; never a hang longer than 15 s |
| Gemini 400/401/403/404 | No retry; exact reason shown |
| Wake model fails to load | Status says so; "Re-download" offered; push-to-talk unaffected |
| Mic busy | Clear message; the wake service retries after 5 s; never two recorders at once |
| Speech language missing | Say which language; offer download / online (consent) / switch language |
| Crash | Crash log kept; next start shows it; the service does not restart by itself |

## 5. GitHub Actions workflow

- **No changes to `.github/workflows/build.yml`, signing config or secrets.**
- Trigger: push to `main` (automatic) or "Run workflow" (manual).
- Artifact `ultron-apk` is kept for 30 days. Build #19's artifact expires 2027-01-03.
- Docs-only commits may use `[skip ci]` in the commit body, so they don't produce APKs.

## 6. Rollback strategy

1. **App on the phone:** every build is signed with the same key and has a higher versionCode. A normal install refuses an older versionCode. ULTRON builds are debuggable, so `adb install -r -d <older.apk>` *may* downgrade while keeping data, but that is **not verified on this phone**, and uninstalling **erases data**. So **prefer roll-forward:** revert the bad commit (`git revert <hash>`) and let CI build a new, higher versionCode containing the old code.
2. **Code:** never force-push; only `git revert`. Each fix is one commit (Section 3).
3. **Keep the Build #19 APK** (`Download/ultron-apk (4)/ULTRON-build19.apk`, SHA-256 `3479308b…`) as a known reference.
4. **Feature flags:** Cloud AI, wake word, launcher mode and screen awareness are already off by default, so a broken optional feature can be switched off without a new build.

## 7. Final APK release criteria

All of the following, with real results recorded:
1. GitHub Actions build green; all unit tests pass; no new compiler warnings.
2. APK v2 signature valid; certificate `9a3fe9c9…`; package `com.ultron.app`; versionCode higher than the installed build.
3. The acceptance criteria in [BUILD-19-TEST-PLAN.md §8](BUILD-19-TEST-PLAN.md) met on the OPPO CPH2823.
4. No secrets, keys or private images in the repo (checked before each push).
5. DEVLOG, roadmap and this audit's status file updated with actual results.
6. **Your explicit approval** before the build is called a release.
