# Build 19 stabilization audit

*Audit date: 2026-12-04. Scope: ULTRON Build #19 (version 0.11.19), commit `609245e`. No application code was changed for this audit.*

## 1. Executive summary

Three problems were reported after installing Build #19 on the OPPO CPH2823 (Android 16):

| # | Reported problem | Most likely cause (evidence level) | Severity |
|---|---|---|---|
| A | Entering/testing the Gemini API key gives **HTTP 503** | Google's server answered "unavailable / overloaded" for the chosen model. ULTRON has **no retry, no backoff, no model fallback** and hides Google's error text. (Code: confirmed. Server cause: **likely, not yet proven on the device**) | High (Cloud AI unusable) |
| B | Wake-word model downloads, but **"Sonu" is never detected** | The offline model has no word "sonu". ULTRON matches only the exact sounds "so new" / "sonny" as a **whole utterance**, and there is **no on-device diagnostic** showing what the model heard. (Vocabulary: confirmed. Acoustic mismatch on your voice: **unverified**) | High (M5 feature does not work) |
| C | Speech model downloads, but **speech does not work correctly** | Model download is requested **without a progress listener and the recognizer is destroyed immediately**; installation is never verified. Errors are shown as generic codes. (Code defects: confirmed. Exact on-device failure: **unverified — symptom details and Voice check output needed**) | High (push-to-talk is the main input) |

Additional defects found while auditing (Section 6): a native-memory leak in the wake recognizer, a Gemini output-token setting that can produce empty answers on "thinking" models, missing diagnostics, and several regression risks from M10's `singleTask` change.

**Nothing in this audit is fixed yet.** Fixes wait for approval (see [AUDIT-STATUS.md](AUDIT-STATUS.md)).

## 2. Build and device details

| Item | Value | How verified |
|---|---|---|
| Build | GitHub Actions run #19, `ULTRON-build19.apk`, 23,933,816 bytes | Artifact downloaded; SHA-256 `3479308b87dbc3bc…` equals the copy in the phone's Downloads |
| Package / version | `com.ultron.app`, versionCode 19, versionName 0.11.19 | Decoded from the APK's binary manifest |
| SDK | minSdk 26, targetSdk 36, compileSdk 37.1 | Manifest |
| Signing | APK Signature Scheme v2, certificate SHA-256 `9a3fe9c9e0a81587…` (ULTRON key); v2 content digest re-computed and **valid** | Local verification script |
| Native code | arm64-v8a only: `libvosk.so`, `libjnidispatch.so`, `libandroidx.graphics.path.so`; stored uncompressed, 16 KB-aligned | ZIP + ELF inspection |
| Device | OPPO CPH2823, Android 16 (SDK 36), ColorOS, arm64, 4 KB pages | `getconf PAGE_SIZE`, previous sessions |
| Wake model | `vosk-model-small-en-in-0.4`, SHA-256 `20663dca…` (same checksum the app enforces) | Downloaded and hashed locally |
| Previously installed | Build #10 (versionCode 10), same certificate | `pm` query on the phone (before the Build #19 install) |

## 3. Issue A — Gemini API returns HTTP 503

### Where
- `app/src/main/java/com/ultron/app/cloud/GeminiClient.kt` → `ask()`
- `app/src/main/java/com/ultron/app/cloud/GeminiRequest.kt` → `endpoint()`, `body()`, `DEFAULT_MODEL`
- `app/src/main/java/com/ultron/app/core/UltronViewModel.kt` → `testGemini()`, `askCloud()`, `saveGeminiKey()`

### Evidence
1. **Saving the key never contacts Google.** `saveGeminiKey()` only encrypts and stores it. A 503 can only come from `testGemini()` ("Test key") or `askCloud()`, both of which call `GeminiClient.ask()`.
2. **503 is mapped to a generic message.** In `ask()`, every status not in {400, 401, 403, 404, 429} becomes `"Google answered with error $code"`. Google's JSON error text (`error.message`, e.g. "The model is overloaded") is read only for 400. So the user sees "503" with no explanation.
3. **No retry.** `ask()` makes exactly one request. Google's troubleshooting guide classifies 503 `UNAVAILABLE` as a temporary capacity problem and recommends **exponential backoff** for 5xx/429 and **switching to another model** if it persists ([Gemini troubleshooting](https://ai.google.dev/gemini-api/docs/troubleshooting)).
4. **Model choice.** `DEFAULT_MODEL = "gemini-flash-latest"`, a moving alias. It can point at the newest (sometimes preview) Flash model. Many developers report long periods of 503 "model is overloaded" on specific Flash models ([forum 1](https://discuss.ai.google.dev/t/still-503-unavailable-error-code-503-message-the-model-is-overloaded-please-try-again-later-status-unavailable/109428), [forum 2](https://discuss.ai.google.dev/t/gemini-developer-api-single-call-http-503-unavailable-on-two-flash-models/189594)). Whether that alias is the cause **on this phone is not proven**.
5. **The request format is correct.** It uses `POST …/v1beta/models/{model}:generateContent`, header `x-goog-api-key`, JSON with `systemInstruction`, `contents`, `generationConfig`. Unit tests cover body escaping and parsing (`GeminiRequestTest`). A bad body would give 400, not 503. An invalid key gives 400/403, not 503.

### Conclusion
- **Confirmed (code):** no retry/backoff, no model fallback, server message hidden for 503.
- **Likely, unverified:** Google's capacity on the `gemini-flash-latest` model. Proof needs the raw response body. See test API-3 in [BUILD-19-TEST-PLAN.md](BUILD-19-TEST-PLAN.md), done with the user's own key, typed privately and never shared.

### Severity: High · Priority: P1
Cloud AI never works while the condition lasts. The offline fallback still answers, so this is not a crash.

### Recommended fix
1. Show Google's `error.message` and `status` for every non-2xx code.
2. Retry 503/500/429 at most 2 times with exponential backoff and jitter (e.g. 1 s, then 3 s). Never retry 400/401/403/404.
3. On a repeated 503, offer a **model fallback** list: `gemini-2.5-flash` → `gemini-2.5-flash-lite`. The user picks it; it is never switched silently.
4. Change the default from the moving alias to a **pinned stable model**, still editable.
5. "Test key" shows the model used, the HTTP code, Google's message and the latency.

## 4. Issue B — Wake word "Sonu" not detected

### Where
- `app/src/main/java/com/ultron/app/wake/WakeWord.kt` → `GRAMMAR`, `isWake()`, `text()`
- `app/src/main/java/com/ultron/app/wake/WakeService.kt` → `update()`, `listener.onResult()`, `stopMic()`
- `app/src/main/java/com/ultron/app/wake/WakeModel.kt` → `download()`, `ready()`
- `app/src/main/java/com/ultron/app/core/UltronViewModel.kt` → `setWake()`, `startWakeService()`, the `WakeBus.wakes` collector

### Evidence
1. **Vocabulary (confirmed).** The model's grammar FST (`graph/Gr.fst` in `vosk-model-small-en-in-0.4`) contains `so`, `new`, `sonny`, `sunny`, `sonia`, but **not** `sonu`, `sona` or `soonu`. Already recorded in DEVLOG and roadmap.
2. **Strict matching (confirmed).** `isWake()` accepts only a final result whose whole text equals `"so new"` or `"sonny"`. With the grammar `["so new", "sonny", "[unk]"]`, any extra sound becomes `[unk]` (e.g. `"[unk] so new"`), which is rejected by design. Partial results are ignored.
3. **No visibility (confirmed).** The service never records or shows what Vosk heard. Only a status line ("Listening for…", "Paused…") is shown. So on-device behaviour cannot currently be measured; that's a diagnostics gap.
4. **Designed pauses can look like "not working" (confirmed, behaviour by design):**
   - With "Listen only while screen is on" (default YES), the mic stops when the screen is off.
   - Below 15 % battery without charging, it pauses.
   - When ULTRON is **not on screen**, a detection only posts a "Heard Sonu — tap to talk" notification. Android blocks the app from opening itself.
5. **Model/grammar loading is OK.** All grammar words exist in the model, the checksum matches, and `ready()` checks `am/final.mdl` and `conf/model.conf`. A loading failure would show the status "Couldn't load the wake model…".
6. **An offline acoustic test was attempted but NOT run.** The plan was to run the same model and grammar on synthetic "Sonu" audio. Installing the Python Vosk package was blocked by the environment's permission policy. No result is claimed.

### Conclusion
- **Confirmed:** the design depends on an approximate sound match with a strict whole-utterance rule, and there is no diagnostic.
- **Unverified:** whether your pronunciation of "Sonu" is decoded as `[unk]` (most likely), as another word, or whether the service is paused or not running. Proof needs the diagnostics in Recommended fix 1, or the Settings status line plus the test plan steps WW-1…WW-6.

### Severity: High · Priority: P1 (after the diagnostics are added)

### Recommended fix (in order)
1. **Diagnostics first.** Show the last 10 Vosk results (partial and final text, time) in Settings → Wake word, kept in memory only.
2. Accept a **detection by partial result** when the phrase is stable, not only the final result.
3. Allow a small configurable set of sound-alike phrases for "Sonu", chosen from words that exist in the model. Measure them with the user's real voice. This is roadmap fallback step 1; the user still says "Sonu".
4. If the measured detection rate is below the acceptance criteria, move to roadmap step 2 (another Vosk model) or step 3 (custom on-device keyword model). **The wake word itself is never changed silently (D2).**

### Related defect B2 — native memory leak (confirmed by code)
`WakeService.update()` creates `Recognizer(m, 16000f, GRAMMAR)` every time the mic restarts (screen on, resume after push-to-talk, battery change). `stopMic()` calls `SpeechService.stop()` and `shutdown()`, but the `Recognizer` (a native object that must be `close()`d) is never closed. Every restart leaks native memory.
- **Severity:** Medium. A long-running service could grow memory or be killed.
- **Fix:** keep a reference to the recognizer and `close()` it in `stopMic()`.

### Related risk B3 — too many updates
`update()` runs on every `ACTION_BATTERY_CHANGED` broadcast. While paused, it calls `setStatus()`, which re-posts the notification each time.
- **Severity:** Low.
- **Fix:** only post the notification when the status text changes.

## 5. Issue C — Speech model downloads but speech does not work correctly

### Where
- `app/src/main/java/com/ultron/app/voice/SpeechInput.kt` → `start()`, `downloadOnDeviceModel()`, `describe()`
- `app/src/main/java/com/ultron/app/voice/VoiceCheck.kt` → `onDeviceLanguages()`
- `app/src/main/java/com/ultron/app/core/UltronViewModel.kt` → `micTap()`, `downloadSpeechModel()`, the `speechIn` listener

### Evidence
1. **The download is never verified (confirmed).**
   - `downloadOnDeviceModel()` calls `rec.triggerModelDownload(intent)` and then immediately `rec.destroy()`.
   - It uses the overload with no `ModelDownloadListener`, so success, progress and failure are never observed.
   - It then shows "Asked Android to download…". Destroying the recognizer right away may also cancel the request on some recognizer services (Android docs don't guarantee either way, so this part is **unverified**).
2. **On-device only by default (confirmed by design).**
   - With "Google online recognition" OFF (default), `start()` uses `createOnDeviceSpeechRecognizer`.
   - If the on-device service lacks the chosen language (`en-IN` or `te-IN`), Android returns `ERROR_LANGUAGE_UNAVAILABLE` (13) or `ERROR_LANGUAGE_NOT_SUPPORTED` (12).
   - A downloaded model for **one** language (e.g. en-US) does not help another (e.g. en-IN or te-IN).
   - `VoiceCheck` already reports this per language, but `start()` doesn't use that result.
3. **Errors are generic (confirmed).** `describe()` handles only some codes. Codes like `ERROR_CLIENT` (5), `ERROR_SERVER_DISCONNECTED` (11) and `ERROR_TOO_MANY_REQUESTS` (10) become "Speech recognition error (code N)". Nothing is logged.
4. **Microphone conflict with the wake word.**
   - Builds #13–#18 had a real conflict; Build #19 fixed it in `micTap()` (`WakeBus.requestPause()` and a 250 ms delay).
   - That fix only applies when `ui.wakeRunning` is true. If the service is still loading the model, the flag can be true while Vosk isn't recording yet. No defect is proven there, but the 250 ms delay is a timing assumption, not a handshake.
5. **Symptom details are missing.** "Does not work correctly" can mean several things: no recognition, wrong language, an error message, or text that's recognised but no reply is spoken. The exact message and the Voice check output are needed.

### Conclusion
- **Confirmed:** download not verified; failures not explained; recognition never falls back when the on-device language is missing.
- **Unverified:** which exact failure happens on the phone.

### Severity: High · Priority: P1

### Recommended fix
1. Use `triggerModelDownload(intent, executor, ModelDownloadListener)` (Android 14+). Keep the recognizer alive until `onSuccess`/`onError`, and show progress and the final state.
2. Before `start()`, call `checkRecognitionSupport()` for the language. If it's not installed, say so and offer: download / switch language / allow online recognition (with the existing consent dialog).
3. Map every `SpeechRecognizer.ERROR_*` code to clear text, and keep the last 20 voice errors in an in-app diagnostics list.
4. Replace the 250 ms delay with a real handshake: the service confirms the mic is released (`WakeBus.micReleased`) before `speechIn.start()`.

## 6. Other findings

| ID | Finding | File / function | Evidence | Severity | Fix |
|---|---|---|---|---|---|
| A2 | `maxOutputTokens: 300` can produce **empty answers** on Gemini "thinking" models: thinking tokens count against the cap, giving finishReason `MAX_TOKENS` with no text | `GeminiRequest.body()` | Developer reports ([1](https://discuss.ai.google.dev/t/finishreason-max-tokens-but-text-is-empty/81874), [2](https://dev.to/devansh365/gemini-25-flash-was-returning-37-tokens-heres-why-4ppp)); ULTRON then shows "Gemini gave no answer". **Not observed on the device** | Medium | Set a small `thinkingConfig.thinkingBudget` (or 0 where supported) and/or raise `maxOutputTokens`; show `finishReason` |
| A3 | Errors aren't logged anywhere the user can share | `GeminiClient.ask()` | Code | Low | Add the diagnostics list (no key, no request text) |
| D1 | Native crashes in `libvosk.so` are not captured; `CrashLog` only catches Java/Kotlin exceptions and is installed in `MainActivity.onCreate` | `launcher/LauncherMode.kt` → `CrashLog` | Code | Low | Record the service's exit reason via `ActivityManager.getHistoricalProcessExitReasons()` (Android 11+) |
| D2 | A partially deleted model folder passes `ready()` if the two checked files exist | `WakeModel.ready()` | Code | Low | Check all required files; offer "Re-download" when loading fails |
| R1 | M10 changed `MainActivity` to `launchMode="singleTask"`. Risk for the Photo Picker / Character Studio import (M1/M2) and for the notification and accessibility return paths | `AndroidManifest.xml` | Code change in 2c316d7; **not device-tested** | Medium (regression risk) | Regression tests R-1…R-4 |
| R2 | Top-bar chips moved into a scrolling row (M9) | `HomeScreen.TopBar()` | Code | Low | Visual regression check |
| R3 | Google Play Protect may block or warn on sideloaded apps that declare accessibility and notification-listener services (India pilot) | Manifest (M7, M9) | [Google blog](https://blog.google/intl/en-in/products/launching-enhanced-fraud-protection-pilot-in-india/). The user reported "App not installed" earlier; Build #19 was later installed, so **cause not confirmed** | Medium | Document the install path; consider an optional add-on for M7/M9 |

## 7. Affected source files

| File | Issues |
|---|---|
| `cloud/GeminiClient.kt` | A, A3 |
| `cloud/GeminiRequest.kt` | A, A2 |
| `core/UltronViewModel.kt` | A (testGemini), C (micTap, downloadSpeechModel) |
| `wake/WakeWord.kt` | B |
| `wake/WakeService.kt` | B, B2, B3 |
| `wake/WakeModel.kt` | D2 |
| `voice/SpeechInput.kt` | C |
| `voice/VoiceCheck.kt` | C (to be reused before listening) |
| `launcher/LauncherMode.kt` (CrashLog) | D1 |
| `AndroidManifest.xml` | R1, R3 (no change proposed without approval) |

## 8. Priority order

1. **P0 — Diagnostics** (wake hypotheses, voice error list, Gemini response details). Everything else depends on real evidence from the phone.
2. **P1** — C (speech), then B (wake word), then A (Gemini retry/fallback/messages).
3. **P2** — B2 leak, A2 token budget, D2 model check.
4. **P3** — B3, D1, R3 packaging decision.

## 9. What this audit did not do
- It did not change application code, Gradle, the manifest, signing or secrets.
- It did not run the app on the phone or read the phone's system log (no ADB session was available).
- It did not call the Gemini API with the user's key (the key is never shared with the assistant).
- It did not run the Vosk acoustic test (blocked, see 4.6).
