# ULTRON full system audit

*2026-12-05 · Audited: `main` at `9f8b070` (v0.12 RC) plus the uncommitted conversation-context work found in the
working tree. Fixes are on branch `fix/ai-brain`. Method: reading the source, Gradle files, manifest, resources,
tests and the CI workflow. The app was **not** run on a phone or an emulator for this audit (no Android SDK on the
phone; builds and unit tests run on GitHub Actions).*

## 1. Architecture (as built)

```
MainActivity → HomeScreen (Compose) ──► UltronViewModel  (one ViewModel, ~1,370 lines)
                                          │
  typed text ─┐                           ├─ handleUserText()  ← the single entry point
  mic button ─┼─ SpeechInput.onFinal ─────┤     ├─ CommandRouter.parse → SafetyGate → ActionExecutor / FeatureExecutor
  "Sonu" ─────┘  (WakeService → WakeBus)  │     └─ converse(): CompanionBrain → BrainRouter → CloudClient (Gemini) 🆕
                                          ├─ SpeechOutput (TTS)            ├─ ConversationStore (chat history file)
                                          ├─ ScreenReaderService (Accessibility, you enable)
                                          ├─ NotifListener (Notification access, you enable)
                                          └─ Memory / Reminders / Projects / Money (encrypted, D12)
```

The prompt suggests an `AssistantOrchestrator` with many managers. ULTRON already has one central pipeline
(`handleUserText`), so a second architecture was **not** added. The new `BrainRouter` is the one place that decides
who answers a chat message, for every input type.

## 2. Findings

Severity: **Critical** = main feature broken · **High** = wrong or misleading behaviour · **Medium** = reliability ·
**Low** = quality.

| # | Sev. | Finding | Where | Repro | Fix |
|---|---|---|---|---|---|
| F1 | Critical | General questions got the M2 placeholder "My smarter brain arrives later" | `brain/CompanionBrain.kt` `reply()` | Type any question with no key/Cloud AI off | ✅ Fixed. See [AI-BRAIN-ROOT-CAUSE.md](AI-BRAIN-ROOT-CAUSE.md) |
| F2 | Critical | Saving a Gemini key didn't enable Cloud AI, so Gemini was never called | `UltronViewModel.saveKey()` | Save key, ask a question | ✅ Saving the key turns Cloud AI on |
| F3 | High | Gemini errors hidden behind a toast + canned reply | `UltronViewModel.askCloud()` | Use a bad key | ✅ Error shown in Conversation with the real reason |
| F4 | High | Keyword over-matching ("time", "help", "charge", "call", "hi") answered real questions with canned replies | `CompanionBrain.reply()` | "Explain time dilation in simple words" → the clock | ✅ Keyword replies only for short messages |
| F5 | High | No conversation context; follow-ups impossible | `GeminiRequest.body()` | "Explain that more simply." | ✅ Bounded context (D18) + New chat |
| F6 | Medium | Older Gemini answer could appear after a newer question / after Clear | `UltronViewModel` | Ask, then ask again quickly | ✅ Turn counter drops stale answers |
| F7 | Medium | Double tap on Send asked twice | `ConversationScreen` | Tap Send twice | ✅ Same text within 2 s ignored |
| F8 | Medium | Wake listener kept the mic open while ULTRON spoke, so it could hear "Sonu" in its own speech | `WakeService` / `SpeechOutput` | Make ULTRON say "Sonu" | ✅ Wake listener pauses while TTS speaks (resumes after; 20 s safety timeout) |
| F9 | Medium | No way to know "offline" vs "no key" | — | Airplane mode | ✅ `ACCESS_NETWORK_STATE` check |
| F10 | Medium | Missing commands: media play/pause/next, "navigate to", "open notifications", "stop speaking", app permissions page | routers | Say them | ✅ Added (see capability matrix) |
| F11 | Medium | "go home" failed without the Accessibility service | `FeatureExecutor.control()` | Phone control off, "go home" | ✅ Uses the Home intent then |
| F12 | Medium | Core apps with phone-specific names (Phone/Dialer…) might not be found | `ActionExecutor.openApp()` | "open phone" on some phones | ✅ Role-intent fallback for exact core-app words |
| F13 | Medium | CI built with a **temporary key** when secrets were missing (an APK that can't update the app) | `.github/workflows/build.yml` | Remove secrets | ✅ CI now stops with an error |
| F14 | Low | Privacy texts said "never history" (now untrue with context) | `SettingsScreen.kt`, `ConversationScreen.kt` | — | ✅ Texts updated |
| F15 | Low | Artificial 450 ms delay before every chat reply | `handleUserText()` | — | ✅ Removed |
| F16 | Low | `ScreenReaderService.walk()` doesn't `recycle()` child nodes | `screen/ScreenReaderService.kt` | — | ⏸ Not changed: `recycle()` is a no-op on Android 13+ (the OPPO runs 16); matters only on old phones |
| F17 | Low | Content studio falls back to an offline template when Gemini fails (toast says so; the reply itself isn't labelled) | `UltronViewModel.compose()` | Compose with Cloud AI off | ⏸ Not changed (template is a real, useful output; noted) |
| F18 | Low | Pausing the wake mic has a 20 s safety timeout; a TTS answer longer than 20 s lets the wake mic resume early | `WakeService` | Very long answer | ⏸ Accepted: Gemini answers are capped at 1,200 characters, about 60–80 s spoken. Can be raised if V-8 fails |
| F19 | Low | Deprecated Compose `Slider` overload (5 warnings) | `ui/studio/CharacterStudio.kt` | Build log | ⏸ Not changed (warning only) |

Searches done: "smarter brain", "didn't quite get" (found only F1), `TODO`/`FIXME` (none), `Log.d/i/e/w` (none: the app
logs to an in-memory, redacted `DiagLog`), empty `catch {}` (only around releasing the recognizer, which is
acceptable), dead buttons (none found in the chat/settings screens read).

## 3. Security and privacy

| Check | Result |
|---|---|
| API keys in source / APK / logs | None. Keys are typed by you, stored encrypted (`SecretStore`, Android Keystore), sent only in the `x-goog-api-key` / `Authorization` header. `DiagLog` redacts. Test `keyIsSentOnlyInHeaders` and the new `contextIsActuallySentToGemini`. |
| Secrets in git history | Not scanned in full for this audit. The diff of this fix was checked: no keys. |
| HTTP | HTTPS only (Gemini, Groq, OpenRouter, Wikipedia, GitHub API). |
| Exported components | `MainActivity` (launcher), `HomeAlias` (disabled until launcher mode), Accessibility and Notification services (protected by their `BIND_*` system permissions). Receivers and the FileProvider are not exported. |
| PendingIntents | All `FLAG_IMMUTABLE`. |
| Permissions | Added only `ACCESS_NETWORK_STATE` (normal, no prompt). Contacts, mic and notifications are asked when first needed. |
| Accessibility | Reads the screen only when you press the shortcut; no continuous capture; refused in banking apps; typing asks first and skips password fields. |
| Notifications → AI | Never added to Gemini context (`BrainRouter.history` uses only messages marked as Cloud AI turns). |
| Prompt injection | Gemini output is shown and spoken only. It is never parsed into phone commands, so a reply can't trigger an action. |
| Dangerous actions | Calls, messages, alarms, typing, deleting: confirmation. Payments, banking, OTP, passwords: blocked (SafetyGate). |
| Private text to the cloud | Refused before sending (OTP, password, card, phone number, email), and ULTRON now says so in the chat. |

## 4. Feature inventory

"Unit-tested" means automated tests of the logic ran on GitHub Actions. **Nothing below is verified on the phone yet**,
so nothing is marked "working".

| Feature | Implementation | Defect found | Fix | Automated test | Device test | Status |
|---|---|---|---|---|---|---|
| Gemini brain | `CloudClient`, `GeminiRequest`, `BrainRouter` | F1–F6, F9 | ✅ | `BrainPipelineTest`, `BrainRouterTest`, `CloudClientTest`, `GeminiRequestTest` | AI-1…AI-10 | Fixed · requires external API (your key) |
| Voice conversation | `SpeechInput` → `handleUserText` → `SpeechOutput` | Same brain path as typed (F1) | ✅ | Routing tested; Android speech not unit-testable | V-1…V-9 | Fixed in code · needs phone |
| Wake word "Sonu" | Vosk in `WakeService` | F8 | ✅ (pause during TTS) | `WakeWordTest` | V-2, V-8 | Requires permission · needs phone |
| Phone navigation | Accessibility `global()` | F11 | ✅ | `PhoneControlPhrasesTest` | P-2, P-12 | Requires permission |
| App launching | `PackageManager` + `AppMatcher` | F12 | ✅ | `CommandRouterTest`, `AppMatcherConfirmTest` | P-1, P-11 | Fixed in code |
| Accessibility actions | tap, scroll, type, list | none new | — | `FeatureRouterTest` | P-2 | Requires permission |
| Notifications | `NotifListener` | none new | — | `NotifAndSecretaryRulesTest` | P-6 | Requires permission |
| Calls / messages | dialer / SMS / WhatsApp intents + confirm | none new | — | `CallMessageTest` | P-7, P-8 | Requires permission (Contacts) |
| Media controls | — | missing | 🆕 | `PhoneControlPhrasesTest` | P-9 | New · needs phone |
| Maps directions | — | missing | 🆕 | `PhoneControlPhrasesTest` | P-10 | New · needs phone |
| Current location | — | missing | not built | — | — | Not implemented (needs location permission; not requested) |
| TTS | `SpeechOutput` | F8 (wake interaction) | ✅ | not unit-testable | V-1, V-7 | Needs phone |
| Local commands | `CommandRouter`, `CompanionBrain` | F4 | ✅ | `CommandRouterTest`, `CompanionBrainTest` | AI-4, P-4, P-5 | Fixed in code |
| Memory | encrypted `MemoryStore` | none new | — | `MemoryTest` | — | Unchanged |
| Camera vision | photo you approve → Gemini | none new | — | `StudioTest` | — | Requires permission + key |
| Screen intelligence | Accessibility shortcut snapshot | none new | — | `FilesAndScreenTest` | — | Requires permission |
| Reminders, lists, projects, money notebook, files, research, coding partner, translator, content studio, security guardian, agents | as built in S9–S12 | none new (F17 noted) | — | their own test classes | — | Unchanged · not phone-tested |
| Launcher mode | `HomeAlias` | none new | — | none | — | Unchanged |

## 5. Not done in this pass (honest list)

- No phone or emulator run (no Android SDK on the phone; no emulator in CI).
- Full git-history secret scan, Android lint review of every warning, and the wake-model acoustic test were not
  repeated (see [AUDIT-STATUS.md](AUDIT-STATUS.md) for the earlier wake-word work).
- Current-location lookup and Accessibility gestures (`dispatchGesture`) were not added; they need extra permissions
  or `canPerformGestures`, and nothing in the current commands requires them.
