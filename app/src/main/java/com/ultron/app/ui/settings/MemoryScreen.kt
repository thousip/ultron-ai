package com.ultron.app.ui.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.app.memory.MemoryItem
import com.ultron.app.ui.theme.UltronColors
import java.text.DateFormat
import java.util.Date

/** M6: view, add, delete and clear what ULTRON remembers. Everything stays on this phone. */
@Composable
fun MemoryScreen(
    items: List<MemoryItem>,
    onAdd: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var askDelete by remember { mutableStateOf<MemoryItem?>(null) }
    var askClear by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Color(0xFF0E0606)).statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Memory", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Done", color = UltronColors.Red, fontSize = 16.sp) }
        }
        Text(
            "Things you asked ULTRON to remember. Stored only on this phone, never sent to Cloud AI. " +
                "You can also say \"remember that…\", \"what do you remember\", \"forget …\".",
            color = UltronColors.TextDim, fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(text, { text = it.take(300) }, Modifier.weight(1f), singleLine = true, label = { Text("Remember…") })
            TextButton(onClick = { if (text.isNotBlank()) { onAdd(text); text = "" } }) { Text("Add", color = UltronColors.Red) }
        }
        Spacer(Modifier.height(8.dp))
        if (items.isEmpty()) Text("Nothing remembered yet.", color = UltronColors.TextDim, fontSize = 14.sp)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items, key = { it.id }) { m ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1A0B0B)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(m.text, color = Color.White, fontSize = 15.sp)
                        Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(m.created)), color = UltronColors.TextDim, fontSize = 11.sp)
                    }
                    TextButton(onClick = { askDelete = m }) { Text("Delete", color = UltronColors.Red) }
                }
            }
        }
        if (items.isNotEmpty()) TextButton(onClick = { askClear = true }) { Text("Delete all memories (${items.size})", color = UltronColors.Red) }
    }
    askDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { askDelete = null },
            title = { Text("Delete this memory?") },
            text = { Text("\"${m.text}\"") },
            confirmButton = { TextButton(onClick = { onDelete(m.id); askDelete = null }) { Text("Delete", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { askDelete = null }) { Text("Cancel") } },
        )
    }
    if (askClear) {
        AlertDialog(
            onDismissRequest = { askClear = false },
            title = { Text("Delete all memories?") },
            text = { Text("All ${items.size} memories are deleted from this phone. This can't be undone.") },
            confirmButton = { TextButton(onClick = { onClearAll(); askClear = false }) { Text("Delete all", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { askClear = false }) { Text("Cancel") } },
        )
    }
}
