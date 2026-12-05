# App capability matrix

*2026-12-05 · What ULTRON can really do in each app, and how. "Verified" = ULTRON checks the result itself.*

Legend: ✅ built + unit-tested logic · 📱 waiting for the phone test · ⛔ not possible with legitimate Android APIs · 🔑 needs an account authorization ULTRON doesn't have

| App / area | Capability | Method | Verified by | Status |
|---|---|---|---|---|
| Any installed app | Open by visible name, ask if ambiguous | PackageManager + launch intent, `<queries>` LAUNCHER | Accessibility sees the app, or ULTRON's screen was covered | ✅ 📱 |
| Spotify | Resume last paused song | MediaSession `play()` → open app → media Play key | Session state = PLAYING + real title | ✅ 📱 |
| Spotify | Play an artist/song/mood | `MEDIA_PLAY_FROM_SEARCH` (Android standard) | Session PLAYING with a new track; else opens Spotify search | ✅ 📱 |
| Spotify | Search | `spotify:search:` deep link | Launch check | ✅ 📱 |
| Spotify | Pause / next / previous / what's playing | MediaSession transport controls + metadata | State / track change | ✅ 📱 |
| Spotify | Library, playlists by name, "liked songs" | Spotify App Remote SDK / Web API | — | 🔑 needs a Spotify developer app + user OAuth login; not built |
| YouTube | Search videos, songs, channels, tutorials | `ACTION_SEARCH` to YouTube; fallback results URL; browser if YouTube missing | Launch check | ✅ 📱 |
| YouTube | Open a result | You say "tap <title>" (Accessibility) | Tap result | ✅ 📱 (never auto-picks "best": ads and sponsored results come first) |
| YouTube | Pause / play / next while a video plays | MediaSession | State change | ✅ 📱 |
| YouTube Music, JioSaavn, Gaana, Wynk, Amazon/Apple Music | Resume, play-from-search, controls | Same media agent | Session | ✅ 📱 (depends on each app's support) |
| Chrome / web | Web search | `ACTION_WEB_SEARCH` / Google URL | Launch | ✅ 📱 |
| Web research | Short summary with source | Wikipedia REST (existing "research …") | Source link given | ✅ (existing) |
| Web research | Read many pages, compare, summarise with citations | — | — | ⛔ not built: needs a page-reading/search API. Gemini's Google-search grounding is not used (quota/cost) |
| WhatsApp | Prepare a message (recipient + text) | `wa.me` link → WhatsApp; you press Send | Confirm card first | ✅ 📱 |
| WhatsApp | Send by itself | — | — | ⛔ by design (never sends silently) |
| Phone / SMS | Prepare a call / SMS | `ACTION_DIAL` / `SENDTO`; you press Call/Send | Confirm card | ✅ 📱 |
| Maps | Directions, place search, "nearest X" | `google.navigation:` / `geo:` intents | Launch check | ✅ 📱 |
| Maps | Distance / travel time read back | — | — | ⛔ not built (needs a Maps API key); never invented |
| Camera | Open camera; "look at this" photo question | Camera app intent; Gemini vision (existing) | — | ✅ existing |
| Notifications | Read latest / important / from a person | NotificationListener (your permission) | — | ✅ existing; never sent to Cloud AI |
| Files | Find, read, summarise, create, rename (asks), organise (asks) | Folder you pick (SAF) | — | ✅ existing; "my Downloads" only if you choose it as ULTRON's folder |
| Settings pages | Wi-Fi, Bluetooth, location, display, sound, battery, apps, airplane, data | Settings intents / panels | Launch check | ✅ 📱 (switches: you tap them; apps may not toggle these) |
| System | Back, home, recents, notifications, quick settings, scroll, tap, type | Accessibility service you enable | Android accepted / tap result | ✅ 📱 |
| **Any app with a search box** (Flipkart, Zomato, Swiggy, Settings…) | "search shoes on Flipkart", "open Zomato and search pizza" | Accessibility: open (checked) → confirm the app is in front → tap its search control → type → keyboard Enter (Android 11+) | Each step: app in front, text read back from the field | ✅ 📱 (needs Phone control + screen reader; apps with unlabeled search icons may fail with an honest message) |
| Your app memory | Nicknames ("when I say gram, open Instagram"), preferred music app | Prefs on the phone; max 30; editable/deletable by voice | Read back after save | ✅ 📱 |
| Screen reading in chains | "open Settings then read the screen" | Accessibility, once, on request (D20) | — | ✅ 📱 |
| Banking / payment apps | Anything | — | — | ⛔ blocked on purpose |
