# SONU: app launch repair and autonomy report

*2026-12-05 · baseline `07d3019` (v0.14) → branch `feature/launch-and-library` → `main` · version 0.15*
*The phone had **versionCode 47** installed at audit time (read with `cmd package list packages --show-versioncode`).*

**Honest status:** implemented, unit-tested and build-verified. **NOT DEVICE-TESTED.** The checklist is
[PHONE-CHECKLIST-v0.15.md](../PHONE-CHECKLIST-v0.15.md).

## 1. App-launch root cause (proven from code; device confirmation pending)
The pipeline was traced: voice/text → `handleUserText` → `CommandRouter.parse` → `SafetyGate` → `ActionExecutor.openApp` →
`AppMatcher` over `PackageManager` launcher activities → `startActivity` → evidence check → TTS.

**Data used for checking.** The real launcher list of this phone was read with `cmd package query-activities --user 0`:
143 packages. The required commands were run through the real parser and matcher with those packages and their public
app names. The APK labels themselves couldn't be read here (no tool was allowed to be installed).

| # | Possibility | Finding |
|---|---|---|
| 1–3 | Discovery / package visibility / manifest | **OK.** `<queries>` MAIN/LAUNCHER is present; 143 launcher apps on the phone; no QUERY_ALL_PACKAGES needed. |
| 4–5 | Matching / speech variants | **Defects:** "Google Play Store" → no match (the label is "Play Store"); "YouTube Music" → no match (the label is "YT Music"); "what's app" lost "app"; "the app I used before" → no match. YouTube, Spotify, WhatsApp, Instagram, ChatGPT, camera and Telugu all matched correctly. |
| 6–7 | Routed to chat / name lost | OK for "open X" forms (all tested phrasings parse to OpenApp). |
| 8 | SafetyGate | **Defect versus your rules:** banking apps were refused even when you asked to open them. |
| 9 | Launch intent | OK (`getLaunchIntentForPackage`, with a launcher-activity fallback). |
| 10–11 | Background / context | **Defect:** app taps in the Apps panel and drawer used `LauncherMode.openApp` / `PanelSource.openNotification`, which call `startActivity` from the **application context**. They reported success whenever Android didn't throw. Android 10+ background blocks and ColorOS launch protection are **silent**, so a tap that did nothing looked successful. Voice launches from the background (wake word while another app is open) are blocked by Android and had no way forward. |
| 12 | False reporting | **Defect:** the voice path said "Opened X" for a LIKELY verdict (ULTRON merely covered, for example by a ColorOS "allow?" prompt). |
| 13–14 | UI buttons / list consistency | The drawer was only reachable in launcher mode and its list matched the voice list, but its taps used the unchecked path (row 10). |

**Most likely device cause** (must be confirmed with Diagnostics → App launch on the phone): launches that ColorOS or Android
blocked silently, on unchecked paths. Plus failed name matches for some apps.

## 2. Fixes and architecture
- **One launcher:** `ActionExecutor.launchApp(label, pkg, source)`. Voice, text, plans, the app library, the drawer and the
  panels all use it.
  - It launches from the visible Activity.
  - It checks the result with evidence: the Accessibility front app, or **Android usage events** (new; uses the existing
    Usage access), or "ULTRON was covered".
  - Only **CONFIRMED** says "Opened". LIKELY says "Opening".
  - When the launch is blocked or unconfirmed, a **"Tap to open X" notification** is posted. Your tap is a permitted launch.
    No bypass is used.
- **Diagnostics → App launch** (last 15, in memory only, redacted): original command, recognised name, label, package,
  intent available, ULTRON in front, Accessibility connected, Android accepted, observed front app, result and reason.
  Not-found and ambiguous names are recorded too.
- **AppMatcher:**
  - Spoken forms ("google play store", "youtube music", "what's app", "chat gpt"…). Both what you said and its usual label
    form are scored.
  - A label inside the query, and package-name words.
  - Ambiguity still asks.
- **Previous app:** from Android usage stats (apps you opened yourself too), with ULTRON's own launch history as fallback.
- **Banking apps** open on explicit request. Payments, OTPs, PINs and anything inside them stay blocked
  (`SafetyGate.isAppOpenOnly`).
- No new router: new phrases are in OperatorRouter/GoalRouter; everything still passes `CommandRouter` → `SafetyGate`.

## 3. Agent skills (status)
| Skill | Status |
|---|---|
| App launcher (find, open, switch back, reopen) | ✅ improved |
| Screen understanding / UI interaction (read, tap, scroll, type, in-app search) | ✅ existing (Accessibility) |
| Web assistant (open the browser and search; read results with "read the screen") | ✅ existing |
| Media agent (resume and verify, play by search, YouTube Nth result, "I want to listen to music") | ✅ + new goal phrases |
| Notification assistant (announce, read it, reply via RemoteInput after a yes, "what needs attention") | ✅ v0.14 + new phrases |
| Phone assistant (contacts, confirmed calls) / Messaging (draft and confirm) | ✅ v0.14 |
| File assistant ("open my files and find the latest PDF" → search your Files app) | ✅ new (search only; Android doesn't let ULTRON list other apps' files) |
| Calendar, reminders, alarms / Settings pages | ✅ existing |
| Shopping and research (search in-app, Wikipedia; never pays) | ✅ existing |
| Task planner (context, visible plan in the **Tasks** panel, one safe retry, Stop) | ✅ + Tasks panel shows the plan |
| Memory (aliases, music app, routines) / Routine agent ("stop the routine" added) | ✅ |
| Recovery (retries only safe steps once and says which step failed) | ✅ |
| Intent translator (Gemini → fixed grammar → parser + SafetyGate, D21) | ✅ v0.14 |

**UX phases** (chip under the category bar): Listening, Understanding, Planning, Working, Waiting for Android permission,
Opening the app, Reading the screen, Searching, Trying once more, Done, Cancelled, Failed.

## 4. App library (category bar and folders)
- A second horizontal, scrollable bar under the top bar. It is always shown and has folder icons with counts:
  - All Apps, Favourites, Recent, Social, Communication, Games, Banking, Shopping, Entertainment, Music, Video,
    Productivity, Education, Travel, Food & Grocery, Finance, Tools, Photography, AI, System, plus your folders.
- Tapping a chip opens the real installed list for that category:
  - A responsive grid (adaptive columns) with icons and labels, A–Z.
  - A "Recently opened" row, a total count, and a search box over all apps.
- Long-press menu: favourite, change category, use the automatic category, add to or remove from your folders.
  "+ New folder" and "Delete folder" (asks first) are in the bar.
- Saved in SharedPreferences (`app_library`), so it survives restarts. Uninstalled apps are pruned.
- Automatic categories come from package and label rules (`AppLibraryRules`). An app can be in several categories.
- Every icon opens through the checked launcher.
- The old launcher-mode drawer was replaced by the library. The bottom "Apps" button now opens it in every mode.

## 5. Permissions
No new permissions. The optional **Usage access** (already used by the Apps panel) now also confirms launches and powers
"the app I used before". POST_NOTIFICATIONS (already declared) is used for "Tap to open". The v0.14 permissions are
unchanged (CALL_PHONE after confirmation, Contacts, Notification access, Accessibility).

## 6. Tests
- Local pure-Kotlin JUnit run on the phone: **130 tests, 0 failures** (117 earlier + 13 in `apps/AppLaunchAndLibraryTest`).
- Coverage of the mission's 20 areas:
  - Discovery-shaped matching against this phone's packages, exact names, aliases, Telugu, misspellings, ambiguity.
  - Launch verdicts, including background restrictions, foreground verification and failure reporting.
  - App search, categories, folders and favourites (with save/restore), multi-step plans, cancellation phrases, safe retry.
  - Notifications and privacy (v0.14 tests), media verification rules, permission-denial paths (rules), diagnostics.
- Old tests changed on purpose: the banking-app open is now allowed; LIKELY no longer says "Opened".
- **Not automatable here:** real `startActivity` behaviour on ColorOS, icon rendering, Compose interactions. No emulator
  or instrumentation device is available. These are in the phone checklist.

## 7. Build and signing
- CI **#48** (run 47558154431, `feature/launch-and-library`): `testDebugUnitTest assembleDebug assembleRelease` ✅, lint **0 errors** (74 warnings, none new in the changed files except one existing-style `UseKtx`).
- Artifacts: **ultron-apk** (`ULTRON-build48.apk`), **ultron-apk-release** (`ULTRON-build48-release.apk`), **lint-report**. Both signed `9a3fe9c9` (CI gate).
- **Final `main` build: CI #49** (commit `050848e`): https://github.com/thousip/ultron-ai/actions/runs/47558800654 ✅. Both APKs are signed `9a3fe9c9`; the manifest shows package `com.ultron.app` and version **0.15.49**. versionCode 49 is above the installed 47, so it installs as an update. Lint: 0 errors.

## 8. Known limitations
- A launch counts as CONFIRMED only with Usage access or the screen reader. Without them, SONU says "Opening X".
- Android/ColorOS may block launches from the background. SONU can't bypass that; it posts "Tap to open X".
- The wake word heard while another app is in front starts listening only after you return to ULTRON (Android rule for
  the microphone and activity starts).
- Category rules are keyword-based. Fix any wrong one with long-press → Change category; your choice is saved.
- "Find the latest PDF" searches inside your Files app. ULTRON can't list other apps' files without broad storage access,
  which it doesn't request.

## 9. Physical-device tests still pending
All of [PHONE-CHECKLIST-v0.15.md](../PHONE-CHECKLIST-v0.15.md) (L-1…L-14, M-1…M-8). **None has been run.**
