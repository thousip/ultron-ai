# Autonomous agent audit

*2026-12-05 · How ULTRON's "understand → plan → execute → observe → verify → recover → report" loop maps to real code, and what is still missing.*

## The loop, as built (reusing existing classes; no duplicate systems)

| Stage | Component (existing name) | What it does |
|---|---|---|
| Understand | `CommandRouter` + **`GoalRouter` (new)** + `FeatureRouter` family | Offline, deterministic parsing of English/Telugu into a structured `Command`. Outcome goals ("open Spotify and play my last paused song") become ONE goal command, not "open app". Speech fillers ("Sonu, can you please … for me") are stripped. |
| Converse | `BrainRouter` → Gemini (bounded context) | Anything that isn't an action. Gemini is told it can't act on the phone, so it never claims to. |
| Plan | `Command.Chain` ("then" / "open X and …"), routines, goal commands with built-in fallback steps | Bounded plans: a fixed step list, no open-ended loops. |
| Capabilities | `AppMatcher` (installed apps), `MediaRules.KNOWN`, `FeatureExecutor.accessMap`, **setup checklist** | What is installed and allowed right now, read from Android. |
| Safety | `SafetyGate` (SAFE / CONFIRM / BLOCKED), `Confirm` | Sends, calls, risky taps, deletions → confirm; banking/OTP → blocked. |
| Execute | `ActionExecutor`, `FeatureExecutor`, **`MediaAgent` (new)** | Android APIs, intents, media sessions, Accessibility. |
| Observe / verify | **`LaunchRules`** (launch evidence), **media session state** (PLAYING, track changed), torch callback, volume read-back, alarm read-back | No "done" without evidence; otherwise the result is labelled unverified. |
| Recover | Built into each goal: session → open app → media key → honest failure; play-from-search → in-app search; YouTube → browser; app role → fuzzy name | Bounded fallbacks; each wait ≤ 8 s. |
| Report | `ActionResult(success, verified, message)`; Status panel "Last action (checked / not checkable)"; Diagnostics → Phone control | Spoken and shown. |
| Remember | `MemoryStore` (encrypted, editable, deletable; "remember that …") | Existing; secrets refused. |
| Cancel | "stop" / Stop button: chains, agents, speech, listening, **pending Gemini answer** | ✅ |

## Deliberately not built (and why)

- **LLM-driven free-form planning** (Gemini choosing tools): not built. Letting a cloud model's text pick phone actions opens a prompt-injection path (web pages, notifications, screen text) and adds quota failures. Planning stays deterministic; Gemini only talks.
- **Multi-page web research with citations**: needs a search/page-reading API. Not built; documented.
- **Spotify library/playlist control**: needs your Spotify developer app and OAuth login (SPOTIFY-INTEGRATION.md).
- **Auto-choosing the "best" YouTube result**: ads come first and "best" is your call. ULTRON opens the results and taps on your word.
- **Multi-agent rework**: the existing read-only agent scheduler (Feature 20) is unchanged. A planning/verification "agent" split adds no capability over the bounded executor above.

## Added in the second pass
- **Universal in-app search adapter** (Accessibility, step-checked): works for apps that have no public search link.
- **Visible plan**: the Status panel shows ✓ / ▶ / ✗ per step, plus the last plan.
- **App memory**: nicknames and preferred music app (bounded, deletable, secrets and finance apps refused).
- **Screen read on request inside chains** (D20). Chains now speak the answer of their last answering step.

## Gaps for future work
Device-tested tuning of wait times; tapping by position for unlabeled icons (not done: semantic nodes only, by design); LLM-based planning (declined, D19).
