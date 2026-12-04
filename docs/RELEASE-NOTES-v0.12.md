# ULTRON v0.12 — release candidate (build #30)

**Status: release candidate, NOT phone-tested.** It becomes a release only after the [phone checklist](PHONE-CHECKLIST-v0.12.md) passes and you approve it.

## Fixed (from the Build #19 audit; all need your phone test)
- Cloud AI: up to 2 retries with backoff for 429/5xx, Google's exact error shown, a fallback model, an optional free backup provider (Groq / OpenRouter), 15 s limit, larger output budget so "thinking" models don't return empty answers.
- Wake word: sensitivity setting, native recognizer closed on every restart (memory leak fixed), model files checked and re-downloadable, microphone handshake with push-to-talk, diagnostics of what was heard.
- Speech: checks the language is installed before listening, download with progress (Android 14+), clear text for every error code, one automatic retry.
- New Settings → Diagnostics (in memory only, secrets redacted).

## New: the 20 features
See [ULTRON-20-FEATURE-ROADMAP.md](audits/ULTRON-20-FEATURE-ROADMAP.md) for every phrase and limit.

## Privacy and safety
- No new dangerous permissions. Added only RECEIVE_BOOT_COMPLETED (re-arm reminders) and a private, non-exported FileProvider for camera photos.
- Never automatic: sending messages, calling, paying, typing into password fields, deleting files.
- Encrypted on the phone: memory, reminders/lists, projects, money notebook (Android Keystore).
- Sent only with your switch/consent: Cloud AI (question text), Wikipedia (topic), camera vision (one photo you approve), GitHub (public data only).

## Build facts
- Version 0.12.30, package `com.ultron.app`, arm64-v8a, signed with the ULTRON key (certificate SHA-256 `9a3fe9c9…`).
- CI: unit tests + build + Android lint (0 errors) on every push.
