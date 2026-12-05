package com.ultron.app.ui.home

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultron.app.core.CharacterState
import com.ultron.app.core.UiState
import com.ultron.app.core.PanelId
import com.ultron.app.core.Role
import com.ultron.app.core.UltronViewModel
import com.ultron.app.ui.conversation.ConversationScreen
import com.ultron.app.ui.settings.MemoryScreen
import com.ultron.app.ui.settings.SettingsScreen
import com.ultron.app.ui.studio.CharacterStudio
import com.ultron.app.ui.theme.UltronColors
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(vm: UltronViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var explainMic by remember { mutableStateOf(false) }
    var memoryOpen by remember { mutableStateOf(false) }
    // Home button (launcher mode) also closes the Memory screen.
    LaunchedEffect(ui.homeSeq) { if (ui.homeSeq > 0) memoryOpen = false }
    // Coming back from Android settings (e.g. after allowing access): re-read the panels.
    LifecycleResumeEffect(Unit) {
        vm.refreshPanels()
        onPauseOrDispose { }
    }
    var micBlocked by remember { mutableStateOf(false) }

    // Microphone permission: asked only when you tap 🎙, after explaining why.
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.micTap() else {
            val activity = context as? Activity
            val permanently = activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            if (permanently) micBlocked = true
            vm.micPermissionDenied(permanently)
        }
    }
    fun onMic() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        when {
            granted -> vm.micTap()
            !vm.micExplained() -> explainMic = true
            else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // In launcher mode Back never leaves ULTRON (it is the Home screen).
    BackHandler(enabled = ui.launcherMode || ui.drawerOpen || memoryOpen || ui.settingsOpen || ui.studioOpen || ui.chatOpen || ui.expandedPanel != null || ui.state != CharacterState.IDLE || ui.listening || ui.speaking) {
        when {
            ui.expandedPanel != null -> vm.expandPanel(null)
            ui.drawerOpen -> vm.openDrawer(false)
            memoryOpen -> memoryOpen = false
            ui.studioOpen -> vm.openStudio(false)
            ui.settingsOpen -> vm.openSettings(false)
            ui.chatOpen -> vm.openChat(false)
            ui.listening -> vm.micTap()
            ui.speaking -> vm.stopSpeech()
            else -> vm.setState(CharacterState.IDLE)
        }
    }
    LaunchedEffect(ui.message) {
        if (ui.message != null) {
            delay(4500)
            vm.showMessage(null)
        }
    }

    Box(Modifier.fillMaxSize().background(UltronColors.Black)) {
        CharacterStage(
            ui.layers, ui.state, ui.level, Modifier.fillMaxSize(),
            cue = ui.cue, speaking = ui.speaking, intensity = ui.animIntensity, speed = ui.animSpeed,
        )

        Box(
            Modifier.fillMaxWidth().height(150.dp).align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent))),
        )
        Box(
            Modifier.fillMaxWidth().height(300.dp).align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f)))),
        )

        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(
                ui.state.label, ui.onlineSpeech, ui.cloudAi, ui.wakeRunning, ui.screenReadAt > 0, Modifier,
                showStop = ui.listening || ui.speaking || ui.chainRunning || ui.wakeRunning || ui.handsFree || ui.phoneControl || ui.cloudBusy,
                onStop = { vm.emergencyStop() },
            )
            // Second bar: the app library by category (real installed apps; every chip and icon works).
            val libApps = remember(ui.allApps) { ui.allApps.map { com.ultron.app.apps.AppLibraryRules.App(it.first, it.second) } }
            CategoryBar(com.ultron.app.apps.AppLibraryRules.bar(libApps, ui.library), ui.libraryCategory, onOpen = { vm.openLibrary(it) })
            PhaseChip(ui.phase, ui.listening, ui.permissionRequest != null, ui.lang == com.ultron.app.core.VoiceLang.TELUGU, Modifier.padding(top = 2.dp))
        }

        AnimatedVisibility(
            visible = ui.panelsVisible, modifier = Modifier.align(Alignment.CenterStart),
            enter = fadeIn() + slideInHorizontally { -it }, exit = fadeOut() + slideOutHorizontally { -it },
        ) { PanelColumn(listOf(PanelId.APPS, PanelId.TASKS), ui) { vm.expandPanel(it) } }
        AnimatedVisibility(
            visible = ui.panelsVisible, modifier = Modifier.align(Alignment.CenterEnd),
            enter = fadeIn() + slideInHorizontally { it }, exit = fadeOut() + slideOutHorizontally { it },
        ) { PanelColumn(listOf(PanelId.NOTIFICATIONS, PanelId.PROGRESS), ui) { vm.expandPanel(it) } }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Subtitle(ui.listening, ui.partial, ui.messages.lastOrNull { it.role == Role.USER }?.text, ui.lastReply?.text)
            SpeechControls(ui.speaking, ui.lastReply != null, onReplay = vm::replay, onStop = vm::stopSpeech)
            BottomBar(
                panelsOpen = ui.panelsVisible, listening = ui.listening, muted = ui.muted, langShort = ui.lang.short,
                onPanels = { vm.togglePanels() }, onChat = { vm.openChat(true) }, onMic = { onMic() },
                onMute = { vm.toggleMute() }, onLang = { vm.toggleLang() }, onSettings = { vm.openSettings(true) },
                onApps = { vm.openDrawer(true) },
            )
        }

        ui.message?.let { MessageBanner(it, Modifier.align(Alignment.TopCenter)) }
        ui.expandedPanel?.let {
            PanelDetail(
                it, ui, onOpenApp = { pkg -> vm.openAppFromPanel(pkg) }, onAllowNotifications = { vm.openNotificationAccess() },
                onAllowUsage = { vm.openUsageAccess() }, onAppInfo = { vm.openAppInfo() }, onClose = { vm.expandPanel(null) },
            )
        }

        if (ui.chatOpen) {
            ConversationScreen(
                messages = ui.messages, speaking = ui.speaking, thinking = ui.cloudBusy, cloudAi = ui.cloudAi,
                onSend = { vm.handleUserText(it) }, onReplay = { vm.replay() }, onStop = { vm.stopSpeech() },
                onClear = { vm.clearConversation() }, onNewChat = { vm.newConversation() }, onClose = { vm.openChat(false) },
            )
        }
        if (ui.settingsOpen) {
            SettingsScreen(
                ui = ui,
                onOpenStudio = { vm.openStudio(true) },
                onPreviewState = { vm.setState(it); vm.openSettings(false) },
                onLang = { vm.setLang(it) },
                onToggleMute = { vm.toggleMute() },
                onOnlineSpeech = { vm.setOnlineSpeech(it) },
                onVoiceCheck = { vm.runVoiceCheck() },
                onDownloadModel = { vm.downloadSpeechModel() },
                onClearConversation = { vm.clearConversation() },
                onCloudAi = { vm.setCloudAi(it) },
                onSaveGeminiKey = { vm.saveGeminiKey(it) },
                onDeleteGeminiKey = { vm.deleteGeminiKey() },
                onGeminiModel = { vm.setGeminiModel(it) },
                onTestGemini = { vm.testGemini() },
                onWake = { vm.setWake(it) },
                onWakeScreenOnly = { vm.setWakeScreenOnly(it) },
                onDownloadWake = { vm.downloadWakeModel() },
                onDeleteWake = { vm.deleteWakeModel() },
                onOpenMemory = { memoryOpen = true },
                onOpenAccessibility = { vm.openAccessibilitySettings() },
                onOpenAppInfo = { vm.openAppInfo() },
                onForgetScreen = { vm.forgetScreen() },
                onLauncherMode = { vm.setLauncherMode(it) },
                onHomeSettings = { vm.openHomeSettings() },
                onOpenDrawer = { vm.openDrawer(true) },
                onBatterySettings = { vm.openBatterySettings() },
                onClearCrash = { vm.clearCrashLog() },
                onClose = { vm.openSettings(false) },
                vm = vm,
            )
        }
        if (ui.drawerOpen && ui.libraryCategory != null) {
            val libApps = remember(ui.allApps) { ui.allApps.map { com.ultron.app.apps.AppLibraryRules.App(it.first, it.second) } }
            AppLibraryScreen(
                category = ui.libraryCategory!!, apps = libApps, state = ui.library,
                onCategory = { vm.openLibrary(it) }, onOpen = { vm.openFromDrawer(it) },
                onToggleFavourite = { vm.toggleFavourite(it) }, onMove = { p, c -> vm.moveApp(p, c) }, onResetCategory = { vm.resetAppCategory(it) },
                onCreateFolder = { vm.createFolder(it) }, onDeleteFolder = { vm.deleteFolder(it) },
                onAddToFolder = { f, p -> vm.addToFolder(f, p) }, onRemoveFromFolder = { f, p -> vm.removeFromFolder(f, p) },
                onClose = { vm.openLibrary(null) },
            )
        }
        if (memoryOpen) {
            MemoryScreen(
                items = ui.memories, onAdd = { vm.addMemory(it) }, onDelete = { vm.deleteMemory(it) },
                onClearAll = { vm.clearMemories() }, onClose = { memoryOpen = false },
            )
        }
        if (ui.studioOpen) {
            CharacterStudio(
                ui = ui,
                onPreview = { vm.previewCharacter(it) },
                onSelect = { vm.selectCharacter(it) },
                onRestoreDefault = { vm.restoreDefault() },
                onImportMine = { vm.importMine(it) },
                onPhotoForToon = { vm.makeToonPreview(it) },
                onConfirmToon = { vm.confirmToon() },
                onDiscardToon = { vm.discardToon() },
                onDelete = { vm.deleteCharacter(it) },
                onIntensity = { vm.setAnimIntensity(it) },
                onSpeed = { vm.setAnimSpeed(it) },
                onSaveRig = { id, rig -> vm.saveRig(id, rig) },
                onResetRig = { vm.resetRig(it) },
                onClose = { vm.openStudio(false) },
            )
        }
        if (ui.message != null && (ui.studioOpen || ui.settingsOpen || ui.chatOpen || memoryOpen)) {
            MessageBanner(ui.message!!, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 40.dp))
        }
    }

    // Android permission asked for by an action (e.g. Contacts to find "Amma"). Asked only when needed.
    val actionPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.onPermissionResult(it) }
    LaunchedEffect(ui.permissionRequest) { ui.permissionRequest?.let { actionPermission.launch(it) } }

    // Feature 11: the camera app takes ONE photo into ULTRON's private cache; you then decide whether it is sent.
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> vm.onPhotoTaken(ok) }
    LaunchedEffect(ui.cameraRequest) {
        ui.cameraRequest?.let { uri -> try { takePhoto.launch(uri) } catch (_: Exception) { vm.onPhotoTaken(false) } }
    }
    ui.photoConsent?.let { p ->
        val thumb = remember(p.file) {
            try {
                android.graphics.BitmapFactory.decodeFile(p.file, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap()
            } catch (_: Exception) { null }
        }
        AlertDialog(
            onDismissRequest = { vm.answerPhoto(false) },
            title = { Text("Send this photo to Gemini?") },
            text = {
                Column {
                    thumb?.let { androidx.compose.foundation.Image(it, contentDescription = "Your photo", modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)) }
                    Text("Only this photo and your question go to Google Gemini (location data removed). " +
                        "The photo is deleted from ULTRON afterwards. Don't send photos of cards, documents with ID numbers or other people without their OK.")
                }
            },
            confirmButton = { TextButton(onClick = { vm.answerPhoto(true) }) { Text("Send") } },
            dismissButton = { TextButton(onClick = { vm.answerPhoto(false) }) { Text("Don't send") } },
        )
    }

    // Actions that need your "yes" (alarm, call, message). Nothing happens until you tap Confirm.
    ui.pendingAction?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.cancelAction() },
            title = { Text(p.title + "?") },
            text = {
                Column {
                    Text(p.detail)
                    if (p.choices.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        Text("Which one?", color = UltronColors.Red, fontWeight = FontWeight.Bold)
                        p.choices.forEach { c ->
                            val picked = c == p.contact
                            Text(
                                (if (picked) "● " else "○ ") + "${c.name} · ${c.number}",
                                color = if (picked) Color.White else UltronColors.TextDim,
                                modifier = Modifier.fillMaxWidth().clickable { vm.chooseContact(c) }.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.confirmAction() }) { Text("Confirm", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { vm.cancelAction() }) { Text("Cancel") } },
        )
    }

    if (explainMic) {
        AlertDialog(
            onDismissRequest = { explainMic = false },
            title = { Text("Let ULTRON hear you?") },
            text = {
                Text(
                    "ULTRON needs the microphone so you can talk to it. It listens ONLY while you tap 🎙. " +
                        "It never listens in the background. Speech is turned into text on this phone " +
                        "(unless you later switch on Google online recognition in Settings).",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explainMic = false
                    vm.setMicExplained()
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Continue", color = UltronColors.Red) }
            },
            dismissButton = { TextButton(onClick = { explainMic = false }) { Text("Not now") } },
        )
    }
    if (micBlocked) {
        AlertDialog(
            onDismissRequest = { micBlocked = false },
            title = { Text("Microphone is blocked") },
            text = { Text("Android won't show the permission prompt again. To talk to ULTRON, open App info → Permissions → Microphone → Allow.") },
            confirmButton = {
                TextButton(onClick = {
                    micBlocked = false
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }) { Text("Open App info", color = UltronColors.Red) }
            },
            dismissButton = { TextButton(onClick = { micBlocked = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PanelColumn(ids: List<PanelId>, ui: UiState, onOpen: (PanelId) -> Unit) {
    val now = rememberNow()
    Column(Modifier.width(118.dp).padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ids.forEach { id -> PanelCard(id, panelLines(id, ui, now), onClick = { onOpen(id) }) }
    }
}

@Composable
private fun TopBar(
    stateLabel: String, onlineSpeech: Boolean, cloudAi: Boolean, wake: Boolean, screenHeld: Boolean, modifier: Modifier = Modifier,
    showStop: Boolean = false, onStop: () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("ULTRON", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 6.sp)
        Spacer(Modifier.width(12.dp))
        // Chips scroll sideways if many indicators are on, so none is ever hidden off-screen.
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Row(Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true), verticalAlignment = Alignment.CenterVertically) {
                Chip(stateLabel, UltronColors.Red)
                Spacer(Modifier.width(8.dp))
                // Truthful privacy label: changes if online speech recognition is switched on.
                if (onlineSpeech) Chip("● Online speech", Color(0xFFFFB300)) else Chip("● On-device", Color(0xFF4CAF50))
                // Truthful cloud label (decision D4): visible whenever Gemini may be used.
                if (cloudAi) { Spacer(Modifier.width(6.dp)); Chip("☁ Cloud AI", Color(0xFFFFB300)) }
                // Wake word listening (on-device). Android also shows its own mic indicator.
                if (wake) { Spacer(Modifier.width(6.dp)); Chip("👂 Sonu", UltronColors.Red) }
                // ULTRON is holding text it read from your screen (cleared after 5 min or "forget the screen").
                if (screenHeld) { Spacer(Modifier.width(6.dp)); Chip("👁 Screen", Color(0xFFFFB300)) }
                // Emergency stop: one tap stops speaking, listening, steps, wake word, phone control and hands-free.
                if (showStop) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "⏹ STOP", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(UltronColors.Red).clickable(onClick = onStop)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** What you said and what ULTRON answered, above the buttons. */
@Composable
private fun Subtitle(listening: Boolean, partial: String, lastUser: String?, lastReply: String?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            listening -> Text(
                if (partial.isBlank()) "Listening…" else "“$partial”",
                color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center,
            )
            lastReply != null -> {
                lastUser?.let { Text("You: $it", color = UltronColors.TextDim, fontSize = 13.sp, maxLines = 1, textAlign = TextAlign.Center) }
                Text(lastReply, color = Color.White, fontSize = 15.sp, maxLines = 3, textAlign = TextAlign.Center, lineHeight = 20.sp)
            }
            else -> Text("Tap 🎙 and talk to me", color = UltronColors.TextDim, fontSize = 14.sp)
        }
    }
}

@Composable
private fun SpeechControls(speaking: Boolean, hasReply: Boolean, onReplay: () -> Unit, onStop: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(40.dp)) {
        if (hasReply && !speaking) TextButton(onClick = onReplay) { Text("↻ Replay", color = UltronColors.Red, fontSize = 13.sp) }
        if (speaking) TextButton(onClick = onStop) { Text("■ Stop speaking", color = UltronColors.Red, fontSize = 13.sp) }
    }
}

@Composable
private fun BottomBar(
    panelsOpen: Boolean, listening: Boolean, muted: Boolean, langShort: String,
    onPanels: () -> Unit, onChat: () -> Unit, onMic: () -> Unit, onMute: () -> Unit, onLang: () -> Unit, onSettings: () -> Unit,
    onApps: (() -> Unit)? = null,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                langShort, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(50)).border(1.dp, UltronColors.Red, RoundedCornerShape(50))
                    .clickable(onClick = onLang).padding(horizontal = 14.dp, vertical = 4.dp),
            )
            // Launcher mode: quick access to all apps.
            if (onApps != null) Text(
                "▦ Apps", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(50)).border(1.dp, UltronColors.Red, RoundedCornerShape(50))
                    .clickable(onClick = onApps).padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            RoundButton(if (panelsOpen) "✕" else "☰", 46, onPanels)
            RoundButton("💬", 46, onChat)
            RoundButton(if (listening) "■" else "🎙", 74, onMic, glow = true)
            RoundButton(if (muted) "🔇" else "🔊", 46, onMute)
            RoundButton("⚙", 46, onSettings)
        }
    }
}

@Composable
private fun RoundButton(glyph: String, sizeDp: Int, onClick: () -> Unit, glow: Boolean = false) {
    Box(
        Modifier.size(sizeDp.dp)
            .shadow(if (glow) 18.dp else 6.dp, CircleShape, ambientColor = UltronColors.Red, spotColor = UltronColors.Red)
            .clip(CircleShape)
            .background(if (glow) UltronColors.Red else Color.Black.copy(alpha = 0.6f))
            .border(1.5.dp, UltronColors.Red, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(glyph, fontSize = (sizeDp * 0.38f).sp, color = Color.White) }
}

@Composable
private fun MessageBanner(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = Color.White, fontSize = 13.sp,
        modifier = modifier.statusBarsPadding().padding(top = 56.dp, start = 20.dp, end = 20.dp)
            .clip(RoundedCornerShape(12.dp)).background(Color(0xEE1A0A0A))
            .border(1.dp, UltronColors.Red, RoundedCornerShape(12.dp)).padding(12.dp),
    )
}
