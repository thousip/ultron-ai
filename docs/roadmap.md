# Roadmap

**A milestone is only "done" after the GitHub build is green ✅ *and* you've tested it on your phone.** Generated code alone never counts.

| # | Milestone | Done when (tested on the phone) | Status |
|---|---|---|---|
| M0 | Build pipeline, installation, signing, update mechanism, key backup | Build 3 installs; build 4 installs **as an update**; key backed up privately | 🔨 Builds ✅ verified · waiting for your phone test |
| M1 | Character home screen: red/black design, four panels, idle animation, state visuals, in-app character picker | Your image shows in the centre; breathing and glow are smooth; panels open and close | ✅ Approved by you |
| M2 | Push-to-talk, speech recognition, text-to-speech, conversation screen, interrupting speech, English + Telugu tests | You talk and ULTRON replies aloud; Telugu support measured and written down | ✅ Approved by you (build #9) |
| M3 | Offline command router + safe actions (apps, torch, volume, alarm, timer, settings, device status, search, calendar, clipboard, share) | Each action reports a true, verified result | 🔨 Built · build #11 ✅ · unit tests pass · waiting for your phone test ([checklist](M3-test.md)) |
| M4 | Optional Gemini (off by default) + privacy controls | Works when switched on; offline mode still useful | 🔨 Built · build #12 ✅ · needs your own free Gemini key · waiting for your phone test ([checklist](M4-test.md)) |
| M5 | Local "Sonu" wake word + background, screen-off and battery testing | Detection rate, false triggers and battery use measured on your phone | 🔨 Built (step 1 below) · build #13 ✅ · waiting for your phone test ([checklist](M5-test.md)) |
| M6 | Local memory + view / delete / clear / remember controls | Memory survives a restart; delete really deletes | 🔨 Built · build #14 ✅ · waiting for your phone test ([checklist](M6-test.md)) |
| M7 | Real panels: notifications, recent apps, tasks, progress | Real data shown after you grant access | 🔨 Built · build #15 ✅ · waiting for your phone test ([checklist](M7-test.md)) |
| M8 | Confirmed call and message assistance | Nothing is sent or called without your final tap | 🔨 Built · build #16 ✅ · waiting for your phone test ([checklist](M8-test.md)) |
| M9 | Consent-based screen awareness (accessibility) | Reads the screen only when enabled and asked; indicator visible | 🔨 Built · build #17 ✅ · waiting for your phone test ([checklist](M9-test.md)) |
| M10 | Launcher mode, background reliability, final integration, release testing | The full test checklist passes on your phone | 🔨 Built · build #18+ ✅ · waiting for your phone test ([checklist](M10-test.md), [release notes](RELEASE.md)) |
| v0.12 | Build-19 stabilization + **your 20 features** (F01–F20) | The [v0.12 phone checklist](PHONE-CHECKLIST-v0.12.md) passes | 🔨 Built · builds #20–#30 ✅ · lint 0 errors · waiting for your phone test ([feature status](audits/ULTRON-20-FEATURE-ROADMAP.md), [release notes](RELEASE-NOTES-v0.12.md)) |

**Also built:** the character animation engine (v0.3, build #10): 1,137 verified-distinct animations, mesh animation of your own image, Studio preview and controls. Waiting for your phone test.

"🔨 Built" means: the code is written, unit tests pass locally and in GitHub Actions, and the signed APK builds. It does **not** mean phone-tested. Only you can mark a milestone ✅.

## If "Sonu" isn't reliable (M5)

The wake word **stays "Sonu"**. We try in this order:
1. Similar-sounding spellings in Vosk's word list (you still say "Sonu") — **this is what's built now.** Checked: the free `vosk-model-small-en-in-0.4` has no word "sonu", so ULTRON listens for "so new" / "sonny" said on their own
2. Another Vosk model
3. A custom on-device "Sonu" model (openWakeWord)

The wake word is **never changed silently**. Push-to-talk (M2) always works.

See [IMPLEMENTATION-PLAN.md](IMPLEMENTATION-PLAN.md) for how each milestone is built.
