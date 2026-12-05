# Phone control bug report: "ULTRON can't reliably open apps"

Date: 2026-12-05 · Branch: `fix/phone-control` · Scope: phone control only (AI, Gemini, wake word, conversation and TTS are unchanged)

## 1. How "Open YouTube" runs (traced in code)

`HomeScreen` chat/mic → `UltronViewModel.handleUserText` → `CommandRouter.parse` → `Command.OpenApp("youtube")` →
`SafetyGate` (SAFE) → `execute` → `ActionExecutor.openApp` → `AppMatcher` over `PackageManager` launcher apps →
`getLaunchIntentForPackage` → `startActivity` → result spoken.

| Possible cause | Finding |
|---|---|
| AI misreading the command | No. Commands are parsed offline before Gemini is asked. |
| Command classification | Partly. "Open YouTube" parsed correctly, but several common phrasings did not (see 2b). |
| Action not reaching the executor | No. |
| Wrong package lookup | Partly. Ties were resolved by guessing the shortest label, and core words like "phone" could match look-alikes ("Phone Clone"). |
| Missing launch intent | Handled with a message; now a fallback to the app's launcher activity is also tried. |
| Android 11+ package visibility | Correct: `<queries>` declares `MAIN`/`LAUNCHER` intents, and no `QUERY_ALL_PACKAGES` is used. A test now guards this. |
| Accessibility permission | Not needed to open apps. It is needed for back, recents, scroll and tap. |
| **Background activity launch restrictions** | **Yes: confirmed root cause (2a).** |
| **Swallowed failure / false success** | **Yes: confirmed root cause (2a).** |

## 2. Confirmed root causes

**2a. False success.** `start()` returned `true` whenever `startActivity` didn't throw. On Android 10 and later, Android blocks app starts from the background *silently*: no exception, nothing opens. So ULTRON said "Opening YouTube." whenever the call returned without an error, even when nothing opened. This happens in these cases:
- chains and routines: "open YouTube then open WhatsApp" (after step 1, ULTRON is in the background);
- any time ULTRON isn't in front when the command runs;
- phones whose maker adds app-to-app launch protection (ColorOS has such controls). These block the launch even from the foreground, and the old code still reported success.

The launch also used the Application context. Android prefers a launch from the visible Activity.

**2b. Command phrasings went to Gemini or the wrong action** (reproduced locally with the real parser):

| Said | Before | After |
|---|---|---|
| "Take me to Settings." | Map directions to "settings" | Opens Settings |
| "open YouTube for me" / "open YouTube now" | App "youtube for me" → not found | Opens YouTube |
| "I want to open YouTube" | Sent to Gemini (Gemini cannot act) | Opens YouTube |
| "open up YouTube" | App "up youtube" → not found | Opens YouTube |
| "ఓపెన్ యూట్యూబ్" (Telugu, English word order) | Sent to Gemini | Opens YouTube |
| "switch to / bring up WhatsApp", "youtube open karo" | Sent to Gemini | Opens the app |

## 3. Fixes (exact files)

| File | Change |
|---|---|
| `actions/ActionExecutor.kt` | `start()` now launches from the visible Activity, catches every failure and logs the reason. A new `launchChecked()` waits up to 2.5 s for evidence: the Accessibility service sees the target app, or ULTRON's screen was covered. App, role, settings-page and Home launches use it. `openApp` now asks when several apps match, tries an exact label first, then the Android role (dialer, camera, SMS…), then a fuzzy match, and falls back to the app's launcher activity. `navigate` opens an installed app with that exact name instead of giving directions. |
| `actions/LaunchRules.kt` (new) | Pure verdict: CONFIRMED / LIKELY / BLOCKED / UNKNOWN, plus honest messages. Only CONFIRMED and LIKELY say "Opened". |
| `core/AppForeground.kt` (new), `MainActivity.kt` | Tracks whether ULTRON is in front, and holds a weak reference to the visible Activity. |
| `actions/AppMatcher.kt` | `resolve()` returns Found(exact?) / Ambiguous / None. Adds `CORE_ROLES` and `KNOWN_APP_WORDS`. `best()` is kept for older callers. |
| `actions/CommandRouter.kt` | More verbs (open, launch, start, run, go to, switch to, bring up, pull up, fire up, load), "I want to…" forms, filler words removed ("app", "for me", "now"…), Telugu prefix form, "open karo"/"kholo". |
| `actions/FeatureRouter.kt` | "take me to / go to <settings or known app>" opens it instead of giving directions. |
| `screen/AutomationRules.kt`, `screen/ScreenReaderService.kt` | `choose()` never guesses between equal matches. A tap whose real target is risky (delete, send, buy, call…) is refused unless you asked for that word. Scroll now uses the largest scrollable area. |
| `actions/SafetyGate.kt`, `actions/Confirm.kt` | "tap delete/send/uninstall…" asks for confirmation first. |
| `screen/AccessStatus.kt` (new), `features/FeatureExecutor.kt` | Tells apart "Accessibility switched on but not connected" (often a battery manager killed it) and "off". Phone-control diagnostics are logged. |
| `diag/DiagLog.kt` | New category "Phone control": requested action, verdict and failure reason. Technical facts only, never screen text. |
| `core/UltronState.kt`, `core/UltronViewModel.kt`, `ui/settings/SettingsScreen.kt` | Settings → Phone control shows a setup checklist and has buttons for Accessibility, Notification access, App info and Refresh. |
| `test/.../actions/PhoneControlFixTest.kt` (new) | 16 regression tests. |

No new permissions were added. Application ID, signing and user data are untouched.

## 4. Commands supported

- **Apps (any installed app, by its visible name):** "open / launch / start / switch to / bring up X", "can you open X", "I want to open X", "take me to X", "X ఓపెన్ చేయి", "ఓపెన్ X". If several apps match, ULTRON lists them and asks for the full name. If none match, it says so. Banking and payment apps are refused.
- **Core apps by role:** phone/dialer, camera, messages, contacts, maps, browser, music, gallery, settings.
- **Without Accessibility:** flashlight, volume up/down/mute/set, settings pages (Wi-Fi, Bluetooth, location, display, battery, sound, apps, mobile data, airplane), media play/pause/next/previous, Home (via the Home intent), dialer with a number (you press Call), message drafts (you press Send).
- **Needs Voice phone control ON + "ULTRON screen reader":** back, home, recents, notification shade, quick settings, scroll up/down, tap a visible control, type (asks first), "what can I do here".
- **Not supported (honestly refused):** switching Wi-Fi, Bluetooth, mobile data or location on/off directly (Android doesn't allow apps to; ULTRON opens the page instead), pressing Send or Call, and anything in banking or payment apps.

## 5. Permissions

| Permission | Why | When asked |
|---|---|---|
| Accessibility "ULTRON screen reader" | back, recents, scroll, tap; also confirms app launches and lets ULTRON open apps from the background | You enable it in Android Settings |
| Microphone | voice | first mic tap |
| Contacts | "call/message <name>" | first such command |
| Notification access | reading notifications | you enable it |
| Camera, Location | **not requested**: ULTRON uses your camera app and never reads location | — |

## 6. Automated test results

Run on this phone with a standalone Kotlin compiler and JUnit, over all pure-Kotlin router and rules tests:
**75 tests, 0 failures** (59 existing + 16 new). Full Gradle unit tests, compile, lint and APK assembly run on GitHub CI;
see section 7.

Coverage of the requested cases: app name resolution ✅, installed app ✅, missing app ✅, multiple matches ✅,
package-visibility manifest check ✅, structured command parsing ✅, permission/Accessibility unavailable (status logic) ✅,
execution failure / success reporting (verdict logic) ✅. **Not covered by automation:** a missing launch intent and the actual
Android `startActivity` behaviour. These need a device (no emulator is available).

## 7. Build result

GitHub CI **build #34** (run 47479127085, branch `fix/phone-control`): ✅ green.
- `gradle testDebugUnitTest assembleDebug`: BUILD SUCCESSFUL (all unit tests pass, Kotlin compiles).
- `gradle lintDebug`: **0 errors**, 68 warnings. None are new: the warnings in touched files are old `UseKtx`/`ObsoleteSdkInt` style suggestions.
- APK `ULTRON-build34.apk`, signed with the fixed ULTRON key. The workflow's signature check passed, and the application ID is unchanged, so it installs as an update and keeps your data.

## 8. Physical-device checklist

None of these has been run on a phone yet. Status: **automated** = logic unit-tested; **emulator** = not available; **physical** = pending.

| # | Say | Expected | Automated | Emulator | Physical |
|---|---|---|---|---|---|
| 1 | "Open YouTube." | YouTube opens; ULTRON says "Opened YouTube." | parse + resolve + verdict | — | ☐ |
| 2 | "Open WhatsApp." | WhatsApp opens (an exact name wins over WhatsApp Business) | ✅ | — | ☐ |
| 3 | "Open Settings." | Settings opens | ✅ | — | ☐ |
| 4 | "Open Camera." | Camera opens | ✅ | — | ☐ |
| 5 | "Go back." | Back (needs Accessibility; otherwise an honest message) | ✅ parse | — | ☐ |
| 6 | "Go home." | Home screen | ✅ parse | — | ☐ |
| 7 | "Turn on flashlight." | Torch on, confirmed by Android's callback | ✅ parse | — | ☐ |
| 8 | "Increase volume." | Media volume up, % reported | ✅ parse | — | ☐ |
| 9 | "Open Bluetooth settings." | Bluetooth page | ✅ | — | ☐ |
| 10 | "Scroll down." | Main list scrolls (needs Accessibility) | ✅ parse | — | ☐ |

Extra checks: "open YouTube then open WhatsApp" with Accessibility **off** should say "I asked Android… can't check" for
step 2, not "Opened". After each test, look at Settings → Diagnostics → Phone control for the verdict line.

## 9. Remaining limitations

- If the launch was blocked and ULTRON is in the background without Accessibility, ULTRON can't tell whether it opened. It says so instead of claiming success.
- "LIKELY" means ULTRON's screen was covered right after the launch. A chooser dialog ("open with…") also counts.
- ColorOS app-launch protection can't be switched off by ULTRON. The BLOCKED message points you to the right place.
- Scroll and tap act on whatever app is in front, including ULTRON itself.
- Tapping by position, swipe gestures and long-press are not implemented (no gesture capability is requested).
