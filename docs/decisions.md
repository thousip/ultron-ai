# Decisions

## Agreed

| Date | Decision |
|---|---|
| 2026-12-04 | Jarvis and Rox are reference material only. No copying of their code. |
| 2026-12-04 | Kotlin + Jetpack Compose. Budget ₹0. Wake word processed only on the phone. |
| 2026-12-04 | Sensitive actions always need your confirmation. Actions report real results. |

## Waiting for your answer

| # | Question | Recommendation |
|---|---|---|
| D1 | Build method: GitHub Actions (free) or on the phone? | **GitHub Actions.** The phone's RAM is too tight for Gradle + Compose. |
| D2 | Wake word: "Sonu" or "Hey Sonu"? | **"Hey Sonu"** gives fewer false triggers. Test both at M5a. |
| D3 | Character art: separate layers (eyes/mouth) or one image? | Layers allow real blinking and lip movement |
| D4 | AI: create a free Gemini API key at M4? | Yes, optional. ULTRON still works offline without it. |
