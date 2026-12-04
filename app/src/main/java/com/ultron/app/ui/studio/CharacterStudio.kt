package com.ultron.app.ui.studio

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.app.character.CharacterRepository
import com.ultron.app.core.CharacterCard
import com.ultron.app.core.UiState
import com.ultron.app.core.VectorStyle
import com.ultron.app.ui.home.VectorPreview
import com.ultron.app.ui.theme.UltronColors

private enum class Pick { MINE, PHOTO, EYES }

@Composable
fun CharacterStudio(
    ui: UiState,
    onSelect: (String) -> Unit,
    onRestoreDefault: () -> Unit,
    onImportMine: (Uri) -> Unit,
    onPhotoForToon: (Uri) -> Unit,
    onConfirmToon: () -> Unit,
    onDiscardToon: () -> Unit,
    onImportEyes: (Uri) -> Unit,
    onDelete: (String) -> Unit,
    onClose: () -> Unit,
) {
    var pending by remember { mutableStateOf(Pick.MINE) }
    var confirmDelete by remember { mutableStateOf<CharacterCard?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) when (pending) {
            Pick.MINE -> onImportMine(uri)
            Pick.PHOTO -> onPhotoForToon(uri)
            Pick.EYES -> onImportEyes(uri)
        }
    }
    fun pick(p: Pick) {
        pending = p
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF0E0606)).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Character Studio", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Done", color = UltronColors.Red, fontSize = 16.sp) }
        }

        Header("Built-in characters")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VectorStyle.entries.forEach { v ->
                val id = "builtin_${v.name.lowercase()}"
                Card(v.title, selected = ui.selectedId == id, onClick = { onSelect(id) }) {
                    VectorPreview(v, Modifier.fillMaxSize())
                }
            }
        }
        Note("Original designs drawn by ULTRON itself, with real expressions and blinking.")

        Header("Your characters (private, on this phone only)")
        if (ui.privateCharacters.isEmpty()) Note("None yet. Add your anime character below.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ui.privateCharacters.forEach { card ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Card(card.info.name, selected = ui.selectedId == card.info.id, onClick = { onSelect(card.info.id) }) {
                        card.thumb?.let { Thumb(it) }
                    }
                    TextButton(onClick = { confirmDelete = card }) { Text("Delete", color = UltronColors.TextDim, fontSize = 12.sp) }
                }
            }
        }
        Action(
            if (ui.privateCharacters.any { it.info.id == CharacterRepository.MINE }) "Replace my anime character"
            else "Add my anime character",
        ) { pick(Pick.MINE) }

        Header("Create from a photo")
        Note(
            "Runs a LOCAL toon filter on the phone: smoother colours and comic-style outlines. It is not AI and does " +
                "not redraw you as an anime character. Your photo isn't uploaded or kept; only the result is saved, " +
                "and only if you confirm.",
        )
        Action("Choose a photo…") { pick(Pick.PHOTO) }
        if (ui.toonBusy) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                CircularProgressIndicator(color = UltronColors.Red, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("Applying toon filter…", color = Color.White)
            }
        }
        ui.toonPreview?.let { preview ->
            Box(Modifier.fillMaxWidth().height(360.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, UltronColors.Red, RoundedCornerShape(16.dp))) {
                Image(preview, "Toon preview", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onConfirmToon, colors = ButtonDefaults.buttonColors(containerColor = UltronColors.Red)) { Text("Use this character") }
                TextButton(onClick = onDiscardToon) { Text("Discard", color = UltronColors.TextDim) }
            }
        }
        Note("AI anime generation is NOT enabled: it needs an external service or model. See docs/character-generation-options.md.")

        if (ui.layers.base != null) {
            Header("Optional: blinking for the selected image")
            Note("Add a transparent PNG, exactly the same size as the character, showing only closed eyes.")
            Action(if (ui.layers.eyesClosed != null) "Replace eyes-closed layer ✓" else "Add eyes-closed layer") { pick(Pick.EYES) }
        }

        Header("Default")
        Action("Restore default (ULTRON Core)", onRestoreDefault)
        Spacer(Modifier.height(24.dp))
    }

    confirmDelete?.let { card ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${card.info.name}?") },
            text = { Text("This removes it from this phone. It can't be undone.") },
            confirmButton = { TextButton(onClick = { onDelete(card.info.id); confirmDelete = null }) { Text("Delete", color = UltronColors.Red) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Card(title: String, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(width = 110.dp, height = 150.dp).clip(RoundedCornerShape(16.dp))
                .border(if (selected) 3.dp else 1.dp, if (selected) UltronColors.Red else Color(0xFF552222), RoundedCornerShape(16.dp))
                .background(Color.Black).clickable(onClick = onClick),
        ) { content() }
        Text((if (selected) "✓ " else "") + title, color = if (selected) UltronColors.Red else Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Thumb(img: ImageBitmap) = Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)

@Composable
private fun Header(t: String) {
    Spacer(Modifier.height(22.dp))
    Text(t.uppercase(), color = UltronColors.Red, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Note(t: String) = Text(t, color = UltronColors.TextDim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 4.dp))

@Composable
private fun Action(t: String, onClick: () -> Unit) = Text(
    t, color = Color.White, fontSize = 16.sp,
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp))
        .background(Color(0xFF1A0B0B)).clickable(onClick = onClick).padding(14.dp),
)
