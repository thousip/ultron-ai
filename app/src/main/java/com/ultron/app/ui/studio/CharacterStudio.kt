package com.ultron.app.ui.studio

import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.app.anim.AnimationLibrary
import com.ultron.app.anim.Energy
import com.ultron.app.anim.Expression
import com.ultron.app.anim.Gesture
import com.ultron.app.anim.Rig
import com.ultron.app.character.CharacterRepository
import com.ultron.app.core.CharacterCard
import com.ultron.app.core.CharacterState
import com.ultron.app.core.UiState
import com.ultron.app.core.VectorStyle
import com.ultron.app.ui.home.AnimPreview
import com.ultron.app.ui.home.CharacterStage
import com.ultron.app.ui.home.VectorPreview
import com.ultron.app.ui.theme.UltronColors
import kotlin.math.min

private enum class Pick { MINE, PHOTO }

@Composable
fun CharacterStudio(
    ui: UiState,
    onPreview: (String) -> Unit,
    onSelect: (String) -> Unit,
    onRestoreDefault: () -> Unit,
    onImportMine: (Uri) -> Unit,
    onPhotoForToon: (Uri) -> Unit,
    onConfirmToon: () -> Unit,
    onDiscardToon: () -> Unit,
    onDelete: (String) -> Unit,
    onIntensity: (Float) -> Unit,
    onSpeed: (Float) -> Unit,
    onSaveRig: (String, Rig) -> Unit,
    onResetRig: (String) -> Unit,
    onClose: () -> Unit,
) {
    var pending by remember { mutableStateOf(Pick.MINE) }
    var confirmDelete by remember { mutableStateOf<CharacterCard?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) when (pending) {
            Pick.MINE -> onImportMine(uri)
            Pick.PHOTO -> onPhotoForToon(uri)
        }
    }
    fun pick(p: Pick) {
        pending = p
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val previewLayers = ui.studioPreview ?: ui.layers
    // Preview controls
    var seq by remember { mutableIntStateOf(0) }
    var cmd by remember { mutableStateOf(AnimPreview(0)) }
    var expr by remember { mutableStateOf(Expression.HAPPY) }
    var gesture by remember { mutableStateOf<Gesture?>(null) }
    var energy by remember { mutableStateOf(Energy.NORMAL) }
    var playing by remember { mutableStateOf("Idle") }
    fun playCombo() {
        val g = gesture ?: Gesture.RELAXED
        val x = if (AnimationLibrary.compatible(expr, g)) expr else Expression.IDLE
        cmd = AnimPreview(++seq, AnimationLibrary.get(x, g, energy))
    }
    // Face point editing (image characters only)
    var editing by remember { mutableStateOf(false) }
    var editRig by remember(previewLayers.id, previewLayers.rig) { mutableStateOf(previewLayers.rig) }
    val stageLayers = if (editing && editRig != null) previewLayers.copy(rig = editRig) else previewLayers
    var intensity by remember { mutableFloatStateOf(ui.animIntensity) }
    var speed by remember { mutableFloatStateOf(ui.animSpeed) }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF0E0606)).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Character Studio", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Done", color = UltronColors.Red, fontSize = 16.sp) }
        }

        // ---------- live preview ----------
        Box(Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, UltronColors.Red, RoundedCornerShape(16.dp))) {
            CharacterStage(
                stageLayers, CharacterState.IDLE, 0f, Modifier.fillMaxSize(),
                intensity = intensity, speed = speed, preview = cmd, onClip = { playing = it.label },
            )
        }
        Text("Playing: $playing", color = UltronColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        val isSelected = previewLayers.id == ui.selectedId
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            if (isSelected) {
                Text("✓ This is your ULTRON character", color = UltronColors.Red, fontSize = 14.sp)
            } else {
                Button(onClick = { onSelect(previewLayers.id) }, colors = ButtonDefaults.buttonColors(containerColor = UltronColors.Red)) {
                    Text("Use this character")
                }
            }
        }

        Header("Preview animations")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Idle", false) { gesture = null; cmd = AnimPreview(++seq) }
            Chip("Random reaction", false) { cmd = AnimPreview(++seq, random = true) }
        }
        Note("Expressions")
        ChipRow(Expression.entries.map { it.label }, expr.ordinal) { expr = Expression.entries[it]; playCombo() }
        Note("Gestures and body movements")
        ChipRow(Gesture.entries.map { it.label }, gesture?.ordinal ?: -1) { gesture = Gesture.entries[it]; playCombo() }
        Note("Energy")
        ChipRow(Energy.entries.map { it.label }, energy.ordinal) { energy = Energy.entries[it]; playCombo() }
        Note(
            "Library: ${AnimationLibrary.all.size} animations (20 expressions × 20 gestures × 3 energies, without the " +
                "combinations that look wrong). Pick an expression, then a gesture, to see that exact combination.",
        )

        Header("Animation settings")
        Text("Intensity: ${"%.1f".format(intensity)}×", color = Color.White, fontSize = 14.sp)
        Slider(
            value = intensity, onValueChange = { intensity = it }, valueRange = 0.5f..1.5f, steps = 9,
            onValueChangeFinished = { onIntensity(intensity) }, colors = sliderColors(),
        )
        Text("Speed: ${"%.1f".format(speed)}×", color = Color.White, fontSize = 14.sp)
        Slider(
            value = speed, onValueChange = { speed = it }, valueRange = 0.5f..1.5f, steps = 9,
            onValueChangeFinished = { onSpeed(speed) }, colors = sliderColors(),
        )
        Note("Saved on this phone. Used on the home screen too.")

        Header("Built-in characters")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VectorStyle.entries.forEach { v ->
                val id = "builtin_${v.name.lowercase()}"
                Card(v.title, previewing = previewLayers.id == id, selected = ui.selectedId == id, onClick = { editing = false; onPreview(id) }) {
                    VectorPreview(v, Modifier.fillMaxSize())
                }
            }
        }
        Note("Tap to preview. Then tap \"Use this character\".")

        Header("Your characters (private, on this phone only)")
        if (ui.privateCharacters.isEmpty()) Note("None yet. Add your anime character below.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ui.privateCharacters.forEach { card ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Card(
                        card.info.name, previewing = previewLayers.id == card.info.id, selected = ui.selectedId == card.info.id,
                        onClick = { editing = false; onPreview(card.info.id) },
                    ) { card.thumb?.let { Thumb(it) } }
                    TextButton(onClick = { confirmDelete = card }) { Text("Delete", color = UltronColors.TextDim, fontSize = 12.sp) }
                }
            }
        }
        Action(
            if (ui.privateCharacters.any { it.info.id == CharacterRepository.MINE }) "Replace my anime character"
            else "Add my anime character",
        ) { pick(Pick.MINE) }

        // ---------- face points ----------
        val rig = editRig
        if (previewLayers.base != null && rig != null) {
            Header("Face points (for animating your image)")
            Note(
                "ULTRON animates your ORIGINAL picture using these points: eyes blink, brows and mouth corners move, " +
                    "the head tilts and nods, shoulders and body move. Found by: ${rig.source}. If the eyes don't blink " +
                    "correctly, drag the points onto the right places.",
            )
            Action(if (editing) "Hide face points" else "Adjust face points") { editing = !editing }
            if (editing) {
                RigEditor(previewLayers.base, rig) { editRig = it }
                Text("Head size", color = Color.White, fontSize = 13.sp)
                Slider(value = rig.headR, onValueChange = { editRig = rig.withHeadSize(it) }, valueRange = 0.02f..0.2f, colors = sliderColors())
                Text("Left eye size", color = Color.White, fontSize = 13.sp)
                Slider(value = rig.eyeLSize, onValueChange = { editRig = rig.withEyeSize(true, it) }, valueRange = 0.3f..1.6f, colors = sliderColors())
                Text("Right eye size", color = Color.White, fontSize = 13.sp)
                Slider(value = rig.eyeRSize, onValueChange = { editRig = rig.withEyeSize(false, it) }, valueRange = 0.3f..1.6f, colors = sliderColors())
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { onSaveRig(previewLayers.id, rig); cmd = AnimPreview(++seq, AnimationLibrary.get(Expression.SURPRISED, Gesture.NODDING)) },
                        colors = ButtonDefaults.buttonColors(containerColor = UltronColors.Red)) { Text("Save points") }
                    TextButton(onClick = { onResetRig(previewLayers.id) }) { Text("Find again", color = UltronColors.TextDim) }
                }
                Note("Tip: tap \"Expressions → Sleepy\" or \"Surprised\" to check the eyes after moving the points.")
            }
        }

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

        Header("Default")
        Action("Restore default (ULTRON Core)") { editing = false; onRestoreDefault() }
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

/** The picture with draggable face points. */
@Composable
private fun RigEditor(img: ImageBitmap, rig: Rig, onChange: (Rig) -> Unit) {
    val current by rememberUpdatedState(rig)
    val change by rememberUpdatedState(onChange)
    var active by remember { mutableStateOf<Rig.Point?>(null) }
    val labelPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 30f } }
    val box = remember { floatArrayOf(0f, 0f, 1f, 1f) } // left, top, width, height of the shown picture (not state: set while drawing)
    Canvas(
        Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { pos ->
                        val (l, t, w, h) = box.toList()
                        active = Rig.Point.entries.minByOrNull {
                            val (x, y) = current.get(it)
                            (Offset(l + x * w, t + y * h) - pos).getDistance()
                        }?.takeIf {
                            val (x, y) = current.get(it)
                            (Offset(l + x * w, t + y * h) - pos).getDistance() < 70f
                        }
                    },
                    onDragEnd = { active = null },
                    onDragCancel = { active = null },
                    onDrag = drag@{ ch, _ ->
                        val p = active ?: return@drag
                        val (l, t, w, h) = box.toList()
                        change(current.with(p, (ch.position.x - l) / w, (ch.position.y - t) / h))
                    },
                )
            },
    ) {
        // Zoom on the upper part of the figure so the eyes are easy to place.
        val s = min(size.width / img.width, size.height / (img.height * 0.6f))
        val w = img.width * s
        val h = img.height * s
        val l = (size.width - w) / 2
        val headY = current.headY * h
        val t = (size.height * 0.35f - headY).coerceIn(size.height - h, 0f)
        box[0] = l; box[1] = t; box[2] = w; box[3] = h
        drawImage(img, dstOffset = IntOffset(l.toInt(), t.toInt()), dstSize = IntSize(w.toInt(), h.toInt()))
        drawCircle(Color.White.copy(alpha = 0.6f), current.headR * h, Offset(l + current.headX * w, t + current.headY * h), style = Stroke(2f))
        Rig.Point.entries.forEach { pt ->
            val (x, y) = current.get(pt)
            val c = Offset(l + x * w, t + y * h)
            val color = if (pt == active) Color.Yellow else Color(0xFF00E676)
            drawCircle(Color.Black.copy(alpha = 0.6f), 16f, c)
            drawCircle(color, 11f, c)
            drawIntoCanvas { it.nativeCanvas.drawText(pt.label, c.x + 18f, c.y - 10f, labelPaint) }
        }
    }
    Note("Drag each green dot: Head (centre), Eye (left), Eye (right), Mouth, Neck, Hips. The circle shows the head size.")
}

@Composable
private fun sliderColors() = SliderDefaults.colors(thumbColor = UltronColors.Red, activeTrackColor = UltronColors.Red)

@Composable
private fun ChipRow(labels: List<String>, selected: Int, onTap: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l -> Chip(l, i == selected) { onTap(i) } }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (selected) Color.White else UltronColors.Red, fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) UltronColors.Red else Color.Transparent)
            .border(1.dp, UltronColors.Red, RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun Card(title: String, previewing: Boolean, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(width = 110.dp, height = 150.dp).clip(RoundedCornerShape(16.dp))
                .border(if (previewing) 3.dp else 1.dp, if (previewing) UltronColors.Red else Color(0xFF552222), RoundedCornerShape(16.dp))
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
