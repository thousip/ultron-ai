# Roadmap

Each milestone is small. **A milestone is only "done" after the GitHub build is green ✅ *and* you've tested it on your phone.** Generated code alone doesn't count.

| # | Milestone | Done when (tested on the phone) | Status |
|---|---|---|---|
| M0 | Build pipeline + "Hello ULTRON" APK + fixed signing key | The APK installs and opens; a second build installs **as an update** | 🔨 Build ✅ verified · waiting for your phone test |
| M1 | Character home screen: idle breathing and blinking, plus distinct listening / thinking / speaking looks | Smooth on your phone with your own image | ⏳ |
| M2 | Push-to-talk voice: speech to text → spoken reply → mouth movement | English works; Telugu checked and the result written down | ⏳ |
| M3 | Offline command router + safe actions: open app, settings, alarm, timer, torch, volume, web search, device status | Each action reports a true, verified result | ⏳ |
| M4 | Optional Gemini (off by default) with clear privacy controls | Chat works when switched on; everything still works with it off | ⏳ |
| M5 | On-device "Sonu" wake-word test (Vosk), app open | We know if "Sonu" is detected and how often it triggers by mistake | ⏳ |
| M6 | Background wake word + screen-off + battery test | Works with the screen off for 30+ minutes; battery use measured | ⏳ |
| M7 | Local memory, with view and delete | Memory survives a restart; delete really deletes | ⏳ |
| M8 | Four panels with real device info | Real notifications, recent apps (Usage access), tasks, progress | ⏳ |
| M9 | Calls and messages with confirmation + notification reading and actions | Nothing is sent without your "yes"; OTPs and banking are blocked | ⏳ |
| M10 | Screen awareness (accessibility), consent-based | Reads the current screen only when you ask | ⏳ |
| M11 | Optional HOME launcher mode + final integration | ULTRON can be the default Home app; full test checklist passed | ⏳ |

## If "Sonu" isn't reliable (M5)

The wake word **stays "Sonu"**. We try in this order:
1. Similar-sounding spellings in Vosk's word list (you still say "Sonu")
2. Another Vosk model
3. A custom on-device "Sonu" model (openWakeWord, trained free on Google Colab)

The wake word is **never changed silently**. Any change needs your explicit approval.

Push-to-talk (M2) always works as the fallback.

See [decisions.md](decisions.md) and [M0-plan.md](M0-plan.md).
