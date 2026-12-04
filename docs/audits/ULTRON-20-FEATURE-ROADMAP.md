# ULTRON: the 20 features (your list) — status

*Updated 2026-12-04, after the overnight run (builds #20–#30). Replaces the earlier proposed list.*

**Legend.** 🔨 **Built** = code written, unit tests pass locally and in GitHub Actions, signed APK builds, lint has 0 errors.
**Nothing below is phone-tested yet.** A feature becomes ✅ only after you test it on your OPPO CPH2823 ([checklist](../PHONE-CHECKLIST-v0.12.md)).

| # | Feature | What you can say / do | Commit · build | Status | Honest limits |
|---|---|---|---|---|---|
| F01 | Wake word "Sonu" | Say "Sonu" → "Yes?" → speak. Sensitivity Strict/Normal/Eager; re-download model; diagnostics show what was heard | 88483c9 #20, 79024d5 #22 | 🔨 Built | "sonu" isn't in the free Vosk model's vocabulary; it listens for sound-alikes. Accuracy unmeasured until WW-4/WW-5 |
| F02 | Voice conversation | Hands-free mode (listens again after each reply), "stop", spoken "Yes?" | 79024d5 #22 | 🔨 Built | Android doesn't allow speech recognition from the background |
| F03 | Phone automation | "go back/home", "open notifications", "scroll down", "tap Wi-Fi", "type hello", "what can I do here", chains ("open YouTube then scroll down"), routines | 79024d5 #22 | 🔨 Built | Needs Phone control switch + Accessibility. Banking apps and password fields refused |
| F04 | Notification intelligence | "read my notifications", "what did I miss", "hide notifications from …" | ea2aa7c #23 | 🔨 Built | Needs Notification access |
| F05 | Personal secretary | Reminders ("at 5 pm", "in 10 minutes", "tomorrow at 9:30"), lists, "plan my day" | ea2aa7c #23 | 🔨 Built | Reminders may arrive a few minutes late (no exact-alarm permission) |
| F06 | Screen intelligence | "explain this screen", "what should I do here" | 583ad5e #24 | 🔨 Built | Offline guess from the text you shared with the accessibility shortcut |
| F07 | AI coding partner | "build status", "latest commit", "open issues", "watch the build", "explain this error …", "Claude task: …" | 82973b8 #25 | 🔨 Built | GitHub allows 60 requests/hour without a token; explanations need Cloud AI |
| F08 | Project manager | ULTRON + TaajaMandi built in; notes, tasks, milestones, deadlines, "how is TaajaMandi going" | 82973b8 #25 | 🔨 Built | — |
| F09 | Web researcher | "research …", "look up …" → Wikipedia summary + source | 8896452 #26 | 🔨 Built | Settings → Research must be ON |
| F10 | Smart file manager | find, create, read/summarise, rename, organise, daily report | 583ad5e #24 | 🔨 Built | Only inside the one folder you pick; plain-text reading only |
| F11 | Camera vision | "what am I looking at", "read this label" | 8896452 #26 | 🔨 Built | Needs Cloud AI with a Gemini key; you approve each photo |
| F12 | Call assistant | "any missed calls", call notes per person; call back = confirm + you press Call | 21e76fe #27 | 🔨 Built | Missed calls come from notifications, not the call log |
| F13 | Messaging assistant | "read my messages", "what did Ravi say", "reply to Ravi" → 3 suggestions, "reply 2" | ea2aa7c #23 | 🔨 Built | Never sends: you press Send |
| F14 | Personal finance | "spent 200 on groceries", budgets, "how much did I spend this week", EMI | 21e76fe #27 | 🔨 Built | A notebook only; never pays or reads bank SMS |
| F15 | Content studio | "write a caption/poem/story/email/birthday message about …" (copied) | 8896452 #26 | 🔨 Built | Offline templates are simple; Cloud AI writes better |
| F16 | Translator EN⇄TE | "translate … to Telugu", "how do you say … in Telugu" | 8896452 #26 | 🔨 Built | Offline: 32 common phrases; others need Cloud AI |
| F17 | Offline command centre | All commands above work offline except research, GitHub, camera vision and cloud writing; Cloud AI is asked only when the offline brain can't answer | 79024d5 #22 | 🔨 Built | — |
| F18 | Long-term memory | "remember …", "what do you remember about …", "update memory about … to …", forget; encrypted | 21e76fe #27 | 🔨 Built | — |
| F19 | Security guardian | "security check" (+ what changed), "is this link safe …", "check the link I copied", tips, emergency stop | ece45c4 #28 | 🔨 Built | The link check is offline heuristics, not a guarantee |
| F20 | Multi-agent orchestration | "start the build agent", "list agents", "agent log", "stop all agents" | 7c191ae #29 | 🔨 Built | Agents run while ULTRON's process is alive; Android may pause them |

**Count:** 20 of 20 features have real implementations with unit-tested logic. **0 of 20 are phone-tested.** So this is *not* "20/20 complete" until your phone tests pass.
