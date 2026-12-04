# Roadmap

Each milestone is small. You install the APK and test it on your phone before we move on.

| # | Milestone | Done when (tested on the phone) |
|---|---|---|
| M0 | Set up the build pipeline + "Hello ULTRON" app | The APK installs and opens |
| M1 | Character home screen: blinking, breathing, idle motion | Smooth animation with your art |
| M2 | Push-to-talk voice: listen → reply aloud → mouth moves | English works; Telugu support checked |
| M3 | Offline router + 8 safe actions (open app, alarm, timer, torch, volume, settings, web search, device status) | Each action reports a true result |
| M4 | Personality through the optional free LLM, with an offline fallback | Natural chat in English and Telugu |
| M5a | Wake-word test: Vosk with "sonu", screen on | It detects "Sonu" and misses other words |
| M5b | Wake word in a foreground service, screen off | Still works after 30 minutes with the screen off |
| M5c | Battery and false-trigger check | Battery use and false triggers measured over a day |
| M6 | Memory: "remember that…", view and delete | Memory survives an app restart |
| M7 | Active mode with the 4 panels | Panels show real notifications and recent apps |
| M8 | Calls and messages, with confirmation | Nothing is sent without your "yes" |
| M9 | Screen awareness through accessibility | Reads the text on the current screen when asked |
| M10 | Launcher mode + wake word starting at boot | ULTRON is your default Home app |

**Important:** if M5a shows "sonu" isn't reliable, we choose one of these:
- "Hey Sonu"
- Another Vosk model
- A custom openWakeWord model, trained for free on Google Colab
