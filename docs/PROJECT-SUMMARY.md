# ULTRON: Project summary

*Last updated: 2026-12-04. This is a one-page overview of everything in `docs/`. The linked files have the full detail.*

## 1. What ULTRON is ([README](../README.md))

ULTRON is a personal AI companion and Android launcher, built with **Kotlin + Jetpack Compose**.

**Features**
- Local wake word **"Sonu"**
- Friendly personality that speaks **English and Telugu**
- Your anime character as the face and home screen:
  - **Idle mode:** the character alone, blinking and breathing
  - **Active mode:** 4 panels for apps, tasks, notifications and progress
- Voice conversation
- Phone control
- Screen awareness, only with your consent
- Local memory
- Eventually the default Home app

**Budget:** ₹0

**Ground rules**
1. ULTRON never claims an action succeeded unless it actually did.
2. Sensitive actions always need your confirmation.
3. Wake-word audio stays on the phone.
4. No code is copied from the reference apps.
5. Free and open-source tools first.

## 2. Current progress

| Area | Status |
|---|---|
| Environment inspection | ✅ Done |
| Reference app analysis (Jarvis, Rox) | ✅ Done (by reading code only, not run) |
| Architecture proposal | ✅ Written, **waiting for your approval** |
| Roadmap | ✅ Written |
| GitHub repo (private) | ✅ `thousip/ultron-ai` |
| App code | ⏳ Not started (on purpose) |
| On-phone testing | ⏳ None yet |

## 3. Environment ([research-findings §1](research-findings.md))

| Item | Value |
|---|---|
| Phone | OPPO CPH2823, ColorOS, **Android 16 (SDK 36)**, aarch64, MediaTek |
| RAM | About 3.5 GB, already under heavy use (tight) |
| Dev setup | Termux + Ubuntu 26.04 (proot) + Claude Code |
| Available | Java 21, git, gh, Python, Node, jadx |
| Missing | Android SDK, Gradle, Kotlin compiler, adb |
| Phone storage | Readable from Ubuntu at `/sdcard` |

## 4. Research findings ([research-findings §3–6](research-findings.md))

**Jarvis**
- How it works:
  1. The Android speech recognizer turns your voice into text.
  2. Gemini, given a strict JSON format, turns the text into a plan.
  3. An action executor carries out the plan (20 action types).
  4. Each action returns a result (`success` + message), which is saved to a log database.
- Its AI is locked to the original developer's Firebase project, so **we can't reuse it**.
- Good ideas to rebuild:
  - Structured plans
  - Honest per-action results
  - Opening the dialler or SMS app instead of calling or sending directly
- It has no Telugu.
- Its folder of decompiled code in Downloads was incomplete. I decompiled the app again from the APK.

**Rox**
- Wake word:
  - **Vosk** (offline, Apache-2.0) in a microphone foreground service
  - 16 kHz audio
  - Vosk only listens for a short list of wake phrases
  - Skips quiet audio
  - Waits 3 s after each detection and allows at most 5 per minute
- Its brain is a remote web app, so **we can't reuse it**.
- It has an accessibility service, a notification listener, and a blocklist of payment apps (a good idea to copy).

**Licensing**
- Neither app includes a licence for its own code. That means all rights are reserved.
- So we study their ideas only. All ULTRON code is written fresh.
- No third-party code, APKs or decompiled files are in this repository.

## 5. Proposed architecture ([architecture](architecture.md))

```
Compose UI (character + 4 panels + settings + memory viewer)
        │
UltronViewModel: Idle → Listening → Thinking → Speaking
   │        │          │          │         │
 voice    brain     actions    memory    panels
          router +  + safety   Room +    notifications,
          optional             DataStore recent apps
          free LLM
wakeword: Vosk foreground service ("Sonu"), on the phone only
```

**Key design points**
- An **offline command router** handles simple commands with no internet. The LLM is optional and only for chat.
- Every action returns `ActionResult(success, message)`. ULTRON speaks from that real result.
- Confirmation tiers:
  - Safe actions run immediately.
  - Sensitive ones need your "yes".
  - Payment apps are blocked.
- Memory stays on the phone, and you can view and delete it.

## 6. Technical decisions ([decisions](decisions.md))

**Agreed**
- Reference apps are for research only. No code is copied.
- Kotlin + Compose, budget ₹0, wake word processed only on the phone.
- Confirmation for sensitive actions, and honest action results.
- The project is shared through a private GitHub repo.

**Open, waiting for your answer**

| # | Question | Recommendation |
|---|---|---|
| D1 | Where to build the app | **GitHub Actions (free)**. Phone RAM is too tight for Gradle. A fixed signing key is kept in GitHub secrets. |
| D2 | Wake word | **"Sonu"**, detected on the phone with Vosk; tested early at M1.5; openWakeWord as backup |
| D3 | Character art format | **Layered PNGs** (base, eyes ×3, mouth ×3). Starting from one image is OK. |
| D4 | AI brain | **Optional Gemini free tier** from M4. Key stays on the phone; ULTRON works offline without it. |

**Status: PROPOSED, waiting for your approval.** The pros and cons are in [decisions.md](decisions.md).

## 7. Android 16 limits ([android16-permissions](android16-permissions.md))

- **Wake word in the background**
  - Needs a microphone foreground service.
  - The service can only start **while ULTRON is on screen**.
  - Since Android 15 it **can't start at boot**. Planned workaround: ULTRON as the Home app appears at boot, so it can start the service then.
- **Accessibility and notification access**
  - Apps you install yourself need *Allow restricted settings* turned on first.
- **Screen capture**
  - You must give consent every session, and a status-bar indicator shows while it runs.
- **Running apps**
  - Android can't list other apps' running processes. ULTRON can only see recently used apps (Usage access).
- **ColorOS**
  - You must manually allow background activity and auto-launch.
- **Other Android 16 requirements**
  - Target SDK 36
  - Edge-to-edge display is mandatory
  - Predictive back gesture

## 8. Roadmap ([roadmap](roadmap.md))

| # | Milestone | Done when (tested on the phone) |
|---|---|---|
| M0 | Build pipeline + "Hello ULTRON" | The APK installs and opens |
| M1 | Animated character home screen | It blinks and breathes smoothly |
| M1.5 | Early "Sonu" wake-word test (proposed) | We know if Vosk detects "Sonu" |
| M2 | Push-to-talk voice + spoken reply | English works; Telugu checked |
| M3 | Offline router + 8 safe actions | True results reported |
| M4 | Personality through the optional free LLM | Natural chat with an offline fallback |
| M5a–c | "Sonu" wake word: screen on → screen off → battery | Reliability measured |
| M6 | Local memory | Survives a restart |
| M7 | Active mode with 4 panels | Real data shown |
| M8 | Calls and messages with confirmation | Nothing sent without "yes" |
| M9 | Screen awareness (accessibility) | Reads the current screen |
| M10 | Launcher mode + wake word at boot | ULTRON is the default Home app |

## 9. Risks

| Risk | Impact | Mitigation |
|---|---|---|
| "sonu" missing from Vosk's vocabulary | The wake word may not work | Test early (M1.5). Fallbacks that keep "Sonu": similar spellings, another model, or a custom openWakeWord model |
| New signing key on every build | Updates fail; you'd have to uninstall | A fixed signing key stored in GitHub secrets (M0) |
| Free-tier AI may use your chat text | Privacy | Warning in the app, an on/off switch, never send private data |
| ColorOS kills the background service | No wake word with the screen off | Battery and auto-launch settings, a persistent notification; test at M5b |
| Battery drain from always-on listening | Phone usability | Skip silent audio, measure at M5c |
| Telugu speech recognition or voice output unavailable | Weaker Telugu support | Check at M2; fall back to typed or English replies |
| Phone RAM too small for local builds | Can't build on the phone | GitHub Actions (D1) |
| Free LLM limits change | Chat stops working | The offline router keeps core commands working |
| Accessibility restrictions | Screen features blocked | Clear setup guide; feature stays optional |
| Copyright on the anime character | Can't publish the app | Personal use only |

## 10. Next recommended milestone: **M0**

**Prerequisite:** your approval of D1–D4.

**Full plan:** [M0-plan.md](M0-plan.md)

**Steps**
1. Create a minimal Kotlin + Compose project (target SDK 36, no permissions).
2. Add a GitHub Actions workflow that builds a debug APK for free.
3. Create a fixed signing key and store it in GitHub secrets.
4. Download the APK from the GitHub Actions page on your phone and install it.
5. **Done when:** "Hello ULTRON" opens, and a second build installs as an update.
