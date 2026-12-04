# Audit status — Build 19

*Updated 2026-12-04.*

## Completion

| Part | Status |
|---|---|
| Code review of Gemini, wake word, speech, mic service, crash handling | ✅ Done |
| APK inspection (package, version, signature, ABI, native alignment) | ✅ Done |
| Wake-model vocabulary check | ✅ Done |
| Offline acoustic test of the wake model | ❌ Not run (installing the Python Vosk package was blocked by the environment's permission policy) |
| On-device evidence (logs, error texts, raw API response) | ⏳ Waiting for the user (test plan section 0, API-3) |
| Application code changes | ⛔ Not allowed until approved; none made |

## Confirmed findings (evidence in the audit)

1. **A1:** `GeminiClient.ask()` has no retry/backoff and hides Google's error message for 503.
2. **A2-code:** `maxOutputTokens` is 300 with no thinking budget. This is a known way to get empty answers on "thinking" models. The risk is confirmed; it has not been observed on the device.
3. **B-vocab:** "sonu" is not in `vosk-model-small-en-in-0.4`; the grammar words "so", "new" and "sonny" are.
4. **B-strict:** `WakeWord.isWake()` accepts only a whole-utterance final result; partial results are ignored.
5. **B-diag:** there's no way on the device to see what the wake model heard.
6. **B2:** the native `Recognizer` is never closed in `WakeService.stopMic()` (memory leak per mic restart).
7. **C1:** `SpeechInput.downloadOnDeviceModel()` destroys the recognizer right after requesting the download and never observes the result.
8. **C2:** speech errors outside a few codes show as "code N"; nothing is logged.
9. Build #19 APK: valid v2 signature, ULTRON certificate, correct package and versionCode, arm64-only, correctly aligned native libraries.

## Unverified (need phone evidence)

1. **A:** that the 503 is Google's "model overloaded" for `gemini-flash-latest` (test API-3).
2. **B:** how the model decodes your spoken "Sonu"; whether the service was running, paused or never started (E-2, WW-2…WW-6).
3. **C:** the exact speech failure: language not installed, a recognizer error code, a mic conflict, or something else (E-1, E-5, SP-1…SP-3).
4. Whether destroying the recognizer cancels the model download on this phone's recognizer service.
5. Regression risk R1 (`singleTask` and the Photo Picker / Studio import).
6. Why Build #19 showed "App not installed" earlier, and how it was installed later.

## Outstanding questions for you

1. Which "20 planned modules" did you mean? None were found in the repo. [ULTRON-20-FEATURE-ROADMAP.md](ULTRON-20-FEATURE-ROADMAP.md) has a proposed list to confirm or replace.
2. For speech: what exactly happens (screen message, EN or తె, online recognition ON or OFF)?
3. For the wake word: what does Settings → Wake word → Status show while ULTRON is open?
4. How was Build #19 finally installed (tap, ADB, Play Protect turned off)?
5. Do you approve the step order in [OVERNIGHT-IMPLEMENTATION-PLAN.md](OVERNIGHT-IMPLEMENTATION-PLAN.md), starting with the diagnostics screen?

## Next approved actions

- **Approved now:** none beyond publishing these documents.
- **Waiting for approval:** Step 1 (diagnostics), then Steps 2–8 of the overnight plan.
