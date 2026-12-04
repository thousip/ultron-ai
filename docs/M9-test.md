# M9 phone test checklist: consent-based screen awareness (version 0.10.x)

ULTRON reads a screen ONLY when you press the accessibility button/shortcut, once. Never in the background.

| # | Do | Expected |
|---|---|---|
| 1 | Settings → Screen awareness → "Turn on in Accessibility settings" | Android Accessibility opens; find "ULTRON screen reader" |
| 1b | If it says "Restricted setting" | ULTRON Settings → "Open App info" → ⋮ → "Allow restricted settings" → try again |
| 2 | Turn it on | Android shows its own warning + ULTRON's description. An accessibility button/shortcut appears |
| 3 | Open Chrome on a news page, press the accessibility button | Toast "ULTRON read this screen once"; ULTRON opens and says "On Chrome I see: …"; top bar "👁 Screen" |
| 4 | Say "read all of it" | Longer reading |
| 5 | Open a login page, press the button | Password field text is NOT read |
| 6 | Open PhonePe/bank app, press the button | "That's a banking or payment app, so I didn't read it." |
| 7 | Say "forget what you read" | "👁 Screen" chip disappears |
| 8 | Wait 5 minutes after a read | Chip disappears by itself |
| 9 | With Cloud AI ON, read a screen | Nothing from the screen goes to Gemini (only your own typed/spoken questions, as before) |
| 10 | "what's on my screen" without pressing the button | ULTRON explains it reads only after you press the shortcut |
| 11 | Turn it off in Accessibility | Settings shows "Status: off" |
