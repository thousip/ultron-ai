# M8 phone test checklist: call & message assistance (version 0.9.x)

ULTRON never calls or sends by itself. It has NO call/SMS-sending permissions (a unit test checks the manifest).
It opens the dialer / SMS app / WhatsApp with everything filled in — YOU press Call or Send.

| # | Say | Expected |
|---|---|---|
| 1 | "call Amma" (first time) | Contacts permission asked once |
| 2 | "call Amma" | Confirm dialog with name + number → Confirm → dialer with number; no call until you press Call |
| 3 | "call Ravi" (several Ravis) | Dialog lists up to 3 → pick one → Confirm |
| 4 | "dial 9876543210" | Confirm → dialer |
| 5 | "message Ravi saying I'll be late" | Confirm → SMS app with text; you press Send |
| 6 | "message Ravi on WhatsApp saying I'm on my way" | Confirm → WhatsApp chat with text; you press Send |
| 7 | "రవికి నేను లేట్ అవుతాను అని మెసేజ్ పంపు" | Telugu confirm → SMS app |
| 8 | Any of the above, then "no" / Cancel | "Cancelled. Nothing was done." |
| 9 | "message Ravi saying my OTP is 123456" | Blocked |
| 10 | Deny Contacts permission | Honest message; numbers said aloud still work |
