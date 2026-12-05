# Phone control status

*2026-12-05 · Details of the launch bug: PHONE-CONTROL-BUG-REPORT.md. Per-app view: APP-CAPABILITY-MATRIX.md.*

| Control | Method | Needs | Result reporting | Status |
|---|---|---|---|---|
| Open app by name | PackageManager, launch intent, role intents | — | Only "Opened" with evidence | ✅ 📱 |
| Home | Accessibility, or the Home intent | — | Checked | ✅ 📱 |
| Back, recents, notification shade, quick settings, lock, screenshot | `performGlobalAction` | Phone control + Accessibility | Android accepted / refused | ✅ 📱 |
| Scroll up/down | Largest scrollable node | Same | "nothing to scroll" if none | ✅ 📱 |
| Tap a visible control | Semantic node match; asks if ambiguous; risky buttons need confirmation | Same | Tap result | ✅ 📱 |
| Type into the focused field | `ACTION_SET_TEXT` (asks first; never password fields) | Same | Read back | ✅ 📱 |
| Flashlight | CameraManager torch | — | Torch callback | ✅ 📱 |
| Volume | AudioManager | — | Level read back | ✅ 📱 |
| Brightness, rotation | Display settings page | — | Opens page; can't change it directly without WRITE_SETTINGS (not requested) | ✅ page only |
| Wi-Fi / Bluetooth / location / data / airplane | Settings pages and panels | — | You tap the switch (Android forbids apps toggling these) | ✅ 📱 |
| Media keys / sessions | MediaSession (verified) or media key | Notification access for verification | Verified or labelled unverified | ✅ 📱 |
| Directions / place search | Maps intents | — | Checked launch | ✅ 📱 |

Diagnostics: Settings → Diagnostics → **Phone control** shows each request, its verdict and why it failed.
Setup checklist: Settings → Phone control.
