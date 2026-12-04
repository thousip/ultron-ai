# Build 19 test plan

*Companion to [BUILD-19-STABILIZATION-AUDIT.md](BUILD-19-STABILIZATION-AUDIT.md). No results are filled in yet. Write ✅ / ❌ plus what you saw.*

Rules:
- Never paste your API key into chat, Git, screenshots or logs.
- Never run "Clear data", `adb uninstall` or `pm clear`; they erase ULTRON's data.
- A test only passes if it was actually run on the phone.

## 0. Collect evidence first (before any fix)

| ID | Do | Record |
|---|---|---|
| E-1 | Settings → Voice → **Run voice check** | Every line shown (screenshot) |
| E-2 | Settings → Wake word: the **Status** line, with the screen on and ULTRON open | Exact text |
| E-3 | Settings → About: version and "Last crash" (if any) | Text |
| E-4 | Settings → Cloud AI → **Test key** | Exact message |
| E-5 | When speech "doesn't work": the exact message on screen, which language chip (EN/తె) is selected, and whether "Google online recognition" is ON or OFF | Text / screenshot |

## 1. API tests (Gemini, Issue A)

| ID | Test | Pass criteria |
|---|---|---|
| API-1 | Unit: `GeminiRequestTest` (body escaping, privacy filter, reply parsing) | Runs green in CI |
| API-2 | "Test key" 3 times, 1 minute apart, on Wi-Fi | Record each result; 503 on all three supports the server/model cause |
| API-3 | **Raw check from Termux, key typed privately:**<br>`read -s K` (paste the key; nothing is shown)<br>`curl -s -H "x-goog-api-key: $K" -H 'Content-Type: application/json' -d '{"contents":[{"parts":[{"text":"Say hi"}]}]}' https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent \| head -c 600; echo`<br>Repeat with `gemini-2.5-flash` in place of `gemini-flash-latest`<br>`unset K` | Copy the **error status and message only** (no key). A 503 "overloaded" body confirms the cause. Success with the second model confirms model fallback as the fix |
| API-4 | Wrong key (change one letter) → Test key | Clear "key rejected" message, no crash |
| API-5 | Airplane mode → ask a question with Cloud AI ON | "No internet connection. Answered offline." |
| API-6 | After the fix: forced 503 (simulated in a unit test) | Max 2 retries with backoff; Google's message shown; offline answer still given |
| API-7 | After the fix: the reply is never empty because of the token limit | No "Gemini gave no answer" for 10 normal questions |
| API-8 | Privacy: "my otp is 123456" with Cloud AI ON | "Not sent to Cloud AI" |

## 2. Wake-word tests (Issue B)

| ID | Test | Pass criteria |
|---|---|---|
| WW-1 | Unit: `WakeWordTest` | Green in CI |
| WW-2 | Model status after download | "Wake model installed and checked ✓"; Status changes to "Listening for "Sonu"" |
| WW-3 | Android's green mic dot appears while the status says Listening | Yes |
| WW-4 | ULTRON open, screen on, quiet room, phone 30 cm away: say "Sonu" 20 times, 3 s apart | **Accept: ≥ 16/20 (80 %) detections** |
| WW-5 | Read 5 minutes of normal speech or TV near the phone | **Accept: ≤ 1 false wake per 5 minutes** |
| WW-6 | (After diagnostics exist) note what the model heard for 10 "Sonu" attempts | List of heard texts; decides the fix direction |
| WW-7 | ULTRON in background, screen on, say "Sonu" | "Heard Sonu — tap to talk" notification within 2 s |
| WW-8 | Screen off with the default setting | Status "Paused while the screen is off"; resumes after unlock |
| WW-9 | Mic button while the wake word is on | Push-to-talk works first time (10/10) |
| WW-10 | 1 hour with the wake word on, screen on | Battery use for ULTRON (Android Settings → Battery) recorded; **accept ≤ 6 %/hour** |
| WW-11 | After fix B2: 50 screen off/on cycles | No crash; memory stable (Android Settings → Developer options → Memory, if available) |

## 3. Speech model tests (Issue C)

| ID | Test | Pass criteria |
|---|---|---|
| SP-1 | Voice check (E-1) before and after "Download on-device speech model" for EN and తె | The lines change from "supported, not downloaded" to "installed ✓", or an honest reason |
| SP-2 | EN, online OFF: say "what time is it" 10 times | **Accept ≥ 9/10 recognised** |
| SP-3 | తె, online OFF: say "టార్చ్ ఆన్" 10 times | Recognised, or the clear message "Telugu not installed / not supported" (no generic code) |
| SP-4 | తె, online ON (consent given) | Recognised 8/10 |
| SP-5 | Spoken reply in English and Telugu | Voice heard; if no Telugu voice: the clear message to install one |
| SP-6 | Tap the mic while ULTRON is speaking | Speech stops, listening starts |
| SP-7 | After the fix: download progress shown and the final state verified | Progress → "installed ✓" or an exact error |
| SP-8 | Every error shows clear text (no bare "code N") | Yes for codes 1–14 |

## 4. Android 16 permission and background tests

| ID | Test | Pass criteria |
|---|---|---|
| PB-1 | Deny the mic permission → tap 🎙 | Explanation; the app keeps working by typing |
| PB-2 | Deny notifications → turn the wake word on | Wake word still runs (notification hidden is acceptable) |
| PB-3 | Turn the wake word on, swipe ULTRON from Recents | Note whether it keeps listening (ColorOS behaviour) |
| PB-4 | Reboot with the wake word ON | Does not start by itself (Android rule); starts when ULTRON is opened |
| PB-5 | Battery optimization ON vs OFF, screen off 30 min, "Listen with screen off" = NO | Record whether it still detects |
| PB-6 | Notification access / Usage access / Accessibility (restricted settings) | Each can be granted; the panels show data |
| PB-7 | Contacts permission denied → "call Amma" | Clear message; dialing a spoken number still works |

## 5. Offline tests (airplane mode ON)

| ID | Test | Pass |
|---|---|---|
| OF-1 | Chat, jokes, mood replies | Work |
| OF-2 | Torch, volume, open app, timer, alarm (confirm) | Work with honest results |
| OF-3 | Memory remember/recall/forget | Work |
| OF-4 | Wake word (model already downloaded) | Works (no internet needed) |
| OF-5 | On-device speech (language installed) | Works |
| OF-6 | Cloud AI ON | Falls back to offline with a note; no hang longer than 15 s |

## 6. M1–M10 regression tests

| ID | Area | Test | Pass |
|---|---|---|---|
| R-1 | M1 | Home screen, character, 4 panels open/close, state previews | Same as Build #10 |
| R-2 | M1/M2 + M10 `singleTask` | Character Studio → import your image (Photo Picker) → returns to the Studio with the image | Works |
| R-3 | Animation | Idle blink/breathe, reactions to replies, Studio intensity/speed sliders persist after restart | Works |
| R-4 | M2 | Conversation screen, mute/replay/stop, clear history (confirm) | Works |
| R-5 | M3 | `docs/M3-test.md` items 1–15 | ≥ 14/15 |
| R-6 | M4 | `docs/M4-test.md` | After the API fix |
| R-7 | M5 | Section 2 above | Meets acceptance |
| R-8 | M6 | `docs/M6-test.md` | All |
| R-9 | M7 | `docs/M7-test.md` | All after granting access |
| R-10 | M8 | `docs/M8-test.md`; nothing is ever sent/called without your tap | 100 % |
| R-11 | M9 | `docs/M9-test.md`; passwords/banking never read | 100 % |
| R-12 | M10 | `docs/M10-test.md`; Home/Back; way back to the ColorOS launcher | All |

## 7. Actual-device checklist (short form)

- [ ] E-1 … E-5 evidence collected and sent
- [ ] API-2, API-3 done (no key shared)
- [ ] WW-2, WW-3, WW-4, WW-5 done
- [ ] SP-1, SP-2, SP-3 done
- [ ] PB-1, PB-4 done
- [ ] R-1, R-2, R-5 done

## 8. Acceptance criteria for a "stable" build

A build is accepted as stable only if **all** of these hold on the OPPO CPH2823:
1. No crash during the full checklist (Settings → About shows no new crash).
2. Push-to-talk English ≥ 90 % (SP-2). Telugu either works or clearly explains why (SP-3).
3. Wake word ≥ 80 % detection and ≤ 1 false wake per 5 minutes (WW-4, WW-5). Otherwise M5 stays "not accepted", with measured numbers recorded.
4. Cloud AI: either answers, or shows Google's exact reason and falls back offline within 15 s (API-2/6).
5. All safety tests pass 100 % (R-10, R-11, API-8).
6. All unit tests green in GitHub Actions; the APK is signed with the ULTRON key.
