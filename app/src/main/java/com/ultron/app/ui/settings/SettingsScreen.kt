package com.ultron.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.app.BuildConfig
import com.ultron.app.core.CharacterState
import com.ultron.app.core.UiState
import com.ultron.app.core.VoiceLang
import com.ultron.app.ui.theme.UltronColors
import com.ultron.app.wake.WakeWord

@Composable
fun SettingsScreen(
    ui: UiState,
    onOpenStudio: () -> Unit,
    onPreviewState: (CharacterState) -> Unit,
    onLang: (VoiceLang) -> Unit,
    onToggleMute: () -> Unit,
    onOnlineSpeech: (Boolean) -> Unit,
    onVoiceCheck: () -> Unit,
    onDownloadModel: () -> Unit,
    onClearConversation: () -> Unit,
    onCloudAi: (Boolean) -> Unit,
    onSaveGeminiKey: (String) -> Unit,
    onDeleteGeminiKey: () -> Unit,
    onGeminiModel: (String) -> Unit,
    onTestGemini: () -> Unit,
    onWake: (Boolean) -> Unit,
    onWakeScreenOnly: (Boolean) -> Unit,
    onDownloadWake: () -> Unit,
    onDeleteWake: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onForgetScreen: () -> Unit,
    onLauncherMode: (Boolean) -> Unit,
    onHomeSettings: () -> Unit,
    onOpenDrawer: () -> Unit,
    onBatterySettings: () -> Unit,
    onClearCrash: () -> Unit,
    onClose: () -> Unit,
    vm: com.ultron.app.core.UltronViewModel,
) {
    var askWakeDownload by remember { mutableStateOf(false) }
    var askOnline by remember { mutableStateOf(false) }
    var askCloud by remember { mutableStateOf(false) }
    var askDeleteKey by remember { mutableStateOf(false) }
    var keyText by remember { mutableStateOf("") }
    var modelText by remember(ui.geminiModel) { mutableStateOf(ui.geminiModel) }
    var askClear by remember { mutableStateOf(false) }
    val pickFolder = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) vm.setFilesFolder(uri) }
    var fallbackText by remember(ui.geminiFallback) { mutableStateOf(ui.geminiFallback) }
    var backupKeyText by remember { mutableStateOf("") }
    var backupModelText by remember(ui.backupModel) { mutableStateOf(ui.backupModel) }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF0E0606)).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Done", color = UltronColors.Red, fontSize = 16.sp) }
        }

        Section("Character")
        Item("Open Character Studio", onClick = onOpenStudio)

        Section("Voice")
        Info("Listening language (tap the EN / తె chip on the home screen to switch quickly):")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VoiceLang.entries.forEach { l -> Chip(l.label, l == ui.lang) { onLang(l) } }
        }
        Item(if (ui.muted) "Spoken replies: OFF (muted) · tap to unmute" else "Spoken replies: ON · tap to mute", onClick = onToggleMute)
        Item(
            if (ui.onlineSpeech) "Google online recognition: ON · tap to turn off" else "Google online recognition: OFF",
            onClick = { if (ui.onlineSpeech) onOnlineSpeech(false) else askOnline = true },
        )
        Info(
            "OFF (default): ULTRON uses on-device speech recognition only. Your voice stays on the phone. " +
                "Some languages, possibly Telugu, may only work ONLINE.",
        )
        Item(
            if (ui.handsFree) "Hands-free conversation: ON · tap to turn off" else "Hands-free conversation: OFF · tap to turn on",
            onClick = { vm.setHandsFree(!ui.handsFree) },
        )
        Info("Hands-free: after each spoken reply ULTRON listens again, while its screen is open. Say \"stop\" to end. Voice commands: \"stop\" (quiet now), \"emergency stop\" (also turns off wake word, phone control and hands-free).")
        Item("Run voice check", onClick = onVoiceCheck)
        ui.voiceCheck.forEach { Info("• $it") }
        Item("Download on-device speech model (${ui.lang.label})", onClick = onDownloadModel)

        Section("Wake word \"Sonu\" · optional")
        Info("OFF by default. Listens on this phone only with the free offline Vosk model; audio is never stored or sent. " +
            "Android shows a notification while it listens. It pauses when the screen is off (unless you change that), below 15 % battery " +
            "and while ULTRON is already listening. Note: the offline model has no word \"Sonu\", so it listens for the sound \"so-noo\" said on its own.")
        when {
            ui.wakeDownload >= 0 -> Info("Downloading wake model… ${ui.wakeDownload}%")
            !ui.wakeModelReady -> Item("Download wake model (${WakeWord.MODEL_MB} MB, once)", onClick = { askWakeDownload = true })
            else -> {
                Item(if (ui.wakeEnabled) "Wake word: ON · tap to turn off" else "Wake word: OFF · tap to turn on", onClick = { onWake(!ui.wakeEnabled) })
                if (ui.wakeEnabled) Info("Status: ${ui.wakeStatus}")
                Info("Sensitivity (Normal allows a short noise before \"Sonu\"; Eager also accepts similar sounds but may wake by mistake):")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WakeWord.Sensitivity.entries.forEach { s -> Chip(s.label, s == ui.wakeSensitivity) { vm.setWakeSensitivity(s) } }
                }
                Info("Testing tip: Settings → Diagnostics shows exactly what the wake model heard each time.")
                Item(if (ui.wakeAck) "Say \"Yes?\" when I hear Sonu: ON" else "Say \"Yes?\" when I hear Sonu: OFF", onClick = { vm.setWakeAck(!ui.wakeAck) })
                Item(
                    if (ui.wakeScreenOnly) "Listen only while the screen is on: YES (saves battery)" else "Listen only while the screen is on: NO (uses more battery)",
                    onClick = { onWakeScreenOnly(!ui.wakeScreenOnly) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Re-download model", false) { vm.redownloadWakeModel() }
                    Chip("Delete wake model", false) { onDeleteWake() }
                }
            }
        }

        Section("Cloud AI · optional")
        Info("Gemini is ULTRON's brain for questions and chat. It is OFF until you save your free Gemini key (saving it turns " +
            "Cloud AI on). When ON, your question is sent to Google Gemini as TEXT with the last few Cloud AI turns of this " +
            "conversation as context (\"New chat\" starts fresh). Never sent: your voice, phone-command results, memory, " +
            "notifications, contacts or screen, and private-looking text (OTPs, passwords, card or phone numbers, emails). " +
            "Phone commands (time, torch, open apps…) run on the phone.")
        Item(
            when {
                !ui.hasGeminiKey -> "Cloud AI: OFF · save a key below first"
                ui.cloudAi -> "Cloud AI: ON · tap to turn off"
                else -> "Cloud AI: OFF · tap to turn on"
            },
            onClick = { if (ui.cloudAi) onCloudAi(false) else if (ui.hasGeminiKey) askCloud = true else onCloudAi(true) },
        )
        if (ui.hasGeminiKey) {
            Info("API key: saved, encrypted on this phone (Android Keystore).")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (ui.cloudBusy) "Testing…" else "Test key", false) { if (!ui.cloudBusy) onTestGemini() }
                Chip("Delete key", false) { askDeleteKey = true }
            }
        } else {
            Info("Get a free key at aistudio.google.com → \"Get API key\". Paste it here. It is stored encrypted on this phone only.")
            OutlinedTextField(
                value = keyText, onValueChange = { keyText = it.trim() }, singleLine = true,
                label = { Text("Gemini API key") }, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            Chip("Save key", false) { onSaveGeminiKey(keyText); keyText = "" }
        }
        OutlinedTextField(
            value = modelText, onValueChange = { modelText = it.trim() }, singleLine = true,
            label = { Text("Model name") }, modifier = Modifier.fillMaxWidth(),
        )
        if (modelText != ui.geminiModel) Chip("Save model", false) { onGeminiModel(modelText) }
        OutlinedTextField(
            value = fallbackText, onValueChange = { fallbackText = it.trim() }, singleLine = true,
            label = { Text("Fallback model (used if the main one is overloaded)") }, modifier = Modifier.fillMaxWidth(),
        )
        if (fallbackText != ui.geminiFallback) Chip("Save fallback", false) { vm.setGeminiFallback(fallbackText) }
        if (ui.hasGeminiKey) {
            Info("\"Find models\" reads the live list of models your key can use and picks a stable Flash model (not a moving \"-latest\" alias).")
            Chip(if (ui.cloudBusy) "Working…" else "Find models", false) { if (!ui.cloudBusy) vm.findModels(com.ultron.app.cloud.ProviderKind.GEMINI) }
            if (ui.modelListFor == com.ultron.app.cloud.ProviderKind.GEMINI) ModelChips(ui.modelList, ui.geminiModel) { vm.setGeminiModel(it) }
        }

        Item(
            if (ui.onlineFirst) "Online first: ON · Cloud AI answers chat when it can (phone facts and commands stay offline)"
            else "Online first: OFF · Cloud AI only when the offline brain has no answer",
            onClick = { vm.setOnlineFirst(!ui.onlineFirst) },
        )

        Section("Backup AI provider · optional")
        Info("If Gemini fails (overloaded, quota, bad key), ULTRON can ask a second free provider with ITS OWN key, still text only. " +
            "Free quotas and model lists change; ULTRON never assumes a provider stays free. OpenRouter lists only its free (\":free\") models.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("None", ui.backupKind == null) { vm.setBackupProvider(null) }
            com.ultron.app.cloud.ProviderKind.entries.filter { it.openAi }.forEach { k -> Chip(k.label, ui.backupKind == k) { vm.setBackupProvider(k) } }
        }
        ui.backupKind?.let { k ->
            if (ui.backupHasKey) {
                Info("${k.label} key: saved, encrypted on this phone.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(if (ui.cloudBusy) "Working…" else "Find models", false) { if (!ui.cloudBusy) vm.findModels(k) }
                    Chip("Delete key", false) { vm.deleteBackupKey() }
                }
            } else {
                Info("Get a key at ${k.keyUrl}.")
                OutlinedTextField(
                    value = backupKeyText, onValueChange = { backupKeyText = it.trim() }, singleLine = true,
                    label = { Text(k.keyHint) }, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                Chip("Save key", false) { vm.saveKey(k, backupKeyText); backupKeyText = "" }
            }
            OutlinedTextField(
                value = backupModelText, onValueChange = { backupModelText = it.trim() }, singleLine = true,
                label = { Text("${k.label} model") }, modifier = Modifier.fillMaxWidth(),
            )
            if (backupModelText != ui.backupModel) Chip("Save model", false) { vm.setBackupModel(backupModelText) }
            if (ui.modelListFor == k) ModelChips(ui.modelList, ui.backupModel) { vm.setBackupModel(it) }
        }

        Section("Launcher mode · optional")
        Info("OFF by default. When ON, ULTRON can be your phone's Home screen: the Home button shows ULTRON, and \"▦ Apps\" opens all your apps. " +
            "You choose it yourself in Android's Default apps screen. To go back: turn this off, or Android Settings → Apps → Default apps → Home app.")
        Item(if (ui.launcherMode) "Launcher mode: ON · tap to turn off" else "Launcher mode: OFF · tap to turn on", onClick = { onLauncherMode(!ui.launcherMode) })
        if (ui.launcherMode) {
            Info(if (ui.isDefaultHome) "ULTRON is your Home app ✓" else "ULTRON is not your Home app yet.")
            Item("Choose Home app", onClick = onHomeSettings)
        }
        Item("All apps", onClick = onOpenDrawer)

        Section("Background reliability")
        Info(if (ui.batteryUnrestricted) "Battery optimization: OFF for ULTRON ✓ (the wake word and launcher keep running)."
            else "Battery optimization: ON. Android/ColorOS may stop the wake word in the background.")
        Item("Battery optimization settings", onClick = onBatterySettings)
        Info("On ColorOS also: App info → Battery → \"Allow background activity\", and lock ULTRON in Recent apps (pull its card down).")

        Section("Phone control · optional")
        Info("OFF by default. When ON and \"ULTRON screen reader\" is enabled in Accessibility, you can say: \"go back\", \"go home\", " +
            "\"scroll down\", \"tap Wi-Fi\", \"type hello\" (asks first), \"what can I do here\", and chains like " +
            "\"open settings then scroll down then tap battery\". Save them: \"save routine morning: open news then scroll down\", then \"run morning routine\". " +
            "ULTRON acts only when you ask, never in banking/payment apps or password fields, and never presses Send or Call.")
        Item(if (ui.phoneControl) "Voice phone control: ON · tap to turn off" else "Voice phone control: OFF · tap to turn on", onClick = { vm.setPhoneControl(!ui.phoneControl) })
        if (ui.phoneControl && !ui.screenEnabled) Item("Turn on \"ULTRON screen reader\" in Accessibility", onClick = onOpenAccessibility)
        Info("Opening apps (\"open YouTube\"), settings pages, flashlight, volume and media keys work without these. Setup status:")
        ui.phoneSetup.forEach { (k, v) -> Info("• $k: $v") }
        Item("Open Accessibility settings", onClick = onOpenAccessibility)
        Item("Open Notification access settings", onClick = { vm.openNotificationAccess() })
        Item("Open ULTRON's App info (permissions)", onClick = { vm.openAppInfo() })
        Item("Refresh status", onClick = { vm.refreshPanels() })

        Section("Notification announcements")
        Info("When a notification arrives, SONU says who it's from: \"Ravi sent you a WhatsApp message. Say read it to hear it.\" " +
            "Then say \"read it\", \"repeat that message\", \"reply to Ravi saying …\" (asks first), \"read my Instagram notification\", " +
            "\"tell me my missed calls\", \"clear my notifications\" (asks first) or \"stop reading\". Needs Notification access. " +
            "OTP, bank and password notifications are only called \"private\". Nothing is saved or sent to Gemini or anywhere else.")
        val a = ui.announce
        fun onOff(b: Boolean) = if (b) "ON" else "OFF"
        Item("Announce notifications: ${onOff(a.on)} · tap to change", onClick = { vm.setAnnounce("on", !a.on) })
        Item("Say the sender's name: ${onOff(a.sender)}", onClick = { vm.setAnnounce("sender", !a.sender) })
        Item("Read the message preview automatically: ${onOff(a.preview)}", onClick = { vm.setAnnounce("preview", !a.preview) })
        Item("Only important ones (messages, calls, reminders, urgent): ${onOff(a.importantOnly)}", onClick = { vm.setAnnounce("important", !a.importantOnly) })
        Item("Quiet hours: ${onOff(a.quiet)}", onClick = { vm.setAnnounce("quiet", !a.quiet) })
        Item("Quiet from ${a.quietFrom}:00 to ${a.quietTo}:00 · tap to change", onClick = { vm.cycleQuietHours() })
        Item("Language: ${mapOf("auto" to "same as ULTRON's voice", "en" to "English", "te" to "Telugu")[ui.announceLang]} · tap to change", onClick = { vm.cycleAnnounceLang() })
        Item("Same sender again: announced once per ${if (ui.announceRepeatSec < 60) "${ui.announceRepeatSec} s" else "${ui.announceRepeatSec / 60} min"} · tap to change", onClick = { vm.cycleAnnounceRepeat() })
        Item("Test: announce my newest notification", onClick = { vm.testAnnouncement() })
        if (!ui.notifAccess) Item("Allow Notification access", onClick = { vm.openNotificationAccess() })
        Info("Announcements wait during phone calls and while ULTRON is talking. On ColorOS, turn battery optimization off for ULTRON or they may stop in the background.")

        Section("Research · optional")
        Info("\"Research …\" / \"look up …\" reads a short Wikipedia summary with its source link. Only the topic you say is sent to " +
            "Wikipedia (free, no key). Off by default.")
        Item(
            if (ui.onlineResearch) "Wikipedia research: ON · tap to turn off" else "Wikipedia research: OFF · tap to turn on",
            onClick = { vm.setOnlineResearch(!ui.onlineResearch) },
        )

        Section("SONU Core · agent runtime on this phone")
        Info("SONU Core is ULTRON's Python agent runtime. Run it in Termux on this phone:  SONU_API_TOKEN=<token> ./sonu.sh serve --with-worker  " +
            "(in the core folder). Then say \"core: <task>\" (e.g. \"core: research Godavari river\") or Telugu \"కోర్ పని <task>\". " +
            "Also: \"core status\", \"cancel the core task\", \"core history\", \"check core\". ULTRON talks to Core only on this phone " +
            "(127.0.0.1); the token is stored encrypted and is sent nowhere else. Tasks are remembered across restarts.")
        var coreUrlText by remember(ui.coreUrl) { mutableStateOf(ui.coreUrl) }
        OutlinedTextField(value = coreUrlText, onValueChange = { coreUrlText = it.trim() }, singleLine = true,
            label = { Text("Core address (this phone only)") }, modifier = Modifier.fillMaxWidth())
        if (coreUrlText != ui.coreUrl) Chip("Save address", false) { vm.setCoreUrl(coreUrlText) }
        var coreTokenText by remember { mutableStateOf("") }
        OutlinedTextField(value = coreTokenText, onValueChange = { coreTokenText = it.trim() }, singleLine = true,
            label = { Text(if (ui.coreHasToken) "Access token saved · paste to replace" else "SONU_API_TOKEN") },
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (coreTokenText.isNotEmpty()) Chip("Save token", false) { vm.saveCoreToken(coreTokenText); coreTokenText = "" }
            if (ui.coreHasToken) Chip("Delete token", false) { vm.deleteCoreToken() }
            Chip("Test connection", false) { vm.coreCheck(speak = false) }
        }
        ui.coreDiag.forEach { Info((if (it.ok) "✓ " else "✗ ") + it.name + " — " + it.detail) }
        if (ui.coreTasks.isNotEmpty()) {
            Info("Recent Core tasks (newest first):")
            ui.coreTasks.takeLast(8).reversed().forEach { e ->
                val line = "\"${e.objective.take(60)}\" · " + com.ultron.app.sonucore.CoreRules.statusWord(e.status, false) +
                    (if (!e.finished && e.progress.isNotEmpty()) " · ${e.progress}" else "")
                if (e.finished) Info(line) else Item("$line  · tap to cancel", onClick = { vm.coreCancel(key = e.key) })
            }
            Chip("Clear finished tasks", false) { vm.clearCoreHistory() }
        }

        Section("Coding partner")
        Info("Say \"build status\", \"latest commit\", \"open issues\", \"watch the build\" — ULTRON reads PUBLIC GitHub info for the " +
            "repository below (no token is stored in the app). \"Explain this error …\" / \"write tests for …\" use Cloud AI (only that text). " +
            "\"Claude task: …\" saves the task in the ULTRON project and opens the share sheet so you can send it to Claude.")
        var repoText by remember(ui.devRepo) { mutableStateOf(ui.devRepo) }
        OutlinedTextField(value = repoText, onValueChange = { repoText = it.trim() }, singleLine = true,
            label = { Text("GitHub repository (owner/name)") }, modifier = Modifier.fillMaxWidth())
        if (repoText != ui.devRepo) Chip("Save repository", false) { vm.setDevRepo(repoText) }

        Section("Files · optional")
        Info("ULTRON's file manager works ONLY inside one folder you pick (no storage permission). Say: \"find the file budget\", " +
            "\"create a note called ideas saying …\", \"read / summarize the file …\", \"rename file … to …\", \"organize my files\", " +
            "\"create a daily report\". It never deletes or overwrites; moving and renaming ask first.")
        Info(ui.filesFolder?.let { "Folder: $it" } ?: "No folder chosen.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(if (ui.filesFolder == null) "Choose folder" else "Change folder", false) { pickFolder.launch(null) }
            if (ui.filesFolder != null) Chip("Remove access", false) { vm.forgetFilesFolder() }
        }

        Section("Security")
        Info("Say \"security check\" to hear what ULTRON can use and what changed since last time; \"is this link safe …\" or " +
            "\"check the link I copied\" for an offline scam-link check; \"security tips\". \"Emergency stop\" turns off listening and phone control at once. " +
            "ULTRON never pays, never sends messages or calls by itself, never reads OTPs or passwords, and keeps memory, lists, projects and money notes encrypted on this phone.")
        Item("Run security check", onClick = { vm.handleUserText("security check") })

        Section("Screen awareness · optional")
        Info("OFF by default. When you turn on \"ULTRON screen reader\" in Android Accessibility, ULTRON reads the screen ONLY when you press " +
            "the accessibility button/shortcut in the app you want read — once, never in the background. Passwords, banking/payment apps and " +
            "OTPs are skipped. What it reads stays in memory for 5 minutes and is never sent to Cloud AI.")
        Info(if (ui.screenEnabled) "Status: enabled. Press the accessibility shortcut in any app to share that screen." else "Status: off.")
        Item(if (ui.screenEnabled) "Open Accessibility settings (turn off here)" else "Turn on in Accessibility settings", onClick = onOpenAccessibility)
        if (!ui.screenEnabled) Info("If Android says \"Restricted setting\": tap below → ⋮ (top right) → \"Allow restricted settings\", then try again.")
        if (!ui.screenEnabled) Item("Open App info", onClick = onOpenAppInfo)
        if (ui.screenReadAt > 0) Chip("Forget what was read", false) { onForgetScreen() }

        Section("Memory")
        Item("View and edit memories (${ui.memories.size})", onClick = onOpenMemory)

        Section("Conversation")
        Item("Clear conversation history (${ui.messages.size} messages)", onClick = { askClear = true })

        Section("Preview animations")
        Info("Shows each state. Real voice uses them automatically.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CharacterState.entries.forEach { s -> Chip(s.label, s == ui.state) { onPreviewState(s) } }
        }

        Section("Privacy")
        Info(
            if (ui.cloudAi) "Cloud AI: ON. Questions and chat (not phone commands) are sent as text to Google Gemini, with recent AI turns as context (Google's terms apply). The top bar shows \"Cloud AI\"."
            else "Cloud AI: OFF. ULTRON's replies are made on this phone.",
        )
        Info(
            if (ui.onlineSpeech) "Speech recognition: ONLINE. Your voice audio may be sent to Google."
            else "Speech recognition: on-device. Your voice stays on this phone.",
        )
        Info("Spoken replies use offline voices only.")
        Info("Conversation history, memories and characters are stored only in ULTRON's private storage (not backed up, not sent anywhere).")
        Info("Permissions: Microphone (asked the first time you tap 🎙). Contacts (asked only when you say \"call\" or \"message\" a name).")
        Info("Phone actions run offline. Alarms, calls and messages always ask you first. ULTRON opens the dialer / SMS app; YOU press Call or Send.")
        Info("Payments, banking, OTPs and passwords are always blocked.")

        Section("Diagnostics")
        Info("Kept in memory only (cleared when ULTRON closes), never saved or sent. Keys, numbers and emails are removed. " +
            "The wake model can only \"hear\" its few wake sounds or [unk], so no conversation is recorded here.")
        Text("App launch (last 15)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        Info("Every app ULTRON tried to open: what you said, which app it matched, and what Android really did. " +
            "\"LIKELY\" = ULTRON was covered but couldn't see which app came up; allow Usage access (Apps panel) or the screen reader to confirm.")
        if (ui.launchDiag.isEmpty()) Info("— (open an app by voice or from the app bar, then tap Refresh)")
        ui.launchDiag.forEach { r ->
            Text(timeFmt.format(java.util.Date(r.time)) + "  " + (r.label ?: r.recognised) + " → " + r.result,
                color = if (r.result == "CONFIRMED") Color(0xFF7CFF9B) else if (r.result == "LIKELY") Color.White else Color(0xFFFF6B6B),
                fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            com.ultron.app.diag.LaunchDiag.lines(r).forEach { Info("   $it") }
        }
        com.ultron.app.diag.DiagLog.Cat.entries.forEach { c ->
            val list = ui.diag[c].orEmpty()
            Text("${c.label} (last ${c.max})", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            if (list.isEmpty()) Info("—")
            list.forEach { e -> Info("${timeFmt.format(java.util.Date(e.time))}  ${e.text}") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Refresh", false) { vm.refreshDiag() }
            Chip("Clear", false) { vm.clearDiag() }
        }

        Section("About")
        Info("ULTRON ${BuildConfig.VERSION_NAME} (build ${BuildConfig.COMMIT})")
        ui.lastCrash?.let {
            Info("Last crash (stored only on this phone): $it")
            Chip("Clear crash log", false) { onClearCrash() }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (askOnline) {
        AlertDialog(
            onDismissRequest = { askOnline = false },
            title = { Text("Allow Google online recognition?") },
            text = {
                Text(
                    "When this is ON, what you say after tapping 🎙 may be sent to Google's speech service to turn it " +
                        "into text. Google's privacy policy applies. The label at the top will change to \"Online speech\". " +
                        "You can turn it off anytime.",
                )
            },
            confirmButton = { TextButton(onClick = { onOnlineSpeech(true); askOnline = false }) { Text("Allow", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { askOnline = false }) { Text("Keep off") } },
        )
    }
    if (askWakeDownload) {
        AlertDialog(
            onDismissRequest = { askWakeDownload = false },
            title = { Text("Download wake model?") },
            text = { Text("ULTRON will download the free Vosk English (India) model (about ${WakeWord.MODEL_MB} MB) from alphacephei.com, check it, and keep it in its private storage. Wi-Fi is recommended.") },
            confirmButton = { TextButton(onClick = { onDownloadWake(); askWakeDownload = false }) { Text("Download", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { askWakeDownload = false }) { Text("Cancel") } },
        )
    }
    if (askCloud) {
        AlertDialog(
            onDismissRequest = { askCloud = false },
            title = { Text("Turn on Cloud AI?") },
            text = {
                Text(
                    "Questions and chat (not phone commands) will be sent as text to Google Gemini using your key, with the last few " +
                        "Cloud AI turns as context. Never sent: voice, memory, contacts, notifications, screen or command results. " +
                        "Google's terms and privacy policy apply. \"Cloud AI\" shows at the top while it's on. You can turn it off anytime.",
                )
            },
            confirmButton = { TextButton(onClick = { onCloudAi(true); askCloud = false }) { Text("Turn on", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { askCloud = false }) { Text("Keep off") } },
        )
    }
    if (askDeleteKey) {
        AlertDialog(
            onDismissRequest = { askDeleteKey = false },
            title = { Text("Delete Gemini key?") },
            text = { Text("The encrypted key is removed from this phone and Cloud AI turns off.") },
            confirmButton = { TextButton(onClick = { onDeleteGeminiKey(); askDeleteKey = false }) { Text("Delete", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { askDeleteKey = false }) { Text("Cancel") } },
        )
    }
    if (askClear) {
        AlertDialog(
            onDismissRequest = { askClear = false },
            title = { Text("Clear conversation?") },
            text = { Text("This deletes all messages from this phone. It can't be undone.") },
            confirmButton = { TextButton(onClick = { onClearConversation(); askClear = false }) { Text("Delete all", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { askClear = false }) { Text("Cancel") } },
        )
    }
}

private val timeFmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)

@Composable
private fun ModelChips(models: List<String>, selected: String, onPick: (String) -> Unit) {
    Info("Tap a model to use it:")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        models.take(40).forEach { m -> Chip(m, m == selected) { onPick(m) } }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (selected) Color.White else UltronColors.Red, fontSize = 14.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) UltronColors.Red else Color.Transparent)
            .border(1.dp, UltronColors.Red, RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(22.dp))
    Text(title.uppercase(), color = UltronColors.Red, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Info(text: String) {
    Text(text, color = UltronColors.TextDim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun Item(text: String, onClick: () -> Unit) {
    Text(
        text, color = Color.White, fontSize = 16.sp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1A0B0B)).clickable(onClick = onClick).padding(14.dp),
    )
}
