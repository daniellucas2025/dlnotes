package com.daniellucas.dlnotes.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Folder
import kotlin.math.hypot
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daniellucas.dlnotes.data.Folder
import com.daniellucas.dlnotes.data.ListLayout
import com.daniellucas.dlnotes.data.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private data class FolderDialogState(val editing: Folder? = null, val parentId: String? = null)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NoteListScreen(vm: NotesViewModel, onOpen: (String) -> Unit, onNew: () -> Unit, onNewMindMap: (String) -> Unit = {}, onTrash: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val notes by vm.notes.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val counts by vm.folderCounts.collectAsStateWithLifecycle()
    val tags by vm.allTags.collectAsStateWithLifecycle()
    val trash by vm.trash.collectAsStateWithLifecycle()
    val trashedFolders by vm.trashedFolders.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val folder by vm.folderFilter.collectAsStateWithLifecycle()
    val favOnly by vm.favoritesOnly.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var folderDialog by remember { mutableStateOf<FolderDialogState?>(null) }
    var folderColorTarget by remember { mutableStateOf<Folder?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<Folder?>(null) }
    var moveFolderTarget by remember { mutableStateOf<Folder?>(null) }
    var menuNote by remember { mutableStateOf<Note?>(null) }
    var moveNotesIds by remember { mutableStateOf<List<String>?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedNoteIds by remember { mutableStateOf(emptySet<String>()) }
    var showSearchBar by remember { mutableStateOf(false) }
    var listMoreMenu by remember { mutableStateOf(false) }
    var viewModeDialog by remember { mutableStateOf(false) }
    var sortOrderDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    var coverNoteTarget by remember { mutableStateOf<Note?>(null) }
    var newMindMapDialog by remember { mutableStateOf(false) }
    var newPlannerDialog by remember { mutableStateOf(false) }
    var showLimitedTestDialog by remember { mutableStateOf(false) }
    var showActivateLicenseDialog by remember { mutableStateOf(false) }
    var showWorkspaceMenu by remember { mutableStateOf(false) }
    var showNewWorkspaceDialog by remember { mutableStateOf(false) }
    var newWorkspaceInput by remember { mutableStateOf("") }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    fun closeDrawer() { scope.launch { drawerState.close() } }

    val dlNoteImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = vm.importDlNote(uri)
                if (imported != null) {
                    snackbarHostState.showSnackbar("Caderno '${imported.title}' importado com sucesso!")
                    onOpen(imported.id)
                } else {
                    snackbarHostState.showSnackbar("Erro ao importar pacote .dlnote")
                }
            }
        }
    }

    var pendingPdfUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var isImportingPdfs by remember { mutableStateOf(false) }
    var recentOnly by remember { mutableStateOf(false) }

    val displayedNotes = remember(notes, recentOnly) {
        val now = System.currentTimeMillis()
        val sevenDaysMs = 7L * 24L * 3600L * 1000L
        notes.filter { n ->
            !recentOnly || (now - n.updatedAt) <= sevenDaysMs
        }
    }

    val pdfImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.size == 1) {
            scope.launch {
                val (path, name) = withContext(Dispatchers.IO) { copyUriToAttachments(ctx, uris.first(), "pdf") }
                val id = vm.createPdfNote(path, name)
                closeDrawer()
                onOpen(id)
            }
        } else if (uris.size > 1) {
            pendingPdfUris = uris
        }
    }

    val title = when {
        favOnly -> "Favoritas"
        recentOnly -> "Recentes"
        folder == "__PASTAS_ROOT__" -> "Pastas"
        folder != null -> folders.firstOrNull { it.id == folder }?.name ?: "Pasta"
        else -> "Todas as notas"
    }

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val folderBounds = remember { mutableStateMapOf<String, Rect>() }
    var draggingFolder by remember { mutableStateOf<Folder?>(null) }
    var sidebarMenuFolder by remember { mutableStateOf<Folder?>(null) }
    var sidebarMenuAnchorInRoot by remember { mutableStateOf(Offset.Zero) }
    var sidebarMenuOpenedAtMs by remember { mutableStateOf(0L) }
    var dragStartInRoot by remember { mutableStateOf(Offset.Zero) }
    var dragPointerInRoot by remember { mutableStateOf(Offset.Zero) }
    var drawerBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    val hoveredTargetId = remember(draggingFolder, dragPointerInRoot, folderBounds.size) {
        val df = draggingFolder ?: return@remember null
        folderBounds.entries.firstOrNull { (id, rect) ->
            id != df.id && rect.contains(dragPointerInRoot)
        }?.key
    }

    @Composable
    fun FolderTree(parentId: String?, depth: Int) {
        val children = remember(folders, parentId) { folders.filter { it.parentId == parentId } }
        val dragSlopPx = with(density) { 40.dp.toPx() }
        children.forEach { f ->
            val hasKids = folders.any { it.parentId == f.id }
            val isExp = expanded[f.id] ?: true
            val fColor = FolderColors.getOrElse(f.color) { Color.Unspecified }
            val isDraggingThis = draggingFolder?.id == f.id
            val isMenuThis = sidebarMenuFolder?.id == f.id
            val isHovered = hoveredTargetId == f.id
            val isSelected = (folder == f.id && !favOnly) || isHovered || isMenuThis
            val itemShape = RoundedCornerShape(10.dp)

            DisposableEffect(f.id) {
                onDispose { folderBounds.remove(f.id) }
            }

            Box {
                Surface(
                    shape = itemShape,
                    color = when {
                        isHovered -> MaterialTheme.colorScheme.primaryContainer
                        isSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                        else -> Color.Transparent
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = (12 + depth * 18).dp, end = 12.dp, top = 2.dp, bottom = 2.dp)
                        .heightIn(min = 44.dp)
                        .alpha(if (isDraggingThis) 0.45f else 1f)
                        .clip(itemShape)
                        .onGloballyPositioned { folderBounds[f.id] = it.boundsInRoot() }
                        .pointerInput(f.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { localOffset ->
                                    val b = folderBounds[f.id]
                                    val startInRoot = (b?.topLeft ?: Offset.Zero) + localOffset
                                    dragStartInRoot = startInRoot
                                    dragPointerInRoot = startInRoot
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    // Abre o menu imediatamente ao segurar (sem precisar soltar o dedo!)
                                    sidebarMenuAnchorInRoot = Offset(
                                        x = (b?.left ?: startInRoot.x) + with(density) { 72.dp.toPx() },
                                        y = b?.center?.y ?: startInRoot.y
                                    )
                                    sidebarMenuOpenedAtMs = System.currentTimeMillis()
                                    sidebarMenuFolder = f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragPointerInRoot += dragAmount
                                    val movedDist = (dragPointerInRoot - dragStartInRoot).getDistance()
                                    // Só fecha o menu e inicia arraste se houver deslocamento real (>= 40dp), evitando micro-tremor do dedo
                                    if (movedDist >= dragSlopPx && draggingFolder == null) {
                                        sidebarMenuFolder = null
                                        draggingFolder = f
                                    }
                                },
                                onDragEnd = {
                                    val df = draggingFolder
                                    if (df != null) {
                                        val target = folderBounds.entries.firstOrNull { (id, rect) ->
                                            id != df.id && rect.contains(dragPointerInRoot)
                                        }?.key
                                        if (target != null) {
                                            val newParentId = if (target == "__ROOT__" || target == "__PASTAS_ROOT__") null else target
                                            vm.moveFolderToParent(df.id, newParentId)
                                            if (newParentId != null) expanded[newParentId] = true
                                        }
                                        draggingFolder = null
                                    }
                                },
                                onDragCancel = {
                                    draggingFolder = null
                                }
                            )
                        }
                        .clickable {
                            if (sidebarMenuFolder != null) {
                                if (System.currentTimeMillis() - sidebarMenuOpenedAtMs > 350L) {
                                    sidebarMenuFolder = null
                                }
                            } else {
                                vm.favoritesOnly.value = false
                                vm.folderFilter.value = f.id
                                closeDrawer()
                            }
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        if (hasKids) {
                            Icon(
                                if (isExp) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                "Expandir",
                                modifier = Modifier.size(18.dp).clickable { expanded[f.id] = !isExp },
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Spacer(Modifier.width(24.dp))
                        }
                        Icon(
                            if (isSelected) Icons.Default.Folder else Icons.Outlined.Folder,
                            null,
                            tint = if (fColor != Color.Unspecified) fColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            f.name,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        val c = counts[f.id] ?: 0
                        Text(
                            "$c",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
            if (hasKids && isExp) FolderTree(f.id, depth + 1)
        }
    }

    @Composable
    fun SidebarContent() {
        ModalDrawerSheet(Modifier.widthIn(max = 310.dp)) {
            Box(Modifier.fillMaxSize().onGloballyPositioned { drawerBoundsInRoot = it.boundsInRoot() }) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("DL Notes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            settings.lastSyncAt?.let { ts ->
                                Text("Sincronizado: ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ts))}",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        // Alternância rápida entre Modo Claro e Modo Escuro + Configurações
                        val isSysDark = androidx.compose.foundation.isSystemInDarkTheme()
                        val isDarkNow = when (settings.themeMode) {
                            "DARK" -> true
                            "LIGHT" -> false
                            else -> isSysDark
                        }
                        IconButton({
                            val nextTheme = if (isDarkNow) "LIGHT" else "DARK"
                            vm.updateSettings { it.copy(themeMode = nextTheme) }
                        }) {
                            Icon(
                                if (isDarkNow) Icons.Default.LightMode else Icons.Default.DarkMode,
                                if (isDarkNow) "Mudar para modo claro" else "Mudar para modo escuro"
                            )
                        }
                        IconButton({ closeDrawer(); onSettings() }) { Icon(Icons.Default.Settings, "Configurações") }
                    }
                    val nowMs = System.currentTimeMillis()
                    val recentCount = notes.count { (nowMs - it.updatedAt) <= 7L * 24L * 3600L * 1000L }
                    val favCount = notes.count { it.pinned }
                    NavigationDrawerItem(
                        label = { Text("Todas as notas") },
                        icon = { Icon(Icons.Default.Folder, null, tint = Color(0xFFEF4444)) },
                        badge = { Text("${notes.size}") },
                        selected = (folder == null && !favOnly && !recentOnly) || hoveredTargetId == "__ROOT__",
                        onClick = { recentOnly = false; vm.folderFilter.value = null; vm.favoritesOnly.value = false; vm.query.value = ""; closeDrawer() },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                            .onGloballyPositioned { folderBounds["__ROOT__"] = it.boundsInRoot() }
                    )
                    NavigationDrawerItem(
                        label = { Text("Recentes") },
                        icon = { Icon(Icons.Default.Folder, null, tint = Color(0xFF3B82F6)) },
                        badge = if (recentCount > 0) { { Text("$recentCount") } } else null,
                        selected = recentOnly && !favOnly && folder == null,
                        onClick = { recentOnly = true; vm.folderFilter.value = null; vm.favoritesOnly.value = false; closeDrawer() },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                    NavigationDrawerItem(
                        label = { Text("Favoritas") },
                        icon = { Icon(Icons.Default.Folder, null, tint = Color(0xFFFACC15)) },
                        badge = if (favCount > 0) { { Text("$favCount") } } else null,
                        selected = favOnly,
                        onClick = { recentOnly = false; vm.folderFilter.value = null; vm.favoritesOnly.value = true; closeDrawer() },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                    val syncPct by com.daniellucas.dlnotes.sync.DriveSync.syncProgress.collectAsStateWithLifecycle()
                    NavigationDrawerItem(
                        label = { Text("Google Cloud") },
                        icon = { Icon(Icons.Default.Cloud, null, tint = Color(0xFF0EA5E9)) },
                        badge = {
                            Text(
                                when {
                                    syncPct != null -> "${syncPct}%"
                                    settings.googleEmail != null -> "Sincronizado"
                                    else -> "Conectar"
                                },
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        selected = false,
                        onClick = {
                            if (settings.googleEmail != null) vm.syncNow() else { closeDrawer(); onSettings() }
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                val totalTrash = trash.size + trashedFolders.size
                NavigationDrawerItem(
                    label = { Text("Lixeira") },
                    icon = { Icon(Icons.Default.Delete, null) },
                    badge = if (totalTrash > 0) { { Text("$totalTrash") } } else null,
                    selected = false,
                    onClick = { closeDrawer(); onTrash() },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 16.dp))
                NavigationDrawerItem(
                    label = { Text("Planners & Modelos de Página") },
                    icon = { Icon(Icons.Default.AutoStories, null, tint = MaterialTheme.colorScheme.primary) },
                    selected = false,
                    onClick = { closeDrawer(); newPlannerDialog = true },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    label = { Text("Importar Caderno (.dlnote)") },
                    icon = { Icon(Icons.Default.FileOpen, null, tint = Color(0xFF10B981)) },
                    selected = false,
                    onClick = { closeDrawer(); dlNoteImportLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 16.dp))
                val totalPastasRoot = counts["__PASTAS_ROOT__"] ?: folders.count { it.parentId == null }
                val isPastasHovered = hoveredTargetId == "__PASTAS_ROOT__"
                val isPastasSelected = (folder == "__PASTAS_ROOT__" && !favOnly) || isPastasHovered
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isPastasHovered -> MaterialTheme.colorScheme.primaryContainer
                        isPastasSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                        else -> Color.Transparent
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .onGloballyPositioned { folderBounds["__PASTAS_ROOT__"] = it.boundsInRoot() }
                        .clickable {
                            vm.folderFilter.value = "__PASTAS_ROOT__"
                            vm.favoritesOnly.value = false
                            closeDrawer()
                        }
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (isPastasSelected) Icons.Default.Folder else Icons.Outlined.Folder,
                            null,
                            Modifier.size(20.dp),
                            tint = if (isPastasHovered) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (isPastasHovered) "Pastas (soltar na raiz)" else "Pastas",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isPastasSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isPastasHovered) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text("$totalPastasRoot", style = MaterialTheme.typography.labelMedium, color = if (isPastasHovered) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        IconButton({ folderDialog = FolderDialogState() }, Modifier.size(28.dp)) {
                            Icon(Icons.Default.CreateNewFolder, "Nova pasta", Modifier.size(18.dp))
                        }
                    }
                }
                if (folders.isEmpty()) {
                    Text("Nenhuma pasta", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
                } else {
                    FolderTree(parentId = null, depth = 0)
                }
                if (tags.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 16.dp))
                    Text("Marcadores (#tags)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                    tags.forEach { t ->
                        NavigationDrawerItem(
                            label = { Text("#$t") },
                            icon = { Icon(Icons.Default.Tag, null) },
                            selected = query.equals(t, ignoreCase = true),
                            onClick = { vm.folderFilter.value = null; vm.favoritesOnly.value = false; vm.query.value = t; closeDrawer() },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                        )
                    }
                }
            }
                sidebarMenuFolder?.let { mf ->
                    // Camada transparente para fechar ao tocar fora
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
                                if (System.currentTimeMillis() - sidebarMenuOpenedAtMs > 350L) {
                                    sidebarMenuFolder = null
                                }
                            }
                    )
                    val rel = sidebarMenuAnchorInRoot - drawerBoundsInRoot.topLeft
                    val menuWidthPx = with(density) { 215.dp.toPx() }
                    val menuHeightPx = with(density) { 205.dp.toPx() }
                    val maxX = (drawerBoundsInRoot.width - menuWidthPx - with(density) { 10.dp.toPx() }).coerceAtLeast(16f)
                    val maxY = (drawerBoundsInRoot.height - menuHeightPx - with(density) { 16.dp.toPx() }).coerceAtLeast(16f)
                    val posX = rel.x.coerceIn(with(density) { 24.dp.toPx() }, maxX)
                    val posY = (rel.y - with(density) { 24.dp.toPx() }).coerceIn(with(density) { 24.dp.toPx() }, maxY)

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 8.dp,
                        shadowElevation = 12.dp,
                        modifier = Modifier
                            .offset { IntOffset(posX.roundToInt(), posY.roundToInt()) }
                            .width(215.dp)
                    ) {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            Text(
                                "Criar subpasta",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        sidebarMenuFolder = null
                                        expanded[mf.id] = true
                                        folderDialog = FolderDialogState(parentId = mf.id)
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            )
                            Text(
                                "Renomear",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        sidebarMenuFolder = null
                                        folderDialog = FolderDialogState(editing = mf)
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            )
                            Text(
                                "Excluir",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        sidebarMenuFolder = null
                                        deleteFolderTarget = mf
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            )
                            Text(
                                "Alterar cor da pasta",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        sidebarMenuFolder = null
                                        folderColorTarget = mf
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
                draggingFolder?.let { df ->
                    val fc = FolderColors.getOrElse(df.color) { Color.Unspecified }
                    val rel = dragPointerInRoot - drawerBoundsInRoot.topLeft
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shadowElevation = 8.dp,
                        modifier = Modifier.offset { IntOffset((rel.x - 90f).roundToInt(), (rel.y - 40f).roundToInt()) }
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Folder, null, tint = if (fc != Color.Unspecified) fc else MaterialTheme.colorScheme.onPrimaryContainer)
                            Spacer(Modifier.width(8.dp))
                            Text(df.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun MainScaffold() {
        fun toggleSelect(id: String) {
            selectedNoteIds = if (id in selectedNoteIds) selectedNoteIds - id else selectedNoteIds + id
            if (selectedNoteIds.isEmpty()) selectionMode = false
        }
        // Em "Todas as notas" (folder == null), não mostra pastas (apenas todas as notas).
        // Em "Pastas" (folder == "__PASTAS_ROOT__"), mostra todas as pastas raiz (parentId == null).
        // Dentro de uma pasta (folder == id), mostra suas subpastas (parentId == folder).
        val childFolders = remember(folders, folder, favOnly, query) {
            if (favOnly || query.isNotBlank() || folder == null) emptyList()
            else {
                val targetParent = if (folder == "__PASTAS_ROOT__") null else folder
                folders.filter { it.parentId == targetParent }
            }
        }
        val subtitleText = remember(folder, childFolders.size, notes.size) {
            if (folder != null && (folder == "__PASTAS_ROOT__" || childFolders.isNotEmpty())) {
                val pLabel = if (childFolders.size == 1) "pasta" else "pastas"
                val nLabel = if (notes.size == 1) "nota" else "notas"
                "${childFolders.size} $pLabel, ${notes.size} $nLabel"
            } else {
                val nLabel = if (notes.size == 1) "nota" else "notas"
                "${notes.size} $nLabel"
            }
        }
        val topBarScroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        Scaffold(
            modifier = Modifier.nestedScroll(topBarScroll.nestedScrollConnection),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (selectionMode) {
                    TopAppBar(
                        navigationIcon = {
                            IconButton({ selectionMode = false; selectedNoteIds = emptySet() }) {
                                Icon(Icons.Default.Close, "Cancelar seleção")
                            }
                        },
                        title = { Text("${selectedNoteIds.size} selecionado(s)") },
                        actions = {
                            IconButton({
                                selectedNoteIds = if (selectedNoteIds.size == notes.size) emptySet() else notes.map { it.id }.toSet()
                            }) {
                                Icon(Icons.Default.SelectAll, "Selecionar tudo")
                            }
                        }
                    )
                } else {
                    LargeTopAppBar(
                        navigationIcon = {
                            IconButton({ scope.launch { drawerState.open() } }) { Icon(Icons.Default.Menu, "Pastas") }
                        },
                        title = {
                            val expandedFraction = 1f - topBarScroll.state.collapsedFraction
                            Column(
                                modifier = if (expandedFraction > 0.5f) Modifier.fillMaxWidth().padding(end = 40.dp) else Modifier,
                                horizontalAlignment = if (expandedFraction > 0.5f) Alignment.CenterHorizontally else Alignment.Start
                            ) {
                                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                if ((notes.isNotEmpty() || childFolders.isNotEmpty() || folder == "__PASTAS_ROOT__") && topBarScroll.state.collapsedFraction < 0.5f) {
                                    Text(
                                        subtitleText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        actions = {
                            // Seletor Rápido de Workspace / Perfil (único na barra de ações para evitar duplicação)
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                    modifier = Modifier.clickable { showWorkspaceMenu = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.AccountCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = settings.currentWorkspace,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Icon(
                                            Icons.Default.ArrowDropDown,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showWorkspaceMenu,
                                    onDismissRequest = { showWorkspaceMenu = false }
                                ) {
                                    val wsList = settings.availableWorkspaces.split(",")
                                        .map { it.trim() }
                                        .filter { it.isNotBlank() }
                                        .distinct()
                                    wsList.forEach { ws ->
                                        DropdownMenuItem(
                                            text = { Text(ws) },
                                            trailingIcon = {
                                                if (ws.equals(settings.currentWorkspace, ignoreCase = true)) {
                                                    Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                                                }
                                            },
                                            onClick = {
                                                showWorkspaceMenu = false
                                                vm.switchWorkspace(ws)
                                            }
                                        )
                                    }
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("+ Novo Perfil...") },
                                        leadingIcon = { Icon(Icons.Default.Add, null) },
                                        onClick = {
                                            showWorkspaceMenu = false
                                            showNewWorkspaceDialog = true
                                        }
                                    )
                                }
                            }
                            IconButton({ newPlannerDialog = true }) {
                                Icon(Icons.Default.AutoStories, "Novo planner ou folha")
                            }
                            IconButton({ newMindMapDialog = true }) {
                                Icon(Icons.Default.AccountTree, "Novo mapa mental")
                            }
                            IconButton({ pdfImportLauncher.launch(arrayOf("application/pdf")) }) {
                                Icon(Icons.Default.PictureAsPdf, "Importar PDF")
                            }
                            IconButton({
                                showSearchBar = !showSearchBar
                                if (!showSearchBar) vm.query.value = ""
                            }) {
                                Icon(Icons.Default.Search, "Pesquisar",
                                    tint = if (showSearchBar || query.isNotEmpty()) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                            }
                            Box {
                                IconButton({ listMoreMenu = true }) {
                                    Icon(Icons.Default.MoreVert, "Mais opções")
                                }
                                DropdownMenu(listMoreMenu, { listMoreMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Importar Caderno (.dlnote)") },
                                        leadingIcon = { Icon(Icons.Default.FileOpen, null) },
                                        onClick = {
                                            listMoreMenu = false
                                            dlNoteImportLauncher.launch(arrayOf("*/*"))
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Selecionar") },
                                        onClick = { listMoreMenu = false; selectionMode = true; selectedNoteIds = emptySet() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Ver") },
                                        onClick = { listMoreMenu = false; viewModeDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Ordenar") },
                                        onClick = { listMoreMenu = false; sortOrderDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Criar pasta") },
                                        onClick = {
                                            listMoreMenu = false
                                            folderDialog = FolderDialogState(parentId = folder?.takeIf { it != "__PASTAS_ROOT__" })
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Gerenciar pastas") },
                                        onClick = { listMoreMenu = false; scope.launch { drawerState.open() } }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Fixar favoritos na parte superior") },
                                        trailingIcon = {
                                            if (settings.pinFavoritesTop) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            listMoreMenu = false
                                            vm.updateSettings { it.copy(pinFavoritesTop = !it.pinFavoritesTop) }
                                        }
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.largeTopAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            scrolledContainerColor = MaterialTheme.colorScheme.background
                        ),
                        scrollBehavior = topBarScroll
                    )
                }
            },
            bottomBar = {
                if (selectionMode && selectedNoteIds.isNotEmpty()) {
                    Surface(tonalElevation = 6.dp) {
                        Row(
                            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { moveNotesIds = selectedNoteIds.toList() }) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.AutoMirrored.Filled.DriveFileMove, null)
                                    Text("Mover", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton(onClick = {
                                notes.filter { it.id in selectedNoteIds }.forEach { vm.togglePin(it) }
                                selectionMode = false; selectedNoteIds = emptySet()
                            }) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.PushPin, null)
                                    Text("Fixar", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton(onClick = {
                                notes.filter { it.id in selectedNoteIds }.forEach { vm.toggleLock(it) }
                                selectionMode = false; selectedNoteIds = emptySet()
                            }) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Lock, null)
                                    Text("Bloquear", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton(onClick = {
                                notes.filter { it.id in selectedNoteIds }.forEach { vm.moveToTrash(it) }
                                selectionMode = false; selectedNoteIds = emptySet()
                            }) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                                    Text("Excluir", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            },
            floatingActionButton = {
                if (!selectionMode) {
                    // Toque curto: nova nota; segurar o lápis: importar PDF (igual ao Samsung Notes)
                    Surface(
                        shape = FloatingActionButtonDefaults.shape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(FloatingActionButtonDefaults.shape)
                            .combinedClickable(
                                onClick = {
                                    if (com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx) && notes.size >= 3) {
                                        showLimitedTestDialog = true
                                    } else {
                                        onNew()
                                    }
                                },
                                onLongClick = { pdfImportLauncher.launch(arrayOf("application/pdf")) }
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Edit, "Nova nota (segure para importar PDF)")
                        }
                    }
                }
            }
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                // Breadcrumb em pílula estilo Samsung Notes (🏠 > Pasta Pai > Pasta Atual)
                if (folder != null && folder != "__PASTAS_ROOT__" && !favOnly) {
                    val pathList = remember(folders, folder) {
                        buildList {
                            var cur = folders.firstOrNull { it.id == folder }
                            var guard = 0
                            while (cur != null && guard++ < 8) {
                                add(cur)
                                cur = cur.parentId?.let { pid -> folders.firstOrNull { it.id == pid } }
                            }
                        }.reversed()
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.Home, "Pastas (Raiz)",
                                modifier = Modifier.size(18.dp).clickable { vm.folderFilter.value = "__PASTAS_ROOT__"; vm.favoritesOnly.value = false },
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            pathList.forEachIndexed { idx, pf ->
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                val isLast = idx == pathList.lastIndex
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clip(CircleShape).clickable { vm.folderFilter.value = pf.id }.padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    if (isLast) {
                                        Icon(Icons.Default.Folder, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface)
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        pf.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isLast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (showSearchBar || query.isNotEmpty()) {
                    OutlinedTextField(
                        value = query, onValueChange = { vm.query.value = it },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            IconButton({ vm.query.value = ""; showSearchBar = false }) { Icon(Icons.Default.Close, "Limpar") }
                        },
                        placeholder = { Text("Pesquisar notas ou #tags") },
                        singleLine = true,
                        shape = CircleShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    if (query.isNotBlank()) {
                        Text(
                            "Resultados (${displayedNotes.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    val allTags = remember(notes) {
                        notes.flatMap { it.tags.split(' ', ',').map(String::trim) }
                            .filter { it.startsWith("#") && it.length > 1 }
                            .distinct()
                            .sorted()
                    }
                    if (allTags.isNotEmpty()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            allTags.forEach { tag ->
                                val sel = query.equals(tag, ignoreCase = true)
                                FilterChip(
                                    selected = sel,
                                    onClick = { vm.query.value = if (sel) "" else tag },
                                    label = { Text(tag) },
                                    shape = CircleShape
                                )
                            }
                        }
                    }
                }

                var pendingUnlockNoteId by remember { mutableStateOf<String?>(null) }
                val unlockLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
                    if (res.resultCode == Activity.RESULT_OK) {
                        pendingUnlockNoteId?.let(onOpen)
                    }
                    pendingUnlockNoteId = null
                }
                fun openNoteSafely(n: Note) {
                    if (!n.isLocked) {
                        onOpen(n.id)
                        return
                    }
                    val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    @Suppress("DEPRECATION")
                    val intent = km?.takeIf { it.isDeviceSecure }?.createConfirmDeviceCredentialIntent("DL Notes", "Desbloquear nota protegida")
                    if (intent != null) {
                        pendingUnlockNoteId = n.id
                        unlockLauncher.launch(intent)
                    } else {
                        onOpen(n.id)
                    }
                }

                @Composable
                fun FoldersGridBlock() {
                    if (childFolders.isNotEmpty()) {
                        SamsungFoldersGridSection(
                            folders = childFolders,
                            counts = counts,
                            onOpenFolder = { sf -> vm.folderFilter.value = sf.id },
                            onCreateSubfolder = { sf -> folderDialog = FolderDialogState(parentId = sf.id) },
                            onRename = { sf -> folderDialog = FolderDialogState(editing = sf) },
                            onDelete = { sf -> deleteFolderTarget = sf },
                            onChangeColor = { sf -> folderColorTarget = sf }
                        )
                    }
                }

                if (displayedNotes.isEmpty() && childFolders.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(if (query.isBlank()) "Nenhuma nota aqui" else "Nada encontrado", style = MaterialTheme.typography.bodyLarge)
                    }
                } else if (settings.listLayout == ListLayout.GRID) LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(160.dp),
                    contentPadding = PaddingValues(12.dp),
                    verticalItemSpacing = 8.dp, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (childFolders.isNotEmpty()) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "__folders_grid__") {
                            FoldersGridBlock()
                        }
                    }
                    items(displayedNotes, key = { it.id }) { n ->
                        val isSel = n.id in selectedNoteIds
                        Box {
                            NoteCard(n, Modifier
                                .let { m -> if (isSel) m.border(2.5.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium) else m }
                                .dragAndDropSource(transferData = { DragAndDropTransferData(ClipData.newPlainText("dlnotes", "note:${n.id}")) })
                                .combinedClickable(
                                    onClick = { if (selectionMode) { selectedNoteIds = if (isSel) selectedNoteIds - n.id else selectedNoteIds + n.id } else openNoteSafely(n) },
                                    onLongClick = {
                                        if (!selectionMode) menuNote = n
                                        else selectedNoteIds = if (isSel) selectedNoteIds - n.id else selectedNoteIds + n.id
                                    }
                                ))
                            if (selectionMode) {
                                Icon(
                                    if (isSel) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    null,
                                    tint = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                )
                            }
                        }
                    }
                } else LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (childFolders.isNotEmpty()) {
                        item(key = "__folders_grid__") {
                            FoldersGridBlock()
                        }
                    }
                    items(displayedNotes, key = { it.id }) { n ->
                        val isSel = n.id in selectedNoteIds
                        Box {
                            NoteCard(n, Modifier
                                .let { m -> if (isSel) m.border(2.5.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium) else m }
                                .dragAndDropSource(transferData = { DragAndDropTransferData(ClipData.newPlainText("dlnotes", "note:${n.id}")) })
                                .combinedClickable(
                                    onClick = { if (selectionMode) { selectedNoteIds = if (isSel) selectedNoteIds - n.id else selectedNoteIds + n.id } else openNoteSafely(n) },
                                    onLongClick = {
                                        if (!selectionMode) menuNote = n
                                        else selectedNoteIds = if (isSel) selectedNoteIds - n.id else selectedNoteIds + n.id
                                    }
                                ),
                                simple = settings.listLayout == ListLayout.SIMPLE)
                            if (selectionMode) {
                                Icon(
                                    if (isSel) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    null,
                                    tint = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Sidebar retrátil tanto no celular quanto no tablet
    ModalNavigationDrawer(drawerState = drawerState, gesturesEnabled = draggingFolder == null, drawerContent = { SidebarContent() }) { MainScaffold() }

    menuNote?.let { n ->
        ModalBottomSheet(onDismissRequest = { menuNote = null }) {
            ListItem({ Text(if (n.pinned) "Desafixar" else "Fixar no topo") }, leadingContent = { Icon(Icons.Default.PushPin, null) },
                modifier = Modifier.clickable { vm.togglePin(n); menuNote = null })
            ListItem({ Text(if (n.isLocked) "Desbloquear nota" else "Bloquear nota") }, leadingContent = { Icon(if (n.isLocked) Icons.Default.LockOpen else Icons.Default.Lock, null) },
                modifier = Modifier.clickable { vm.toggleLock(n); menuNote = null })
            ListItem({ Text("Capa da nota") }, leadingContent = { Icon(Icons.AutoMirrored.Filled.MenuBook, null) },
                modifier = Modifier.clickable { coverNoteTarget = n; menuNote = null })
            ListItem({ Text("Mover para pasta") }, leadingContent = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null) },
                modifier = Modifier.clickable { moveNotesIds = listOf(n.id); menuNote = null })
            ListItem({ Text("Selecionar vários") }, leadingContent = { Icon(Icons.Default.Checklist, null) },
                modifier = Modifier.clickable { selectionMode = true; selectedNoteIds = setOf(n.id); menuNote = null })
            ListItem({ Text("Mover para a lixeira") }, leadingContent = { Icon(Icons.Default.Delete, null) },
                modifier = Modifier.clickable { vm.moveToTrash(n); menuNote = null })
            Spacer(Modifier.height(24.dp))
        }
    }

    coverNoteTarget?.let { n ->
        CoverPickerDialog(
            selected = n.cover,
            coverImage = n.coverImage,
            onPick = { c, img -> vm.setCover(n, c, img); coverNoteTarget = null },
            onDismiss = { coverNoteTarget = null }
        )
    }

    if (newMindMapDialog) {
        AlertDialog(
            onDismissRequest = { newMindMapDialog = false },
            title = { Text("Novo Mapa Mental") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    com.daniellucas.dlnotes.mindmap.MindMapTemplates.all.forEach { tpl ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth().clickable {
                                newMindMapDialog = false
                                if (com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx) && notes.size >= 3) {
                                    showLimitedTestDialog = true
                                } else {
                                    onNewMindMap(tpl.id)
                                }
                            }
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(tpl.title, fontWeight = FontWeight.SemiBold)
                                Text(tpl.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ newMindMapDialog = false }) { Text("Cancelar") } }
        )
    }

    if (newPlannerDialog) {
        TemplatesPickerDialog(
            selected = settings.paper,
            currentSpec = settings.defaultPaperSpec.ifBlank { settings.paper.name },
            onPick = { pickedSpec ->
                newPlannerDialog = false
                if (com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx) && notes.size >= 3) {
                    showLimitedTestDialog = true
                } else {
                    scope.launch {
                        val newId = vm.createNoteFromPlannerSpec(pickedSpec)
                        onOpen(newId)
                    }
                }
            },
            onDismiss = { newPlannerDialog = false }
        )
    }

    if (showLimitedTestDialog) {
        AlertDialog(
            onDismissRequest = { showLimitedTestDialog = false },
            title = { Text("Versão de Testes") },
            text = { Text("Na versão de testes você pode criar até 3 cadernos, além de ter parte dos planners, adesivos e exportação com marca d'água. Desbloqueie com seu e-mail e código individual.") },
            confirmButton = {
                Button(onClick = {
                    showLimitedTestDialog = false
                    showActivateLicenseDialog = true
                }) { Text("Ativar com Código") }
            },
            dismissButton = {
                TextButton(onClick = { showLimitedTestDialog = false }) { Text("Fechar") }
            }
        )
    }

    if (showActivateLicenseDialog) {
        com.daniellucas.dlnotes.sync.ActivateLicenseDialog(
            initialEmail = settings.googleEmail ?: "",
            onActivated = {
                showActivateLicenseDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar("Licença ativada! Todos os recursos foram liberados.")
                }
            },
            onDismiss = { showActivateLicenseDialog = false }
        )
    }

    if (showNewWorkspaceDialog) {
        AlertDialog(
            onDismissRequest = { showNewWorkspaceDialog = false },
            title = { Text("Novo Perfil / Espaço de Trabalho") },
            text = {
                OutlinedTextField(
                    value = newWorkspaceInput,
                    onValueChange = { newWorkspaceInput = it },
                    label = { Text("Nome (ex: Estudos, Medicina, Trabalho)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newWorkspaceInput.isNotBlank()) {
                        vm.addWorkspace(newWorkspaceInput)
                        newWorkspaceInput = ""
                        showNewWorkspaceDialog = false
                    }
                }) { Text("Criar") }
            },
            dismissButton = {
                TextButton(onClick = { showNewWorkspaceDialog = false }) { Text("Cancelar") }
            }
        )
    }

    moveFolderTarget?.let { f ->
        AlertDialog(
            onDismissRequest = { moveFolderTarget = null },
            title = { Text("Mover pasta \"${f.name}\" para:") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ListItem({ Text("Raiz (nível principal)") }, leadingContent = { Icon(Icons.Default.FolderOpen, null) },
                        modifier = Modifier.clickable { vm.moveFolderToParent(f.id, null); moveFolderTarget = null })
                    folders.filter { it.id != f.id }.forEach { dest ->
                        val fc = FolderColors.getOrElse(dest.color) { Color.Unspecified }
                        ListItem({ Text(dest.name) }, leadingContent = { Icon(Icons.Default.Folder, null, tint = if (fc != Color.Unspecified) fc else LocalContentColor.current) },
                            modifier = Modifier.clickable { vm.moveFolderToParent(f.id, dest.id); moveFolderTarget = null })
                    }
                }
            },
            confirmButton = { TextButton({ moveFolderTarget = null }) { Text("Fechar") } }
        )
    }

    moveNotesIds?.let { targetIds ->
        MoveToFolderSheet(
            folders = folders,
            counts = counts,
            currentFolderId = if (targetIds.size == 1) notes.firstOrNull { it.id == targetIds.first() }?.folderId else null,
            itemCount = targetIds.size,
            onMove = { destId, destName ->
                vm.moveNotesToFolder(targetIds, destId)
                moveNotesIds = null
                selectionMode = false
                selectedNoteIds = emptySet()
                scope.launch { snackbarHostState.showSnackbar("Movido para $destName") }
            },
            onCreateAndMove = { newName, color, parentId ->
                vm.createFolderAndMove(newName, color, parentId, targetIds)
                moveNotesIds = null
                selectionMode = false
                selectedNoteIds = emptySet()
                scope.launch { snackbarHostState.showSnackbar("Movido para \"$newName\"") }
            },
            onDismiss = { moveNotesIds = null }
        )
    }

    folderDialog?.let { st ->
        var name by remember { mutableStateOf(st.editing?.name ?: "") }
        var color by remember { mutableIntStateOf(st.editing?.color ?: 0) }
        val parentName = (st.editing?.parentId ?: st.parentId)?.let { pid -> folders.firstOrNull { it.id == pid }?.name }
        AlertDialog(
            onDismissRequest = { folderDialog = null },
            title = {
                Text(when {
                    st.editing != null -> "Editar pasta"
                    parentName != null -> "Nova subpasta em \"$parentName\""
                    else -> "Nova pasta"
                })
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Nome da pasta") })
                    Text("Cor da pasta", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FolderColors.forEachIndexed { i, c ->
                            val bg = if (c == Color.Unspecified) MaterialTheme.colorScheme.surfaceVariant else c
                            Box(Modifier.size(26.dp).clip(CircleShape).background(bg)
                                .border(if (color == i) 2.5.dp else 1.dp,
                                    if (color == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { color = i }) {
                                if (color == i) Icon(Icons.Default.Check, null, Modifier.padding(4.dp),
                                    tint = if (c == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else Color.White)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({
                    if (name.isNotBlank()) {
                        if (st.editing != null) vm.updateFolder(st.editing.copy(name = name, color = color))
                        else vm.addFolder(name, color, st.parentId)
                    }
                    folderDialog = null
                }) { Text(if (st.editing != null) "Salvar" else "Criar") }
            },
            dismissButton = { TextButton({ folderDialog = null }) { Text("Cancelar") } }
        )
    }

    deleteFolderTarget?.let { f ->
        AlertDialog(onDismissRequest = { deleteFolderTarget = null },
            title = { Text("Mover pasta \"${f.name}\" para a lixeira?") },
            text = { Text("A pasta e suas notas irão para a lixeira e poderão ser restauradas antes do prazo configurado. Subpastas subirão um nível.") },
            confirmButton = { TextButton({ vm.deleteFolder(f); deleteFolderTarget = null }) { Text("Mover") } },
            dismissButton = { TextButton({ deleteFolderTarget = null }) { Text("Cancelar") } })
    }

    if (viewModeDialog) {
        AlertDialog(
            onDismissRequest = { viewModeDialog = false },
            title = { Text("Ver") },
            text = {
                Column {
                    ListLayout.entries.forEach { layout ->
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                .clickable { vm.updateSettings { it.copy(listLayout = layout) }; viewModeDialog = false }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = settings.listLayout == layout, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(layout.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ viewModeDialog = false }) { Text("Fechar") } }
        )
    }

    if (sortOrderDialog) {
        AlertDialog(
            onDismissRequest = { sortOrderDialog = false },
            title = { Text("Ordenar") },
            text = {
                Column {
                    com.daniellucas.dlnotes.data.SortOrder.entries.forEach { order ->
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                .clickable { vm.updateSettings { it.copy(sortOrder = order) }; sortOrderDialog = false }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = settings.sortOrder == order, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(order.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ sortOrderDialog = false }) { Text("Fechar") } }
        )
    }

    folderColorTarget?.let { f ->
        AlertDialog(
            onDismissRequest = { folderColorTarget = null },
            title = { Text("Alterar cor da pasta") },
            text = {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FolderColors.forEachIndexed { i, c ->
                        val bg = if (c == Color.Unspecified) MaterialTheme.colorScheme.surfaceVariant else c
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(bg)
                                .border(if (f.color == i) 2.5.dp else 1.dp,
                                    if (f.color == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable {
                                    vm.updateFolder(f.copy(color = i))
                                    folderColorTarget = null
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (f.color == i) {
                                Icon(Icons.Default.Check, null, Modifier.size(18.dp),
                                    tint = if (c == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else Color.White)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ folderColorTarget = null }) { Text("Cancelar") } }
        )
    }

    if (pendingPdfUris.size > 1) {
        val count = pendingPdfUris.size
        AlertDialog(
            onDismissRequest = { if (!isImportingPdfs) pendingPdfUris = emptyList() },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    "Importar $count arquivos PDF",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Como deseja importar os arquivos PDF selecionados?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isImportingPdfs) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text("Importando PDFs…", style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        // Opções exatamente na ordem solicitada (estilo Samsung Notes):
                        // 1. "Cancelar"
                        // 2. "Unir Notas"
                        // 3. "Criar Notas separadas"
                        Column(
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { pendingPdfUris = emptyList() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Text("Cancelar", fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = {
                                    val toImport = pendingPdfUris
                                    isImportingPdfs = true
                                    scope.launch {
                                        val copied = withContext(Dispatchers.IO) {
                                            toImport.map { u -> copyUriToAttachments(ctx, u, "pdf") }
                                        }
                                        val mergedId = vm.createMergedPdfNote(copied)
                                        isImportingPdfs = false
                                        pendingPdfUris = emptyList()
                                        closeDrawer()
                                        onOpen(mergedId)
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Text("Unir Notas", fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = {
                                    val toImport = pendingPdfUris
                                    isImportingPdfs = true
                                    scope.launch {
                                        val copied = withContext(Dispatchers.IO) {
                                            toImport.map { u -> copyUriToAttachments(ctx, u, "pdf") }
                                        }
                                        val created = vm.createSeparatePdfNotes(copied)
                                        isImportingPdfs = false
                                        pendingPdfUris = emptyList()
                                        closeDrawer()
                                        snackbarHostState.showSnackbar("${created.size} notas PDF criadas separadamente")
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Text("Criar Notas separadas", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SamsungFoldersGridSection(
    folders: List<Folder>,
    counts: Map<String, Int>,
    onOpenFolder: (Folder) -> Unit,
    onCreateSubfolder: (Folder) -> Unit,
    onRename: (Folder) -> Unit,
    onDelete: (Folder) -> Unit,
    onChangeColor: (Folder) -> Unit,
) {
    val rows = remember(folders) { folders.chunked(4) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        rows.forEach { rowFolders ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (i in 0 until 4) {
                    val sf = rowFolders.getOrNull(i)
                    if (sf != null) {
                        SamsungFolderCard(
                            folder = sf,
                            count = counts[sf.id] ?: 0,
                            onClick = { onOpenFolder(sf) },
                            onCreateSubfolder = { onCreateSubfolder(sf) },
                            onRename = { onRename(sf) },
                            onDelete = { onDelete(sf) },
                            onChangeColor = { onChangeColor(sf) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SamsungFolderCard(
    folder: Folder,
    count: Int,
    onClick: () -> Unit,
    onCreateSubfolder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onChangeColor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    val rawColor = FolderColors.getOrElse(folder.color) { Color.Unspecified }
    val flapColor = if (rawColor != Color.Unspecified) rawColor else Color(0xFF8E9196)
    val pocketTopColor = if (rawColor != Color.Unspecified) {
        Color(
            red = (0.34f * 0.72f + rawColor.red * 0.28f).coerceIn(0f, 1f),
            green = (0.35f * 0.72f + rawColor.green * 0.28f).coerceIn(0f, 1f),
            blue = (0.37f * 0.72f + rawColor.blue * 0.28f).coerceIn(0f, 1f),
            alpha = 1f
        )
    } else {
        Color(0xFF5A5C60)
    }
    val pocketBottomColor = if (rawColor != Color.Unspecified) {
        Color(
            red = (0.24f * 0.58f + rawColor.red * 0.42f).coerceIn(0f, 1f),
            green = (0.24f * 0.58f + rawColor.green * 0.42f).coerceIn(0f, 1f),
            blue = (0.26f * 0.58f + rawColor.blue * 0.42f).coerceIn(0f, 1f),
            alpha = 1f
        )
    } else {
        Color(0xFF47494D)
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.92f)
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    }
                )
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // Parte traseira superior colorida da pasta
                drawRoundRect(
                    color = flapColor,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx(), 14.dp.toPx())
                )
                // Folha de trás (levemente deslocada à direita)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.82f),
                    topLeft = Offset(w * 0.24f, h * 0.11f),
                    size = androidx.compose.ui.geometry.Size(w * 0.54f, h * 0.28f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                // Folha da frente (branca nítida saindo de dentro da pasta)
                drawRoundRect(
                    color = Color(0xFFFAFAFA),
                    topLeft = Offset(w * 0.18f, h * 0.14f),
                    size = androidx.compose.ui.geometry.Size(w * 0.55f, h * 0.28f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                // Bolso frontal com recorte diagonal estilo Samsung Notes (Imagem 2)
                val pocketPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, h * 0.22f)
                    lineTo(w * 0.40f, h * 0.22f)
                    lineTo(w * 0.53f, h * 0.33f)
                    lineTo(w, h * 0.33f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(
                    path = pocketPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(pocketTopColor, pocketBottomColor),
                        startY = h * 0.22f,
                        endY = h
                    )
                )
            }
            // Contador no canto superior esquerdo do bolso frontal
            Text(
                text = "$count",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 8.dp, top = 22.dp)
            )
            // Nome da pasta na parte inferior do bolso frontal (até 2 linhas)
            Text(
                text = folder.name,
                color = Color.White,
                fontSize = 11.5.sp,
                lineHeight = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 8.dp, vertical = 7.dp)
            )
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            shape = RoundedCornerShape(18.dp)
        ) {
            DropdownMenuItem(
                text = { Text("Criar subpasta") },
                onClick = { menuOpen = false; onCreateSubfolder() }
            )
            DropdownMenuItem(
                text = { Text("Renomear") },
                onClick = { menuOpen = false; onRename() }
            )
            DropdownMenuItem(
                text = { Text("Excluir") },
                onClick = { menuOpen = false; onDelete() }
            )
            DropdownMenuItem(
                text = { Text("Alterar cor da pasta") },
                onClick = { menuOpen = false; onChangeColor() }
            )
        }
    }
}

private data class CoverTriPalette(val name: String, val base: Color, val accent1: Color, val accent2: Color)

private val CoverTriPalettes = listOf(
    CoverTriPalette("Safira", Color(0xFF94A3B8), Color(0xFF1E3A8A), Color(0xFF334155)),
    CoverTriPalette("Sálvia", Color(0xFFA8A29E), Color(0xFF5F7A6E), Color(0xFF2F3E38)),
    CoverTriPalette("Terracota", Color(0xFF9CA3AF), Color(0xFFC25E4C), Color(0xFF3B2F4A)),
    CoverTriPalette("Menta", Color(0xFFD6D3D1), Color(0xFF5B8C85), Color(0xFF2C3E50)),
    CoverTriPalette("Grafite", Color(0xFF9CA3AF), Color(0xFF4B5563), Color(0xFF1F2937)),
    CoverTriPalette("Oceano", Color(0xFF94A3B8), Color(0xFF0E7490), Color(0xFF164E63)),
    CoverTriPalette("Lavanda", Color(0xFFC4B5FD), Color(0xFF6D28D9), Color(0xFF311042)),
    CoverTriPalette("Dourado", Color(0xFFE7E5E4), Color(0xFFD97706), Color(0xFF451A03)),
    CoverTriPalette("Quartzo", Color(0xFFFBCFE8), Color(0xFFBE185D), Color(0xFF4C0519)),
    CoverTriPalette("Esmeralda", Color(0xFFA7F3D0), Color(0xFF047857), Color(0xFF064E3B)),
)

private val CoverStickers = listOf(
    "", "📝", "💼", "🏛️", "📖", "🛒", "📅", "✈️", "🗓️", "🏋️", "💰", "⚖️"
)

private data class CoverTemplateSpec(val paletteIdx: Int, val tabIdx: Int, val layoutIdx: Int, val stickerIdx: Int)

private fun parseCoverTemplate(spec: String): CoverTemplateSpec? {
    if (!spec.startsWith("tpl:")) return null
    val parts = spec.removePrefix("tpl:").split(",")
    if (parts.size < 4) return null
    return runCatching {
        CoverTemplateSpec(
            paletteIdx = parts[0].toInt().coerceIn(0, CoverTriPalettes.lastIndex),
            tabIdx = parts[1].toInt().coerceIn(0, 2),
            layoutIdx = parts[2].toInt().coerceIn(0, 7),
            stickerIdx = parts[3].toInt().coerceIn(0, CoverStickers.lastIndex),
        )
    }.getOrNull()
}

private fun parseCustomCover(spec: String): Triple<Color, Color, Color>? {
    if (!spec.startsWith("custom:")) return null
    val parts = spec.removePrefix("custom:").split(",")
    if (parts.size < 3) return null
    return runCatching {
        Triple(Color(parts[0].toInt()), Color(parts[1].toInt()), Color(parts[2].toInt()))
    }.getOrNull()
}

@Composable
private fun CoverDesignCanvas(
    palette: CoverTriPalette,
    tabIdx: Int,
    layoutIdx: Int,
    sticker: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            drawRect(palette.base)
            when (tabIdx) {
                0 -> when (layoutIdx) {
                    0 -> { // Moldura clássica
                        val m = w * 0.08f
                        drawRect(palette.accent2, Offset(m, m), androidx.compose.ui.geometry.Size(w - 2 * m, h - 2 * m), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    }
                    1 -> { // Caderno espiral
                        drawRect(palette.accent2, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w * 0.08f, h))
                        val rings = 8
                        for (i in 1..rings) {
                            val ry = h * i / (rings + 1)
                            drawCircle(Color.White.copy(alpha = 0.75f), 2.5.dp.toPx(), Offset(w * 0.05f, ry))
                        }
                    }
                    2 -> { // Lombada lateral clássica
                        drawRect(palette.accent2, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w * 0.16f, h))
                        drawRect(palette.accent1, Offset(w * 0.16f, 0f), androidx.compose.ui.geometry.Size(w * 0.84f, h))
                    }
                    3 -> { // Faixa superior dividida
                        drawRect(palette.accent1, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w * 0.34f, h * 0.34f))
                        drawRect(palette.accent2, Offset(w * 0.36f, 0f), androidx.compose.ui.geometry.Size(w * 0.64f, h * 0.34f))
                    }
                    4 -> { // Curva / Onda superior
                        drawRect(palette.accent2, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w, h * 0.38f))
                        drawCircle(palette.base, radius = w * 0.32f, center = Offset(w * 0.25f, h * 0.12f))
                        drawCircle(palette.accent1, radius = w * 0.18f, center = Offset(w * 0.65f, h * 0.24f))
                    }
                    5 -> { // Cabeçalho inteiro
                        drawRect(palette.accent2, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w, h * 0.30f))
                    }
                    6 -> { // Faixa vertical dupla à direita
                        drawRect(palette.accent1, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w * 0.66f, h * 0.34f))
                        drawRect(palette.accent1, Offset(w * 0.68f, 0f), androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.34f))
                    }
                    else -> { // 3 blocos superiores
                        drawRect(palette.accent1, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w * 0.26f, h * 0.34f))
                        drawRect(palette.accent2, Offset(w * 0.28f, 0f), androidx.compose.ui.geometry.Size(w * 0.44f, h * 0.34f))
                        drawRect(palette.accent2, Offset(w * 0.74f, 0f), androidx.compose.ui.geometry.Size(w * 0.26f, h * 0.34f))
                    }
                }
                1 -> when (layoutIdx % 4) {
                    0 -> { // Bauhaus círculos
                        drawCircle(palette.accent2, radius = w * 0.42f, center = Offset(w * 0.8f, h * 0.2f))
                        drawCircle(palette.accent1, radius = w * 0.28f, center = Offset(w * 0.22f, h * 0.75f))
                    }
                    1 -> { // Arco minimalista
                        drawRoundRect(palette.accent2, Offset(w * 0.15f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.7f, h * 0.82f), androidx.compose.ui.geometry.CornerRadius(w * 0.35f, w * 0.35f))
                        drawCircle(palette.accent1, radius = w * 0.14f, center = Offset(w * 0.5f, h * 0.36f))
                    }
                    2 -> { // Diagonal geométrica
                        val p = androidx.compose.ui.graphics.Path().apply { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.55f); lineTo(0f, h * 0.25f); close() }
                        drawPath(p, palette.accent2)
                        drawCircle(palette.accent1, radius = w * 0.18f, center = Offset(w * 0.7f, h * 0.4f))
                    }
                    else -> { // Ondas duplas
                        drawRect(palette.accent1, Offset(0f, h * 0.62f), androidx.compose.ui.geometry.Size(w, h * 0.38f))
                        drawCircle(palette.accent2, radius = w * 0.35f, center = Offset(w * 0.3f, h * 0.62f))
                    }
                }
                else -> when (layoutIdx % 4) {
                    0 -> { // Cartão editorial central
                        drawRect(palette.accent2, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w, h))
                        drawRoundRect(palette.base, Offset(w * 0.1f, h * 0.12f), androidx.compose.ui.geometry.Size(w * 0.8f, h * 0.42f), androidx.compose.ui.geometry.CornerRadius(8.dp.toPx(), 8.dp.toPx()))
                    }
                    1 -> { // Faixa diagonal + etiqueta
                        drawRect(palette.accent1, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w, h))
                        drawRect(palette.accent2, Offset(0f, h * 0.35f), androidx.compose.ui.geometry.Size(w, h * 0.28f))
                    }
                    2 -> { // Borda grossa + topo
                        drawRect(palette.accent2, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w, h))
                        drawRect(palette.base, Offset(w * 0.07f, h * 0.07f), androidx.compose.ui.geometry.Size(w * 0.86f, h * 0.86f))
                        drawRect(palette.accent1, Offset(w * 0.07f, h * 0.07f), androidx.compose.ui.geometry.Size(w * 0.86f, h * 0.22f))
                    }
                    else -> { // Metade vertical
                        drawRect(palette.accent2, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w * 0.5f, h))
                        drawRect(palette.accent1, Offset(w * 0.5f, 0f), androidx.compose.ui.geometry.Size(w * 0.5f, h))
                    }
                }
            }
        }
        if (sticker.isNotBlank()) {
            Text(
                sticker,
                fontSize = 22.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
            )
        }
    }
}

@Composable
fun CoverPickerDialog(
    selected: Int,
    coverImage: String = "",
    onPick: (Int, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val initialTpl = remember(coverImage) { parseCoverTemplate(coverImage) }
    var useDefaultPage1 by remember { mutableStateOf(selected == 0 && initialTpl == null) }
    var tabIdx by remember { mutableIntStateOf(initialTpl?.tabIdx ?: 2) } // 0 = Padrão, 1 = Ilustração, 2 = Texto
    var paletteIdx by remember { mutableIntStateOf(initialTpl?.paletteIdx ?: 0) }
    var layoutIdx by remember { mutableIntStateOf(initialTpl?.layoutIdx ?: 0) }
    var stickerIdx by remember { mutableIntStateOf(initialTpl?.stickerIdx ?: 0) }

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val path = copyUriToCovers(ctx, uri)
            if (path != null) onPick(-1, path)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Editar capa", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, "Fechar", Modifier.size(18.dp))
                }
            }
        },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Prévia superior + botão de Galeria ou Página 1 do PDF (Imagem 4)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .size(110.dp, 92.dp)
                                .border(
                                    if (useDefaultPage1) 2.5.dp else 1.dp,
                                    if (useDefaultPage1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { useDefaultPage1 = true }
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Description, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Página 1 (Padrão)", style = MaterialTheme.typography.labelSmall)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .size(110.dp, 92.dp)
                                .clickable { galleryPicker.launch(arrayOf("image/*")) }
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                    Icon(Icons.Default.Add, "Adicionar capa da galeria", Modifier.padding(8.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Adicionar capa", style = MaterialTheme.typography.labelSmall)
                    }
                }

                // Painel de personalização estilo Imagem 4
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Abas: Padrão | Ilustração | Texto
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            listOf("Padrão", "Ilustração", "Texto").forEachIndexed { idx, lbl ->
                                val sel = tabIdx == idx && !useDefaultPage1
                                Surface(
                                    shape = CircleShape,
                                    color = if (sel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                    modifier = Modifier.clip(CircleShape).clickable { useDefaultPage1 = false; tabIdx = idx }
                                ) {
                                    Text(
                                        lbl,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Text("Capa", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        // Círculos tripartidos de paleta de cores (10 temas)
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CoverTriPalettes.forEachIndexed { idx, pal ->
                                val sel = !useDefaultPage1 && paletteIdx == idx
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .border(if (sel) 2.5.dp else 1.dp, if (sel) Color.White else Color.Gray.copy(alpha = 0.5f), CircleShape)
                                        .clickable { useDefaultPage1 = false; paletteIdx = idx }
                                ) {
                                    Canvas(Modifier.fillMaxSize()) {
                                        drawArc(pal.base, 90f, 180f, true)
                                        drawArc(pal.accent1, 270f, 90f, true)
                                        drawArc(pal.accent2, 0f, 90f, true)
                                    }
                                }
                            }
                        }

                        // Grade de 8 modelos de layout (2 linhas x 4 colunas)
                        val curPal = CoverTriPalettes[paletteIdx]
                        for (row in 0..1) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (col in 0..3) {
                                    val lIdx = row * 4 + col
                                    val sel = !useDefaultPage1 && layoutIdx == lIdx
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(58.dp)
                                            .border(
                                                if (sel) 2.5.dp else 1.dp,
                                                if (sel) Color.White else MaterialTheme.colorScheme.outlineVariant,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { useDefaultPage1 = false; layoutIdx = lIdx }
                                    ) {
                                        CoverDesignCanvas(curPal, tabIdx, lIdx, "")
                                    }
                                }
                            }
                        }

                        Text("Stickers", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        // 2 linhas de Stickers (6 por linha, igual Imagem 4)
                        for (sRow in 0..1) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                for (sCol in 0..5) {
                                    val sIdx = sRow * 6 + sCol
                                    val st = CoverStickers.getOrElse(sIdx) { "" }
                                    val sel = !useDefaultPage1 && stickerIdx == sIdx
                                    Box(
                                        Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(if (sel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                            .clickable { useDefaultPage1 = false; stickerIdx = sIdx },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (sIdx == 0) {
                                            Icon(Icons.Default.Block, "Sem sticker", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        } else {
                                            Text(st, fontSize = 18.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (useDefaultPage1) {
                        onPick(0, "")
                    } else {
                        onPick(-1, "tpl:$paletteIdx,$tabIdx,$layoutIdx,$stickerIdx")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Aplicar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun NoteCard(n: Note, modifier: Modifier = Modifier, simple: Boolean = false) {
    val attachments = remember(n.attachments) { deserializeAttachments(n.attachments) }
    val firstPdf = remember(attachments) { attachments.filterIsInstance<NoteAttachment.PdfItem>().firstOrNull() }
    val firstImg = remember(attachments) { attachments.filterIsInstance<NoteAttachment.ImageItem>().firstOrNull() }

    // 1. Capa personalizada (template "tpl:...", gradiente "custom:..." ou imagem da galeria)
    if (n.cover == -1 && n.coverImage.isNotBlank() && !simple) {
        val tpl = remember(n.coverImage) { parseCoverTemplate(n.coverImage) }
        val custom = remember(n.coverImage) { parseCustomCover(n.coverImage) }
        var imgBmp by remember(n.coverImage) { mutableStateOf<ImageBitmap?>(null) }
        if (tpl == null && custom == null) {
            LaunchedEffect(n.coverImage) {
                imgBmp = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(n.coverImage)?.asImageBitmap() }.getOrNull() }
            }
        }
        Card(modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(145.dp)) {
                    when {
                        tpl != null -> {
                            val pal = CoverTriPalettes.getOrElse(tpl.paletteIdx) { CoverTriPalettes[0] }
                            val st = CoverStickers.getOrElse(tpl.stickerIdx) { "" }
                            CoverDesignCanvas(pal, tpl.tabIdx, tpl.layoutIdx, st, Modifier.fillMaxSize())
                        }
                        custom != null -> {
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(custom.first, custom.second))))
                            Box(Modifier.fillMaxHeight().width(12.dp).background(custom.third))
                        }
                        imgBmp != null -> {
                            Image(imgBmp!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.title.ifBlank { "Sem título" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (n.pinned) Icon(Icons.Default.PushPin, "Fixada", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(n.updatedAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }

    // 2. Capa pré-definida (1..8)
    val cover = NoteCovers.getOrNull(n.cover)?.takeIf { n.cover > 0 }
    if (cover != null && !simple) {
        Card(modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(145.dp)
                    .background(Brush.verticalGradient(listOf(cover.top, cover.bottom)))) {
                    Box(Modifier.fillMaxHeight().width(12.dp).background(cover.spine))
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.title.ifBlank { "Sem título" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (n.pinned) Icon(Icons.Default.PushPin, "Fixada", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(n.updatedAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }

    // 3. Padrão (cover == 0): mostra Página 1 do PDF, imagem ou Planner PDF como capa do card (oculto se bloqueada)
    val isPlannerPdf = n.paper.startsWith("asset_pdf:") || n.paper.startsWith("custom_pdf:")
    if (!n.isLocked && n.cover == 0 && !simple && (firstPdf != null || firstImg != null || isPlannerPdf)) {
        val ctx = LocalContext.current
        val firstSpec = firstPdf?.pages?.firstOrNull()
        val pageIdx = firstSpec?.takeIf { it.srcPage >= 0 }?.srcPage ?: 0
        val rot = firstSpec?.rotation ?: 0
        var thumb by remember(firstPdf?.path, pageIdx, rot, firstImg?.path, n.paper) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(firstPdf?.path, pageIdx, rot, firstImg?.path, n.paper) {
            thumb = withContext(Dispatchers.IO) {
                when {
                    firstPdf != null -> cachedPdfPageBitmap(firstPdf.path, pageIdx, 420, rot)
                    isPlannerPdf -> runCatching {
                        val p = if (n.paper.startsWith("asset_pdf:")) {
                            com.daniellucas.dlnotes.data.BuiltInPdfPlanners.resolveFile(ctx, n.paper).absolutePath
                        } else n.paper.substringAfter(":")
                        cachedPdfPageBitmap(p, 0, 420, 0)
                    }.getOrNull()
                    firstImg != null -> runCatching {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(firstImg.path, opts)
                        var s = 1
                        while (opts.outWidth / s > 420) s *= 2
                        BitmapFactory.decodeFile(firstImg.path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
                    }.getOrNull()
                    else -> null
                }
            }
        }
        if (thumb != null) {
            Card(modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(145.dp).background(Color.White)) {
                        Image(thumb!!, "Capa Página 1", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(n.title.ifBlank { "Sem título" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (n.pinned) Icon(Icons.Default.PushPin, "Fixada", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(n.updatedAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            return
        }
    }

    val bg = NoteColors.getOrElse(n.color) { Color.Unspecified }
    val preview = n.plain.ifBlank { htmlToPlain(n.content) }
    Card(modifier.fillMaxWidth(), colors = if (bg != Color.Unspecified) CardDefaults.cardColors(containerColor = bg, contentColor = Color.Black) else CardDefaults.cardColors()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.titleMedium, maxLines = if (simple) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                else Spacer(Modifier.weight(1f))
                if (n.docType == "MINDMAP") Icon(Icons.Default.AccountTree, "Mapa mental", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                if (n.attachments.contains("\"pdf\"")) Icon(Icons.Default.PictureAsPdf, "PDF", Modifier.size(14.dp))
                if (n.attachments.contains("\"image\"")) Icon(Icons.Default.Image, "Imagem", Modifier.size(14.dp))
                if (n.attachments.contains("\"audio\"")) Icon(Icons.Default.Mic, "Áudio", Modifier.size(14.dp))
                if (n.strokes.isNotBlank()) Icon(Icons.Default.Brush, "Desenho", Modifier.size(14.dp))
                if (n.isLocked) Icon(Icons.Default.Lock, "Bloqueada", Modifier.size(14.dp).padding(start = 2.dp))
                if (n.pinned) Icon(Icons.Default.PushPin, "Fixada", Modifier.size(15.dp).padding(start = 2.dp))
            }
            if (!simple) {
                if (n.isLocked) {
                    Text("🔒 Nota protegida", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (preview.isNotBlank()) {
                    Text(preview, style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(n.updatedAt)),
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun CoverCardOverlay(n: Note, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            if (n.attachments.contains("\"pdf\"")) Icon(Icons.Default.PictureAsPdf, "PDF", Modifier.size(14.dp), tint = Color.White)
            if (n.attachments.contains("\"image\"")) Icon(Icons.Default.Image, "Imagem", Modifier.size(14.dp), tint = Color.White)
            if (n.attachments.contains("\"audio\"")) Icon(Icons.Default.Mic, "Áudio", Modifier.size(14.dp), tint = Color.White)
            if (n.strokes.isNotBlank()) Icon(Icons.Default.Brush, "Desenho", Modifier.size(14.dp), tint = Color.White)
            if (n.pinned) Icon(Icons.Default.PushPin, "Fixada", Modifier.size(15.dp).padding(start = 2.dp), tint = Color.White)
        }
        Spacer(Modifier.weight(1f))
        Surface(shape = MaterialTheme.shapes.small, color = Color.White.copy(alpha = 0.9f)) {
            Text(
                n.title.ifBlank { "Nota sem título" },
                style = MaterialTheme.typography.titleSmall,
                color = Color(0xFF111827),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(n.updatedAt)),
            style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveToFolderSheet(
    folders: List<Folder>,
    counts: Map<String, Int>,
    currentFolderId: String?,
    itemCount: Int,
    onMove: (String?, String) -> Unit,
    onCreateAndMove: (String, Int, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    var search by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newColor by remember { mutableIntStateOf(0) }
    var newParentId by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (itemCount > 1) "Mover $itemCount itens para pasta" else "Mover para pasta",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = { creating = !creating },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.CreateNewFolder, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (creating) "Fechar" else "Nova pasta")
                }
            }

            if (creating) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            singleLine = true,
                            label = { Text("Nome da nova pasta") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FolderColors.forEachIndexed { idx, c ->
                                val bg = if (c == Color.Unspecified) MaterialTheme.colorScheme.surfaceVariant else c
                                Box(
                                    Modifier.size(26.dp).clip(CircleShape).background(bg)
                                        .border(if (newColor == idx) 2.5.dp else 1.dp, if (newColor == idx) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                        .clickable { newColor = idx }
                                )
                            }
                        }
                        if (folders.isNotEmpty()) {
                            var parentMenu by remember { mutableStateOf(false) }
                            val parentLabel = folders.firstOrNull { it.id == newParentId }?.name ?: "Raiz (nível principal)"
                            Box {
                                OutlinedButton({ parentMenu = true }) {
                                    Icon(Icons.Default.FolderOpen, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Dentro de: $parentLabel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                DropdownMenu(parentMenu, { parentMenu = false }) {
                                    DropdownMenuItem({ Text("Raiz (nível principal)") }, onClick = { newParentId = null; parentMenu = false })
                                    folders.forEach { f ->
                                        DropdownMenuItem({ Text(f.name) }, onClick = { newParentId = f.id; parentMenu = false })
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = { if (newName.isNotBlank()) onCreateAndMove(newName, newColor, newParentId) },
                            enabled = newName.isNotBlank(),
                            modifier = Modifier.align(Alignment.End)
                        ) { Text("Criar e mover") }
                    }
                }
            }

            if (folders.size > 4) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    placeholder = { Text("Filtrar pastas") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                )
            }

            Spacer(Modifier.height(8.dp))
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                ListItem(
                    headlineContent = { Text("Todas as notas (sem pasta)", fontWeight = FontWeight.Medium) },
                    leadingContent = { Icon(Icons.Default.Description, null) },
                    trailingContent = if (currentFolderId == null && itemCount == 1) {
                        { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) }
                    } else null,
                    modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable { onMove(null, "\"Todas as notas\"") }
                )
                HorizontalDivider(Modifier.padding(vertical = 4.dp))

                if (search.isNotBlank()) {
                    val filtered = folders.filter { it.name.contains(search.trim(), ignoreCase = true) }
                    filtered.forEach { f ->
                        val fc = FolderColors.getOrElse(f.color) { Color.Unspecified }
                        val cnt = counts[f.id] ?: 0
                        ListItem(
                            headlineContent = { Text(f.name) },
                            supportingContent = if (cnt > 0) { { Text("$cnt nota(s)") } } else null,
                            leadingContent = { Icon(Icons.Default.Folder, null, tint = if (fc != Color.Unspecified) fc else LocalContentColor.current) },
                            trailingContent = if (currentFolderId == f.id && itemCount == 1) {
                                { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) }
                            } else null,
                            modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable { onMove(f.id, "\"${f.name}\"") }
                        )
                    }
                } else {
                    @Composable
                    fun TreeNode(parentId: String?, depth: Int) {
                        val kids = folders.filter { it.parentId == parentId }
                        kids.forEach { f ->
                            val hasSub = folders.any { it.parentId == f.id }
                            val isExp = expanded[f.id] ?: true
                            val fc = FolderColors.getOrElse(f.color) { Color.Unspecified }
                            val cnt = counts[f.id] ?: 0
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { onMove(f.id, "\"${f.name}\"") }
                                    .padding(start = (8 + depth * 20).dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                            ) {
                                if (hasSub) {
                                    IconButton({ expanded[f.id] = !isExp }, Modifier.size(28.dp)) {
                                        Icon(if (isExp) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
                                    }
                                } else {
                                    Spacer(Modifier.width(28.dp))
                                }
                                Icon(Icons.Default.Folder, null, tint = if (fc != Color.Unspecified) fc else LocalContentColor.current)
                                Spacer(Modifier.width(12.dp))
                                Text(f.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (cnt > 0) {
                                    Text("$cnt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
                                }
                                if (currentFolderId == f.id && itemCount == 1) {
                                    Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (hasSub && isExp) TreeNode(f.id, depth + 1)
                        }
                    }
                    TreeNode(parentId = null, depth = 0)
                }
            }
        }
    }
}
