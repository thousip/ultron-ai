package com.ultron.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.app.BuildConfig
import com.ultron.app.core.DeviceInfo
import com.ultron.app.core.PanelId
import com.ultron.app.ui.theme.UltronColors

/** Short lines shown on each panel card. Everything here is real data or an honest "not yet" note. */
fun panelLines(id: PanelId, d: DeviceInfo): List<String> = when (id) {
    PanelId.APPS -> listOf("${d.installedApps} apps installed", "Recent apps: needs Usage access (M7)")
    PanelId.TASKS -> listOf("No tasks yet", "Timers & reminders: M3")
    PanelId.NOTIFICATIONS -> listOf("Not connected", "You can allow access in M7")
    PanelId.PROGRESS -> listOf(
        if (d.batteryPercent >= 0) "Battery ${d.batteryPercent}%${if (d.charging) " ⚡" else ""}" else "Battery: unknown",
        d.time,
        "ULTRON ${BuildConfig.VERSION_NAME}",
    )
}

/** Longer explanation shown when a panel is opened. */
private fun panelDetail(id: PanelId): String = when (id) {
    PanelId.APPS -> "Android doesn't let apps see which other apps are running. In M7, after you allow " +
        "\"Usage access\", this panel will show your recently used apps."
    PanelId.TASKS -> "Timers, alarms and reminders you create with ULTRON will appear here from M3."
    PanelId.NOTIFICATIONS -> "In M7 you can allow ULTRON to read notifications. OTPs and banking alerts are always hidden."
    PanelId.PROGRESS -> "Live battery and time. ULTRON's actions and their progress will appear here from M3."
}

private val PanelShape = RoundedCornerShape(18.dp)

@Composable
fun PanelCard(id: PanelId, lines: List<String>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 150.dp)
            .shadow(14.dp, PanelShape, ambientColor = UltronColors.Red, spotColor = UltronColors.Red)
            .clip(PanelShape)
            .background(UltronColors.Panel)
            .border(1.5.dp, Brush.verticalGradient(listOf(UltronColors.Red, UltronColors.DeepRed)), PanelShape)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Text("${id.glyph}  ${id.title}", color = UltronColors.Red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        lines.forEach {
            Text(it, color = Color.White, fontSize = 11.sp, lineHeight = 14.sp)
            Spacer(Modifier.height(5.dp))
        }
    }
}

/** Full-size view of one panel. Tap outside or "Close" to dismiss. */
@Composable
fun PanelDetail(id: PanelId, device: DeviceInfo, onClose: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(28.dp)
                .fillMaxWidth()
                .clip(PanelShape)
                .background(Color(0xFF140808))
                .border(1.5.dp, UltronColors.Red, PanelShape)
                .clickable(enabled = false) {}
                .padding(20.dp),
        ) {
            Text("${id.glyph}  ${id.title}", color = UltronColors.Red, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            panelLines(id, device).forEach {
                Text(it, color = Color.White, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(panelDetail(id), color = UltronColors.TextDim, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) {
                Text("Close", color = UltronColors.Red)
            }
        }
    }
}
