# AI brain: root cause of "My smarter brain arrives later"

*2026-12-05 · Audited code: `main` at `9f8b070` (v0.12 release candidate). Fix: branch `fix/ai-brain`.*

## The failure on the phone

You typed **"Explain quantum computing in two simple sentences."**
ULTRON replied **"I didn't quite get that yet. My smarter brain arrives later. Want a joke meanwhile?"**

## Where the text came from (proved from the source)

The sentence was a **hard-coded placeholder** in the offline brain, written for milestone M2 before Gemini existed:

`app/src/main/java/com/ultron/app/brain/CompanionBrain.kt`, `CompanionBrain.reply()`, the final `else` branch
(category `ReplyCategory.UNKNOWN`). There was one other English text in that branch ("Hmm, I'm still learning
that one…") and one picked at random.

## The path a typed message took (before the fix)

```
ConversationScreen "Send"
 → UltronViewModel.handleUserText(text)
 → CommandRouter.parse(text)              = null  (not a phone command)
 → delay(450)                             (an artificial pause)
 → CompanionBrain.reply(text)             = UNKNOWN + "…smarter brain arrives later…"
 → MemoryRules.answer(...)                = null
 → ConversationPolicy.askCloud(cloudAi, onlineFirst, UNKNOWN)
       └─ cloudAi == false → returns false → Gemini is NEVER called
 → respond(reply.text)                    → the placeholder is shown and spoken
```

Microphone and "Sonu" input reach the same `handleUserText()` (`SpeechInput.Listener.onFinal`), so voice had the same failure.

## Root causes (all confirmed in the code)

| # | Cause | Where | Effect |
|---|---|---|---|
| **R1** | **Cloud AI defaults to OFF and saving a Gemini key did not turn it on.** `cloudAi = prefs.cloudAi && secrets.hasKey()`; `Prefs.cloudAi` defaults to `false` (decision D4); `saveKey()` only stored the key. | `core/Prefs.kt` (`cloudAi`), `core/UltronViewModel.kt` (`saveKey`) | With no separate switch tapped, **no message was ever sent to Gemini**. This is the case on your phone. |
| **R2** | **The M2 placeholder was used as the answer** whenever Gemini wasn't asked. | `brain/CompanionBrain.kt` `reply()` `else` | A canned line that promises a future feature, shown as if it were a reply. |
| **R3** | **Gemini failures were hidden.** `askCloud()` turned any error (bad key, 429, 503, timeout, no internet) into `null` + a short toast "Cloud AI failed: … Answered offline", then showed the canned reply. | `core/UltronViewModel.kt` `askCloud()` (removed) | Even with Cloud AI on, a failure looked like the same placeholder. The real reason disappeared after a few seconds. |
| **R4** | **Keyword matching hijacked real questions.** `has("time")`, `has("help")`, `has("charge")`, `has("call")`, `has("hi")` matched inside long sentences. | `brain/CompanionBrain.kt` | "Explain time dilation…" got the clock; "help me write a poem" got the abilities list; "how do I call a function" got "I can't do that one yet". These were LOCAL answers, so Gemini was skipped even when on. |
| **R5** | **No conversation context.** Only the current message was sent (decision D7). | `cloud/GeminiRequest.kt` `body()` | "Explain that more simply." could not work. |
| R6 | No way to tell "offline" from "no key". | — | Every failure looked the same. |

**What was NOT the cause** (checked): the Gemini request format, endpoint, headers and response parsing.
`GeminiRequest` uses `POST …/v1beta/models/{model}:generateContent`, the key in the `x-goog-api-key` header,
`systemInstruction` + `contents` + `generationConfig`, and reads `candidates[0].content.parts[].text`, with
`promptFeedback.blockReason` and `finishReason` handled. `CloudClient` already had bounded retries with backoff and
jitter (429/408/5xx/timeouts only), no retry for 400/401/403/404, a 15 s deadline, a fallback model and an optional
backup provider. These are covered by `CloudClientTest` (15 tests, fake server). The model ID was not checked against
Google's live service; you can do that with **Settings → Cloud AI → Find models / Test key**.

## The fix

| Cause | Fix | File / method |
|---|---|---|
| R1 | Saving the Gemini key **turns Cloud AI on** (you can still switch it off). If a key exists but Cloud AI is off, ULTRON says exactly that. | `UltronViewModel.saveKey()`, `BrainRouter.needsCloudText(te, hasKey)` |
| R2 | Placeholder **deleted**. UNKNOWN is never shown as an answer; `BrainRouter` decides: **LOCAL** (real offline answer: time, battery, greeting…), **CLOUD** (Gemini), **NEEDS_CLOUD** ("save your key / turn Cloud AI on"), **OFFLINE** ("no internet"). | `brain/BrainRouter.kt` (new), `UltronViewModel.converse()` (new) |
| R3 | A Gemini failure is shown **in the conversation** as "Gemini couldn't answer: *real reason*", e.g. "Google Gemini's free quota or rate limit is used up for now (HTTP 429)". | `BrainRouter.cloudFailedText()` |
| R4 | Keyword answers only for short messages (≤ 6 words, greetings/thanks ≤ 4). The "I can't do that yet" hint is UNKNOWN, so Gemini answers questions that mention "call", "open"… | `CompanionBrain.reply()` |
| R5 | Up to 10 recent **Cloud AI turns** (≤ 6000 characters) are sent as context; never phone-command results, memory, notifications or private-looking text. **New chat** starts fresh. Decision **D18** replaces D7. | `BrainRouter.history()`, `GeminiRequest.body(history)`, `OpenAiRequest.body(history)`, `ChatMessage.cloud` |
| R6 | `ACCESS_NETWORK_STATE` (no prompt) to say "no internet" honestly before trying. | `UltronViewModel.isOnline()`, manifest |
| — | A newer message (or Clear / New chat) makes a slower, older answer be **dropped**, not shown. Double "Send" within 2 s is ignored. "Thinking" is shown while waiting. AI answers are labelled **ULTRON · Gemini**. | `turnSeq`, `ConversationScreen` |

## After the fix (what the code now does; phone test pending)

| You type | Route | Shown |
|---|---|---|
| Explain quantum computing in two simple sentences. | CLOUD | Gemini's answer, labelled "ULTRON · Gemini" |
| Tell me a funny joke. | CLOUD | A joke written by Gemini |
| Explain that more simply. | CLOUD + context | A simpler version of the previous answer |
| What time is it? | LOCAL | The phone's clock (no internet used) |
| (no key saved) Explain quantum computing… | NEEDS_CLOUD | How to save the free Gemini key |
| (no internet) Explain quantum computing… | OFFLINE | "There's no internet connection, so I can't ask Gemini…" |
| (Gemini returns 503) | CLOUD → error | "Gemini couldn't answer: Google Gemini is unavailable or overloaded right now (HTTP 503) …" |

Automated proof: `BrainPipelineTest`, `BrainRouterTest` (see IMPLEMENTATION-REPORT.md for the actual CI result).
