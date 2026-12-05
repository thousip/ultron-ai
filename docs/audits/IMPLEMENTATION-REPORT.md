# Implementation report: AI brain repair and phone control

*2026-12-05 · Work done on branch `fix/ai-brain`, then fast-forwarded onto `main` after CI passed.*

## 1. Root cause of the canned reply (confirmed)

"I didn't quite get that yet. My smarter brain arrives later…" was a **hard-coded M2 placeholder** in
`CompanionBrain.reply()`. It was shown because:

1. **Gemini was never called:** Cloud AI is off by default, and saving a key did not turn it on.
2. **Gemini failures were hidden** behind the same placeholder.
3. **Keyword matching** answered real questions with canned replies.

Full trace and evidence: [AI-BRAIN-ROOT-CAUSE.md](AI-BRAIN-ROOT-CAUSE.md).

## 2. Files and methods changed

| File | Change |
|---|---|
| `brain/BrainRouter.kt` (new) | `route()` LOCAL/CLOUD/NEEDS_CLOUD/OFFLINE · `history()` bounded context · `stripWake()` · honest texts (`needsCloudText`, `offlineText`, `cloudFailedText`, `notSentText`) |
| `brain/CompanionBrain.kt` | Placeholder removed; keyword replies only for short messages; unknown phone-ish requests are UNKNOWN |
| `core/UltronViewModel.kt` | `handleUserText()` strips "Sonu", ignores double sends, counts turns · new `converse()` (replaces `askCloud()`) · `markLastUserCloud()` · `isOnline()` · `newConversation()` · `saveKey()` turns Cloud AI on · `clearConversation()` drops pending answers · TTS pauses the wake listener |
| `core/UltronState.kt`, `conversation/ConversationStore.kt` | `ChatMessage.cloud` (saved; old history files still load, defaults to false) |
| `core/Prefs.kt` | `chatResetAt` (New chat) |
| `cloud/GeminiRequest.kt`, `cloud/OpenAiRequest.kt`, `cloud/CloudClient.kt` | `history` sent as `contents` / `messages` turns; refusal reasons reworded |
| `ui/conversation/ConversationScreen.kt`, `ui/home/HomeScreen.kt` | "ULTRON is asking Gemini…", **New chat**, "ULTRON · Gemini" label, honest privacy line |
| `ui/settings/SettingsScreen.kt` | Cloud AI privacy texts match D18 |
| `actions/Command.kt`, `FeatureRouter.kt`, `CommandRouter.kt`, `Confirm.kt` | `Media`, `Navigate`, `SettingsPage.ULTRON`; "open notifications", "stop speaking", "open app permissions" |
| `actions/ActionExecutor.kt` | `media()`, `navigate()`, `openByRole()`, `homeIntent()`, ULTRON app-info page |
| `AndroidManifest.xml` | `ACCESS_NETWORK_STATE` (normal permission, no prompt) |
| `.github/workflows/build.yml` | Stops if signing secrets are missing (never a temporary key) |
| Tests | `BrainPipelineTest` (10), `BrainRouterTest` (6), `PhoneControlPhrasesTest` (6) — new |
| Docs | this folder + decision **D18** in `docs/decisions.md` |

## 3. Status by area

| Area | Status |
|---|---|
| **Gemini integration** | Fixed in code and unit-tested with a fake server. **Not yet tested against Google's live API** (no key in this environment). Your **Test key** button does that. |
| **Voice pipeline** | Mic and "Sonu" use the same `handleUserText()` → same brain. TTS speaks the exact text shown. Wake listener now pauses while ULTRON speaks. **Phone test needed.** |
| **Phone control** | Existing: back/home/recents/notifications/quick settings/lock/screenshot, tap/scroll/type, apps, settings pages, torch, volume, alarms, timers, notifications, calls/messages with confirmation. **New:** media keys, directions, role-based core apps, Home without Accessibility, app-info page. See [PHONE-CONTROL-CAPABILITY-MATRIX.md](PHONE-CONTROL-CAPABILITY-MATRIX.md). |

## 4. Permissions you must enable

| For | Where |
|---|---|
| Gemini answers | Settings → Cloud AI → save your free key (aistudio.google.com) |
| Voice | Microphone (asked on first 🎙 tap) |
| "Sonu" | Settings → Wake word ON (+ microphone, notifications) |
| Back, recents, tap, scroll, type | Settings → Phone control ON **and** Android Accessibility → ULTRON screen reader ON |
| Reading notifications | Android Notification access → ULTRON |
| Calls/messages by name | Contacts (asked the first time) |

## 5. Tests and builds actually run

| Check | Where | Result |
|---|---|---|
| Kotlin compile + `testDebugUnitTest` + `assembleDebug` | GitHub Actions run [47473830698](https://github.com/thousip/ultron-ai/actions/runs/47473830698) (build 32, commit `c07431c`) | ✅ BUILD SUCCESSFUL. All unit tests passed: the repo has 198 `@Test` methods, 22 of them new. Gradle fails the build on any failing test. |
| Android lint (`lintDebug`) | same run | ✅ 0 errors, 68 warnings (artifact `lint-report`) |
| First attempt | run [47473588596](https://github.com/thousip/ultron-ai/actions/runs/47473588596) | ❌ Test compile error (duplicate test class name `PhoneControlRouterTest`); app code compiled. Fixed by renaming to `PhoneControlPhrasesTest`. |
| Release APK | — | Not configured in this project (debug build signed with the ULTRON key is the release channel) |
| Emulator / instrumented tests | — | Not available (none in CI, no SDK on the phone) |
| **Physical OPPO A6x tests** | — | **Not done**: see [DEVICE-TEST-PLAN.md](DEVICE-TEST-PLAN.md) |

## 6. Signing verification

Checked by reading the downloaded `ULTRON-build32.apk` (APK Signature Scheme v2 block):

- Certificate SHA-256: `9a3fe9c9e0a8158752b607e7af41fd1f39f5b7da313e75aada212d32296bcfc3`. It matches the ULTRON
  key's known prefix `9A:3F:E9:C9`.
- Package: `com.ultron.app` (unchanged). No new key; signing secrets untouched.
- Version: `0.12.32` / versionCode 32 (higher than before, so it installs as an update).

## 7. Commits

| Commit | What |
|---|---|
| `ab2ba84` | Fix AI brain: route chat to Gemini with context, honest errors instead of canned replies |
| `ad38fb6` | Phone control: media keys, directions, role-based app launch, app info; CI refuses temporary keys |
| `c07431c` | Pause the wake listener while ULTRON speaks; rename clashing test class |
| (docs commit) | These audit documents and decision D18 |

## 8. Needs the physical phone

Everything in the device test plan, especially: a real Gemini answer with your key (AI-1), voice to Gemini to speech
(V-1, V-4), the wake listener not hearing itself (V-8), media keys in your music app (P-9), and installing as an
update with data kept (U-1, U-2).

## 9. Known limitations

- Gemini's free tier has rate limits (HTTP 429). ULTRON retries at most twice and then says so. Google may use
  free-tier text to improve its products.
- The default model `gemini-flash-latest` is an alias Google can move. "Find models" picks a stable one from your key's
  live list.
- Android doesn't let apps toggle Wi-Fi, Bluetooth, mobile data, airplane mode or location; ULTRON opens the page.
- Next/previous track can't be verified (ULTRON says "sent"). Some apps ignore media buttons.
- No current-location feature (would need the location permission).
- While ULTRON speaks, "Sonu" is paused; interrupt with the 🎙 or ■ Stop button.
- Telugu speech recognition/voice availability on ColorOS is still unconfirmed (earlier open item).


---

# Update 2026-12-05 (later): phone control + agent layer

## Commits
| Commit | What |
|---|---|
| `cb0f848` | Phone control: launches only reported with evidence, ambiguity prompts, broader open-app parsing, setup checklist, Diagnostics → Phone control |
| `6a92fb5` | PHONE-CONTROL-BUG-REPORT.md |
| (feat/agent-media) | GoalRouter, MediaAgent, play-from-search, in-app search, place search, Stop cancels the pending AI answer, `toUri` cleanup, docs |

## Tests and builds actually run
- Local (this phone, standalone Kotlin compiler + JUnit, pure-Kotlin routers and rules): **89 tests, 0 failures**.
- GitHub CI build #34 (phone control): unit tests + debug APK + lint: green, 0 lint errors, signed with the ULTRON key.
- GitHub CI build #37 (agent layer): green, 0 lint errors. The final build after the `toUri` cleanup is listed in the final summary.
- **Not run:** emulator (none available), physical phone (waiting for you), release-variant APK (the workflow builds the signed debug APK, which is what you install).

## Status
Physical-device status for everything in this update: **pending**. See DEVICE-TEST-PLAN.md §3 and §3b.
Blocked by external authorization: Spotify library control (Spotify developer app + login); Maps travel times (Maps API key).

## Second pass (priorities 5–8), branch `feat/agent-adapters`
- Universal in-app search adapter, app nicknames, preferred music app, visible plan, screen read in chains (D20), D19 recorded.
- Local tests: **95, 0 failures**. CI build #41: green (unit tests, debug APK, lint).
- Physical-device status: pending (DEVICE-TEST-PLAN A-15…A-20).

## Release preparation (v0.13 release candidate)
- Version 0.13.<build>; versionCode = build number (always grows → installs as an update).
- New signed **release** variant (same ULTRON key, no shrinking) next to the debug APK. Build #43: both APKs signed `9a3fe9c9`, verified by a new CI gate that **fails** the build otherwise. Release APK 20.0 MB vs debug 24.3 MB; the manifest shows 0.13.43 (not debuggable).
- Pre-release scan: no keystores or real keys tracked (only fake test keys); permissions unchanged.
- Release notes: docs/RELEASE-NOTES-v0.13.md · short checklist: docs/PHONE-CHECKLIST-v0.13.md.
- **Not done on purpose:** no GitHub Release or tag. Publishing waits for your phone checklist and "publish v0.13".
- The release APK is untested on the phone. If anything behaves differently from the debug APK, use the debug APK.
