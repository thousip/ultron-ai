# Android 16 limits and permissions

These are based on Android's documented rules. Items marked 📱 must be tested on the OPPO / ColorOS phone.

| Feature | Permission / setup | Limit |
|---|---|---|
| Voice input | `RECORD_AUDIO` (runtime) | — |
| Background wake word | `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `POST_NOTIFICATIONS` | The microphone service can only start **while ULTRON is on screen**. Since Android 15 it **cannot** start from `BOOT_COMPLETED`. A notification must always be visible. |
| Restart after reboot | The launcher (M10) | ULTRON as the Home app appears at boot, which should allow starting the service 📱 |
| Opening ULTRON from the background | `SYSTEM_ALERT_WINDOW` ("display over other apps") | Without it, Android blocks the app from opening itself |
| Notifications panel / reply | Notification access (special setting) | For apps you install yourself, first turn on App info → ⋮ → *Allow restricted settings* |
| Screen reading / taps | Accessibility service | The same restricted-settings step. Android's Advanced Protection mode blocks it if that mode is on. |
| Screenshot of the screen | MediaProjection (`FOREGROUND_SERVICE_MEDIA_PROJECTION`) | You must approve **every session**; a status-bar chip shows while it runs |
| Recent apps panel | `PACKAGE_USAGE_STATS` (Usage access) | Android can't list other apps' *running* processes; only recently used apps are visible |
| Alarms / timers | `SET_ALARM` | Handled through the Clock app |
| Torch | None (CameraManager) | — |
| SMS | `SEND_SMS`, or the SMS app composer | ULTRON always asks you to confirm first |
| Calls | `CALL_PHONE` / `ANSWER_PHONE_CALLS`, or the dialler | ULTRON always asks you to confirm first |
| Contacts | `READ_CONTACTS` | Asked for only when needed |
| Launcher | HOME intent filter | You choose ULTRON in Settings → Default apps → Home |
| Internet (optional LLM) | `INTERNET` | — |

## ColorOS steps you'll need to do yourself 📱

- Battery → ULTRON → **Allow background activity** / turn off optimisation
- App management → ULTRON → **Auto-launch** on
- Lock ULTRON in the recent-apps screen (pull it down or tap the lock icon)

## Android 16 notes for the code

- Target SDK 36.
- Edge-to-edge display is mandatory.
- Predictive back gesture is on by default.
