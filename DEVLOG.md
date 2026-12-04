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
