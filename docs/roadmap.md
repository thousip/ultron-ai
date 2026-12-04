# Roadmap

**A milestone is only "done" after the GitHub build is green ✅ *and* you've tested it on your phone.** Generated code alone never counts.

| # | Milestone | Done when (tested on the phone) | Status |
|---|---|---|---|
| M0 | Build pipeline, installation, signing, update mechanism, key backup | Build 3 installs; build 4 installs **as an update**; key backed up privately | 🔨 Builds ✅ verified · waiting for your phone test |
| M1 | Character home screen: red/black design, four panels, idle animation, state visuals, in-app character picker | Your image shows in the centre; breathing and glow are smooth; panels open and close | ✅ Approved by you |
| M2 | Push-to-talk, speech recognition, text-to-speech, conversation screen, interrupting speech, English + Telugu tests | You talk and ULTRON replies aloud; Telugu support measured and written down | 🔨 Build ✅ (#8, unit tests pass) · waiting for your phone test ([checklist](M2-test.md)) |
| M3 | Offline command router + safe actions (apps, torch, volume, alarm, timer, settings, device status, search, calendar, clipboard, share) | Each action reports a true, verified result | ⏳ |
| M4 | Optional Gemini (off by default) + privacy controls | Works when switched on; offline mode still useful | ⏳ |
| M5 | Local "Sonu" wake word + background, screen-off and battery testing | Detection rate, false triggers and battery use measured on your phone | ⏳ |
| M6 | Local memory + view / delete / clear / remember controls | Memory survives a restart; delete really deletes | ⏳ |
| M7 | Real panels: notifications, recent apps, tasks, progress | Real data shown after you grant access | ⏳ |
| M8 | Confirmed call and message assistance | Nothing is sent or called without your final tap | ⏳ |
| M9 | Consent-based screen awareness (accessibility) | Reads the screen only when enabled and asked; indicator visible | ⏳ |
| M10 | Launcher mode, background reliability, final integration, release testing | The full test checklist passes on your phone | ⏳ |

## If "Sonu" isn't reliable (M5)

The wake word **stays "Sonu"**. We try in this order:
1. Similar-sounding spellings in Vosk's word list (you still say "Sonu")
2. Another Vosk model
3. A custom on-device "Sonu" model (openWakeWord)

The wake word is **never changed silently**. Push-to-talk (M2) always works.

See [IMPLEMENTATION-PLAN.md](IMPLEMENTATION-PLAN.md) for how each milestone is built.
