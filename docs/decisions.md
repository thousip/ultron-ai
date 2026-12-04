# Decisions

## Fixed requirements (these don't change)

- A friendly companion personality
- Wake word **"Sonu"**, detected **on the phone only**
- An anime character as the interface
- **Four active panels**
- **English + Telugu**
- **₹0** initial budget

## Agreed

| Date | Decision |
|---|---|
| 2026-12-04 | Jarvis and Rox are reference material only. No copying of their code. |
| 2026-12-04 | Kotlin + Jetpack Compose. Budget ₹0. Wake word processed only on the phone. |
| 2026-12-04 | Sensitive actions always need your confirmation. Actions report real results. |
| 2026-12-04 | The project is shared through the private GitHub repo `thousip/ultron-ai`. |

## Proposed: waiting for your approval

> **Status: PROPOSED.** Nothing is built until you reply "approved" (or tell me what to change).

### D1: Build the APK with **GitHub Actions**

GitHub's own servers build the app for free. You download the APK on your phone and install it.

**Advantages**
- Your phone's 3.5 GB of RAM isn't enough for Gradle + Compose. GitHub's build servers have 16 GB.
- Free: private repos get **2,000 build minutes a month**. One build takes about 5–10 minutes, so that's roughly 200+ builds.
- Every build is the same, recorded and repeatable. If a build fails, its log shows on the GitHub website, so you don't need to copy anything from the terminal.
- Nothing extra to install on the phone. No Android SDK, which would take several GB.

**Disadvantages**
- Each change takes about 5–10 minutes before you can test it. Phone builds would be faster, if they worked at all.
- Needs internet.
- You download the APK from the GitHub website. It arrives as a `.zip` that you extract first.
- Each build uses a new random signing key by default, so updating the app would fail. **Fix (part of M0):** create your own fixed signing key once and store it as a GitHub secret. It never goes into the repo.

### D2: Wake word stays **"Sonu"**, detected on the phone with Vosk

The wake word stays **"Sonu"**, as you require. Detection uses **Vosk**, which works offline and is free.

**Advantages**
- Free, open source (Apache-2.0), works offline, and no audio leaves the phone.
- Rox already shows this approach works on Android: a microphone foreground service at 16 kHz with a short list of allowed words.
- The same model can later help with offline commands.

**Disadvantages and risks**
- **Vosk can only listen for words in its vocabulary.** "sonu" may be missing.
  - The Indian-English model is our best chance.
  - If it's missing, we test similar-sounding spellings ("sonu", "sono", "so new") **that you still say as "Sonu"**.
- Short two-syllable words cause more false triggers.
  - Mitigations: skip quiet audio, a 3 s wait after each detection, a limit on triggers per minute, and an optional "say it twice" mode.
- The model download adds about 40–50 MB.
- Always-on listening uses battery. We measure it at M5c.

**Backup plan, only if Vosk fails the test:** train a custom **"Sonu"** model with **openWakeWord** (open source, free on Google Colab). The wake word is still "Sonu" and still detected on the phone. We'd only consider "Hey Sonu" if you choose it.

**Review change:** the wake word is the **biggest unknown**, so I propose testing it **earlier**. A small test (**M1.5**) comes right after M1, before we build the rest.

### D3: Character art as **layered PNGs** (starting from one image is OK)

**Recommended:** a set of transparent PNG files, all the **same size and aligned**:

| Layer | Files |
|---|---|
| Body / face (without eyes and mouth) | `base.png` |
| Eyes | `eyes_open.png`, `eyes_half.png`, `eyes_closed.png` |
| Mouth | `mouth_closed.png`, `mouth_small.png`, `mouth_open.png` |
| Optional | `blush.png`, `glow.png` |

**Advantages**
- Real blinking and lip movement while speaking, all done with Compose itself (no extra animation library needed).
- Small files that animate smoothly on your phone.
- Easy to add expressions later (happy, thinking).

**Disadvantages**
- The art has to be split into layers. You could use a free app like Ibis Paint X, or I can explain how.
- If the layers don't line up, the face looks "jumpy".

**If you only have one image:** M1 can still work, with breathing (gentle scaling), floating, glow and a speaking pulse. We add real blinking once the layers exist.

**Note:** if the character belongs to someone else (from an anime), it's fine for personal use. Don't publish the app with it.

### D4: Free AI brain: **optional Gemini API free tier**, from M4

**Advantages**
- ₹0 with a free key from Google AI Studio. It understands **English and Telugu** well.
- It gives ULTRON a natural, friendly personality: jokes, encouragement.
- **Optional:** the offline command router still handles "open YouTube", "set timer" and so on without it.

**Disadvantages and risks**
- Needs internet. What you say (as **text**) is sent to Google. **Wake-word audio never is.**
- **On the free tier, Google may use the text you send to improve its products.** So don't say private things (passwords, bank details) to the chat AI. ULTRON will show a warning and let you turn the AI off.
- Free limits (requests per minute and per day) can change at any time.
- **Key safety:** you type the key into the app's Settings. It's stored only on your phone, never in GitHub.
- **Backup:** another free-tier API, or stay offline-only.

## Next step

Reply **"approved"** (or tell me what to change). Then I'll mark D1–D4 as agreed and start M0 as described in [`M0-plan.md`](M0-plan.md).
