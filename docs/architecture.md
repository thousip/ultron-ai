# ULTRON architecture (proposal, not yet approved)

## Layers

```
┌──────────────── UI (Jetpack Compose) ────────────────┐
│ CharacterView (idle/listen/think/speak animations)   │
│ ActivePanels ×4 · Settings · MemoryViewer · AppDrawer│
└──────────────────────────┬───────────────────────────┘
                           │ state (StateFlow)
                 UltronViewModel  (state machine)
        Idle → Listening → Thinking → Speaking → Idle
   ┌──────────┬────────────┼─────────────┬────────────┐
 Voice      Brain        Actions        Memory     Panels
```

| Module | Job | Technology |
|---|---|---|
| `voice` | Speech to text, text to speech, mouth-movement signal | Android `SpeechRecognizer`, `TextToSpeech` |
| `wakeword` | Listen for "Sonu" in the background | Vosk in a foreground service (`microphone` type) |
| `brain/router` | Offline command matching for simple commands | Plain Kotlin rules (English + Telugu phrases) |
| `brain/llm` | Chat, personality, harder requests | Optional free-tier API with your own key; returns a JSON plan |
| `actions` | Carry out each plan step and return an `ActionResult(success, message)` | Android intents and system APIs |
| `safety` | Confirmation for sensitive actions; block payment apps | Confirm dialog plus a blocklist |
| `memory` | Conversations, facts, preferences | Room + DataStore (on the phone only) |
| `panels` | Notifications, recent apps, tasks, progress | NotificationListener, UsageStats, our own task list |
| `screen` (later) | Read the current screen | AccessibilityService (with consent) |
| `launcher` (later) | Home screen and app drawer | HOME intent filter |

## Key rules built into the design

1. **Honest results.** Every action returns `success = true` only when it was verified. ULTRON's spoken reply comes from that result, not from what the AI guessed.
2. **Confirmation levels:**
   - Safe actions (torch, timer) run immediately.
   - Sensitive actions (SMS, call, delete, reply) wait for you to say or tap "yes".
   - Payment and banking apps are blocked.
3. **Offline first.** Simple commands work without internet. The LLM is optional.
4. **Privacy.**
   - Wake-word audio never leaves the phone.
   - Only text you choose to send goes to the LLM.
   - Memory can be viewed and deleted.

## Planned folder layout (created at M0)

```
ultron/
  app/src/main/java/com/ultron/
    ui/  voice/  wakeword/  brain/  actions/  safety/  memory/  panels/
  docs/
  .github/workflows/build.yml   (if we build with GitHub Actions)
```

## Privacy and data rules (from D6–D8)

| Data | Where it lives | Sent to the cloud? |
|---|---|---|
| Microphone / wake-word audio | Processed in memory, never stored | **Never** |
| Your character art | App-private storage (picked with Photo Picker) | Never; also **not in the repo** |
| Memory, conversation history | Room database on the phone | **Never** |
| Notifications, contacts, screen text | Read only when needed, on the phone | **Never** |
| Current request text | — | Only if **you** switched Cloud AI on (shown by an indicator) |
| Gemini API key | Encrypted on the phone | Only to Google, as the key itself |
