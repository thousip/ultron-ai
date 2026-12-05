package com.ultron.app.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.ultron.app.actions.AgentPhase
import com.ultron.app.apps.AppLibraryRules
import com.ultron.app.apps.AppLibraryRules.App
import com.ultron.app.ui.theme.UltronColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Category glyphs drawn inside the little folder icons. */
private val GLYPH = mapOf(
    "All Apps" to "▦", "Favourites" to "★", "Recent" to "↺", "Social" to "☺", "Communication" to "✆", "Games" to "♟", "Banking" to "₹",
    "Shopping" to "🛍", "Entertainment" to "✦", "Music" to "♪", "Video" to "▶", "Productivity" to "✎", "Education" to "✚",
    "Travel" to "➤", "Food & Grocery" to "🍴", "Finance" to "%", "Tools" to "⚙", "Photography" to "◉", "AI" to "✺", "System" to "⌂",
)

/** A small red folder outline with the category glyph. */
@Composable
private fun FolderIcon(glyph: String, active: Boolean) {
    Box(Modifier.size(width = 30.dp, height = 24.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = if (active) UltronColors.Red else UltronColors.Red.copy(alpha = 0.7f)
            val tabW = size.width * 0.42f; val tabH = size.height * 0.2f
            drawRoundRect(c.copy(alpha = if (active) 0.35f else 0.15f), Offset(0f, tabH), Size(size.width, size.height - tabH), CornerRadius(5f))
            drawRoundRect(c, Offset(0f, 0f), Size(tabW, tabH * 2), CornerRadius(4f))
            drawRoundRect(c, Offset(0f, tabH), Size(size.width, size.height - tabH), CornerRadius(5f), style = Stroke(2.5f))
        }
        Text(glyph, color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** The horizontal, scrollable category bar on the home screen. Every chip opens the real app list for that category. */
@Composable
fun CategoryBar(chips: List<Pair<String, Int>>, selected: String?, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    LazyRow(
        modifier.fillMaxWidth().height(58.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
    ) {
        items(chips, key = { it.first }) { (name, count) ->
            val active = name == selected
            Row(
                Modifier.clip(RoundedCornerShape(14.dp)).background(UltronColors.Panel)
                    .border(1.dp, if (active) UltronColors.Red else UltronColors.DeepRed, RoundedCornerShape(14.dp))
                    .clickable { onOpen(name) }.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FolderIcon(GLYPH[name] ?: "▣", active)
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("$count", color = UltronColors.TextDim, fontSize = 10.sp)
                }
            }
        }
    }
}

/** What SONU is doing (listening, opening an app, recovering…), shown under the category bar. */
@Composable
fun PhaseChip(phase: AgentPhase, listening: Boolean, waitingPermission: Boolean, te: Boolean, modifier: Modifier = Modifier) {
    val p = when {
        waitingPermission -> AgentPhase.WAITING_PERMISSION
        listening -> AgentPhase.LISTENING
        else -> phase
    }
    if (p == AgentPhase.IDLE) return
    val color = when (p) { AgentPhase.FAILED -> Color(0xFFFF6B6B); AgentPhase.DONE -> Color(0xFF7CFF9B); AgentPhase.CANCELLED -> UltronColors.TextDim; else -> UltronColors.Red }
    Text(
        "● " + if (te) p.te else p.en, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/**
 * The app library: one category or folder at a time, search, recent apps, total count, a responsive grid.
 * Tap = open the app (checked launch). Long-press = favourite, move to a category, add to/remove from a folder.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppLibraryScreen(
    category: String,
    apps: List<App>,
    state: AppLibraryRules.State,
    onCategory: (String) -> Unit,
    onOpen: (String) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onMove: (String, String) -> Unit,
    onResetCategory: (String) -> Unit,
    onCreateFolder: (String) -> Boolean,
    onDeleteFolder: (String) -> Unit,
    onAddToFolder: (String, String) -> Unit,
    onRemoveFromFolder: (String, String) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<App?>(null) }
    var newFolder by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    val shown = if (query.isBlank()) AppLibraryRules.appsIn(category, apps, state) else AppLibraryRules.search(query, apps)
    val isFolder = category in state.folders

    Box(Modifier.fillMaxSize().background(UltronColors.Black.copy(alpha = 0.97f))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (query.isBlank()) category else "Search", color = UltronColors.Red, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("${shown.size} of ${apps.size} apps", color = UltronColors.TextDim, fontSize = 12.sp)
                TextButton(onClick = onClose) { Text("Close", color = UltronColors.Red) }
            }
            OutlinedTextField(
                query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search all ${apps.size} apps", color = UltronColors.TextDim) },
            )
            Spacer(Modifier.height(6.dp))
            CategoryBar(AppLibraryRules.bar(apps, state) + ("+ New folder" to 0), category, onOpen = { c ->
                if (c == "+ New folder") newFolder = "" else { query = ""; onCategory(c) }
            })
            if (isFolder) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your folder · long-press an app anywhere → \"Add to $category\"", color = UltronColors.TextDim, fontSize = 11.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { confirmDelete = category }) { Text("Delete folder", color = UltronColors.Red, fontSize = 12.sp) }
            }
            if (category == AppLibraryRules.ALL && query.isBlank() && state.recent.isNotEmpty()) {
                Text("Recently opened", color = UltronColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AppLibraryRules.appsIn(AppLibraryRules.RECENT, apps, state).take(8), key = { "r" + it.pkg }) { a -> AppCell(a, a.pkg in state.favourites, onOpen, { menuFor = a }, Modifier.width(72.dp)) }
                }
            }
            if (shown.isEmpty()) Text(
                when {
                    query.isNotBlank() -> "No installed app matches \"$query\"."
                    category == AppLibraryRules.FAVOURITES -> "No favourites yet. Long-press any app → Add to favourites."
                    category == AppLibraryRules.RECENT -> "Apps you open from here or by voice appear here."
                    isFolder -> "This folder is empty. Long-press any app → Add to \"$category\"."
                    else -> "No apps in this category."
                }, color = UltronColors.TextDim, fontSize = 14.sp, modifier = Modifier.padding(16.dp),
            )
            LazyVerticalGrid(
                GridCells.Adaptive(76.dp), Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(shown, key = { it.pkg }) { a -> AppCell(a, a.pkg in state.favourites, onOpen, { menuFor = a }) }
            }
        }

        menuFor?.let { a ->
            AppMenu(a, state, isFavourite = a.pkg in state.favourites,
                onFavourite = { onToggleFavourite(a.pkg); menuFor = null },
                onMove = { c -> onMove(a.pkg, c); menuFor = null },
                onReset = { onResetCategory(a.pkg); menuFor = null },
                onAddToFolder = { f -> onAddToFolder(f, a.pkg); menuFor = null },
                onRemoveFromFolder = { f -> onRemoveFromFolder(f, a.pkg); menuFor = null },
                onDismiss = { menuFor = null })
        }
        newFolder?.let { name ->
            Dialog("New folder", onDismiss = { newFolder = null }) {
                OutlinedTextField(name, { newFolder = it.take(24) }, singleLine = true, placeholder = { Text("e.g. Daily, Work, Kids") })
                Row {
                    TextButton(onClick = { newFolder = null }) { Text("Cancel", color = UltronColors.TextDim) }
                    TextButton(onClick = { if (onCreateFolder(name)) { onCategory(name.trim().replace(Regex("\\s+"), " ")); newFolder = null } }) { Text("Create", color = UltronColors.Red) }
                }
            }
        }
        confirmDelete?.let { f ->
            Dialog("Delete folder \"$f\"?", onDismiss = { confirmDelete = null }) {
                Text("Only the folder is removed. The apps stay installed.", color = UltronColors.TextDim, fontSize = 13.sp)
                Row {
                    TextButton(onClick = { confirmDelete = null }) { Text("Cancel", color = UltronColors.TextDim) }
                    TextButton(onClick = { onDeleteFolder(f); confirmDelete = null }) { Text("Delete", color = UltronColors.Red) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppCell(a: App, favourite: Boolean, onOpen: (String) -> Unit, onLong: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = { onOpen(a.pkg) }, onLongClick = onLong).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box { LibraryIcon(a.pkg); if (favourite) Text("★", color = UltronColors.Red, fontSize = 12.sp, modifier = Modifier.align(Alignment.TopEnd)) }
        Spacer(Modifier.height(4.dp))
        Text(a.label, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** App icons from Android, loaded off the main thread and cached for the session. */
private val ICONS = HashMap<String, ImageBitmap?>()

@Composable
private fun LibraryIcon(pkg: String) {
    val ctx = LocalContext.current
    val icon by produceState(ICONS[pkg], pkg) {
        if (!ICONS.containsKey(pkg)) value = withContext(Dispatchers.IO) {
            try { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() } catch (_: Exception) { null }
        }.also { synchronized(ICONS) { ICONS[pkg] = it } }
    }
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(UltronColors.Panel), contentAlignment = Alignment.Center) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(46.dp)) } ?: Text(pkg.substringAfterLast('.').take(1).uppercase(), color = Color.White)
    }
}

@Composable
private fun AppMenu(
    a: App, state: AppLibraryRules.State, isFavourite: Boolean, onFavourite: () -> Unit, onMove: (String) -> Unit, onReset: () -> Unit,
    onAddToFolder: (String) -> Unit, onRemoveFromFolder: (String) -> Unit, onDismiss: () -> Unit,
) {
    var moving by remember { mutableStateOf(false) }
    Dialog(a.label, onDismiss) {
        val cats = AppLibraryRules.categoriesOf(a, state)
        Text("Categories: ${cats.joinToString(", ")}" + if (a.pkg in state.moved) " (your choice)" else " (automatic)", color = UltronColors.TextDim, fontSize = 12.sp)
        MenuItem(if (isFavourite) "★ Remove from favourites" else "☆ Add to favourites", onFavourite)
        if (!moving) MenuItem("Change category…") { moving = true }
        else AppLibraryRules.CATEGORIES.filter { it !in setOf(AppLibraryRules.ALL, AppLibraryRules.FAVOURITES, AppLibraryRules.RECENT) }
            .forEach { c -> MenuItem("   → $c") { onMove(c) } }
        if (a.pkg in state.moved) MenuItem("Use automatic category", onReset)
        state.folders.keys.sorted().forEach { f ->
            if (a.pkg in state.folders[f].orEmpty()) MenuItem("Remove from \"$f\"") { onRemoveFromFolder(f) } else MenuItem("Add to \"$f\"") { onAddToFolder(f) }
        }
        if (state.folders.isEmpty()) Text("Make your own folders with \"+ New folder\" in the bar.", color = UltronColors.TextDim, fontSize = 12.sp)
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) {
    Text(text, color = Color.White, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 6.dp))
}

@Composable
private fun Dialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(28.dp).fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF140808))
                .border(1.5.dp, UltronColors.Red, RoundedCornerShape(18.dp)).clickable(enabled = false) {}
                .padding(18.dp).verticalScroll(rememberScrollState()),
        ) {
            Text(title, color = UltronColors.Red, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
