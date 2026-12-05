# ULTRON

A personal AI companion and Android launcher, built with Kotlin and Jetpack Compose.

**Status:** v0.15 in testing: one checked app launcher (voice, taps, panels, plans) with Diagnostics → App launch, the new app category bar with folders, and agent status phases, on top of v0.14. Built, unit-tested, lint-clean; **NOT device-tested**. Start with `docs/PHONE-CHECKLIST-v0.15.md` and `docs/audits/SONU-APP-LAUNCH-AND-AUTONOMY-REPORT.md`.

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
| `docs/RELEASE.md` | How to install, permissions, privacy, recovery, known limitations |
| `docs/IMPLEMENTATION-PLAN.md` | Code structure as built, safety levels per feature |
| `docs/animation.md` | Character animation engine |
| `docs/M1-test.md` … `docs/M10-test.md` | Phone test checklist for each milestone |
| `docs/PHONE-CHECKLIST-v0.15.md` | Phone checklist for v0.15 (launch repair + app library) |
| `docs/PHONE-CHECKLIST-v0.14.md` | Phone checklist for v0.14 (SONU operator) |
| `docs/PHONE-CHECKLIST-v0.13.md` | Phone checklist for v0.13 (phone control + agent layer) |
| `docs/PHONE-CHECKLIST-v0.12.md` | Phone checklist for v0.12 (stabilization + 20 features) |
| `docs/audits/ULTRON-20-FEATURE-ROADMAP.md` | The 20 features: phrases, status, honest limits |
| `DEVLOG.md` | Dated log of what was done |

## Ground rules

1. Never claim an action succeeded unless it actually did.
2. Never send messages, make calls or do anything sensitive without your confirmation.
3. Wake-word audio stays on the phone.
4. Don't copy code from Jarvis or Rox. We study their ideas and rebuild them ourselves.
5. Use free and open-source tools. Paid APIs are off-limits for now.
