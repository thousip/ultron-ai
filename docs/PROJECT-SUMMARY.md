# ULTRON: Project summary

*Last updated: 2026-12-04. This is a one-page overview; the linked files have the full detail.*

## 1. What ULTRON is ([README](../README.md))

ULTRON is a friendly personal AI companion and optional Android launcher, built with **Kotlin + Jetpack Compose**.

**Features**
- Wake word **"Sonu"**, detected on the phone only, plus push-to-talk
- Speaks **English and Telugu**
- Your anime character in the centre:
  - **Idle:** breathing and blinking
  - **Listening, thinking and speaking:** each has its own distinct look
  - **Active:** four panels (recent apps, tasks, notifications, progress)
- Phone help: apps, settings, alarms, timers, torch, volume, search, device status
- Calls and messages, always with your confirmation
- Notifications
- Local memory
- Screen awareness, only with your consent

**Budget:** ₹0

## 2. Current progress

| Area | Status |
|---|---|
| Research, architecture, roadmap, permissions docs | ✅ Done |
| Decisions D1–D10 | ✅ Agreed ([decisions.md](decisions.md)) |
| GitHub repo | ✅ **Public**: `thousip/ultron-ai` |
| M0 build pipeline, signing, updates | ✅ Used for every build since; key-backup confirmation from you still open |
| M1 character home, M2 voice | ✅ Approved by you |
| Animation engine (v0.3) | 🔨 Built, build #10 ✅ · phone test pending |
| M3 offline actions · M4 Gemini · M5 "Sonu" · M6 memory · M7 panels · M8 calls/SMS · M9 screen · M10 launcher | 🔨 All built (builds #11–#18+ ✅, 76 local unit tests pass, CI unit tests pass, APK signed with the ULTRON key) · **phone tests pending** |

See [RELEASE.md](RELEASE.md) for install steps, permissions, privacy and known limitations.

## 3. Environment ([research-findings](research-findings.md))

| Item | Value |
|---|---|
| Phone | OPPO CPH2823 (ColorOS), **Android 16 / SDK 36**, about 3.5 GB RAM |
| Dev setup | Termux + Ubuntu (proot) + Claude Code + git + gh |
| Builds | No Android SDK on the phone, so **all builds run on GitHub Actions** |

## 4. Research in short

- **Jarvis**
  - Good patterns to rebuild: structured AI plans, honest results for each action, and opening the dialler or SMS app instead of acting directly.
  - Its AI is locked to the original developer's Firebase project.
- **Rox**
  - Good pattern to rebuild: the **Vosk** wake word running in a microphone foreground service. Its brain is a remote web app.
- **Licensing:** neither app licenses its own code, so we copy **ideas only**.

## 5. Architecture ([architecture](architecture.md))

```
Compose UI (character + 4 panels + settings + memory)
        │
UltronViewModel: Idle → Listening → Thinking → Speaking
   │        │           │          │         │
 voice    brain       actions    memory    panels
          offline     + safety   on the
          router +    gate       phone
          optional
          Gemini
wakeword: Vosk foreground service ("Sonu"), on the phone only
```

## 6. Key decisions ([decisions](decisions.md))

| # | Decision |
|---|---|
| D1 | GitHub Actions builds; fixed signing key kept in GitHub secrets plus your backup; never committed |
| D2 | Wake word is exactly **"Sonu"**; Vosk tested early; never changed silently |
| D3 | Layered character art (start with one image) |
| D4 | Gemini is optional, **off by default**, with a visible indicator; offline stays useful |
| D5 | Repo stays **public**; no secrets or private info |
| D6 | Your character art is picked in the app and **not stored in the repo** |
| D7 | Cloud AI receives **only the current request text**; never audio, history, notifications or other personal data |
| D8 | API key is typed into the app and stored encrypted on the phone |

## 7. Android 16 limits ([android16-permissions](android16-permissions.md))

- **Wake word in the background:** needs a microphone foreground service. It can only start while ULTRON is visible, and it can't start at boot (Android 15+).
- **Accessibility and notification access:** need *Allow restricted settings* first, because you install the app yourself.
- **Screen capture:** consent every session.
- **Running apps:** can't be listed; ULTRON shows **recently used** apps instead.
- **ColorOS:** you must manually allow background activity and auto-launch.

## 8. Roadmap ([roadmap](roadmap.md) · [implementation plan](IMPLEMENTATION-PLAN.md))

| M0 | M1 | M2 | M3 | M4 | M5 |
|---|---|---|---|---|---|
| Build, signing, updates | Character home + panels | Voice EN/TE | Offline actions | Optional Gemini | "Sonu" + background |

| M6 | M7 | M8 | M9 | M10 |
|---|---|---|---|---|
| Memory | Real panels | Calls / SMS | Screen awareness | Launcher + release |

## 9. Top risks

| Risk | Mitigation |
|---|---|
| "Sonu" not detected reliably by Vosk | M5 test; similar spellings, another model, custom on-device model; push-to-talk fallback |
| ColorOS stops the background service | Settings guide; test at M6; launcher mode |
| Telugu voice support missing | Check at M2; Telugu text fallback |
| Lost signing key | Backup instructions (M0) |
| Free-tier AI privacy | Off by default; request text only |
| Copyright on character art | Art stays on the phone (D6) |

## 10. Next step

**Your phone tests.** Install the latest APK (see [RELEASE.md](RELEASE.md)) and go through `docs/M3-test.md` → `docs/M10-test.md`.
Report what fails; each milestone is marked ✅ only after you confirm it.
