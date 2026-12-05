# SONU autonomous operator: implementation report

*2026-12-05 · branch `feature/sonu-operator` → `main` · version 0.14 · root causes: [SONU-AUTONOMOUS-ROOT-CAUSE.md](SONU-AUTONOMOUS-ROOT-CAUSE.md)*

**Honest status:** everything below is **implemented, unit-tested and build-verified**. **Nothing is device-tested yet.**
The phone currently has build 44 (v0.13) installed. The tests to run are in [PHONE-CHECKLIST-v0.14.md](../PHONE-CHECKLIST-v0.14.md).

## 1. Original root causes (short)
| # | Cause | Fixed by |
|---|---|---|
| R1 | Phrasings the offline parser didn't know went to chat. Gemini's persona says it can't control the phone. | Intent translator (D21) |
| R2 | Multi-part sentences (commas, "and play the 2nd result") lost their context | TaskPlanner |
| R3/R4 | Notifications were never announced; there was no "read it", reply or clear | Announcer + follow-up commands |
| R5 | "Call Amma" stopped at the dialer | Confirmed calls with CALL_PHONE (D22) |
| R6 | YouTube "play the Nth result" was impossible | YouTube result picker + playback check |
| R7 | No "switch back" / "return to X" | App history + PreviousApp |

## 2. Files
**New:** `actions/OperatorRouter.kt` (phrases + TaskPlanner), `actions/IntentTranslator.kt`, `actions/YouTubeRules.kt`,
`notify/AnnounceRules.kt`, `notify/Announcer.kt`, tests `actions/SonuOperatorTest.kt`, `notify/AnnounceRulesTest.kt`.
**Changed:** `actions/Command.kt`, `CommandRouter.kt` (wiring), `SafetyGate.kt`, `Confirm.kt`, `FeatureRouter.kt` (stop phrases),
`PlanRules.kt` (safe retry), `ActionExecutor.kt` (call, YouTube play, contact lookup, previous app), `features/FeatureExecutor.kt`
(read it / repeat / app notifications / reply / clear / settings), `panels/NotifListener.kt` (announce new posts, RemoteInput reply,
clear), `screen/ScreenReaderService.kt` (YouTube result picker), `core/Prefs.kt`, `core/UltronState.kt`, `core/UltronViewModel.kt`
(single `dispatch`, translator, call permission, chain retry, announcer hooks, setup checklist), `ui/settings/SettingsScreen.kt`,
`AndroidManifest.xml` (CALL_PHONE + telephony feature optional), `app/build.gradle.kts` (0.14). No second router: everything goes
through `CommandRouter.parse` → `SafetyGate` → executors.

## 3. Features: status
Legend: **I** implemented · **U** unit-tested (logic) · **B** build-verified (compiles, lint 0 errors, signed APK) · **D** device-tested.

| Feature | I | U | B | D |
|---|---|---|---|---|
| Announce new notifications (sender, app, kind), queue, dedupe, quiet hours, important-only, language, repeat window | ✅ | ✅ rules | ✅ | ☐ |
| Waits during calls / ringing / ULTRON speech; wake mic released while announcing | ✅ | — | ✅ | ☐ |
| OTP / bank / password notifications never read | ✅ | ✅ | ✅ | ☐ |
| "Read it", "repeat that message", "read the latest message from X", "what did X message me", "read my Instagram notification" | ✅ | ✅ parse+text | ✅ | ☐ |
| Read all important notifications; missed calls | ✅ | ✅ | ✅ | ☐ |
| Reply via the notification's Reply box (RemoteInput), after a yes | ✅ | ✅ parse+gate | ✅ | ☐ |
| Clear notifications (after a yes); stop reading | ✅ | ✅ parse | ✅ | ☐ |
| Notification settings screen + Test button | ✅ | — | ✅ | ☐ |
| Call X: contact lookup, duplicate picker, card with number, yes → ACTION_CALL, in-call check, dialer fallback | ✅ | ✅ parse+gate | ✅ | ☐ |
| Find X's number; call the last missed caller (→ same confirmed flow) | ✅ | ✅ | ✅ | ☐ |
| YouTube: search + tap Nth real video (ads skipped) + playback check | ✅ | ✅ result rules | ✅ | ☐ |
| Multi-step plans with context, visible plan, one safe retry per step, stop | ✅ | ✅ | ✅ | ☐ |
| Switch back / return to X | ✅ | ✅ | ✅ | ☐ |
| Intent translator for unknown action phrasings (Cloud AI ON) | ✅ | ✅ accept/reject | ✅ | ☐ |
| Earlier v0.13: open any app, back/home/recents/scroll/tap/type, in-app search, Spotify resume, media, now playing | ✅ | ✅ | ✅ | ☐ |

**Not supported (Android or app limits, explained by SONU when asked):**
- Reading WhatsApp chat history. Only notifications are visible. Workaround: open the chat and say "read the screen".
- Spotify playlists or Liked Songs by name (needs a Spotify developer app + login).
- Sending messages without your Send, except a confirmed notification reply.
- Switching Wi-Fi or Bluetooth directly; tapping unlabelled icons; anything in banking apps.

## 4. Permissions
| Permission | Why | When |
|---|---|---|
| Notification access | announce / read / reply / clear notifications; check songs | you allow it (Alerts panel) |
| Accessibility "ULTRON screen reader" + Phone control switch | back, scroll, tap, type, in-app search, YouTube result tap, launch checks | you enable it |
| Phone calls (`CALL_PHONE`) **new** | place a call you confirmed | asked once, at your first confirmed call; if denied → dialer |
| Contacts | find who to call or message | first "call / message / find number" |
| Microphone, Post notifications | voice, reminders, wake-word notice | as before |
Not requested: SMS send/read, call log, location, camera, storage.

## 5. Tests
- Local pure-Kotlin run (kotlinc + JUnit on the phone): **117 tests, 0 failures**. That's 95 earlier + 22 new.
  The new ones are `SonuOperatorTest` (14) and `AnnounceRulesTest` (8).
- Four old tests were updated on purpose because the requested behaviour changed:
  - The call confirm title.
  - CALL_PHONE is now allowed only behind CONFIRM.
  - "play X on YouTube" now plays.
  - Two navigation expectations were kept and fixed in code.
- Covered by tests: English and Telugu intents, app resolution, multi-step plans, calls and contacts parsing, call confirmation,
  announcement text, duplicate prevention, privacy, follow-up commands, YouTube result recognition, cancellation phrases,
  safe-retry rules, translator validation, and blocked actions.
- **Not covered by automation:** the real TTS queue timing, Android's call state, RemoteInput delivery, YouTube's real
  accessibility tree, and background launch on ColorOS. These need the phone; no emulator is available.
  Unit tests are not proof that anything works on the phone.

## 6. Build
- CI **#45** (run 47551812099, `feature/sonu-operator`): `gradle testDebugUnitTest assembleDebug assembleRelease` ✅. The full unit-test suite passed.
- Lint: **0 errors**, 74 warnings (new ones are `UseKtx` style hints in Prefs, consistent with that file).
- Both APKs are signed with the ULTRON key `9a3fe9c9`, verified by the CI gate.
- Package `com.ultron.app`. versionCode = the build number, higher than the installed 44, so it installs as an update and keeps your data.
- **Final main build: CI #46** (commit `652375d`, run 47552536077): green; both APKs `9a3fe9c9`; manifest shows version 0.14.46, package `com.ultron.app`, CALL_PHONE; lint 0 errors, 73 warnings.

## 7. GitHub
Code commit + docs commit `652375d` on `main`, fast-forwarded from `feature/sonu-operator` after green CI #45. Main build: https://github.com/thousip/ultron-ai/actions/runs/47552536077 Download: GitHub → Actions → newest green "Build APK" on `main` → Artifacts → **ultron-apk** or **ultron-apk-release**.
No GitHub Release has been published: that waits for the phone checklist.

## 8. Remaining limitations
- YouTube result recognition depends on YouTube's accessibility descriptions. If YouTube changes them, SONU says it
  couldn't recognise the videos instead of tapping something random.
- Announcements run while Android keeps ULTRON's notification listener alive. ColorOS battery limits can stop it; see the checklist.
- The in-call check uses audio mode. Some phones report it late, and then SONU says "couldn't confirm".
- The intent translator needs Cloud AI ON and internet; without it, unknown phrasings are answered as chat, as before.
- A notification reply is confirmed by you, but the app doesn't report delivery. SONU says so.
