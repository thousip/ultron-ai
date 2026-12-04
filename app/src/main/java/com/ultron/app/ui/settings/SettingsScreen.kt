package com.ultron.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import com.ultron.app.character.Layer
import com.ultron.app.core.CharacterLayers
import com.ultron.app.core.CharacterState
import com.ultron.app.ui.theme.UltronColors

@Composable
fun SettingsScreen(
    layers: CharacterLayers,
    current: CharacterState,
    onImport: (Layer, Uri) -> Unit,
    onRemove: (Layer) -> Unit,
    onPreviewState: (CharacterState) -> Unit,
    onClose: () -> Unit,
) {
    // Android Photo Picker: no storage permission needed; you choose exactly one image.
    var pending by remember { mutableStateOf(Layer.BASE) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImport(pending, uri)
    }
    fun pick(layer: Layer) {
        pending = layer
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0606))
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Done", color = UltronColors.Red, fontSize = 16.sp) }
        }

        Section("Character")
        Info(
            when {
                layers.base == null -> "No character chosen yet."
                layers.baseIsCutout -> "Character: cut-out image (transparent background)."
                else -> "Character: full image (used as the whole home screen)."
            },
        )
        Item(if (layers.base == null) "Choose character image" else "Replace character image") { pick(Layer.BASE) }
        Item("Eyes-closed layer: ${if (layers.eyesClosed != null) "added ✓" else "not added"}", enabled = layers.base != null) {
            pick(Layer.EYES_CLOSED)
        }
        Item("Mouth-open layer: ${if (layers.mouthOpen != null) "added ✓" else "not added"}", enabled = layers.base != null) {
            pick(Layer.MOUTH_OPEN)
        }
        Info(
            "Layers are optional transparent PNGs, exactly the same size as the character image, " +
                "showing only the closed eyes or the open mouth. With them ULTRON blinks and moves its mouth; " +
                "without them it doesn't.",
        )
        if (layers.eyesClosed != null) Item("Remove eyes-closed layer") { onRemove(Layer.EYES_CLOSED) }
        if (layers.mouthOpen != null) Item("Remove mouth-open layer") { onRemove(Layer.MOUTH_OPEN) }
        if (layers.base != null) Item("Remove character (and all layers)") { onRemove(Layer.BASE) }

        Section("Preview states")
        Info("Shows each animation. Real voice control arrives in M2.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CharacterState.entries.forEach { s ->
                val selected = s == current
                Text(
                    s.label,
                    color = if (selected) Color.White else UltronColors.Red,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) UltronColors.Red else Color.Transparent)
                        .border(1.dp, UltronColors.Red, RoundedCornerShape(50))
                        .clickable { onPreviewState(s) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        Section("Privacy")
        Info("Cloud AI: OFF. Nothing you do in ULTRON leaves this phone.")
        Info("Your character images are stored only in ULTRON's private storage on this phone.")
        Info("ULTRON currently uses no permissions.")

        Section("About")
        Info("ULTRON ${BuildConfig.VERSION_NAME} (build ${BuildConfig.COMMIT})")
        Spacer(Modifier.height(24.dp))
    }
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
private fun Item(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        color = if (enabled) Color.White else Color.Gray,
        fontSize = 16.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1A0B0B))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(14.dp),
    )
}
