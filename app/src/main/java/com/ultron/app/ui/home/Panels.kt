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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.ultron.app.core.UiState
import com.ultron.app.panels.PanelRules
import kotlinx.coroutines.delay
import com.ultron.app.core.PanelId
import com.ultron.app.ui.theme.UltronColors

/** Short lines shown on each panel card. Everything here is real data or an honest "needs access" note. */
fun panelLines(id: PanelId, ui: UiState, now: Long): List<String> {
    val d = ui.device
    return when (id) {
        PanelId.APPS -> when {
            ui.recentApps.isNotEmpty() -> ui.recentApps.take(3).map { "• ${it.first}" } + "${d.installedApps} apps installed"
            ui.usageAccess -> listOf("No apps used in the last 24 h", "${d.installedApps} apps installed")
            else -> listOf("${d.installedApps} apps installed", "Recent apps: tap to allow Usage access")
        }
        PanelId.TASKS -> if (ui.chainRunning && ui.plan.isNotEmpty()) ui.plan.take(4) else {
            val act = PanelRules.active(ui.tasks, now)
            val lines = act.take(3).map { PanelRules.taskLine(it, now) }.toMutableList()
            ui.nextAlarm?.let { lines += "Next alarm: $it" }
            lines.ifEmpty { listOf("No tasks yet", "Say \"set a timer for 5 minutes\"") }
        }
        PanelId.NOTIFICATIONS -> when {
            !ui.notifAccess -> listOf("Not connected", "Tap to allow notification access")
            ui.notifs.isEmpty() -> listOf("No notifications")
            else -> listOf("${ui.notifs.size} notification${if (ui.notifs.size == 1) "" else "s"}") + ui.notifs.take(2).map { "${it.app}: ${it.title}" }
        }
        PanelId.PROGRESS -> if (ui.chainRunning && ui.plan.isNotEmpty()) ui.plan.take(4) else listOfNotNull(
            ui.progress?.let { "⏳ $it" } ?: ui.lastAction?.let { (if (it.success) "✓ " else "✗ ") + it.message.take(40) },
            if (d.batteryPercent >= 0) "Battery ${d.batteryPercent}%${if (d.charging) " ⚡" else ""}" else "Battery: unknown",
            if (ui.wakeDownload >= 0) "Wake model ${ui.wakeDownload}%" else null,
            d.time,
        )
    }
}

/** Longer explanation shown when a panel is opened. */
private fun panelDetail(id: PanelId, ui: UiState): String = when (id) {
    PanelId.APPS -> if (ui.usageAccess) "Apps you used in the last 24 hours (from Android's usage stats, read on this phone only). Tap one to open it."
        else "Android doesn't let apps see which other apps you used unless you allow \"Usage access\" for ULTRON. It's read on this phone only."
    PanelId.TASKS -> "Alarms, timers and calendar events ULTRON started for you, plus your phone's real next alarm. ✓ = ULTRON checked it."
    PanelId.NOTIFICATIONS -> if (ui.notifAccess) "Kept in memory only, never saved or sent anywhere. Banking/payment apps and codes (OTPs) are always hidden. Tap one to open its app."
        else "Allow \"Notification access\" for ULTRON. On Android 13+ apps installed from an APK may first need: App info → ⋮ (top right) → \"Allow restricted settings\". OTPs and banking alerts are always hidden."
    PanelId.PROGRESS -> "What ULTRON is doing right now, the last action's honest result, battery and time."
}

/** Full list shown in the panel detail: (text, package to open or null). */
private fun panelItems(id: PanelId, ui: UiState, now: Long): List<Pair<String, String?>> = when (id) {
    PanelId.APPS -> ui.recentApps.map { it.first to it.second }
    PanelId.TASKS -> listOfNotNull(ui.plan.takeIf { it.isNotEmpty() }?.let { ((if (ui.chainRunning) "Running plan:\n" else "Last plan:\n") + it.joinToString("\n")) to null }) +
        PanelRules.active(ui.tasks, now).map { PanelRules.taskLine(it, now) to null } + listOfNotNull(ui.nextAlarm?.let { "Next alarm on this phone: $it" to null })
    PanelId.NOTIFICATIONS -> ui.notifs.take(15).map { "${it.app} · ${it.title}\n${it.text}" to (if (it.text == PanelRules.HIDDEN) null else it.pkg) }
    PanelId.PROGRESS -> panelLines(id, ui, now).map { it to null } + listOfNotNull(
        ui.lastAction?.let { (if (it.verified) "Last action (checked): " else "Last action (not checkable): ") + it.message to null },
        ui.plan.takeIf { it.isNotEmpty() && !ui.chainRunning }?.let { ("Last plan:\n" + it.joinToString("\n")) to null },
        "Wake word: ${ui.wakeStatus}" to null,
        (if (ui.cloudAi) "Cloud AI: ON" else "Cloud AI: OFF") to null,
        "ULTRON ${BuildConfig.VERSION_NAME}" to null,
    )
}

/** Ticks once a second while visible, so timers count down. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    return now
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
fun PanelDetail(
    id: PanelId,
    ui: UiState,
    onOpenApp: (String) -> Unit,
    onAllowNotifications: () -> Unit,
    onAllowUsage: () -> Unit,
    onAppInfo: () -> Unit,
    onClose: () -> Unit,
) {
    val now = rememberNow()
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
                .heightIn(max = 560.dp)
                .clip(PanelShape)
                .background(Color(0xFF140808))
                .border(1.5.dp, UltronColors.Red, PanelShape)
                .clickable(enabled = false) {}
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text("${id.glyph}  ${id.title}", color = UltronColors.Red, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            val items = panelItems(id, ui, now)
            if (items.isEmpty()) panelLines(id, ui, now).forEach { Text(it, color = Color.White, fontSize = 15.sp); Spacer(Modifier.height(6.dp)) }
            items.forEach { (text, pkg) ->
                Text(
                    text, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF1E0C0C))
                        .clickable(enabled = pkg != null) { pkg?.let(onOpenApp) }.padding(10.dp),
                )
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(panelDetail(id, ui), color = UltronColors.TextDim, fontSize = 13.sp, lineHeight = 18.sp)
            if (id == PanelId.NOTIFICATIONS && !ui.notifAccess) {
                TextButton(onClick = onAllowNotifications) { Text("Allow notification access", color = UltronColors.Red) }
                TextButton(onClick = onAppInfo) { Text("Open App info (restricted settings)", color = UltronColors.Red) }
            }
            if (id == PanelId.APPS && !ui.usageAccess) TextButton(onClick = onAllowUsage) { Text("Allow usage access", color = UltronColors.Red) }
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) {
                Text("Close", color = UltronColors.Red)
            }
        }
    }
}
