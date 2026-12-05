# Device test plan — OPPO A6x 5G (Android 16, ColorOS)

*For the build from branch `fix/ai-brain` (or `main` after it is merged). Fill in the **Actual** and **Pass?**
columns. Write "phone" in the **How** column for everything you test on the OPPO.*

## Before you start

1. Install the new APK **over** the old one (don't uninstall: your data stays). Android should say "Update".
2. Get a free Gemini key: **aistudio.google.com → Get API key**.
3. ULTRON → Settings → Cloud AI → paste the key → **Save**. Expected message: "…key saved… Cloud AI is ON".
4. Tap **Test key**. Expected: "Cloud AI works ✓ … It said: …". If it fails, write the message down. It names the
   reason, e.g. HTTP 400 (bad key), 404 (model), 429 (quota).
5. For phone-control tests: Settings → **Phone control ON**, then Android Settings → Accessibility →
   **ULTRON screen reader → On**.

If a test fails: Settings → **Diagnostics** shows the last cloud, voice and wake events (keys and private text are
removed). A screenshot of it helps.

## 1. AI tests (type in 💬 Conversation)

| # | Do | Expected | Actual | Pass? | How |
|---|---|---|---|---|---|
| AI-1 | Type "Explain quantum computing in two simple sentences." | "ULTRON is asking Gemini…", then a 2-sentence answer labelled **ULTRON · Gemini**. Never "smarter brain arrives later". | | | |
| AI-2 | Type "Tell me a funny joke." | A joke from Gemini (labelled ULTRON · Gemini). Ask twice: the jokes differ. | | | |
| AI-3 | Then type "Explain that more simply." | A simpler explanation **of the joke / previous answer** (uses context) | | | |
| AI-4 | Type "What time is it?" | The phone's time, label **ULTRON** (no Gemini) | | | |
| AI-5 | Turn on airplane mode, type "Explain black holes." | "There's no internet connection, so I can't ask Gemini…" | | | |
| AI-6 | Airplane mode off, ask AI-5 again | Gemini's answer | | | |
| AI-7 | Tap **New chat**, type "Explain that more simply." | Gemini answers without the old context (it may ask "explain what?") | | | |
| AI-8 | Type a question with a phone number, e.g. "Is 9876543210 a valid number?" | "I didn't send that to Gemini because it contains a phone number…" | | | |
| AI-9 | Settings → Cloud AI → turn OFF, ask AI-1 again | "That question needs Gemini, but Cloud AI is switched off…" | | | |
| AI-10 | Tap Send twice quickly on one question | Only one question and one answer | | | |

## 2. Voice tests

| # | Do | Expected | Actual | Pass? | How |
|---|---|---|---|---|---|
| V-1 | Tap 🎙, say "tell me a joke" | Same Gemini joke shown in Conversation **and** spoken | | | |
| V-2 | Wake word ON (Settings), screen on, say "Sonu" | "Yes?", then ULTRON listens | | | |
| V-3 | Say "Sonu", then "what time is it" | The time, spoken | | | |
| V-4 | Say "Sonu", then "explain quantum computing" | Gemini's answer, shown and spoken | | | |
| V-5 | Say "Sonu", then "open YouTube" | YouTube opens | | | |
| V-6 | In YouTube, say "Sonu", then "go back" | Back (needs Phone control + Accessibility) | | | |
| V-7 | While ULTRON speaks a long answer, tap 🎙. Then tap 🎙 again and say "stop speaking" | Speech stops and ULTRON listens; "stop speaking" stops everything. (While ULTRON talks, "Sonu" is paused on purpose so it can't hear itself, so use the button.) | | | |
| V-8 | Let ULTRON speak an answer that contains "Sonu" (ask "Say the name Sonu three times") | It does **not** wake itself up | | | |
| V-9 | Lock the screen for 1 min, unlock, open ULTRON, tap 🎙 | Listening works again | | | |

## 3. Phone-control tests

| # | Say or type | Expected | Permission | Actual | Pass? | How |
|---|---|---|---|---|---|---|
| P-1 | "Open YouTube" | YouTube opens | — | | | |
| P-2 | "Go back" | Back | Phone control + Accessibility | | | |
| P-3 | "Open Wi-Fi settings" | Wi-Fi panel opens; ULTRON says you must tap the switch yourself | — | | | |
| P-4 | "Turn on the flashlight" / "turn off the torch" | Torch on / off; "done" only if Android confirmed | — | | | |
| P-5 | "Increase volume" | Volume goes up; ULTRON says the new level | — | | | |
| P-6 | "Read my latest notifications" | Reads them; OTP/banking ones hidden | Notification access | | | |
| P-7 | "Message Ravi on WhatsApp saying I'm late" | Shows recipient + text → you confirm → WhatsApp opens with the text; **you** press Send | Contacts | | | |
| P-8 | "Call Amma" | Confirm → dialer opens with the number; **you** press Call | Contacts | | | |
| P-9 | Play a song in a music app, then "pause the music", "play", "next song" | Pauses / plays / skips; honest message if the app ignores it | — | | | |
| P-10 | "Navigate to Charminar" | Maps opens with directions; you press Start | — | | | |
| P-11 | "Open camera", "open phone", "open messages" | The right app opens | — | | | |
| P-12 | "Open notifications", "go home" | Notification shade; home screen | Accessibility (home works without) | | | |
| P-13 | "Open app permissions" | ULTRON's App info page | — | | | |
| P-14 | "Open PhonePe" | Refused (banking/payment apps are blocked) | — | | | |

## 4. Update safety

| # | Check | Expected | Actual | Pass? |
|---|---|---|---|---|
| U-1 | Install over the old version | "Update", not "conflict" | | |
| U-2 | After update: old conversation, memories and settings | Still there | | |
| U-3 | Settings → About: version | 0.12.<build number> | | |
