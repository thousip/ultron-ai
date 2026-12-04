# Research findings

Inspected on 2026-12-04. Everything here comes from reading the files. **Nothing was run or tested on the phone.**

## 1. Environment

| Item | Value |
|---|---|
| Phone | OPPO CPH2823, ColorOS, MediaTek chip |
| Android | 16 (SDK 36) |
| CPU | aarch64 (64-bit ARM) |
| RAM | About 3.5 GB plus 3 GB swap. More than 2 GB of swap was in use, so memory is tight. |
| Free storage | About 38 GB |
| Linux | Ubuntu 26.04 (proot-distro inside Termux) |
| Phone storage from Ubuntu | `/sdcard` = `/storage/emulated/0`, readable ✅ |
| Installed | Java 21, git, Python 3, Node, unzip, jadx 1.5.7 (from Termux) |
| Missing | Android SDK, Gradle, kotlinc, aapt2, adb |

## 2. Reference files

| What | Path |
|---|---|
| Jarvis APK | `/sdcard/Download/jarvis-app-debug-build-3_1_.apk` |
| Jarvis export | `/sdcard/Download/JARVIS_SOURCE/` ⚠️ **incomplete** |
| Rox APK | `/sdcard/Download/roxassistant1.0.5.apk` |
| Rox bundle | `/sdcard/Download/rox_v1.0.5_extraction_bundle/` (raw DEX files plus an audit text file) |

### How to decompile them again (output goes to a temporary folder)

The earlier output was in a temporary folder. Run these commands to recreate it.

```bash
export JAVA_OPTS="-Xmx700m"            # keep memory use low
# Jarvis: its own code is in classes3..8.dex
mkdir -p ~/research/jarvis_dex && cd ~/research/jarvis_dex
unzip -o /sdcard/Download/jarvis-app-debug-build-3_1_.apk 'classes*.dex'
jadx -j 1 --no-res -d ~/research/jarvis_out classes{3,4,5,6,7,8}.dex
# Rox: its own code is in classes2..4.dex
mkdir -p ~/research/rox_dex && cp /sdcard/Download/rox_v1.0.5_extraction_bundle/extracted_apk/classes{2,3,4}.dex ~/research/rox_dex/
cd ~/research/rox_dex && jadx -j 1 --no-res -d ~/research/rox_out classes{2,3,4}.dex
```

Keep `~/research` **outside** the ULTRON project. It is someone else's code.

## 3. Jarvis (package `com.aistudio.jarvis.k7m9qx`, its code is under `com.example`)

**How a command flows**

```
MainActivity → JarvisViewModel
  → VoiceController       (Android speech recognizer + text-to-speech, retries on errors)
  → JarvisAiRepository    (Gemini through Firebase AI Logic, returns structured JSON)
  → JarvisActionExecutor  (carries out the plan with Android intents)
  → ExecutionOutcome      (action, success, detailMessage)
  → Room database CommandLog + DataStore settings
```

**AI**
- Two Gemini models: a fast main model and a fallback.
- The main model gets 15 s, and the whole request gets 45 s.
- Temperature 0.15.
- The reply must match a JSON schema:
  - `primaryAction`
  - `spokenReply`
  - `languageCode`
  - `steps[]`, each with `action`, `target`, `query`, `subject`, `hour`, `minute`, `seconds`
- Each prompt also includes the time, battery, network, volume, torch state and the last 4 commands.
- **It can't be reused.** It is locked to the original developer's Firebase project and App Check.

**The 20 action types**

flashlight, open app, dial, SMS, WhatsApp, email, maps, alarm, timer, calendar, web search, website, media, camera, volume, settings, clipboard, share, device status, conversational reply.

**Good patterns to rebuild**
- The AI must answer in a fixed, structured format.
- Each step is carried out separately and reports its own result.
- Opening an app uses a launcher cache (60 s) plus nicknames ("aliases") for common apps.
- Safe defaults:
  - It opens the dialler instead of calling directly.
  - It opens the SMS app with the message filled in. **You** press Send.
- An intent that launches counts as success. Its message says what really happened, such as "Opened SMS composer".

**Interface:** Compose with an animated orb (several phases), a command console, a capabilities screen, and a log/settings screen.

**Languages:** English and Hindi only. **No Telugu.**

## 4. Rox (package `com.rox.aiassistant`)

**Wake word (the most useful part)**
- Uses **Vosk** (Apache-2.0). Its native libraries are inside the APK.
- The model is downloaded on first use:
  - `vosk-model-small-en-in-0.4` (Indian English)
  - fallback: `vosk-model-small-en-us-0.15`
- Vosk is told to listen only for these phrases: `["hey rox","hey rocks","hey rock","[unk]"]`.
- `AudioRecord` at 16 kHz, read in 1600-sample (0.1 s) chunks.
- A loudness check lets it skip silence.
- **Protection against false triggers:**
  - 3 s wait after each detection
  - At most 5 detections per minute, then a 60 s pause
  - Pauses while the assistant is on screen or speaking
- Runs as a foreground service with the microphone type (`startForeground(..., 128)`).
- `WakeWordBootReceiver` tries to restart it after boot. **Android 15+ blocks starting the microphone this way.**

**Brain:** a remote web app (`rox-ai-assistant-1.ai.studio`) inside a web view, with `AndroidBridge` connecting it to the phone. There is an offline HTML fallback. **It can't be reused.**

**Phone control**
- `RoxAccessibilityService` (about 9,800 lines) reads the screen, taps and gestures, and can take screenshots.
- `RoxNotificationListener` reads, replies to and dismisses notifications.
- Contacts helper with direct `SmsManager` sending and call answering/ending.
- `SensitiveAppBlocklist` covers UPI and payment apps plus password managers. **Good idea to copy.**
- Floating orb overlay, reminders and alarms.

**Not checked yet:** whether Rox asks for confirmation before sending an SMS.

## 5. Licensing

- Neither app contains a licence for its own code, so by default its code is **all rights reserved**.
- **Decision:** learn the ideas only. All ULTRON code is written fresh.
- The libraries both apps use are fine to use:
  - Vosk: Apache-2.0
  - AndroidX, Compose, Room: Apache-2.0
- **Character art:** fine for personal use. Don't publish ULTRON with art you don't own.

## 6. Confirmed / uncertain / needs testing

**✅ Confirmed by reading the code**
- Everything in sections 3 and 4.
- Android 16 / SDK 36.
- `/sdcard` is readable from Ubuntu.

**❓ Uncertain**
- Whether "sonu" is in Vosk's vocabulary. Vosk ignores words that aren't. The Indian-English model is the best chance.
- Whether Telugu (`te-IN`) speech recognition and voice output work on this phone.
- Whether a Gradle + Compose build can finish on 3.5 GB of RAM.
- Whether Rox confirms before sending SMS.

**📱 Needs testing on the phone**
- Whether ColorOS kills the wake-word service when the screen is off.
- Battery drain per hour.
- How often "Sonu" triggers by mistake.
- The "Allow restricted settings" steps.
