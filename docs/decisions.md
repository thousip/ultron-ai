# Decisions

## Fixed requirements (these don't change)

- A friendly companion, not a robotic command terminal
- Wake word **"Sonu"**, detected **on the phone only**
- An anime character in the centre, plus **four active panels**
- **English + Telugu**
- **₹0** initial budget
- Kotlin + Jetpack Compose

## Agreed

| Date | # | Decision |
|---|---|---|
| 2026-12-04 | — | Jarvis and Rox are reference material only. No copying of their code. |
| 2026-12-04 | — | Sensitive actions need confirmation. Actions report verified results only. |
| 2026-12-04 | — | Payments, banking, OTPs and passwords are **blocked**. |
| 2026-12-04 | **D1** | **GitHub Actions builds the APK.** Free (public repos get unlimited standard build minutes). A fixed signing key lives in **GitHub secrets** and an off-repo backup; keys and passwords are **never committed**. |
| 2026-12-04 | **D2** | **Wake word is exactly "Sonu".** Vosk is tested early (M5). If it's unreliable, we look at a custom on-device model. **It's never changed silently.** Push-to-talk is always available. |
| 2026-12-04 | **D3** | **Layered character art.** Start with one image; later add eye and mouth layers for blinking and lip movement. |
| 2026-12-04 | **D4** | **Gemini is optional, off by default, and must be switched on by you.** A visible "Cloud AI" indicator shows when it's on. Offline mode stays useful. |
| 2026-12-04 | **D5** | **Repository stays public** at `github.com/thousip/ultron-ai` unless you ask to change it. No secrets or private information are ever committed. |

## Extra decisions that follow from the above

| # | Decision | Why |
|---|---|---|
| **D6** | **Your character art is NOT stored in the public repo.** You pick the image(s) in the app (Android Photo Picker, no storage permission needed). They're copied into ULTRON's private storage. The repo has only a neutral placeholder. | The art may be copyrighted or personal, and the repo is public. |
| **D7** | **What cloud AI may receive:** only the **text of the request you just made**, after you switched cloud AI on. **Never** sent: microphone audio, wake-word audio, conversation history, memory, notifications, contacts, screen contents, OTPs or passwords. Future exceptions need a separate per-feature switch and your approval. | Your D4 privacy rule |
| **D8** | **The Gemini API key is typed into ULTRON's settings** and stored encrypted on the phone. It's never in the repo, never in an APK, never in logs. | No secrets in a public repo |
| **D9** | **Milestones follow your master plan (M0–M10)** in [roadmap.md](roadmap.md); build details are in [IMPLEMENTATION-PLAN.md](IMPLEMENTATION-PLAN.md). | Your plan |
| **D10** | **Build artifacts:** the APK from a public repo can be downloaded by any logged-in GitHub user. It contains no secrets or personal data, so this is acceptable. | Public repo |

## Decisions from the 20-feature overnight run (2026-12-04)

| # | Decision | Why |
|---|---|---|
| **D11** | **Money words in notes are allowed; money actions are not.** Reminders, list items and the money notebook may *mention* money ("pay rent", "spent 200 on food"). Paying, transferring, banking apps, OTPs, PINs, passwords and card numbers stay **blocked**. "send/transfer/pay *amount* to …" is always blocked, even without a bank word. | A secretary must be able to write "pay rent" down; ULTRON must never move money |
| **D12** | **Personal data is encrypted on the phone.** Memory, reminders/lists, projects and the money notebook are AES-256-GCM encrypted with a key in the Android Keystore. A file that can't be decrypted is kept aside, never overwritten. | Feature 18 and the money notebook hold private data |
| **D13** | **Agents are a fixed catalogue of read-only commands.** No shell, no AI-generated commands, nothing that calls, messages, types, pays or deletes. Retry limits with backoff, at most 5 agents, a log, and "stop"/"emergency stop" cancel them all. | Feature 20 safety requirement |
| **D14** | **Exceptions to D7, each behind its own consent:** (a) **camera vision** sends ONE photo you just took, only after you tap *Send* in a dialog showing it (shrunk, location data removed, deleted afterwards); Gemini only. (b) **Research** sends only the spoken topic to Wikipedia, behind *Settings → Research* (off by default). (c) The **coding partner** reads PUBLIC GitHub data for the repository you set; nothing personal is sent and no token is stored in the app. | Your D7 rule: "future exceptions need a separate per-feature switch and your approval" |
| **D15** | **Files: one folder you pick.** The file manager uses Android's folder picker (no storage permission), works only inside that folder, never deletes or overwrites, and asks before moving or renaming. | Least access |
| **D16** | **Calls and messages: notify and suggest only.** Missed calls come from the dialer's notifications (no call-log permission); reply suggestions open your app with the text — you press Send/Call. | Your configuration item 7 |
| **D17** | **Phone control needs two switches:** ULTRON's *Phone control* switch and Android's Accessibility setting. Banking/payment apps and password fields are refused. | Maximum control Android permits, without abuse |
| **D18** | **Gemini is the brain for chat, with short context (replaces D7 for chat).** Saving your Gemini key turns Cloud AI on. Questions and chat go to Gemini with the last ≤ 10 Cloud AI turns (≤ 6,000 characters) of the current conversation; **New chat** starts fresh. Never sent: voice, phone-command results, memory, notifications, contacts, screen, or private-looking text. Phone commands stay offline. Failures are shown with the real reason, never hidden behind a canned reply. | 2026-12-05 audit: the M2 placeholder "My smarter brain arrives later" was shown instead of AI answers; follow-up questions need context |
| **D19** | **Planning stays deterministic; Gemini never chooses phone actions.** Requests become structured commands offline (CommandRouter/GoalRouter); multi-step plans are fixed step lists with bounded waits and built-in fallbacks. Gemini only answers questions. | 2026-12-05 agent work: a cloud model choosing actions could be steered by text on web pages, notifications or screens (prompt injection), and quota failures would break phone control |
| **D20** | **On-request live screen read (extends M9).** With Voice phone control ON and the screen reader enabled, "read the screen" (e.g. "open Settings then read the screen") reads the app in front once. Never in the background, never continuously; banking apps and password fields skipped; never sent to Cloud AI. The shortcut read is unchanged. | 2026-12-05: chains like "open X then read the screen" were impossible because reads needed a shortcut press |
| **D21** | **Intent translator (amends D19).** When the offline parser doesn't understand a request that looks like a phone action, and Cloud AI is ON, Gemini may rephrase **your own words** into one line of ULTRON's fixed command grammar. That line goes through the same CommandRouter and SafetyGate as anything you say: calls, messages, replies and taps still need your "yes"; blocked things stay blocked; anything that doesn't parse is answered as chat. Never used for notification, screen, web or file text, and no app list or contacts are sent. | 2026-12-05 SONU mission: "Sonu answers but doesn't act". The root cause was natural or Telugu phrasings the parser didn't know, which went to chat. The model still can't invent actions outside the grammar |
| **D22** | **Calls are placed after confirmation (amends M8).** `CALL_PHONE` is requested once, the first time you confirm a call. ULTRON then calls only after the on-screen Confirm or your spoken "yes", and checks Android's in-call state. If the permission is denied, the dialer opens and you press Call, as before. Messages are still never sent by themselves, except a notification reply you confirmed. | 2026-12-05: "Call Amma" was expected to call, not to open the dialer |
| **D23** | **Notification announcements, ON by default once Notification access is allowed.** SONU says who sent a notification and reads the text only when you say "read it" (preview OFF by default). OTP, bank and password notifications are only called "private". There's a queue, duplicates are said once, it waits during calls and while ULTRON speaks, quiet hours are optional, and everything stays in memory. | 2026-12-05 SONU mission, high priority |
| **D24** | **SONU Core: a separate background agent runtime in Python (standard library) + SQLite, in `core/`** (2026-12-12, overnight mission). It runs on the phone (Termux/proot) and on free cloud machines, and is tested by its own CI workflow. The Kotlin app is unchanged. D13 and D19 still hold for the app. In Core, agents may change things only through a permission-checked tool layer: workspace-only files, allow-listed programs, no deleting, no git push, no payment apps. Plans come from fixed templates; the optional LLM planner is off by default and its plans pass the same validator. Activating any self-improvement needs your approval. See `docs/sonu-core/`. | The app can only be built in CI, so agent code there couldn't be run or tested tonight; Python + SQLite are already on the phone and cost ₹0 |

## Contradictions and risks found during review

| Item | Issue | Resolution |
|---|---|---|
| "Running apps" panel | Android doesn't let apps list other apps' running processes | Show **recently used apps** through Usage access (you grant it) |
| Telugu | Speech recognition and voice output for Telugu (`te-IN`) on ColorOS are unconfirmed | Check at M2. If missing, show Telugu text replies and explain. |
| Wake word "Sonu" | May not be in Vosk's vocabulary; a short word means more false triggers | **Confirmed at M5:** not in `vosk-model-small-en-in-0.4`. Fallback step 1 built (match the sound "so new"/"sonny" as a whole utterance; you still say "Sonu"). Steps 2–3 only if your phone test shows it's unreliable. The wake word is unchanged |
| Screen-off wake word | ColorOS may stop background services; since Android 15 the microphone service can't start at boot | Battery and auto-launch settings; launcher mode (M10) starts it from Home; test at M5/M10 |
| Gemini free tier | Google may use free-tier request text to improve its products | Off by default, warning shown, only request text sent (D7) |
| Public repo + art | Copyright and privacy | D6 |
| Lost signing key | You'd have to uninstall, losing app data | Backup instructions in [M0-plan.md](M0-plan.md) |
