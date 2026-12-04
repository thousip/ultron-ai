# Character animation engine (v0.3 test build)

Every character (built-in or your own image) is driven by the same engine in `app/src/main/java/com/ultron/app/anim/`.

| File | What it does |
|---|---|
| `Pose.kt` | One frame: face values (eyes, brows, mouth shape, gaze, blush), body values (head tilt/nod/turn, shoulders, lean, bounce, breathing), symbols and hand signs |
| `Expressions.kt` | 20 expressions |
| `Gestures.kt` | 20 body/hand gestures (timed programs that settle back to rest) |
| `AnimationLibrary.kt` | 20 × 20 × 3 energies, minus 21 pairs that look wrong = **1,137 animations**; maps mood + reply category → fitting animations |
| `AnimationController.kt` | Picks non-repeating animations from the conversation, blends smoothly, blinks, idle variety, sleepy after 3 min idle, new gestures while speaking |
| `MeshWarp.kt` | Bends a grid over your ORIGINAL picture (coarse body grid + dense head grid) |
| `Rig.kt` | Face/body points (head, eyes, mouth, neck, hips, eye sizes). Found automatically, editable in the Studio, stored only on the phone |

## What is real and what is approximated (your image)

- **Real (mesh):** blinking, half-closed/wide eyes, smiling eyes, brows up/down/angled, mouth-corner smile/frown, small eye glances, head tilt/nod/turn, shoulder shrug/droop, breathing, body lean and bounce.
- **Approximated:** hand gestures. A flat picture has no separate arms, so gestures appear as animated hand signs beside the character while the body moves. Symbols (sweat, ?, !, zzz, hearts, sparkles…) are drawn on top.
- **Not done on purpose:** no talking mouth / lip-sync.
- Full pictures with a background lean half as much, because the background bends too.

## Verified by unit tests (run on every build)

- At least 1,000 animations; every one gives a different pose sequence (sampled at 7 times).
- All 11 moods × 17 reply categories (+ none) × question/not map to allowed animations (396 cases).
- Examples: hello → wave + smile; question → thinking; joke → happy; upset → supportive; thanks → acknowledgement; bye → goodbye wave.
- Mesh: no change at rest; blink closes the eye without moving the brow; head grid lines up with body grid; no folding for 300 random poses.
