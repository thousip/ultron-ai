# Security audit (agent layer)

*2026-12-05 · Earlier full audit: FULL-SYSTEM-AUDIT.md. This covers what changed with phone control and the agent layer.*

| Area | Check | Result |
|---|---|---|
| New permissions | None added (manifest unchanged since build #34) | ✅ |
| Package visibility | Only `<queries>` for LAUNCHER / speech / TTS; no `QUERY_ALL_PACKAGES` (test-guarded) | ✅ |
| Media sessions | Read only on request, through Notification access you granted. Titles are never stored, logged or sent to Cloud AI | ✅ |
| Diagnostics | Phone-control log holds technical facts (package, verdict); redacted; RAM only | ✅ |
| Sending / calling | Always a confirm card; you press Send/Call yourself | ✅ (test-guarded) |
| Risky taps | delete/send/buy/uninstall/call… need confirmation. A harmless request that matches a risky button is refused | ✅ |
| Ambiguous taps / apps | Never guessed: ULTRON asks | ✅ |
| Banking / payment | Opening, controlling, searching with finance words: blocked | ✅ |
| Sensitive text | OTP/password/card-like queries blocked from search, play and Cloud AI | ✅ |
| Prompt injection | Screen and notification text never reaches the AI as instructions; commands come only from what you say or type | ✅ (by design) |
| External intents | Only standard public intents (search, play-from-search, geo, dial, sendto); no hidden or privileged APIs; no shell | ✅ |
| Background control | Nothing acts unless you ask. No continuous screen reading; the Accessibility service ignores events | ✅ |
| Retries | All waits are bounded (≤ 8 s); no loops | ✅ |
| Signing | CI refuses to build without the ULTRON key; certificate checked each build | ✅ |
| Secrets in the repo | None added (keys stay in GitHub Secrets / on the phone) | ✅ |
