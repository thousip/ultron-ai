# v0.14 (SONU operator) phone checklist

Install the newest green build (45 or later) **over** the old app: `ULTRON-buildNN.apk` (or `-release`). Android should say "Update".
Settings → About should show **0.14.NN**. Write ✅ / ❌ and what SONU said.

## Setup (once)
1. Alerts panel → **Allow Notification access** (if greyed out: App info → ⋮ → Allow restricted settings).
2. Settings → Phone control → **Voice phone control ON**, then turn on **ULTRON screen reader** in Accessibility.
3. Settings → Phone control: every line should show ✓ (Phone calls says "asked the first time you confirm a call").
4. Settings → Notification announcements: **Announce notifications: ON**. Tap **Test** → SONU says your newest notification.
5. ColorOS: Battery optimization OFF for ULTRON, lock it in Recent apps.

## Notifications (highest priority)
| # | Do / say | Expected | ✅/❌ | SONU said |
|---|---|---|---|---|
| N-1 | Ask someone to WhatsApp you | "You received a WhatsApp message from Ravi. Say read it to hear it." | | |
| N-2 | "Read it" | Reads Ravi's actual message | | |
| N-3 | "Repeat that message" | Same message again | | |
| N-4 | Two messages arrive together | Both announced, one after another, no repeats | | |
| N-5 | A message arrives **during a call** | Silent during the call, announced after | | |
| N-6 | An OTP SMS arrives | "You received a private notification from Messages." No code spoken | | |
| N-7 | "Read the latest message from <name>" | That person's message | | |
| N-8 | "Read my Instagram notification" | The Instagram notification | | |
| N-9 | "Tell me my missed calls" | Who called | | |
| N-10 | "Reply to <name> saying ok" → Confirm | The reply appears in that WhatsApp chat | | |
| N-11 | "Clear my notifications" → Confirm | Clearable notifications disappear | | |
| N-12 | "Stop reading" while announcing | Stops at once | | |

## Calls
| # | Say | Expected | ✅/❌ |
|---|---|---|---|
| C-1 | "Call Amma" | Card with name + number → Confirm → Android asks the call permission once → the call starts → "Calling Amma." | |
| C-2 | Two contacts with the same name | Card asks you to pick one | |
| C-3 | "Call Amma" → Cancel | Nothing happens | |
| C-4 | "Find John's number" | Reads the number | |
| C-5 | "Call the last missed caller" | Card for that caller → Confirm → call | |

## Apps, media, multi-step
| # | Say | Expected | ✅/❌ |
|---|---|---|---|
| A-1 | "Sonu, open Spotify and play my last paused song" | The same song resumes and is named | |
| A-2 | "Open YouTube, search Telugu romantic songs and play the second result" | The 2nd real video plays (not an ad); its title is said | |
| A-3 | "Open WhatsApp, read Ravi's message, then open the dialer" | Plan shows 3 steps; message read; dialer opens | |
| A-4 | "Open Spotify, pause the song, open Instagram, then return to Spotify" | All 4 steps | |
| A-5 | "Open Flipkart and search for shoes" | Flipkart with "shoes" searched | |
| A-6 | "Switch back" | The app opened before | |
| A-7 | "Go back" / "Scroll down" / "Tap the search button" / "Type Hyderabad weather" (asks first) | Each works | |
| A-8 | Cloud AI ON: "can you put on some music for me" | "Understood as: …" then it acts | |
| A-9 | "Stop" during a multi-step task | Stops at once | |
| A-10 | Telugu: "అమ్మకి కాల్ చేయి", "మెసేజ్ చదువు" | Call card / reads the message | |

## Update safety
| # | Check | Expected | ✅/❌ |
|---|---|---|---|
| U-1 | Chats, memories, settings, character | Unchanged after the update | |
| U-2 | Wake word "Sonu" | Still works; doesn't trigger on SONU's own announcement | |

If something fails: screenshot Settings → Diagnostics (Phone control / System) and tell me the test number.
