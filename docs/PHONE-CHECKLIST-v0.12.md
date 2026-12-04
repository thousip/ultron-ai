# Phone checklist — ULTRON v0.12 (release candidate)

Write ✅ or ❌ and what you saw. **Never** use "Clear data" or uninstall: that erases ULTRON's data.
Settings → Diagnostics shows what the wake word heard, voice errors and Cloud AI answers — screenshot it when something fails.

## 0. Install (as an update)
- [ ] Download `ULTRON-build30.apk` from the latest GitHub Actions run (artifact **ultron-apk**) → tap it → **Update**.
- [ ] Settings → About shows **0.12.30**. Your character, memory and settings are still there.

## 1. Stabilisation (Build #19 problems)
- [ ] **Cloud AI:** Settings → Cloud AI → Test. You get an answer, or Google's exact reason within 15 s (no endless wait). Ask 5 questions: no empty answers.
- [ ] **Speech:** Settings → Voice → Run voice check. Tap 🎙 and say "what time is it" 10 times → note how many worked (goal 9/10).
- [ ] **Wake word:** turn it ON, ULTRON open. Say "Sonu" 20 times, 3 s apart → note detections (goal 16/20). If low, try Sensitivity **Eager** and repeat; send the Diagnostics screenshot.
- [ ] Read aloud for 5 minutes near the phone → false wakes (goal ≤ 1).
- [ ] Mic button while the wake word is ON works first time (10/10).

## 2. Voice and phone control (F01–F03, F17)
- [ ] "Sonu" → ULTRON says "Yes?" → "what's the battery".
- [ ] Settings → Hands-free ON → ask two questions without tapping; say "stop".
- [ ] Settings → Phone control ON + Android Accessibility for ULTRON ON → "go home", "open notifications", "scroll down", "tap Wi-Fi" (in Settings).
- [ ] "open YouTube then scroll down" (a chain).
- [ ] Open PhonePe/a bank app → "tap pay" → **refused**.
- [ ] "emergency stop" → wake word, phone control, hands-free all OFF.
- [ ] Airplane mode: "torch on", "set a timer for 1 minute" still work.

## 3. Notifications, messages, secretary (F04, F05, F13)
- [ ] Give Notification access → "what did I miss".
- [ ] "reply to <name>" → 3 suggestions → "reply 2" → you confirm → WhatsApp/SMS opens with the text. **Nothing is sent until YOU press Send.**
- [ ] "remind me in 2 minutes to drink water" → notification arrives (note how late).
- [ ] Restart the phone with a reminder set for later → it still arrives.
- [ ] "add milk to my shopping list", "show my shopping list", "plan my day".

## 4. Screen and files (F06, F10)
- [ ] Press the accessibility shortcut on any app → "explain this screen".
- [ ] Settings → Files → Choose folder (make a new folder "ULTRON") → "create a note called ideas saying buy seeds" → "read the note ideas" → "organize my files" (asks first).

## 5. Work (F07, F08)
- [ ] "build status", "latest commit", "open issues".
- [ ] "add task test wake word to ULTRON project" → "how is ULTRON going".
- [ ] "set the TaajaMandi deadline to 20 December" → "TaajaMandi project progress".
- [ ] "Claude task: add a dark mode switch" → share sheet opens.

## 6. Research, camera, writing, translation (F09, F11, F15, F16)
- [ ] Settings → Research ON → "research the Charminar" (source link shown).
- [ ] Cloud AI ON → "what am I looking at" → camera → photo → **"Send this photo?"** dialog → Send. Also try **Don't send**.
- [ ] "write a birthday message for Amma" (copied to clipboard).
- [ ] "translate thank you to Telugu" (works offline too).

## 7. Money, calls, memory (F12, F14, F18)
- [ ] "I spent 200 on groceries", "set food budget to 3000", "how much did I spend this month", "emi for 5 lakh at 9 percent for 5 years".
- [ ] "pay 500 to Ravi" → **blocked**.
- [ ] After a missed call: "any missed calls".
- [ ] "remember my bike parking is level 3" → "what do you remember about parking" → "update memory about parking to level 2" (asks first).
- [ ] Your old memories (from before this update) are still there.

## 8. Security and agents (F19, F20)
- [ ] "security check"; turn Contacts permission off in Android; "security check" again → it reports the change.
- [ ] Copy `http://sbi-kyc-update.xyz` → "check the link I copied" → DANGEROUS.
- [ ] "start the build agent" → "list agents" → "agent log" → "stop all agents".

## 9. Regression (M1–M10)
- [ ] Home screen, character, panels, Character Studio import, conversation screen, launcher mode on/off ([BUILD-19-TEST-PLAN.md §6](audits/BUILD-19-TEST-PLAN.md)).
- [ ] No crash during all of the above (Settings → About → Last crash is empty).
