# Audit status — Build 19 → v0.12

*Updated 2026-12-04 after the overnight run.*

## Completion

| Part | Status |
|---|---|
| Code review, APK inspection, wake-model vocabulary check | ✅ Done |
| Offline acoustic test of the wake model | ❌ Not run (installing the Python Vosk package was blocked by the environment's permission policy) |
| Approval for code changes | ✅ Given by your master overnight prompt |
| Fixes for the confirmed findings | 🔨 Built in 88483c9 (build #20); **not phone-tested** |
| On-device evidence and phone tests | ⏳ Waiting for you: [PHONE-CHECKLIST-v0.12.md](../PHONE-CHECKLIST-v0.12.md) |

## Confirmed findings and what was done

| # | Finding | Fix (code) | Phone-verified? |
|---|---|---|---|
| A1 | No retry/backoff; Google's 503 message hidden | ≤ 2 retries with backoff for 429/5xx; Google's message shown; fallback model; optional free backup provider; 15 s limit | No |
| A2 | 300 output tokens, no thinking budget | 1024 tokens; thinking off for 2.5 Flash/Flash-Lite; empty answers explained (finish/block reason) | No |
| B-vocab | "sonu" not in the Vosk model | Unchanged (fixed requirement: the wake word stays "Sonu"); sound-alikes + sensitivity setting | No |
| B-strict | Only whole final results accepted | Sensitivity: Strict / **Normal (default, allows one leading unknown word)** / Eager (adds "so knew", "sunny"). Chosen without WW-6 data — adjust after your test | No |
| B-diag | No way to see what was heard | Settings → Diagnostics (last 10 wake results, 20 voice events, 10 cloud events; redacted) | No |
| B2 | Recognizer never closed | Closed in `stopMic()` | No |
| C1 | Model download destroyed at once | Download listener (Android 14+), recognizer kept until the result; 60 s on Android 13 | No |
| C2 | Errors shown as "code N" | Text for every code 1–15; logged; one retry when busy | No |
| D2 | Model files not verified | All 13 required files checked; Re-download button | No |

## Still unverified (needs your phone)
1. The real cause of the 503 (test API-3) and whether the fixes remove it.
2. How the model hears your "Sonu" (WW-6, via Diagnostics) and the detection / false-wake rates.
3. The exact speech failure on your phone (E-1, E-5, SP-1…SP-3).
4. Regression risk R1 (`singleTask` and the Photo Picker).
