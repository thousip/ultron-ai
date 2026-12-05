# ULTRON install guide

> **Current: v0.13 release candidate.** What's new: [RELEASE-NOTES-v0.13.md](RELEASE-NOTES-v0.13.md) · test it: [PHONE-CHECKLIST-v0.13.md](PHONE-CHECKLIST-v0.13.md). The sections below still apply. Two APKs are offered now: `ultron-apk` (default) and `ultron-apk-release` (faster); both use the same key and install as updates.

## (Original v0.11 test-release guide)

**This is a test release.** Every milestone (M0–M10) is built and unit-tested, but **none of M3–M10 is phone-tested yet.**
Use the checklists `docs/M3-test.md` … `docs/M10-test.md` and report what works.

## Get and install the APK
1. GitHub → `thousip/ultron-ai` → **Actions** → latest green "Build APK" run → **Artifacts** → `ultron-apk` (a zip) → unzip → `ULTRON-buildNN.apk`.
2. Open it on the phone → Install / **Update**. Same signing key every time, so updates keep your data.
3. Check: Settings → About shows the version (0.11.NN).

The signing certificate SHA-256 starts with `9a3fe9c9`. Every build is checked automatically in GitHub Actions.

## Permissions (all optional except the microphone for voice)

| Permission / access | When it's asked | Used for |
|---|---|---|
| Microphone | First tap on 🎙 (or turning the wake word on) | Push-to-talk, wake word |
| Contacts (read) | First "call/message <name>" | Finding the number; never uploaded |
| Notifications (post) | Turning the wake word on (Android 13+) | The "listening" notification |
| Set alarm | Never asked (normal permission) | Asking the Clock app to set alarms/timers |
| Internet | Never asked (normal permission) | Only optional Cloud AI and the wake-model download |
| Notification access | You allow it in Android (Alerts panel button) | Alerts panel; seeing, resuming and checking songs (v0.13) |
| Usage access | You allow it in Android (Apps panel button) | Recent apps panel |
| Accessibility "ULTRON screen reader" | You enable it in Android | Screen reading when you press the shortcut or ask; phone control (back, scroll, tap, in-app search); confirming app launches |
| Home app | You choose it in Android | Launcher mode |

**Never requested:** call or SMS sending, reading SMS, writing contacts, storage access, location.

**Restricted settings (Android 13+ for installed APKs):** if Notification access or Accessibility is greyed out:
App info → ⋮ (top right) → **Allow restricted settings**, then try again.

## Privacy summary
- Offline by default: replies, actions, memory, wake word, panels and screen reading all run on the phone.
- Cloud AI (Gemini) is OFF by default. When ON, it gets only the text of the current question — never audio, history, memory, notifications, contacts or the screen.
- Your Gemini key is stored encrypted with the Android Keystore. Your character image stays in private storage. `allowBackup=false`.

## Recovery
- **ULTRON is the Home app and something is wrong:** Android Settings → Apps → Default apps → Home app → choose the ColorOS launcher.
- **Wake word stops in the background:** Settings → Background reliability → turn battery optimization off; ColorOS App info → Battery → Allow background activity; lock ULTRON in Recent apps.
- **After a reboot:** open ULTRON once (Android 14+ doesn't let the microphone service start by itself).
- **A crash:** Settings → About shows the last crash (stored only on the phone). Tell me what it says.

## Known limitations (honest)
- "Sonu" is matched by sound ("so new" / "sonny") because the free offline model has no word "sonu"; false wakes and misses are possible. Measure them in M5-test.
- Wi-Fi, Bluetooth, mobile data, airplane mode and location: Android doesn't let apps switch these; ULTRON opens the right settings page.
- Timers and calendar events can't be checked by apps; ULTRON says so.
- From the background, the wake word shows a "tap to talk" notification (Android blocks apps from opening themselves).
- Image characters show hand gestures as animated signs (a flat image has no movable hands). No lip-sync, as agreed.
- Telugu replies and commands cover common phrases only; a native speaker should check them.
- APK is 64-bit ARM only (fits the OPPO CPH2823).
