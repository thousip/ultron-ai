package com.ultron.app.ui.conversation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.app.core.ChatMessage
import com.ultron.app.core.Role
import com.ultron.app.ui.theme.UltronColors
import java.text.DateFormat
import java.util.Date

/** The local conversation history, plus a box to type when you can't speak. */
@Composable
fun ConversationScreen(
    messages: List<ChatMessage>,
    speaking: Boolean,
    /** Waiting for Gemini: shows "thinking…" (Send stays usable; a newer message replaces the wait). */
    thinking: Boolean,
    cloudAi: Boolean,
    onSend: (String) -> Unit,
    onReplay: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onNewChat: () -> Unit,
    onClose: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var askClear by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(messages.size, thinking) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.size - (if (thinking) 0 else 1)) }

    Column(Modifier.fillMaxSize().background(Color(0xF20E0606)).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Conversation", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (messages.isNotEmpty() && cloudAi) TextButton(onClick = onNewChat) { Text("New chat", color = UltronColors.TextDim) }
            if (messages.isNotEmpty()) TextButton(onClick = { askClear = true }) { Text("Clear", color = UltronColors.TextDim) }
            TextButton(onClick = onClose) { Text("Done", color = UltronColors.Red) }
        }
        Text(
            if (cloudAi) "Saved only on this phone. Questions (not phone commands) are sent to Gemini with recent AI turns as context."
            else "Saved only on this phone. Cloud AI is off: nothing is uploaded.",
            color = UltronColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            state = list,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (messages.isEmpty()) item {
                Text("No messages yet. Tap 🎙 or type below.", color = UltronColors.TextDim, modifier = Modifier.padding(16.dp))
            }
            items(messages) { Bubble(it) }
            if (thinking) item { Text("ULTRON is asking Gemini…", color = UltronColors.TextDim, fontSize = 13.sp, modifier = Modifier.padding(8.dp)) }
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onReplay) { Text("↻ Replay", color = UltronColors.Red) }
            if (speaking) TextButton(onClick = onStop) { Text("■ Stop", color = UltronColors.Red) }
        }
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                placeholder = { Text("Type to ULTRON (English or తెలుగు)") },
                modifier = Modifier.weight(1f), singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = UltronColors.Red, unfocusedBorderColor = Color(0xFF552222),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                ),
            )
            TextButton(onClick = { if (input.isNotBlank()) { onSend(input); input = "" } }) {
                Text("Send", color = UltronColors.Red, fontSize = 16.sp)
            }
        }
    }

    if (askClear) {
        AlertDialog(
            onDismissRequest = { askClear = false },
            title = { Text("Clear conversation?") },
            text = { Text("This deletes all messages from this phone. It can't be undone.") },
            confirmButton = { TextButton(onClick = { onClear(); askClear = false }) { Text("Delete all", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { askClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Bubble(m: ChatMessage) {
    val mine = m.role == Role.USER
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp))
                .background(if (mine) Color(0xFF3A0E0E) else Color(0xFF1A0B0B)).padding(12.dp),
        ) {
            Text(if (mine) "You" else if (m.cloud) "ULTRON · Gemini" else "ULTRON", color = if (mine) UltronColors.TextDim else UltronColors.Red, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(m.text, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp)
            Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(m.time)), color = UltronColors.TextDim, fontSize = 10.sp)
        }
    }
}
