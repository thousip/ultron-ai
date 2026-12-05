# AI brain status

*2026-12-05 · Root cause and first fix: AI-BRAIN-ROOT-CAUSE.md (commit ab2ba84). This file shows the current state.*

| Requirement | Status | Where |
|---|---|---|
| General questions reach Gemini | ✅ The canned "smarter brain arrives later" reply was removed; unknown questions go to Gemini | `BrainRouter.route`, `UltronViewModel.converse` |
| Offline commands still work | ✅ Commands are parsed offline first | `CommandRouter` |
| Follow-up context | ✅ Bounded: last 10 turns / 6000 chars; AI turns only, never command results, memory, notifications or screen text | `BrainRouter.history` |
| Honest errors (bad key, quota 429, model 404, network, empty answer, blocked) | ✅ Named reason, e.g. "Gemini couldn't answer: …" | `CloudPolicy.describe`, `CloudClient` |
| Duplicate requests | ✅ The same text within 2 s is ignored | `handleUserText` |
| Stale answers | ✅ An answer to an older message is dropped | turn check in `converse` |
| **Cancel** | ✅ **New:** Stop drops the pending Gemini answer (not spoken, busy state cleared) | `stopAll` |
| Loading / error state | ✅ `cloudBusy`, THINKING/ERROR character state | UI |
| Sensitive text filtered | ✅ OTPs, passwords and card numbers are never sent | `GeminiRequest.refuseReason` |
| Secrets | ✅ Key stored encrypted on the phone, redacted from Diagnostics; none in source | `SecretStore`, `DiagLog.redact` |
| No fake answers | ✅ No key → "save your free Gemini key…"; offline → "no internet" | `BrainRouter` texts |
| Backup provider | ✅ Existing OpenAI-compatible backup (Groq etc.) if you configure one | `Providers` |

Phone test pending: DEVICE-TEST-PLAN §1 and A-13. Unit tests: `BrainRouterTest`, `BrainPipelineTest`, `CloudClientTest`, `GeminiRequestTest`.
