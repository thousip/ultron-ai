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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.app.BuildConfig
import com.ultron.app.core.CharacterState
import com.ultron.app.core.UiState
import com.ultron.app.core.VoiceLang
import com.ultron.app.ui.theme.UltronColors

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
    onClose: () -> Unit,
) {
    var askOnline by remember { mutableStateOf(false) }
    var askClear by remember { mutableStateOf(false) }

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
        Item("Run voice check", onClick = onVoiceCheck)
        ui.voiceCheck.forEach { Info("• $it") }
        Item("Download on-device speech model (${ui.lang.label})", onClick = onDownloadModel)

        Section("Conversation")
        Item("Clear conversation history (${ui.messages.size} messages)", onClick = { askClear = true })

        Section("Preview animations")
        Info("Shows each state. Real voice uses them automatically.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CharacterState.entries.forEach { s -> Chip(s.label, s == ui.state) { onPreviewState(s) } }
        }

        Section("Privacy")
        Info("Cloud AI: OFF. ULTRON's replies are made on this phone.")
        Info(
            if (ui.onlineSpeech) "Speech recognition: ONLINE. Your voice audio may be sent to Google."
            else "Speech recognition: on-device. Your voice stays on this phone.",
        )
        Info("Spoken replies use offline voices only.")
        Info("Conversation history and characters are stored only in ULTRON's private storage.")
        Info("Permissions: Microphone (asked the first time you tap 🎙). Contacts (asked only when you say \"call\" or \"message\" a name).")
        Info("Phone actions run offline. Alarms, calls and messages always ask you first. ULTRON opens the dialer / SMS app; YOU press Call or Send.")
        Info("Payments, banking, OTPs and passwords are always blocked.")

        Section("About")
        Info("ULTRON ${BuildConfig.VERSION_NAME} (build ${BuildConfig.COMMIT})")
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
