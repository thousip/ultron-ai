# M1 test checklist: character home screen

Install the newest build from **Actions → newest ✅ run → Artifacts → ultron-apk**. It installs **as an update** over your current ULTRON.

| # | Test | Expected | Result |
|---|---|---|---|
| 1 | Open ULTRON (no character chosen yet) | Black/red background, glowing ring and crown, a **"Choose your character"** button | |
| 2 | Tap **Choose your character** → pick `ultron-character-reference.png` | A message like "Character image saved (941×1672)", then your image fills the screen | |
| 3 | Look at the idle screen for 10 s | A very gentle breathing pulse; the red ring around the head softly glows and fades | |
| 4 | Tap **☰** (bottom left) | Four panels slide in: Apps, Tasks (left) · Alerts, Status (right) | |
| 5 | Read the panels | Apps shows the number of installed apps; Status shows the **real** battery % and time | |
| 6 | Tap any panel | It opens full-size with an explanation; **Close** or tap outside closes it | |
| 7 | Tap **✕** | Panels slide away | |
| 8 | **⚙ → Preview states**: tap Listening, Thinking, Speaking, Working one at a time | Each has a different ring effect; Listening and Speaking show sound bars; panels appear | |
| 9 | Press the phone's **Back** button while previewing | Returns to Idle | |
| 10 | Tap **🎙** | An honest message: voice arrives in M2 | |
| 11 | Close ULTRON fully and reopen | Your character is still there (saved privately) | |
| 12 | Overall look on your OPPO screen | Nothing cut off or overlapping badly; text readable | |

**Known limits (not bugs):**
- No blinking or mouth movement until you add the **eyes-closed / mouth-open layers** (Settings → Character).
- "Breathing" moves the whole image very slightly, because the character isn't a cut-out yet.
- The ring position is tuned to your mockup image. Other images may not line up.
