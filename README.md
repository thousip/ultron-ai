# ULTRON

A personal AI companion and Android launcher, built with Kotlin and Jetpack Compose.

**Status:** Research phase. No app code yet. The architecture is waiting for your approval (see `docs/decisions.md`).

## Vision (short)

- Wake word **"Sonu"**, detected on the phone only
- A friendly companion that speaks English and Telugu
- Your anime character as the face and home screen
- **Idle mode:** the character on its own, blinking and breathing
- **Active mode:** four panels (apps, tasks, notifications, progress)
- Voice conversation, phone control and screen awareness, always with your consent
- Local memory
- Eventually your default Home app
- Budget: **₹0**

## Documents

| File | What's inside |
|---|---|
| `docs/research-findings.md` | Environment, the Jarvis and Rox analysis, licensing, and what is confirmed or uncertain |
| `docs/architecture.md` | Proposed app structure |
| `docs/roadmap.md` | Milestones M0–M10, each with a test |
| `docs/android16-permissions.md` | Android 16 limits and the permissions we need |
| `docs/decisions.md` | Choices already agreed + D1–D4 (proposed, with pros and cons) |
| `docs/M0-plan.md` | Plan for milestone M0: minimal app + free GitHub Actions build |
| `docs/PROJECT-SUMMARY.md` | One-page overview of everything |
| `DEVLOG.md` | Dated log of what was done |

## Ground rules

1. Never claim an action succeeded unless it actually did.
2. Never send messages, make calls or do anything sensitive without your confirmation.
3. Wake-word audio stays on the phone.
4. Don't copy code from Jarvis or Rox. We study their ideas and rebuild them ourselves.
5. Use free and open-source tools. Paid APIs are off-limits for now.
