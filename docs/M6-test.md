# M6 phone test checklist: local memory (version 0.7.x)

| # | Say / do | Expected |
|---|---|---|
| 1 | "remember that my car is parked at level 2" | "Got it. I'll remember: your car is parked at level 2…" |
| 2 | "where is my car parked?" | "You told me: your car is parked at level 2." (works offline, Cloud AI not used) |
| 3 | "అమ్మ పుట్టినరోజు మే 5 అని గుర్తుంచుకో" | Saved |
| 4 | "what do you remember" | Count + latest items |
| 5 | Settings → Memory → list shows items with dates | ✓ |
| 6 | Add one in the Memory screen | Appears at the top |
| 7 | Delete one (confirm dialog) | Gone |
| 8 | "forget about my car" | Confirm dialog → Confirm → "Deleted 1 memory" |
| 9 | "remember my password is tiger123" | Blocked, not saved |
| 10 | "forget everything" → Cancel | Nothing deleted |
| 11 | Close and reopen ULTRON | Memories still there |
| 12 | "Delete all memories" | All gone after confirm |
