# v0.16 phone checklist: SONU Core bridge · OPPO · Android 16

**Status: NOT DEVICE-TESTED.** The bridge was tested on GitHub's servers and in Ubuntu on the phone, against a real running
SONU Core. It has **not** been tested inside the installed app yet. Write ✅ / ❌ next to each line.

## 1. Install the APK
- **If ULTRON is still installed:** install the new APK over it. Your data stays.
- **If you deleted ULTRON:** install it as a new app. Then give the permissions again (microphone, notifications, and the
  others you used).
- Settings → About should show **0.16.NN**.

## 2. Start SONU Core (Ubuntu in Termux, on the same phone)
```sh
cd ~/ultron && git pull
sh core/deploy/start-api.sh --show-token     # prints your token: copy it
sh core/deploy/start-api.sh                  # starts Core on 127.0.0.1:8765 and keeps running
```
Leave that Termux session open. Stop Core with Ctrl+C.

## 3. Connect ULTRON
ULTRON → Settings → **SONU Core**. Paste the token and tap **Save token**. The connection test runs by itself.

| # | Do | Expected | ✅/❌ |
|---|---|---|---|
| C-1 | Tap **Test connection** | 4 green ticks: address, Core running, token saved, token accepted | |
| C-2 | Say "Sonu, check core" | ULTRON says "SONU Core connection is fine…" | |
| C-3 | Say "core: create a file notes/a.txt with hello then remember that notes exist" | "Sent to SONU Core…". Progress shows on screen. Then it says "Done ✓ … Verified: 2 of 2 checks passed." | |
| C-4 | Say "కోర్ పని గోదావరి నది గురించి పరిశోధించు" | The reply is in Telugu ("SONU Core కి పంపాను…"). Research needs internet. | |
| C-5 | Say "core status" while a task is running | "Working: step N of M — …" | |
| C-6 | Start a task, then say "cancel the core task" | "Cancelled the SONU Core task." | |
| C-7 | Say "core history" | Your last tasks, with their status | |
| C-8 | Stop Core (Ctrl+C). Say "core: remember that offline works" | "SONU Core isn't running… I kept the task…" | |
| C-9 | Start Core again and wait about 15 s | "SONU Core is back: sent the kept task", then "Done ✓…" | |
| C-10 | Start a long task, close ULTRON from Recents, then open it again | It keeps following the task and speaks the result once | |
| C-11 | Settings → Diagnostics → **SONU Core** | Shows the submit and check lines. The token never appears. | |
| C-12 | Change the address to `http://192.168.1.2:8765` | It is refused: "Only this phone is allowed" | |

## 4. Check the old features still work
Try these quickly: the wake word "Sonu", "open YouTube", a call (with your "yes"), reading a notification, and the app library.
