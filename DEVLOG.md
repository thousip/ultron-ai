# Dev log

## 2026-12-04: Research session 1

- Inspected the environment: Android 16 (SDK 36), OPPO CPH2823, Ubuntu 26.04 in proot, jadx available, no Android SDK or Gradle.
- Found that `JARVIS_SOURCE` was incomplete. Decompiled the Jarvis app code again from the APK with jadx.
- Decompiled the Rox app code (classes2–4.dex). Analysed its wake word (Vosk), services and phone control.
- No licence found for either app's own code, so we only learn from their ideas.
- Wrote the research, architecture, roadmap, permissions and decisions docs.
- **Not done:** no app code, no build, no on-phone testing.
- Added docs/PROJECT-SUMMARY.md (one-page overview); repo pushed to private GitHub thousip/ultron-ai.
- **Next:** answer D1–D4 in `docs/decisions.md`, then start M0.

## 2026-12-04: Decisions review

- Reviewed all docs. Proposed answers for D1–D4, with pros and cons (`docs/decisions.md`):
  - **D1:** GitHub Actions + a fixed signing key
  - **D2:** "Sonu" with Vosk on the phone
  - **D3:** layered PNGs
  - **D4:** optional Gemini free tier
- Proposed **M1.5**, an early wake-word test, because the wake word is the biggest risk.
- Wrote `docs/M0-plan.md`. **M0 is not started**; it waits for your approval.
