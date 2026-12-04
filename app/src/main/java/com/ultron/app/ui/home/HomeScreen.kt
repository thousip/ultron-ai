package com.ultron.app.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultron.app.core.CharacterState
import com.ultron.app.core.PanelId
import com.ultron.app.core.UltronViewModel
import com.ultron.app.ui.settings.SettingsScreen
import com.ultron.app.ui.theme.UltronColors
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(vm: UltronViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()

    // Back button: close whatever is open first.
    BackHandler(enabled = ui.settingsOpen || ui.expandedPanel != null || ui.state != CharacterState.IDLE) {
        when {
            ui.expandedPanel != null -> vm.expandPanel(null)
            ui.settingsOpen -> vm.openSettings(false)
            else -> vm.setState(CharacterState.IDLE)
        }
    }
    // Messages disappear after 4 seconds.
    LaunchedEffect(ui.message) {
        if (ui.message != null) {
            delay(4000)
            vm.showMessage(null)
        }
    }

    Box(Modifier.fillMaxSize().background(UltronColors.Black)) {
        CharacterStage(ui.layers, ui.state, Modifier.fillMaxSize())

        // Dark fades at top and bottom so text stays readable over the image.
        Box(
            Modifier.fillMaxWidth().height(150.dp).align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent))),
        )
        Box(
            Modifier.fillMaxWidth().height(230.dp).align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f)))),
        )

        TopBar(ui.state.label, Modifier.align(Alignment.TopCenter))

        // Left panels: Apps + Tasks. Right panels: Alerts + Status.
        AnimatedVisibility(
            visible = ui.panelsVisible,
            modifier = Modifier.align(Alignment.CenterStart),
            enter = fadeIn() + slideInHorizontally { -it },
            exit = fadeOut() + slideOutHorizontally { -it },
        ) {
            PanelColumn(listOf(PanelId.APPS, PanelId.TASKS), ui.device) { vm.expandPanel(it) }
        }
        AnimatedVisibility(
            visible = ui.panelsVisible,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = fadeIn() + slideInHorizontally { it },
            exit = fadeOut() + slideOutHorizontally { it },
        ) {
            PanelColumn(listOf(PanelId.NOTIFICATIONS, PanelId.PROGRESS), ui.device) { vm.expandPanel(it) }
        }

        if (ui.loaded && ui.layers.base == null) {
            Button(
                onClick = { vm.openSettings(true) },
                colors = ButtonDefaults.buttonColors(containerColor = UltronColors.Red),
                modifier = Modifier.align(Alignment.Center).padding(top = 260.dp),
            ) { Text("Choose your character", color = Color.White) }
        }

        BottomBar(
            panelsOpen = ui.panelsVisible,
            onPanels = { vm.togglePanels() },
            onMic = { vm.showMessage("Voice arrives in M2. To preview the animations: Settings → Preview states.") },
            onSettings = { vm.openSettings(true) },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        ui.message?.let { MessageBanner(it, Modifier.align(Alignment.TopCenter)) }
        ui.expandedPanel?.let { PanelDetail(it, ui.device) { vm.expandPanel(null) } }
        if (ui.settingsOpen) {
            SettingsScreen(
                layers = ui.layers,
                current = ui.state,
                onImport = { layer, uri -> vm.importLayer(layer, uri) },
                onRemove = { vm.removeLayer(it) },
                onPreviewState = { vm.setState(it); vm.openSettings(false) },
                onClose = { vm.openSettings(false) },
            )
        }
    }
}

@Composable
private fun PanelColumn(ids: List<PanelId>, device: com.ultron.app.core.DeviceInfo, onOpen: (PanelId) -> Unit) {
    Column(Modifier.width(118.dp).padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ids.forEach { id -> PanelCard(id, panelLines(id, device), onClick = { onOpen(id) }) }
    }
}

@Composable
private fun TopBar(stateLabel: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("ULTRON", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 6.sp)
        Spacer(Modifier.weight(1f))
        Chip(stateLabel, UltronColors.Red)
        Spacer(Modifier.width(8.dp))
        Chip("● On-device", Color(0xFF4CAF50))   // Cloud AI is off: nothing leaves the phone.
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

@Composable
private fun BottomBar(
    panelsOpen: Boolean, onPanels: () -> Unit, onMic: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 18.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(if (panelsOpen) "✕" else "☰", 52, onPanels)
        RoundButton("🎙", 76, onMic, glow = true)
        RoundButton("⚙", 52, onSettings)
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
