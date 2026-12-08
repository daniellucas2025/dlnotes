package com.daniellucas.dlnotes.mindmap

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daniellucas.dlnotes.data.Note
import com.daniellucas.dlnotes.ui.NotesViewModel
import com.daniellucas.dlnotes.ui.PenIllustration
import com.daniellucas.dlnotes.ui.PenType
import com.daniellucas.dlnotes.ui.copyUriToAttachments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.min

/**
 * Editor nativo completo de Mapas Mentais integrado ao DL Notes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindMapEditorScreen(
    vm: NotesViewModel,
    noteId: String?,
    templateId: String?,
    onOpenNote: (String) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val allNotes by vm.notes.collectAsStateWithLifecycle()
    val appIsDark = when (settings.themeMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }

    var backingNote by remember { mutableStateOf<Note?>(null) }
    var doc by remember { mutableStateOf<MindMapDocument?>(null) }
    val history = remember { MindMapHistory() }
    var clipboardNode by remember { mutableStateOf<MindMapNode?>(null) }

    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var multiSelectMode by remember { mutableStateOf(false) }
    var toolMode by remember { mutableStateOf(MindMapToolMode.SELECT_AND_NAVIGATE) }
    var inkColor by remember { mutableIntStateOf(0xFF2563EB.toInt()) }
    var inkWidth by remember { mutableFloatStateOf(3.5f) }
    val inkRedoStack = remember { mutableStateListOf<MindMapInkStroke>() }
    val mindMapPrefs = remember(ctx) { ctx.getSharedPreferences("dlnotes_mindmap_prefs", android.content.Context.MODE_PRIVATE) }
    var showMiniMap by remember { mutableStateOf(mindMapPrefs.getBoolean("show_minimap", true)) }
    var fullscreen by remember { mutableStateOf(false) }
    var outlineView by remember { mutableStateOf(false) }
    var presentationMode by remember { mutableStateOf(false) }
    var presentationIndex by remember { mutableIntStateOf(0) }
    var focusedBranchId by remember { mutableStateOf<String?>(null) }
    var summaryDialogOpen by remember { mutableStateOf(false) }
    var summaryDraft by remember { mutableStateOf("Resumo") }

    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // Diálogos e sheets
    var editingNodeId by remember { mutableStateOf<String?>(null) }
    var editingTextDraft by remember { mutableStateOf("") }
    var inspectorNodeId by remember { mutableStateOf<String?>(null) }
    var showPropertiesSidebar by remember { mutableStateOf(false) }
    var layoutThemeSheet by remember { mutableStateOf(false) }
    var searchPanelOpen by remember { mutableStateOf(false) }
    var exportDialogOpen by remember { mutableStateOf(false) }
    var statsVersionsOpen by remember { mutableStateOf(false) }
    var showMindMapFlashcards by remember { mutableStateOf(false) }
    var aiProposalDialog by remember { mutableStateOf<MindMapAiProposal?>(null) }
    var moreMenu by remember { mutableStateOf(false) }
    var crossRelationStartId by remember { mutableStateOf<String?>(null) }
    var editingFloatingBox by remember { mutableStateOf<FloatingTextBox?>(null) }
    var importNotePickerOpen by remember { mutableStateOf(false) }
    var pasteListToMapOpen by remember { mutableStateOf(false) }
    var pasteListDraft by remember { mutableStateOf("") }
    var tasksPanelOpen by remember { mutableStateOf(false) }
    var editingCrossConnection by remember { mutableStateOf<CrossConnection?>(null) }
    var previewImagePath by remember { mutableStateOf<String?>(null) }
    var metaInspectNodeId by remember { mutableStateOf<String?>(null) }
    var toolbarOffset by remember { mutableStateOf(Offset.Zero) }
    var toolbarDock by remember {
        mutableStateOf(
            runCatching {
                MindMapDockEdge.valueOf(mindMapPrefs.getString("toolbar_dock", MindMapDockEdge.BOTTOM.name) ?: MindMapDockEdge.BOTTOM.name)
            }.getOrDefault(MindMapDockEdge.BOTTOM)
        )
    }
    var toolbarDragging by remember { mutableStateOf(false) }

    // Busca
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(MindMapFilterMode.ALL) }
    var activeMatchIndex by remember { mutableIntStateOf(0) }

    // Carregamento inicial + recuperação de encerramento inesperado
    LaunchedEffect(noteId, templateId) {
        val loadedNote = noteId?.let { vm.load(it) }
        backingNote = loadedNote
        val parsed = loadedNote?.let { MindMapStorage.fromJson(it.mindMapData) }
        val draft = loadedNote?.let { MindMapStorage.loadCrashRecoveryDraft(ctx, it.id) }
        val initialDoc = when {
            draft != null && (parsed == null || draft.updatedAt > parsed.updatedAt) -> {
                Toast.makeText(ctx, "Rascunho recuperado após encerramento", Toast.LENGTH_SHORT).show()
                draft
            }
            parsed != null -> parsed
            else -> MindMapTemplates.buildFromLaunchSpec(templateId, appIsDark)
        }
        doc = initialDoc
        selectedIds = setOf(initialDoc.root.id)
    }

    val currentDoc = doc
    if (currentDoc == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val nodeMeasurer = remember(textMeasurer, density) {
        object : MindMapNodeMeasurer {
            override val unit: Float = density.density
            override fun measure(node: MindMapNode, depth: Int): Pair<Float, Float> {
                val m = MindMapNodeMetrics
                val fontSp = m.fontSp(node, depth)
                val style = TextStyle(
                    fontSize = fontSp.sp,
                    lineHeight = (fontSp * m.LINE_HEIGHT_MULT).sp,
                    fontWeight = if (m.isBold(node, depth)) FontWeight.Bold else FontWeight.Medium,
                    fontStyle = if (node.style.italic) FontStyle.Italic else FontStyle.Normal,
                )
                val shapeExtraH = when (node.style.shape) {
                    NodeShape.PILL, NodeShape.HEXAGON -> 10f
                    NodeShape.DIAMOND -> 20f
                    else -> 0f
                }
                val padHPx = with(density) { (m.PAD_H + shapeExtraH).dp.toPx() }
                val padVPx = with(density) { m.PAD_V.dp.toPx() }
                val slackPx = with(density) { (m.SLACK + 4f).dp.toPx() }
                val commentsW = m.commentsLabel(node)?.let { label ->
                    textMeasurer.measure(label, TextStyle(fontSize = m.META_FONT_SP.sp)).size.width.toFloat()
                } ?: 0f
                val badgesPx = with(density) {
                    var b = 0f
                    if (node.task != null) b += (m.TASK_ICON + m.GAP).dp.toPx()
                    if (m.hasPriorityDot(node)) b += (m.PRIORITY_DOT + m.GAP).dp.toPx()
                    if (m.hasAttachBadge(node)) b += (m.ATTACH_ICON + m.GAP).dp.toPx()
                    b
                } + if (commentsW > 0f) commentsW + with(density) { m.GAP.dp.toPx() } else 0f

                val fixedWPx = node.style.fixedWidthDp?.let { with(density) { it.dp.toPx() } }
                val fixedHPx = node.style.fixedHeightDp?.let { with(density) { it.dp.toPx() } }
                val maxTextPx = with(density) {
                    val maxDp = node.style.fixedWidthDp?.let { (it - (m.PAD_H + shapeExtraH) * 2f - m.SLACK).coerceAtLeast(48f) }
                        ?: m.AUTO_MAX_TEXT_W
                    val rawPx = maxDp.dp.toPx() - if (node.style.fixedWidthDp != null) badgesPx else 0f
                    ceil(rawPx).toInt().coerceAtLeast(1)
                }
                val measured = textMeasurer.measure(
                    text = m.displayText(node),
                    style = style,
                    constraints = Constraints(maxWidth = maxTextPx),
                )
                val textW = measured.size.width.toFloat()
                val textH = measured.size.height.toFloat()
                val metaH = if (node.tags.isNotEmpty()) {
                    textMeasurer.measure(
                        node.tags.joinToString(" ") { "#$it" },
                        TextStyle(fontSize = m.META_FONT_SP.sp, lineHeight = (m.META_FONT_SP * m.LINE_HEIGHT_MULT).sp),
                        constraints = Constraints(maxWidth = max(textW, with(density) { 80.dp.toPx() }).toInt()),
                    ).size.height.toFloat()
                } else 0f
                val taskPx = if (node.task != null) with(density) { m.TASK_ICON.dp.toPx() } else 0f
                val imgPx = if (m.hasImageAttachment(node)) with(density) { (m.IMAGE_THUMB_H + 4f).dp.toPx() } else 0f
                val tableRows = com.daniellucas.dlnotes.ui.parseMarkdownTable(node.noteBody)
                val tableWPx = if (tableRows != null) {
                    val tc = tableRows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                    with(density) { (tc * 68f).coerceIn(170f, 320f).dp.toPx() }
                } else 0f
                val tableHPx = if (tableRows != null) {
                    with(density) { (tableRows.size * 24f + 10f).coerceAtLeast(52f).dp.toPx() }
                } else 0f
                val rowH = max(textH, taskPx)
                val autoW = max(
                    max(
                        textW + badgesPx + padHPx * 2f + slackPx,
                        if (m.hasImageAttachment(node)) with(density) { 120.dp.toPx() } else 0f,
                    ),
                    tableWPx + padHPx * 2f,
                )
                val autoH = rowH + metaH + imgPx + tableHPx + padVPx * 2f + with(density) { 4.dp.toPx() }
                val minWPx = with(density) { m.MIN_W.dp.toPx() }
                val minHPx = with(density) { m.MIN_H.dp.toPx() }
                val w = max(fixedWPx ?: 0f, autoW).coerceAtLeast(minWPx)
                val h = max(fixedHPx ?: 0f, autoH).coerceAtLeast(minHPx)
                return w to h
            }
        }
    }

    val displayDoc = remember(currentDoc, focusedBranchId) {
        val fId = focusedBranchId
        val focusedNode = if (fId != null && fId != currentDoc.root.id) MindMapTreeOps.findNode(currentDoc.root, fId) else null
        if (focusedNode != null) currentDoc.copy(root = focusedNode) else currentDoc
    }

    // Cálculo de layout em background quando o mapa cresce
    val layoutResult by produceState(
        initialValue = MindMapLayoutEngine.compute(displayDoc, nodeMeasurer),
        key1 = displayDoc.root,
        key2 = displayDoc.layout,
        key3 = displayDoc.theme,
    ) {
        value = withContext(Dispatchers.Default) { MindMapLayoutEngine.compute(displayDoc, nodeMeasurer) }
    }

    val latestDoc by rememberUpdatedState(currentDoc)

    fun commitDoc(next: MindMapDocument, recordHistory: Boolean = true) {
        if (recordHistory) history.push(latestDoc)
        val stamped = next.copy(updatedAt = System.currentTimeMillis())
        doc = stamped
        scope.launch(Dispatchers.IO) {
            MindMapStorage.saveCrashRecoveryDraft(ctx, stamped)
        }
    }

    fun persistToDb(saveSnapshot: Boolean = false) {
        val d = doc ?: return
        val base = backingNote ?: vm.newNote(null).copy(
            id = d.id,
            docType = "MINDMAP",
            paper = "MINDMAP",
        )
        val plain = MindMapTreeOps.extractPlainSearchText(d)
        val tags = MindMapTreeOps.collectAllNodes(d.root).flatMap { it.tags }.distinct().joinToString(" ")
        val updated = base.copy(
            title = d.title.ifBlank { d.root.text },
            plain = plain,
            tags = tags,
            docType = "MINDMAP",
            mindMapData = MindMapStorage.toJson(d),
            updatedAt = System.currentTimeMillis(),
        )
        backingNote = updated
        vm.saveMindMapNote(updated)
        if (saveSnapshot) {
            scope.launch(Dispatchers.IO) {
                MindMapStorage.saveVersionSnapshot(ctx, d)
                MindMapStorage.clearCrashRecoveryDraft(ctx, d.id)
            }
        }
    }

    // Salvamento automático contínuo
    LaunchedEffect(currentDoc) {
        if (settings.autoSave) {
            delay(900L)
            persistToDb(saveSnapshot = false)
        }
    }

    // Atualização ao vivo quando outro aparelho sincroniza este mesmo mapa aberto
    val remoteSyncTick by com.daniellucas.dlnotes.sync.DriveSync.remoteNotesUpdatedTick.collectAsStateWithLifecycle()
    LaunchedEffect(remoteSyncTick) {
        if (remoteSyncTick == 0L) return@LaunchedEffect
        val id = backingNote?.id ?: currentDoc.id
        val freshNote = vm.load(id) ?: return@LaunchedEffect
        val freshDoc = MindMapStorage.fromJson(freshNote.mindMapData) ?: return@LaunchedEffect
        if (freshDoc.updatedAt > currentDoc.updatedAt) {
            backingNote = freshNote
            doc = freshDoc
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            persistToDb(saveSnapshot = true)
        }
    }

    fun fitMapToScreen() {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            scale = 1f
            pan = Offset.Zero
            return
        }
        val sx = (viewportSize.width * 0.86f) / layoutResult.contentWidth
        val sy = (viewportSize.height * 0.80f) / layoutResult.contentHeight
        val nextScale = min(sx, sy).coerceIn(0.32f, 1.4f)
        val centerX = (layoutResult.minX + layoutResult.maxX) / 2f
        val centerY = (layoutResult.minY + layoutResult.maxY) / 2f
        scale = nextScale
        pan = Offset(-centerX * nextScale, -centerY * nextScale)
    }

    var didInitialFit by remember(currentDoc.id) { mutableStateOf(false) }
    var pendingLayoutFit by remember { mutableStateOf(false) }
    LaunchedEffect(currentDoc.id, viewportSize) {
        if (!didInitialFit && viewportSize.width > 0 && viewportSize.height > 0) {
            fitMapToScreen()
            didInitialFit = true
        }
    }
    LaunchedEffect(layoutResult, pendingLayoutFit) {
        if (pendingLayoutFit && viewportSize.width > 0 && viewportSize.height > 0) {
            fitMapToScreen()
            pendingLayoutFit = false
        }
    }

    val searchMatches = remember(currentDoc, searchQuery, filterMode) {
        if (searchQuery.isBlank() && filterMode == MindMapFilterMode.ALL) emptyList()
        else MindMapSearch.search(currentDoc, searchQuery, filterMode)
    }
    val searchMatchIds = remember(searchMatches) { searchMatches.map { it.id }.toSet() }
    val activeMatchId = searchMatches.getOrNull(activeMatchIndex.coerceIn(0, (searchMatches.size - 1).coerceAtLeast(0)))?.id

    LaunchedEffect(activeMatchId) {
        if (activeMatchId != null && (searchQuery.isNotBlank() || filterMode != MindMapFilterMode.ALL)) {
            layoutResult.nodeById[activeMatchId]?.let { pos ->
                pan = Offset(-(pos.x + pos.width / 2f) * scale, -(pos.y + pos.height / 2f) * scale)
            }
        }
    }

    // Launchers de anexos e importação
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val targetId = inspectorNodeId ?: selectedIds.firstOrNull() ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val (path, name) = withContext(Dispatchers.IO) { copyUriToAttachments(ctx, uri, "img") }
                val ref = NodeAttachmentRef(kind = "IMAGE", label = name, uriOrPath = path)
                commitDoc(currentDoc.copy(root = MindMapTreeOps.updateNode(currentDoc.root, targetId) {
                    it.copy(attachments = it.attachments + ref)
                }))
            }
        }
    }

    val pdfOrFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val targetId = inspectorNodeId ?: selectedIds.firstOrNull() ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val (path, name) = withContext(Dispatchers.IO) { copyUriToAttachments(ctx, uri, "doc") }
                val kind = if (name.endsWith(".pdf", true)) "PDF" else "FILE"
                val ref = NodeAttachmentRef(kind = kind, label = name, uriOrPath = path)
                commitDoc(currentDoc.copy(root = MindMapTreeOps.updateNode(currentDoc.root, targetId) {
                    it.copy(attachments = it.attachments + ref)
                }))
            }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val name = uri.lastPathSegment.orEmpty().lowercase()
                val imported = runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { stream ->
                        when {
                            name.endsWith(".xmind") -> MindMapImportExport.fromXMindStream(stream).getOrThrow()
                            name.endsWith(".opml") || name.endsWith(".xml") -> MindMapImportExport.fromOpml(stream.bufferedReader().readText())
                            else -> MindMapImportExport.fromMarkdown(stream.bufferedReader().readText())
                        }
                    }
                }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (imported != null) {
                        commitDoc(currentDoc.copy(title = imported.title, root = imported.root))
                        Toast.makeText(ctx, "Mapa importado com sucesso!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(ctx, "Não foi possível importar o arquivo selecionado.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    val primarySelectedId = selectedIds.firstOrNull() ?: currentDoc.root.id

    Scaffold(
        modifier = Modifier.onPreviewKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val anyDialogOpen = editingNodeId != null || editingFloatingBox != null || searchPanelOpen ||
                summaryDialogOpen || editingCrossConnection != null || showPropertiesSidebar
            if (anyDialogOpen) return@onPreviewKeyEvent false
            val cur = latestDoc
            when {
                ev.isCtrlPressed && ev.key == Key.Z && ev.isShiftPressed -> {
                    history.redo(cur)?.let { doc = it }; true
                }
                ev.isCtrlPressed && ev.key == Key.Z -> {
                    history.undo(cur)?.let { doc = it }; true
                }
                ev.isCtrlPressed && ev.key == Key.Y -> {
                    history.redo(cur)?.let { doc = it }; true
                }
                ev.key == Key.Tab -> {
                    val n = MindMapNode(text = "Subtópico")
                    commitDoc(cur.copy(root = MindMapTreeOps.addChild(cur.root, primarySelectedId, n, cur.theme.paletteColors)))
                    selectedIds = setOf(n.id); true
                }
                ev.key == Key.Enter -> {
                    val n = MindMapNode(text = "Tópico irmão")
                    commitDoc(cur.copy(root = MindMapTreeOps.addSibling(cur.root, primarySelectedId, n, cur.theme.paletteColors)))
                    selectedIds = setOf(n.id); true
                }
                ev.key == Key.F2 -> {
                    MindMapTreeOps.findNode(cur.root, primarySelectedId)?.let {
                        editingNodeId = it.id; editingTextDraft = it.text
                    }; true
                }
                ev.key == Key.Delete -> {
                    val toDelete = selectedIds - cur.root.id
                    if (toDelete.isNotEmpty()) {
                        val nextRoot = MindMapTreeOps.deleteNodes(cur.root, toDelete)
                        commitDoc(cur.copy(root = nextRoot))
                        selectedIds = setOf(nextRoot.id)
                    }; true
                }
                ev.key == Key.DirectionRight -> {
                    val sel = MindMapTreeOps.findNode(cur.root, primarySelectedId)
                    val firstChild = sel?.children?.firstOrNull()
                    if (firstChild != null) {
                        if (sel.collapsed) {
                            commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, sel.id) { it.copy(collapsed = false) }))
                        }
                        selectedIds = setOf(firstChild.id)
                    }
                    true
                }
                ev.key == Key.DirectionLeft -> {
                    val parent = MindMapTreeOps.findParent(cur.root, primarySelectedId)
                    if (parent != null) selectedIds = setOf(parent.id)
                    true
                }
                ev.key == Key.DirectionUp || ev.key == Key.DirectionDown -> {
                    val parent = MindMapTreeOps.findParent(cur.root, primarySelectedId)
                    if (parent != null && parent.children.size > 1) {
                        val idx = parent.children.indexOfFirst { it.id == primarySelectedId }
                        if (idx >= 0) {
                            val nextIdx = if (ev.key == Key.DirectionUp) (idx - 1).coerceAtLeast(0) else (idx + 1).coerceAtMost(parent.children.lastIndex)
                            selectedIds = setOf(parent.children[nextIdx].id)
                        }
                    }
                    true
                }
                else -> false
            }
        },
        topBar = {
            if (!fullscreen) {
                val topBtnMod = Modifier.size(32.dp)
                val topIcoMod = Modifier.size(19.dp)
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            modifier = Modifier.size(36.dp),
                            onClick = {
                                persistToDb(saveSnapshot = true)
                                onBack()
                            }
                        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", Modifier.size(20.dp)) }
                    },
                    title = {
                        Text(
                            text = currentDoc.title.ifBlank { currentDoc.root.text },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.clickable {
                                editingNodeId = currentDoc.root.id
                                editingTextDraft = currentDoc.root.text
                            },
                        )
                    },
                    actions = {
                        IconButton(
                            modifier = topBtnMod,
                            enabled = history.canUndo,
                            onClick = { history.undo(currentDoc)?.let { doc = it } },
                        ) { Icon(Icons.AutoMirrored.Filled.Undo, "Desfazer", topIcoMod) }
                        IconButton(
                            modifier = topBtnMod,
                            enabled = history.canRedo,
                            onClick = { history.redo(currentDoc)?.let { doc = it } },
                        ) { Icon(Icons.AutoMirrored.Filled.Redo, "Refazer", topIcoMod) }
                        IconButton(modifier = topBtnMod, onClick = { searchPanelOpen = !searchPanelOpen }) {
                            Icon(Icons.Default.Search, "Pesquisar tópicos", topIcoMod)
                        }
                        IconButton(modifier = topBtnMod, onClick = { outlineView = !outlineView }) {
                            Icon(
                                imageVector = if (outlineView) Icons.Default.AccountTree else Icons.AutoMirrored.Filled.FormatListBulleted,
                                contentDescription = if (outlineView) "Modo Mapa" else "Modo Contorno (Lista)",
                                tint = if (outlineView) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                modifier = topIcoMod,
                            )
                        }
                        IconButton(modifier = topBtnMod, onClick = { layoutThemeSheet = true }) {
                            Icon(
                                Icons.Default.Palette,
                                "Estrutura, Linha e Tema",
                                tint = if (layoutThemeSheet) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                modifier = topIcoMod,
                            )
                        }
                        IconButton(modifier = topBtnMod, onClick = { fitMapToScreen() }) {
                            Icon(Icons.Default.CenterFocusStrong, "Ajustar à tela", topIcoMod)
                        }
                        IconButton(
                            modifier = topBtnMod,
                            onClick = {
                                if (selectedIds.isEmpty()) selectedIds = setOf(currentDoc.root.id)
                                showPropertiesSidebar = !showPropertiesSidebar
                            }
                        ) {
                            Icon(
                                Icons.Default.Tune,
                                "Propriedades do tópico",
                                tint = if (showPropertiesSidebar) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                modifier = topIcoMod,
                            )
                        }
                        Box {
                            IconButton(modifier = topBtnMod, onClick = { moreMenu = true }) {
                                Icon(Icons.Default.MoreVert, "Mais opções", topIcoMod)
                            }
                            DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Estrutura, Linha e Tema") },
                                    leadingIcon = { Icon(Icons.Default.Palette, null) },
                                    onClick = { moreMenu = false; layoutThemeSheet = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Enviar para Baralho de Flashcards") },
                                    leadingIcon = { Icon(Icons.Default.Style, null) },
                                    onClick = { moreMenu = false; showMindMapFlashcards = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Exportar / Importar") },
                                    leadingIcon = { Icon(Icons.Default.ImportExport, null) },
                                    onClick = { moreMenu = false; exportDialogOpen = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Tarefas do Mapa") },
                                    leadingIcon = { Icon(Icons.Default.TaskAlt, null) },
                                    onClick = { moreMenu = false; tasksPanelOpen = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Estatísticas e Versões") },
                                    leadingIcon = { Icon(Icons.Default.Analytics, null) },
                                    onClick = { moreMenu = false; statsVersionsOpen = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Assistente IA (Expandir tópico)") },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesome, null) },
                                    onClick = {
                                        moreMenu = false
                                        scope.launch {
                                            aiProposalDialog = LocalMindMapAiBridge.expandTopic(currentDoc, primarySelectedId)
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Importar nota como subtópicos") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, null) },
                                    onClick = { moreMenu = false; importNotePickerOpen = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Colar lista → Mapa Mental") },
                                    leadingIcon = { Icon(Icons.Default.AutoFixHigh, null) },
                                    onClick = { moreMenu = false; pasteListToMapOpen = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Alternar status de estudo (✅ / ⚠️ / ⏳)") },
                                    leadingIcon = { Icon(Icons.Default.CheckCircleOutline, null) },
                                    onClick = {
                                        moreMenu = false
                                        val cur = latestDoc
                                        val statusSet = listOf("✅", "⚠️", "⏳")
                                        commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, primarySelectedId) { nd ->
                                            val curIdx = statusSet.indexOfFirst { it in nd.emojis }
                                            val cleaned = nd.emojis.filterNot { it in statusSet }
                                            val next = when (curIdx) {
                                                -1 -> listOf("✅") + cleaned
                                                0 -> listOf("⚠️") + cleaned
                                                1 -> listOf("⏳") + cleaned
                                                else -> cleaned
                                            }
                                            nd.copy(emojis = next)
                                        }))
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Colar texto copiado como subtópicos") },
                                    leadingIcon = { Icon(Icons.Default.ContentPaste, null) },
                                    onClick = {
                                        moreMenu = false
                                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                                        val lines = clipText.lines()
                                            .map { it.trim().removePrefix("- ").removePrefix("• ").removePrefix("* ").trim() }
                                            .filter { it.isNotBlank() }
                                        if (lines.isEmpty()) {
                                            Toast.makeText(ctx, "Nenhum texto encontrado na área de transferência", Toast.LENGTH_SHORT).show()
                                        } else {
                                            val cur = latestDoc
                                            var nextRoot = cur.root
                                            lines.take(30).forEach { line ->
                                                nextRoot = MindMapTreeOps.addChild(nextRoot, primarySelectedId, MindMapNode(text = line), cur.theme.paletteColors)
                                            }
                                            commitDoc(cur.copy(root = nextRoot))
                                            Toast.makeText(ctx, "${lines.take(30).size} subtópico(s) colado(s)", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Converter em Nota de Texto") },
                                    leadingIcon = { Icon(Icons.Default.Description, null) },
                                    onClick = {
                                        moreMenu = false
                                        val md = MindMapImportExport.toMarkdown(currentDoc)
                                        scope.launch {
                                            val newId = vm.createNoteFromMarkdown(currentDoc.title, md)
                                            onOpenNote(newId)
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (showMiniMap) "Ocultar mini-mapa" else "Mostrar mini-mapa") },
                                    leadingIcon = { Icon(Icons.Default.Map, null) },
                                    onClick = {
                                        moreMenu = false
                                        val next = !showMiniMap
                                        showMiniMap = next
                                        mindMapPrefs.edit().putBoolean("show_minimap", next).apply()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (focusedBranchId != null) "Sair do foco no ramo" else "Focar no tópico selecionado") },
                                    leadingIcon = { Icon(Icons.Default.FilterCenterFocus, null) },
                                    onClick = {
                                        moreMenu = false
                                        if (focusedBranchId != null) {
                                            focusedBranchId = null
                                        } else if (primarySelectedId != currentDoc.root.id) {
                                            focusedBranchId = primarySelectedId
                                            pan = Offset.Zero
                                        } else {
                                            Toast.makeText(ctx, "Selecione um subtópico para focar nele", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Modo Apresentação (Slides)") },
                                    leadingIcon = { Icon(Icons.Default.Slideshow, null) },
                                    onClick = {
                                        moreMenu = false
                                        outlineView = false
                                        showPropertiesSidebar = false
                                        presentationIndex = 0
                                        presentationMode = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Tela cheia") },
                                    leadingIcon = { Icon(Icons.Default.Fullscreen, null) },
                                    onClick = { moreMenu = false; fullscreen = true },
                                )
                            }
                        }
                    },
                )
            }
        }
    ) { pad ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
        ) {
            if (outlineView) {
                MindMapOutlineView(
                    root = displayDoc.root,
                    selectedId = primarySelectedId,
                    toolbarDock = toolbarDock,
                    onSelect = { selectedIds = setOf(it) },
                    onEdit = { id ->
                        MindMapTreeOps.findNode(latestDoc.root, id)?.let { n ->
                            editingNodeId = id
                            editingTextDraft = n.text
                        }
                    },
                    onToggleCollapse = { id ->
                        val cur = latestDoc
                        commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, id) { it.copy(collapsed = !it.collapsed) }))
                    },
                    onToggleTask = { id ->
                        val cur = latestDoc
                        commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, id) { n ->
                            val t = n.task ?: return@updateNode n
                            val done = !t.completed
                            n.copy(task = t.copy(completed = done, progress = if (done) 100 else 0, completedAtMs = if (done) System.currentTimeMillis() else null))
                        }))
                    },
                    onAddChild = { id ->
                        val cur = latestDoc
                        val newNode = MindMapNode(text = "Subtópico")
                        commitDoc(cur.copy(root = MindMapTreeOps.addChild(cur.root, id, newNode, cur.theme.paletteColors)))
                        selectedIds = setOf(newNode.id)
                    },
                    onReparentNode = { movingId, newParentId ->
                        val cur = latestDoc
                        commitDoc(cur.copy(root = MindMapTreeOps.reparentNode(cur.root, movingId, newParentId)))
                    },
                    onMoveAsSibling = { movingId, targetSiblingId, after ->
                        val cur = latestDoc
                        commitDoc(cur.copy(root = MindMapTreeOps.moveNodeAsSibling(cur.root, movingId, targetSiblingId, after)))
                    },
                )
            } else {
                MindMapCanvas(
                    doc = displayDoc,
                layout = layoutResult,
                selectedIds = selectedIds,
                searchMatchIds = searchMatchIds,
                activeMatchId = activeMatchId,
                toolMode = toolMode,
                toolbarDock = toolbarDock,
                inkColor = inkColor,
                inkWidth = inkWidth,
                penOnly = settings.penOnly,
                showMiniMap = showMiniMap && !fullscreen,
                scale = scale,
                pan = pan,
                onScalePanChange = { s, p -> scale = s; pan = p },
                onViewportSize = { viewportSize = it },
                onSelectNode = { id, _ ->
                    val crossStart = crossRelationStartId
                    val cur = latestDoc
                    if (crossStart != null && crossStart != id) {
                        commitDoc(
                            cur.copy(
                                crossConnections = cur.crossConnections + CrossConnection(
                                    fromNodeId = crossStart,
                                    toNodeId = id,
                                    label = "Relação",
                                )
                            )
                        )
                        crossRelationStartId = null
                        Toast.makeText(ctx, "Relação cruzada criada", Toast.LENGTH_SHORT).show()
                    } else {
                        selectedIds = if (multiSelectMode) {
                            if (id in selectedIds && selectedIds.size > 1) selectedIds - id else selectedIds + id
                        } else {
                            setOf(id)
                        }
                    }
                },
                onClearSelection = {
                    selectedIds = emptySet()
                    showPropertiesSidebar = false
                },
                onEditNodeText = { id ->
                    val n = MindMapTreeOps.findNode(latestDoc.root, id)
                    if (n != null) {
                        editingNodeId = id
                        editingTextDraft = n.text
                    }
                },
                onToggleCollapse = { id ->
                    val cur = latestDoc
                    commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, id) {
                        it.copy(collapsed = !it.collapsed)
                    }))
                },
                onToggleTask = { id ->
                    val cur = latestDoc
                    commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, id) { n ->
                        val t = n.task ?: return@updateNode n
                        val done = !t.completed
                        n.copy(task = t.copy(completed = done, progress = if (done) 100 else 0))
                    }))
                },
                onMoveNodeOffset = { id, dx, dy ->
                    val cur = latestDoc
                    val nextRoot = MindMapTreeOps.repositionNodeCleanly(
                        root = cur.root,
                        layoutType = cur.layout,
                        layout = layoutResult,
                        nodeId = id,
                        dx = dx,
                        dy = dy,
                    )
                    commitDoc(cur.copy(root = nextRoot))
                },
                onReparentNode = { movingId, newParentId ->
                    val cur = latestDoc
                    commitDoc(cur.copy(root = MindMapTreeOps.reparentNode(cur.root, movingId, newParentId)))
                },
                onMoveAsSibling = { movingId, targetSiblingId, after ->
                    val cur = latestDoc
                    commitDoc(cur.copy(root = MindMapTreeOps.moveNodeAsSibling(cur.root, movingId, targetSiblingId, after)))
                },
                onResizeNode = { id, newW, newH ->
                    val cur = latestDoc
                    commitDoc(
                        cur.copy(
                            root = MindMapTreeOps.updateNode(cur.root, id) {
                                it.copy(style = it.style.copy(fixedWidthDp = newW, fixedHeightDp = newH))
                            }
                        )
                    )
                },
                onMoveFloatingBox = { boxId, dx, dy ->
                    val cur = latestDoc
                    doc = cur.copy(
                        floatingBoxes = cur.floatingBoxes.map { b ->
                            if (b.id == boxId) b.copy(x = b.x + dx, y = b.y + dy) else b
                        }
                    )
                },
                onEditFloatingBox = { editingFloatingBox = it },
                onAddInkStroke = { stroke ->
                    val cur = latestDoc
                    inkRedoStack.clear()
                    commitDoc(cur.copy(inkStrokes = cur.inkStrokes + stroke))
                },
                onEraseInkAt = { worldPt ->
                    val cur = latestDoc
                    val filtered = cur.inkStrokes.filterNot { st ->
                        st.points.any { p -> hypot(p.x - worldPt.x, p.y - worldPt.y) < 22f }
                    }
                    if (filtered.size != cur.inkStrokes.size) {
                        commitDoc(cur.copy(inkStrokes = filtered))
                    }
                },
                onStylusWriteStart = {
                    showPropertiesSidebar = false
                },
                onDeleteSummary = { sumId ->
                    val cur = latestDoc
                    commitDoc(cur.copy(summaries = cur.summaries.filterNot { it.id == sumId }))
                    Toast.makeText(ctx, "Resumo removido (use Desfazer se necessário)", Toast.LENGTH_SHORT).show()
                },
                onEditCrossConnection = { conn -> editingCrossConnection = conn },
                onPreviewImage = { path -> previewImagePath = path },
                onDoubleTapBackground = {
                    if (kotlin.math.abs(scale - 1f) < 0.08f && pan.getDistance() < 40f) {
                        fitMapToScreen()
                    } else {
                        scale = 1f
                        pan = Offset.Zero
                    }
                },
                onInspectNodeMeta = { id -> metaInspectNodeId = id },
                onQuickAddChild = { id ->
                    val cur = latestDoc
                    val newNode = MindMapNode(text = "Subtópico")
                    commitDoc(cur.copy(root = MindMapTreeOps.addChild(cur.root, id, newNode, cur.theme.paletteColors)))
                    selectedIds = setOf(newNode.id)
                    editingNodeId = newNode.id
                    editingTextDraft = ""
                },
                onQuickAddSibling = { id ->
                    val cur = latestDoc
                    val newNode = MindMapNode(text = "Tópico irmão")
                    commitDoc(cur.copy(root = MindMapTreeOps.addSibling(cur.root, id, newNode, cur.theme.paletteColors)))
                    selectedIds = setOf(newNode.id)
                    editingNodeId = newNode.id
                    editingTextDraft = ""
                },
                onQuickDelete = { id ->
                    val cur = latestDoc
                    if (id != cur.root.id) {
                        val nextRoot = MindMapTreeOps.deleteNodes(cur.root, setOf(id))
                        commitDoc(cur.copy(root = nextRoot))
                        selectedIds = setOf(nextRoot.id)
                    }
                },
                onQuickProperties = { id ->
                    selectedIds = setOf(id)
                    showPropertiesSidebar = !showPropertiesSidebar
                },
                onQuickColor = { id, col ->
                    val cur = latestDoc
                    commitDoc(MindMapStyleManager.applyStyleToNode(cur, id) { it.copy(fillColor = col, branchColor = col) })
                },
                onQuickEmoji = { id, em ->
                    val cur = latestDoc
                    commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, id) { n ->
                        val next = if (em in n.emojis) n.emojis - em else listOf(em) + n.emojis
                        n.copy(emojis = next)
                    }))
                },
                onQuickFocus = { id ->
                    if (id != currentDoc.root.id) {
                        focusedBranchId = if (focusedBranchId == id) null else id
                        pan = Offset.Zero
                    }
                },
            )
            }

            val topSafeOffset = if (toolbarDock == MindMapDockEdge.TOP) 68.dp else 10.dp

            // Barra compacta de Progresso de Estudo / Edital (aparece quando há tópicos com tarefa ou status ✅/⚠️/⏳)
            val studyStats = remember(displayDoc.root) {
                val all = MindMapTreeOps.collectAllNodes(displayDoc.root).drop(1)
                val tracked = all.filter { n ->
                    n.task != null || n.emojis.any { it == "✅" || it == "⚠️" || it == "⏳" }
                }
                val done = tracked.count { n -> n.task?.completed == true || "✅" in n.emojis }
                done to tracked.size
            }
            if (studyStats.second > 0 && focusedBranchId == null && !searchPanelOpen && !presentationMode) {
                val pct = ((studyStats.first * 100f) / studyStats.second.coerceAtLeast(1)).toInt().coerceIn(0, 100)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    tonalElevation = 4.dp,
                    modifier = Modifier.align(Alignment.TopStart).padding(top = topSafeOffset, start = 12.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Progresso: $pct% (${studyStats.first}/${studyStats.second})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        LinearProgressIndicator(
                            progress = { (studyStats.first.toFloat() / studyStats.second.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.width(64.dp).height(5.dp),
                            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                    }
                }
            }

            if (focusedBranchId != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    tonalElevation = 4.dp,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = topSafeOffset),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Default.FilterCenterFocus, null, Modifier.size(16.dp))
                        Text("Foco: ${displayDoc.root.text}", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(
                            onClick = { focusedBranchId = null; pan = Offset.Zero },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) { Text("Sair do foco") }
                    }
                }
            }

            // Barra de pesquisa flutuante
            if (searchPanelOpen) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topSafeOffset, start = 12.dp, end = 12.dp, bottom = 12.dp)
                        .fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it; activeMatchIndex = 0 },
                                placeholder = { Text("Buscar tópico, nota ou #tag...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            if (searchMatches.isNotEmpty()) {
                                Text("${activeMatchIndex + 1}/${searchMatches.size}", Modifier.padding(horizontal = 6.dp))
                                IconButton(onClick = {
                                    activeMatchIndex = (activeMatchIndex + 1) % searchMatches.size
                                    val target = searchMatches[activeMatchIndex]
                                    layoutResult.nodeById[target.id]?.let { pos ->
                                        pan = Offset(-(pos.x + pos.width / 2f) * scale, -(pos.y + pos.height / 2f) * scale)
                                    }
                                }) { Icon(Icons.Default.KeyboardArrowDown, "Próximo") }
                            }
                            IconButton(onClick = { searchPanelOpen = false }) { Icon(Icons.Default.Close, "Fechar") }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            MindMapFilterMode.entries.forEach { fm ->
                                FilterChip(
                                    selected = filterMode == fm,
                                    onClick = { filterMode = fm; activeMatchIndex = 0 },
                                    label = { Text(fm.label) },
                                )
                            }
                        }
                    }
                }
            }

            // Aviso de modo relação cruzada, seleção múltipla ou escrita S Pen
            if (crossRelationStartId != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = topSafeOffset),
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Toque no tópico de destino para criar relação")
                        Spacer(Modifier.width(8.dp))
                        IconButton(onClick = { crossRelationStartId = null }, modifier = Modifier.size(20.dp)) {
                            Icon(Icons.Default.Close, null, Modifier.size(16.dp))
                        }
                    }
                }
            } else if (toolMode != MindMapToolMode.SELECT_AND_NAVIGATE) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    tonalElevation = 4.dp,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = topSafeOffset),
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val modeLabel = when (toolMode) {
                            MindMapToolMode.INK_PEN -> "Caneta S Pen"
                            MindMapToolMode.INK_HIGHLIGHTER -> "Marca-texto"
                            MindMapToolMode.INK_ERASER -> "Borracha"
                            else -> ""
                        }
                        Text(modeLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        if (toolMode != MindMapToolMode.INK_ERASER) {
                            listOf(0xFF2563EB.toInt(), 0xFFDC2626.toInt(), 0xFF059669.toInt(), 0xFFD97706.toInt(), 0xFF0F172A.toInt()).forEach { c ->
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color(c))
                                        .border(if (inkColor == c) 2.dp else 0.dp, Color.White, CircleShape)
                                        .clickable { inkColor = c }
                                )
                            }
                            listOf(2f, 3.5f, 6f, 9f).forEach { w ->
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (inkWidth == w) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent)
                                        .clickable { inkWidth = w },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size((w * 1.4f).coerceIn(4f, 14f).dp)
                                            .clip(CircleShape)
                                            .background(Color(inkColor))
                                    )
                                }
                            }
                        }
                        IconButton(
                            enabled = currentDoc.inkStrokes.isNotEmpty(),
                            onClick = {
                                val cur = latestDoc
                                val last = cur.inkStrokes.lastOrNull() ?: return@IconButton
                                inkRedoStack.add(last)
                                commitDoc(cur.copy(inkStrokes = cur.inkStrokes.dropLast(1)))
                            },
                            modifier = Modifier.size(28.dp),
                        ) { Icon(Icons.AutoMirrored.Filled.Undo, "Desfazer traço", Modifier.size(16.dp)) }
                        IconButton(
                            enabled = inkRedoStack.isNotEmpty(),
                            onClick = {
                                val cur = latestDoc
                                val restored = inkRedoStack.removeAt(inkRedoStack.lastIndex)
                                commitDoc(cur.copy(inkStrokes = cur.inkStrokes + restored))
                            },
                            modifier = Modifier.size(28.dp),
                        ) { Icon(Icons.AutoMirrored.Filled.Redo, "Refazer traço", Modifier.size(16.dp)) }
                        TextButton(
                            onClick = { toolMode = MindMapToolMode.SELECT_AND_NAVIGATE },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) { Text("Concluir") }
                    }
                }
            } else if (multiSelectMode) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = topSafeOffset),
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Seleção múltipla: ${selectedIds.size} tópico(s)")
                        Spacer(Modifier.width(8.dp))
                        IconButton(onClick = { multiSelectMode = false }, modifier = Modifier.size(20.dp)) {
                            Icon(Icons.Default.Close, null, Modifier.size(16.dp))
                        }
                    }
                }
            } else {
                // Se o tópico selecionado tiver nota vinculada, mostra atalho rápido para abrir
                val selNode = MindMapTreeOps.findNode(currentDoc.root, primarySelectedId)
                val linkedAtt = selNode?.attachments?.firstOrNull { it.linkedNoteId != null }
                if (linkedAtt?.linkedNoteId != null) {
                    AssistChip(
                        onClick = {
                            persistToDb(saveSnapshot = true)
                            onOpenNote(linkedAtt.linkedNoteId)
                        },
                        label = { Text("Abrir nota: ${linkedAtt.label}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Default.Description, null, Modifier.size(16.dp)) },
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = topSafeOffset),
                    )
                }
            }

            // Botão sair da tela cheia
            if (fullscreen) {
                FilledTonalIconButton(
                    onClick = { fullscreen = false },
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                ) { Icon(Icons.Default.FullscreenExit, "Sair da tela cheia") }
            }

            // Sidebar direita limpa e organizada com propriedades do tópico selecionado
            val sidebarTarget = if (showPropertiesSidebar && selectedIds.size == 1) {
                MindMapTreeOps.findNode(currentDoc.root, primarySelectedId)
            } else null

            if (sidebarTarget != null) {
                MindMapNodePropertiesSidebar(
                    node = sidebarTarget,
                    isRoot = sidebarTarget.id == currentDoc.root.id,
                    allNotes = allNotes,
                    onUpdateNode = { updated ->
                        val cur = latestDoc
                        commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, sidebarTarget.id) { updated }))
                    },
                    onApplyStyleScope = { scopeIdx, transform ->
                        val cur = latestDoc
                        val next = when (scopeIdx) {
                            1 -> MindMapStyleManager.applyStyleToMap(cur, transform)
                            else -> MindMapStyleManager.applyStyleToNode(cur, sidebarTarget.id, transform)
                        }
                        commitDoc(next)
                    },
                    onPickImage = {
                        inspectorNodeId = sidebarTarget.id
                        imagePicker.launch("image/*")
                    },
                    onPickPdf = {
                        inspectorNodeId = sidebarTarget.id
                        pdfOrFilePicker.launch(arrayOf("application/pdf", "*/*"))
                    },
                    onOpenLinkedNote = { targetNoteId ->
                        persistToDb(saveSnapshot = true)
                        showPropertiesSidebar = false
                        onOpenNote(targetNoteId)
                    },
                    onCreateLinkedNote = {
                        val cur = latestDoc
                        val target = MindMapTreeOps.findNode(cur.root, sidebarTarget.id) ?: sidebarTarget
                        val subMd = MindMapImportExport.toMarkdown(cur.copy(title = target.text, root = target))
                        val fullMd = buildString {
                            if (target.noteBody.isNotBlank()) {
                                appendLine(target.noteBody.trim())
                                appendLine()
                            }
                            append(subMd)
                        }
                        scope.launch {
                            val newId = vm.createNoteFromMarkdown(target.text, fullMd)
                            val ref = NodeAttachmentRef(
                                kind = "NOTE_LINK",
                                label = target.text,
                                uriOrPath = "dlnotes://note/$newId",
                                linkedNoteId = newId,
                            )
                            val updatedDoc = cur.copy(
                                root = MindMapTreeOps.updateNode(cur.root, target.id) {
                                    it.copy(attachments = it.attachments + ref)
                                }
                            )
                            commitDoc(updatedDoc)
                            persistToDb(saveSnapshot = true)
                            showPropertiesSidebar = false
                            onOpenNote(newId)
                        }
                    },
                    onClose = { showPropertiesSidebar = false },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(
                            top = if (toolbarDock == MindMapDockEdge.TOP) 76.dp else 10.dp,
                            bottom = if (toolbarDock == MindMapDockEdge.BOTTOM) 84.dp else 10.dp,
                            end = if (toolbarDock == MindMapDockEdge.RIGHT) 72.dp else 8.dp,
                        ),
                )
            }

            // Controle de escala rápido
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = when {
                            sidebarTarget != null -> if (toolbarDock == MindMapDockEdge.RIGHT) 396.dp else 332.dp
                            toolbarDock == MindMapDockEdge.RIGHT -> 76.dp
                            else -> 12.dp
                        },
                        bottom = if (toolbarDock == MindMapDockEdge.BOTTOM) 84.dp else 16.dp,
                    ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                    IconButton(onClick = { scale = (scale - 0.15f).coerceAtLeast(0.25f) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Remove, "Afastar", Modifier.size(16.dp))
                    }
                    Text("${(scale * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    IconButton(onClick = { scale = (scale + 0.15f).coerceAtMost(3f) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Add, "Aproximar", Modifier.size(16.dp))
                    }
                }
            }

            // Modo Apresentação (Slides passo a passo estilo XMind Pitch)
            if (presentationMode) {
                val slides = remember(displayDoc.root) { MindMapTreeOps.collectAllNodes(displayDoc.root) }
                val safeIdx = presentationIndex.coerceIn(0, (slides.size - 1).coerceAtLeast(0))
                val slideNode = slides.getOrNull(safeIdx)

                LaunchedEffect(presentationMode, safeIdx, slideNode?.id) {
                    if (slideNode != null) {
                        selectedIds = setOf(slideNode.id)
                        layoutResult.nodeById[slideNode.id]?.let { pos ->
                            val targetScale = 1.2f
                            scale = targetScale
                            pan = Offset(-(pos.x + pos.width / 2f) * targetScale, -(pos.y + pos.height / 2f) * targetScale)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 8.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        IconButton(
                            enabled = safeIdx > 0,
                            onClick = { presentationIndex = (safeIdx - 1).coerceAtLeast(0) },
                        ) { Icon(Icons.Default.ChevronLeft, "Slide anterior") }
                        Text(
                            text = "${safeIdx + 1} / ${slides.size.coerceAtLeast(1)}  •  ${slideNode?.text.orEmpty()}",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 260.dp),
                        )
                        IconButton(
                            enabled = safeIdx < slides.lastIndex,
                            onClick = { presentationIndex = (safeIdx + 1).coerceAtMost(slides.lastIndex) },
                        ) { Icon(Icons.Default.ChevronRight, "Próximo slide") }
                        TextButton(onClick = { presentationMode = false; fitMapToScreen() }) {
                            Text("Sair")
                        }
                    }
                }
            }

            // Barra de ferramentas móvel nativa (pressione e segure para mover e fixar no topo, base ou laterais)
            if (!presentationMode) {
            val dockAlignment = when (toolbarDock) {
                MindMapDockEdge.BOTTOM -> Alignment.BottomCenter
                MindMapDockEdge.TOP -> Alignment.TopCenter
                MindMapDockEdge.LEFT -> Alignment.CenterStart
                MindMapDockEdge.RIGHT -> Alignment.CenterEnd
            }
            val isVerticalBar = toolbarDock == MindMapDockEdge.LEFT || toolbarDock == MindMapDockEdge.RIGHT
            val barShape = RoundedCornerShape(24.dp)

            Surface(
                shape = barShape,
                tonalElevation = 6.dp,
                shadowElevation = if (toolbarDragging) 12.dp else 6.dp,
                modifier = Modifier
                    .align(dockAlignment)
                    .offset { IntOffset(toolbarOffset.x.roundToInt(), toolbarOffset.y.roundToInt()) }
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .then(
                        if (toolbarDragging) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, barShape)
                        else Modifier
                    )
                    .pointerInput(viewportSize, toolbarDock) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                toolbarDragging = true
                                toolbarOffset = Offset.Zero
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                toolbarOffset += dragAmount
                            },
                            onDragEnd = {
                                val w = viewportSize.width.toFloat().coerceAtLeast(300f)
                                val h = viewportSize.height.toFloat().coerceAtLeast(300f)
                                val baseCenter = when (toolbarDock) {
                                    MindMapDockEdge.BOTTOM -> Offset(w / 2f, h - 42f)
                                    MindMapDockEdge.TOP -> Offset(w / 2f, 42f)
                                    MindMapDockEdge.LEFT -> Offset(42f, h / 2f)
                                    MindMapDockEdge.RIGHT -> Offset(w - 42f, h / 2f)
                                }
                                val finalPos = baseCenter + toolbarOffset
                                val dTop = finalPos.y
                                val dBottom = h - finalPos.y
                                val dLeft = finalPos.x
                                val dRight = w - finalPos.x
                                val minDist = minOf(dTop, dBottom, dLeft, dRight)
                                val nextDock = when (minDist) {
                                    dTop -> MindMapDockEdge.TOP
                                    dLeft -> MindMapDockEdge.LEFT
                                    dRight -> MindMapDockEdge.RIGHT
                                    else -> MindMapDockEdge.BOTTOM
                                }
                                toolbarDock = nextDock
                                mindMapPrefs.edit().putString("toolbar_dock", nextDock.name).apply()
                                toolbarOffset = Offset.Zero
                                toolbarDragging = false
                            },
                            onDragCancel = {
                                toolbarOffset = Offset.Zero
                                toolbarDragging = false
                            },
                        )
                    },
            ) {
                val btnMod = Modifier.size(34.dp)
                val icoMod = Modifier.size(19.dp)
                val barButtons: @Composable () -> Unit = {
                    com.daniellucas.dlnotes.ui.TipIconButton(
                        label = "Adicionar tópico irmão (mesmo nível)",
                        modifier = btnMod,
                        onClick = {
                            val cur = latestDoc
                            val newNode = MindMapNode(text = "Tópico irmão")
                            commitDoc(cur.copy(root = MindMapTreeOps.addSibling(cur.root, primarySelectedId, newNode, cur.theme.paletteColors)))
                            selectedIds = setOf(newNode.id)
                        },
                    ) { Icon(Icons.Default.SubdirectoryArrowRight, "Adicionar tópico irmão", icoMod) }

                    com.daniellucas.dlnotes.ui.TipIconButton(
                        label = "Adicionar subtópico (filho)",
                        modifier = btnMod,
                        onClick = {
                            val cur = latestDoc
                            val newNode = MindMapNode(text = "Subtópico")
                            commitDoc(cur.copy(root = MindMapTreeOps.addChild(cur.root, primarySelectedId, newNode, cur.theme.paletteColors)))
                            selectedIds = setOf(newNode.id)
                        },
                    ) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Adicionar subtópico", icoMod) }

                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            val cur = latestDoc
                            val (nextRoot, dupId) = MindMapTreeOps.duplicateNode(cur.root, primarySelectedId)
                            if (dupId != null) {
                                commitDoc(cur.copy(root = nextRoot))
                                selectedIds = setOf(dupId)
                            }
                        },
                    ) { Icon(Icons.Default.ContentCopy, "Duplicar", icoMod) }

                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            clipboardNode = MindMapTreeOps.findNode(latestDoc.root, primarySelectedId)?.let {
                                MindMapTreeOps.cloneSubtreeWithNewIds(it)
                            }
                            Toast.makeText(ctx, "Tópico copiado", Toast.LENGTH_SHORT).show()
                        },
                    ) { Icon(Icons.Default.CopyAll, "Copiar", icoMod) }

                    if (clipboardNode != null) {
                        IconButton(
                            modifier = btnMod,
                            onClick = {
                                val cur = latestDoc
                                val pasted = MindMapTreeOps.cloneSubtreeWithNewIds(clipboardNode!!)
                                commitDoc(cur.copy(root = MindMapTreeOps.addChild(cur.root, primarySelectedId, pasted, cur.theme.paletteColors)))
                                selectedIds = setOf(pasted.id)
                            },
                        ) { Icon(Icons.Default.ContentPaste, "Colar", icoMod) }
                    }

                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            val cur = latestDoc
                            val toDelete = selectedIds - cur.root.id
                            if (toDelete.isEmpty()) {
                                Toast.makeText(ctx, "O tópico central não pode ser excluído", Toast.LENGTH_SHORT).show()
                            } else {
                                val nextRoot = MindMapTreeOps.deleteNodes(cur.root, toDelete)
                                commitDoc(cur.copy(root = nextRoot))
                                selectedIds = setOf(nextRoot.id)
                                if (inspectorNodeId in toDelete) inspectorNodeId = null
                            }
                        },
                    ) { Icon(Icons.Default.DeleteOutline, "Excluir", icoMod) }

                    IconButton(modifier = btnMod, onClick = { crossRelationStartId = primarySelectedId }) {
                        Icon(Icons.Default.Timeline, "Relação cruzada", icoMod)
                    }

                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            if (selectedIds.isNotEmpty()) {
                                val cur = latestDoc
                                val existing = cur.boundaries.firstOrNull { b -> selectedIds.any { it in b.nodeIds } }
                                if (existing != null) {
                                    commitDoc(cur.copy(boundaries = cur.boundaries.filterNot { it.id == existing.id }))
                                    Toast.makeText(ctx, "Limite removido", Toast.LENGTH_SHORT).show()
                                } else {
                                    commitDoc(cur.copy(boundaries = cur.boundaries + NodeBoundary(nodeIds = selectedIds.toList())))
                                }
                            }
                        },
                    ) { Icon(Icons.Default.SelectAll, "Agrupar / Remover limite", icoMod) }

                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            if (selectedIds.isNotEmpty()) {
                                summaryDraft = "Resumo"
                                summaryDialogOpen = true
                            }
                        },
                    ) { Icon(Icons.Default.Summarize, "Resumo do ramo", icoMod) }

                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            val cur = latestDoc
                            commitDoc(cur.copy(root = MindMapTreeOps.moveSiblingOrder(cur.root, primarySelectedId, -1)))
                        },
                    ) { Icon(Icons.Default.ArrowUpward, "Mover tópico para cima", icoMod) }

                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            val cur = latestDoc
                            commitDoc(cur.copy(root = MindMapTreeOps.moveSiblingOrder(cur.root, primarySelectedId, 1)))
                        },
                    ) { Icon(Icons.Default.ArrowDownward, "Mover tópico para baixo", icoMod) }

                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            val cur = latestDoc
                            commitDoc(cur.copy(floatingBoxes = cur.floatingBoxes + FloatingTextBox()))
                        },
                    ) { Icon(Icons.AutoMirrored.Filled.StickyNote2, "Caixa flutuante", icoMod) }

                    var showMapInsertTable by remember { mutableStateOf(false) }
                    var editingMapTableRows by remember { mutableStateOf<List<List<String>>?>(null) }
                    var editingMapTableTargetId by remember { mutableStateOf<String?>(null) }
                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            val selNode = MindMapTreeOps.findNode(latestDoc.root, primarySelectedId)
                            val existing = selNode?.noteBody?.let { com.daniellucas.dlnotes.ui.parseMarkdownTable(it) }
                            if (existing != null) {
                                editingMapTableTargetId = selNode.id
                                editingMapTableRows = existing
                            } else {
                                showMapInsertTable = true
                            }
                        },
                    ) { Icon(Icons.Default.TableChart, "Inserir / editar tabela", icoMod) }
                    if (showMapInsertTable) {
                        com.daniellucas.dlnotes.ui.InsertTableDialog(
                            onConfirm = { r, c ->
                                showMapInsertTable = false
                                val initRows = List(r) { ri -> List(c) { ci -> if (ri == 0) "Coluna ${ci + 1}" else "" } }
                                val md = com.daniellucas.dlnotes.ui.tableToMarkdown(initRows)
                                val cur = latestDoc
                                val newNode = MindMapNode(text = "Tabela", noteBody = md)
                                commitDoc(cur.copy(root = MindMapTreeOps.addChild(cur.root, primarySelectedId, newNode, cur.theme.paletteColors)))
                                selectedIds = setOf(newNode.id)
                                editingMapTableTargetId = newNode.id
                                editingMapTableRows = initRows
                            },
                            onDismiss = { showMapInsertTable = false }
                        )
                    }
                    editingMapTableRows?.let { initRows ->
                        com.daniellucas.dlnotes.ui.MindMapTableEditorDialog(
                            initialRows = initRows,
                            onSave = { savedRows ->
                                val md = com.daniellucas.dlnotes.ui.tableToMarkdown(savedRows)
                                val cur = latestDoc
                                val targetId = editingMapTableTargetId ?: primarySelectedId
                                commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, targetId) { nd ->
                                    nd.copy(noteBody = md)
                                }))
                                editingMapTableRows = null
                                editingMapTableTargetId = null
                            },
                            onDismiss = {
                                editingMapTableRows = null
                                editingMapTableTargetId = null
                            }
                        )
                    }

                    IconButton(modifier = btnMod, onClick = { multiSelectMode = !multiSelectMode }) {
                        Icon(
                            Icons.Default.Checklist,
                            "Seleção múltipla",
                            icoMod,
                            tint = if (multiSelectMode) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                        )
                    }

                    val targetNodesForCollapse = remember(currentDoc.root, selectedIds) {
                        val subRoots = if (selectedIds.isNotEmpty() && selectedIds != setOf(currentDoc.root.id)) {
                            selectedIds.mapNotNull { MindMapTreeOps.findNode(currentDoc.root, it) }
                        } else {
                            listOf(currentDoc.root)
                        }
                        subRoots.flatMap { MindMapTreeOps.collectAllNodes(it) }.filter { it.children.isNotEmpty() }
                    }
                    val anyTargetCollapsed = targetNodesForCollapse.any { it.collapsed }
                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            val cur = latestDoc
                            val hasSpecificSelection = selectedIds.isNotEmpty() && selectedIds != setOf(cur.root.id)
                            val subRoots = if (hasSpecificSelection) {
                                selectedIds.mapNotNull { MindMapTreeOps.findNode(cur.root, it) }
                            } else {
                                listOf(cur.root)
                            }
                            val collapsible = subRoots.flatMap { MindMapTreeOps.collectAllNodes(it) }.filter { it.children.isNotEmpty() }
                            if (collapsible.isEmpty()) {
                                Toast.makeText(ctx, "Este tópico não possui subtópicos para expandir ou recolher", Toast.LENGTH_SHORT).show()
                            } else {
                                val shouldExpand = collapsible.any { it.collapsed }
                                var nextRoot = cur.root
                                if (hasSpecificSelection) {
                                    selectedIds.forEach { selId ->
                                        nextRoot = MindMapTreeOps.setSubtreeCollapsed(nextRoot, selId, !shouldExpand)
                                    }
                                    Toast.makeText(ctx, if (shouldExpand) "Tópico e subtópicos expandidos" else "Tópico e subtópicos recolhidos", Toast.LENGTH_SHORT).show()
                                } else {
                                    nextRoot = MindMapTreeOps.setAllCollapsed(nextRoot, !shouldExpand)
                                    Toast.makeText(ctx, if (shouldExpand) "Tudo expandido" else "Tudo recolhido", Toast.LENGTH_SHORT).show()
                                }
                                commitDoc(cur.copy(root = nextRoot))
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (anyTargetCollapsed) Icons.Default.UnfoldMore else Icons.Default.UnfoldLess,
                            contentDescription = if (anyTargetCollapsed) "Expandir" else "Recolher",
                            modifier = icoMod,
                        )
                    }

                    // Ferramentas de S Pen / Desenho livre sobre o mapa (mesmos ícones das Notas)
                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            toolMode = if (toolMode == MindMapToolMode.INK_PEN) MindMapToolMode.SELECT_AND_NAVIGATE else MindMapToolMode.INK_PEN
                            if (toolMode != MindMapToolMode.SELECT_AND_NAVIGATE) showPropertiesSidebar = false
                        },
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (toolMode == MindMapToolMode.INK_PEN) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .padding(3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            PenIllustration(PenType.BALLPOINT, Color(inkColor))
                        }
                    }
                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            toolMode = if (toolMode == MindMapToolMode.INK_HIGHLIGHTER) MindMapToolMode.SELECT_AND_NAVIGATE else MindMapToolMode.INK_HIGHLIGHTER
                            if (toolMode != MindMapToolMode.SELECT_AND_NAVIGATE) showPropertiesSidebar = false
                        },
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (toolMode == MindMapToolMode.INK_HIGHLIGHTER) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .padding(3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            PenIllustration(PenType.HIGHLIGHTER, Color(inkColor))
                        }
                    }
                    IconButton(
                        modifier = btnMod,
                        onClick = {
                            toolMode = if (toolMode == MindMapToolMode.INK_ERASER) MindMapToolMode.SELECT_AND_NAVIGATE else MindMapToolMode.INK_ERASER
                            if (toolMode != MindMapToolMode.SELECT_AND_NAVIGATE) showPropertiesSidebar = false
                        },
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (toolMode == MindMapToolMode.INK_ERASER) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .padding(3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            PenIllustration(PenType.ERASER, Color(0xFFF472B6))
                        }
                    }
                }

                if (isVerticalBar) {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 580.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp, horizontal = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) { barButtons() }
                } else {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                    ) { barButtons() }
                }
            }
            }
        }
    }

    // Edição rápida de texto do tópico
    if (editingNodeId != null) {
        val targetId = editingNodeId!!
        AlertDialog(
            onDismissRequest = { editingNodeId = null },
            title = { Text("Editar tópico") },
            text = {
                OutlinedTextField(
                    value = editingTextDraft,
                    onValueChange = { editingTextDraft = it },
                    placeholder = { Text("Digite o nome do tópico...") },
                    singleLine = false,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    val cur = latestDoc
                    val clean = editingTextDraft.trim().ifBlank { "Tópico" }
                    var nextDoc = cur.copy(
                        root = MindMapTreeOps.updateNode(cur.root, targetId) { it.copy(text = clean) }
                    )
                    if (targetId == cur.root.id) nextDoc = nextDoc.copy(title = clean)
                    commitDoc(nextDoc)
                    editingNodeId = null
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton({ editingNodeId = null }) { Text("Cancelar") } }
        )
    }

    // Edição de caixa flutuante
    if (editingFloatingBox != null) {
        val box = editingFloatingBox!!
        var txt by remember(box.id) { mutableStateOf(box.text) }
        AlertDialog(
            onDismissRequest = { editingFloatingBox = null },
            title = { Text("Caixa de texto flutuante") },
            text = { OutlinedTextField(value = txt, onValueChange = { txt = it }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    commitDoc(currentDoc.copy(floatingBoxes = currentDoc.floatingBoxes.map { if (it.id == box.id) it.copy(text = txt) else it }))
                    editingFloatingBox = null
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    commitDoc(currentDoc.copy(floatingBoxes = currentDoc.floatingBoxes.filterNot { it.id == box.id }))
                    editingFloatingBox = null
                }) { Text("Excluir") }
            }
        )
    }

    // Inspector Sheet
    if (inspectorNodeId != null) {
        val target = MindMapTreeOps.findNode(currentDoc.root, inspectorNodeId!!)
        if (target != null) {
            MindMapNodeInspectorSheet(
                node = target,
                isRoot = target.id == currentDoc.root.id,
                allNotes = allNotes,
                onUpdateNode = { updated ->
                    commitDoc(currentDoc.copy(root = MindMapTreeOps.updateNode(currentDoc.root, target.id) { updated }))
                },
                onApplyStyleScope = { scopeIdx, transform ->
                    val next = when (scopeIdx) {
                        1 -> MindMapStyleManager.applyStyleToBranch(currentDoc, target.id, transform)
                        2 -> MindMapStyleManager.applyStyleToMap(currentDoc, transform)
                        else -> MindMapStyleManager.applyStyleToNode(currentDoc, target.id, transform)
                    }
                    commitDoc(next)
                },
                onPickImage = { imagePicker.launch("image/*") },
                onPickPdf = { pdfOrFilePicker.launch(arrayOf("application/pdf", "*/*")) },
                onOpenLinkedNote = { targetNoteId ->
                    persistToDb(saveSnapshot = true)
                    inspectorNodeId = null
                    onOpenNote(targetNoteId)
                },
                onDismiss = { inspectorNodeId = null },
            )
        }
    }

    if (layoutThemeSheet) {
        MindMapLayoutAndThemeSheet(
            doc = currentDoc,
            appIsDark = appIsDark,
            onPickLayout = { l ->
                val cur = latestDoc
                val clearedRoot = MindMapTreeOps.updateAll(cur.root) { it.copy(manualOffsetX = 0f, manualOffsetY = 0f) }
                commitDoc(cur.copy(layout = l, root = clearedRoot))
                pendingLayoutFit = true
            },
            onPickTheme = { t ->
                commitDoc(MindMapStyleManager.applyTheme(latestDoc, t, appIsDark, preserveEdgeAndSpacing = true))
            },
            onPickEdgeStyle = { es ->
                val cur = latestDoc
                commitDoc(cur.copy(theme = cur.theme.copy(defaultEdgeStyle = es)))
            },
            onChangeSpacing = { h, v ->
                val cur = latestDoc
                commitDoc(cur.copy(theme = cur.theme.copy(nodeSpacingH = h, nodeSpacingV = v)))
            },
            onDismiss = { layoutThemeSheet = false },
        )
    }

    metaInspectNodeId?.let { inspectId ->
        val metaNode = MindMapTreeOps.findNode(currentDoc.root, inspectId)
        if (metaNode != null) {
            AlertDialog(
                onDismissRequest = { metaInspectNodeId = null },
                title = { Text(metaNode.text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (metaNode.noteBody.isNotBlank()) {
                            Text("Nota complementar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(metaNode.noteBody, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (metaNode.comments.isNotEmpty()) {
                            Text("Comentários (${metaNode.comments.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            metaNode.comments.forEach { c ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(c, Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        if (metaNode.attachments.isNotEmpty()) {
                            Text("Anexos e Vínculos", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            metaNode.attachments.forEach { att ->
                                OutlinedButton(
                                    onClick = {
                                        if (att.linkedNoteId != null) {
                                            metaInspectNodeId = null
                                            persistToDb(saveSnapshot = true)
                                            onOpenNote(att.linkedNoteId)
                                        } else if (att.kind == "IMAGE") {
                                            metaInspectNodeId = null
                                            previewImagePath = att.uriOrPath
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("${att.kind}: ${att.label}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        selectedIds = setOf(metaNode.id)
                        metaInspectNodeId = null
                        showPropertiesSidebar = true
                    }) { Text("Editar na Sidebar") }
                },
                dismissButton = { TextButton({ metaInspectNodeId = null }) { Text("Fechar") } }
            )
        }
    }

    if (exportDialogOpen) {
        fun shareFile(file: File, mime: String) {
            runCatching {
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ctx.startActivity(Intent.createChooser(intent, "Compartilhar Mapa Mental"))
            }.onFailure {
                Toast.makeText(ctx, "Nenhum aplicativo disponível para compartilhar.", Toast.LENGTH_SHORT).show()
            }
        }

        AlertDialog(
            onDismissRequest = { exportDialogOpen = false },
            title = { Text("Exportar e Importar") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "PNG (Alta resolução)" to {
                            val f = MindMapImportExport.exportImageFile(ctx, currentDoc, asJpg = false)
                            shareFile(f, "image/png")
                        },
                        "JPG" to {
                            val f = MindMapImportExport.exportImageFile(ctx, currentDoc, asJpg = true)
                            shareFile(f, "image/jpeg")
                        },
                        "JXL (JPEG XL Ultra-compacto)" to {
                            val f = MindMapImportExport.exportJxlFile(ctx, currentDoc)
                            shareFile(f, "image/jxl")
                        },
                        "XMind (.xmind)" to {
                            val f = MindMapImportExport.exportXMindFile(ctx, currentDoc)
                            shareFile(f, "application/vnd.xmind.workbook")
                        },
                        "PDF (Multipágina se grande)" to {
                            val f = MindMapImportExport.exportPdfFile(ctx, currentDoc)
                            shareFile(f, "application/pdf")
                        },
                        "SVG (Vetorial)" to {
                            val f = File(ctx.cacheDir, "mindmap_${System.currentTimeMillis()}.svg")
                            f.writeText(MindMapImportExport.toSvg(currentDoc), Charsets.UTF_8)
                            shareFile(f, "image/svg+xml")
                        },
                        "Markdown (.md)" to {
                            val f = File(ctx.cacheDir, "mindmap_${System.currentTimeMillis()}.md")
                            f.writeText(MindMapImportExport.toMarkdown(currentDoc), Charsets.UTF_8)
                            shareFile(f, "text/markdown")
                        },
                        "OPML (.opml)" to {
                            val f = File(ctx.cacheDir, "mindmap_${System.currentTimeMillis()}.opml")
                            f.writeText(MindMapImportExport.toOpml(currentDoc), Charsets.UTF_8)
                            shareFile(f, "text/xml")
                        },
                        "Texto Estruturado (.txt)" to {
                            val f = File(ctx.cacheDir, "mindmap_${System.currentTimeMillis()}.txt")
                            f.writeText(MindMapImportExport.toStructuredText(currentDoc), Charsets.UTF_8)
                            shareFile(f, "text/plain")
                        },
                    ).forEach { (label, action) ->
                        OutlinedButton(
                            onClick = {
                                exportDialogOpen = false
                                scope.launch(Dispatchers.IO) {
                                    runCatching { action() }.onFailure {
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(ctx, "Erro ao exportar: ${it.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(label) }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Button(
                        onClick = {
                            exportDialogOpen = false
                            importFileLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Importar (.xmind, .opml, .md)") }
                }
            },
            confirmButton = { TextButton({ exportDialogOpen = false }) { Text("Fechar") } }
        )
    }

    if (tasksPanelOpen) {
        val allTaskNodes = remember(currentDoc.root) {
            MindMapTreeOps.collectAllNodes(currentDoc.root)
                .filter { it.task != null }
                .sortedWith(compareBy<MindMapNode> { it.task?.completed == true }.thenBy { if (it.task?.priority in 1..3) it.task!!.priority else 9 })
        }
        AlertDialog(
            onDismissRequest = { tasksPanelOpen = false },
            title = { Text("Tarefas do Mapa (${allTaskNodes.count { it.task?.completed == true }}/${allTaskNodes.size})") },
            text = {
                if (allTaskNodes.isEmpty()) {
                    Text("Nenhuma tarefa criada neste mapa. Selecione um tópico e habilite na aba Tarefa.")
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(allTaskNodes, key = { it.id }) { tn ->
                            val t = tn.task!!
                            ListItem(
                                leadingContent = {
                                    Checkbox(
                                        checked = t.completed,
                                        onCheckedChange = { done ->
                                            val cur = latestDoc
                                            commitDoc(cur.copy(root = MindMapTreeOps.updateNode(cur.root, tn.id) { n ->
                                                val curT = n.task ?: return@updateNode n
                                                n.copy(task = curT.copy(completed = done, progress = if (done) 100 else 0, completedAtMs = if (done) System.currentTimeMillis() else null))
                                            }))
                                        },
                                    )
                                },
                                headlineContent = { Text(tn.text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    val pLabel = when (t.priority) { 1 -> "Alta"; 2 -> "Média"; 3 -> "Baixa"; else -> "Normal" }
                                    val dueLabel = t.dueDateMs?.let { DateFormat.getDateInstance(DateFormat.SHORT).format(Date(it)) } ?: "Sem prazo"
                                    Text("$pLabel • $dueLabel")
                                },
                                modifier = Modifier.clickable {
                                    selectedIds = setOf(tn.id)
                                    layoutResult.nodeById[tn.id]?.let { pos ->
                                        pan = Offset(-(pos.x + pos.width / 2f) * scale, -(pos.y + pos.height / 2f) * scale)
                                    }
                                    tasksPanelOpen = false
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton({ tasksPanelOpen = false }) { Text("Fechar") } }
        )
    }

    if (editingCrossConnection != null) {
        val conn = editingCrossConnection!!
        var connLabel by remember(conn.id) { mutableStateOf(conn.label) }
        AlertDialog(
            onDismissRequest = { editingCrossConnection = null },
            title = { Text("Relação cruzada") },
            text = {
                OutlinedTextField(
                    value = connLabel,
                    onValueChange = { connLabel = it },
                    label = { Text("Rótulo da relação") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    val cur = latestDoc
                    commitDoc(cur.copy(crossConnections = cur.crossConnections.map {
                        if (it.id == conn.id) it.copy(label = connLabel.trim().ifBlank { "Relação" }) else it
                    }))
                    editingCrossConnection = null
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    val cur = latestDoc
                    commitDoc(cur.copy(crossConnections = cur.crossConnections.filterNot { it.id == conn.id }))
                    editingCrossConnection = null
                }) { Text("Excluir", color = MaterialTheme.colorScheme.error) }
            }
        )
    }

    if (previewImagePath != null) {
        val imgPath = previewImagePath!!
        val fullBmp by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = imgPath) {
            value = withContext(Dispatchers.IO) { MindMapImportExport.loadBitmapFromPath(imgPath, 1400) }
        }
        AlertDialog(
            onDismissRequest = { previewImagePath = null },
            title = { Text("Imagem do tópico") },
            text = {
                if (fullBmp != null) {
                    Image(
                        bitmap = fullBmp!!.asImageBitmap(),
                        contentDescription = "Visualização da imagem",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            },
            confirmButton = { TextButton({ previewImagePath = null }) { Text("Fechar") } }
        )
    }

    if (pasteListToMapOpen) {
        AlertDialog(
            onDismissRequest = { pasteListToMapOpen = false },
            title = { Text("Colar lista → Mapa Mental", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Cole tópicos com marcadores ou indentação (espaços/tabs) para gerar subtópicos automaticamente:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pasteListDraft,
                        onValueChange = { pasteListDraft = it },
                        placeholder = { Text("- Direito Administrativo\n  - Atos\n  - Poderes\n- Constitucional") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pasteListDraft.isNotBlank(),
                    onClick = {
                        val nodes = MindMapImportExport.parseIndentedTextToNodes(pasteListDraft)
                        if (nodes.isNotEmpty()) {
                            var nextRoot = latestDoc.root
                            nodes.forEach { n ->
                                nextRoot = MindMapTreeOps.addChild(nextRoot, primarySelectedId, n, latestDoc.theme.paletteColors)
                            }
                            commitDoc(latestDoc.copy(root = nextRoot))
                            Toast.makeText(ctx, "${nodes.size} ramo(s) adicionado(s) ao mapa!", Toast.LENGTH_SHORT).show()
                        }
                        pasteListDraft = ""
                        pasteListToMapOpen = false
                    }
                ) { Text("Gerar tópicos") }
            },
            dismissButton = { TextButton(onClick = { pasteListToMapOpen = false }) { Text("Cancelar") } }
        )
    }

    if (showMindMapFlashcards) {
        val mmCards = remember(currentDoc) {
            val mapTitle = currentDoc.title.ifBlank { currentDoc.root.text }
            com.daniellucas.dlnotes.ui.buildMindMapFlashcards(currentDoc.root).map { fc ->
                com.daniellucas.dlnotes.ui.DeckCard(
                    front = fc.prompt,
                    back = fc.answer,
                    category = mapTitle,
                    sourceNoteId = backingNote?.id ?: currentDoc.id,
                    sourceLabel = "Mapa: $mapTitle",
                    sourcePageIndex = -1,
                )
            }
        }
        com.daniellucas.dlnotes.ui.SendToFlashcardDeckDialog(
            vm = vm,
            cardsToSend = mmCards,
            suggestedDeckTitle = currentDoc.title.ifBlank { currentDoc.root.text },
            onDismiss = { showMindMapFlashcards = false },
            onSent = { _, count ->
                Toast.makeText(ctx, "$count cartão(ões) enviado(s) para o Baralho!", Toast.LENGTH_SHORT).show()
            },
        )
    }

    if (statsVersionsOpen) {
        val stats = remember(currentDoc) { MindMapSearch.computeStats(currentDoc) }
        val versions = remember(currentDoc.id) { MindMapStorage.listVersionSnapshots(ctx, currentDoc.id) }
        AlertDialog(
            onDismissRequest = { statsVersionsOpen = false },
            title = { Text("Informações e Histórico") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tópicos: ${stats.totalNodes} (Profundidade máx.: ${stats.maxDepth})")
                    Text("Tarefas: ${stats.completedTasks} concluídas / ${stats.pendingTasks} pendentes")
                    Text("Anexos: ${stats.totalAttachments} | Relações cruzadas: ${stats.totalCrossConnections}")
                    Text("Etiquetas únicas: ${stats.totalTags}")
                    if (versions.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Text("Versões salvas", fontWeight = FontWeight.Bold)
                        LazyColumn(Modifier.heightIn(max = 180.dp)) {
                            items(versions) { (ts, snap) ->
                                ListItem(
                                    headlineContent = { Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ts))) },
                                    supportingContent = { Text("${MindMapTreeOps.collectAllNodes(snap.root).size} tópicos") },
                                    modifier = Modifier.clickable {
                                        commitDoc(snap)
                                        statsVersionsOpen = false
                                        Toast.makeText(ctx, "Versão restaurada", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ statsVersionsOpen = false }) { Text("Fechar") } }
        )
    }

    if (aiProposalDialog != null) {
        val prop = aiProposalDialog!!
        AlertDialog(
            onDismissRequest = { aiProposalDialog = null },
            title = { Text(prop.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(prop.description)
                    prop.operations.forEach { op ->
                        if (op is MindMapAiOperation.AddChildTopics) {
                            op.topics.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    commitDoc(LocalMindMapAiBridge.applyProposal(currentDoc, prop))
                    aiProposalDialog = null
                }) { Text("Aplicar sugestão") }
            },
            dismissButton = { TextButton({ aiProposalDialog = null }) { Text("Descartar") } }
        )
    }

    if (importNotePickerOpen) {
        AlertDialog(
            onDismissRequest = { importNotePickerOpen = false },
            title = { Text("Importar nota como subtópicos") },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(allNotes.filter { it.deletedAt == null && it.id != currentDoc.id }) { target ->
                        ListItem(
                            headlineContent = { Text(target.title.ifBlank { "Sem título" }) },
                            supportingContent = { Text(target.plain.take(80), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.clickable {
                                val srcText = com.daniellucas.dlnotes.ui.htmlToPlain(target.content).ifBlank { target.plain }
                                val parsed = MindMapImportExport.fromMarkdown(srcText, target.title.ifBlank { "Nota" })
                                val importedBranch = parsed.root.copy(
                                    attachments = listOf(
                                        NodeAttachmentRef(
                                            kind = "NOTE_LINK",
                                            label = target.title.ifBlank { "Nota" },
                                            uriOrPath = "dlnotes://note/${target.id}",
                                            linkedNoteId = target.id,
                                        )
                                    )
                                )
                                commitDoc(
                                    currentDoc.copy(
                                        root = MindMapTreeOps.addChild(
                                            currentDoc.root,
                                            primarySelectedId,
                                            importedBranch,
                                            currentDoc.theme.paletteColors,
                                        )
                                    )
                                )
                                importNotePickerOpen = false
                                Toast.makeText(ctx, "Nota importada e vinculada ao tópico", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton({ importNotePickerOpen = false }) { Text("Fechar") } }
        )
    }

    if (summaryDialogOpen) {
        AlertDialog(
            onDismissRequest = { summaryDialogOpen = false },
            title = { Text("Criar resumo de ramo") },
            text = {
                OutlinedTextField(
                    value = summaryDraft,
                    onValueChange = { summaryDraft = it },
                    label = { Text("Título do resumo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    val cur = latestDoc
                    val label = summaryDraft.trim().ifBlank { "Resumo" }
                    val parentId = MindMapTreeOps.findParent(cur.root, primarySelectedId)?.id ?: cur.root.id
                    commitDoc(
                        cur.copy(
                            summaries = cur.summaries + BranchSummary(
                                parentNodeId = parentId,
                                childIds = selectedIds.toList(),
                                label = label,
                            )
                        )
                    )
                    summaryDialogOpen = false
                }) { Text("Criar") }
            },
            dismissButton = { TextButton({ summaryDialogOpen = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun MindMapOutlineView(
    root: MindMapNode,
    selectedId: String,
    toolbarDock: MindMapDockEdge = MindMapDockEdge.BOTTOM,
    onSelect: (String) -> Unit,
    onEdit: (String) -> Unit,
    onToggleCollapse: (String) -> Unit,
    onToggleTask: (String) -> Unit,
    onAddChild: (String) -> Unit,
    onReparentNode: (String, String) -> Unit,
    onMoveAsSibling: (String, String, Boolean) -> Unit,
) {
    data class FlatItem(val node: MindMapNode, val depth: Int)
    val items = remember(root) {
        val out = mutableListOf<FlatItem>()
        fun walk(n: MindMapNode, d: Int) {
            out += FlatItem(n, d)
            if (!n.collapsed) n.children.forEach { walk(it, d + 1) }
        }
        walk(root, 0)
        out.toList()
    }
    val listState = rememberLazyListState()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dropTargetId by remember { mutableStateOf<String?>(null) }
    var dropKind by remember { mutableStateOf(DropActionKind.CHILD) }

    val blockedIds = remember(draggingId, root) {
        draggingId?.let { id ->
            MindMapTreeOps.findNode(root, id)?.let { MindMapTreeOps.collectSubtreeIds(it) }
        }.orEmpty()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = if (toolbarDock == MindMapDockEdge.TOP) 68.dp else 8.dp,
                    bottom = if (toolbarDock == MindMapDockEdge.BOTTOM) 80.dp else 8.dp,
                    start = if (toolbarDock == MindMapDockEdge.LEFT) 64.dp else 12.dp,
                    end = if (toolbarDock == MindMapDockEdge.RIGHT) 64.dp else 12.dp,
                ),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(items, key = { _, it -> it.node.id }) { _, item ->
                val n = item.node
                val isSel = n.id == selectedId
                val isBeingDragged = n.id == draggingId
                val isValidTarget = draggingId != null && n.id !in blockedIds
                val isActiveTarget = n.id == dropTargetId

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isBeingDragged) 10f else 0f)
                ) {
                    if (isActiveTarget && dropKind == DropActionKind.SIBLING_BEFORE) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (item.depth * 20).dp, bottom = 2.dp)
                                .height(3.dp)
                                .background(Color(0xFF10B981), CircleShape)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        shadowElevation = if (isBeingDragged) 8.dp else 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (item.depth * 20).dp)
                            .graphicsLayer {
                                translationY = if (isBeingDragged) dragOffsetY else 0f
                                alpha = if (isBeingDragged) 0.92f else 1f
                            }
                            .then(
                                when {
                                    isActiveTarget && dropKind == DropActionKind.CHILD ->
                                        Modifier.border(2.dp, Color(0xFF10B981), RoundedCornerShape(12.dp))
                                    isBeingDragged ->
                                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                    isValidTarget ->
                                        Modifier.border(1.dp, Color(0xFF3B82F6).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    else -> Modifier
                                }
                            )
                            .pointerInput(n.id) {
                                detectTapGestures(
                                    onTap = { onSelect(n.id) },
                                    onDoubleTap = { onEdit(n.id) },
                                )
                            }
                            .then(
                                if (item.depth > 0) {
                                    Modifier.pointerInput(n.id, items) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onSelect(n.id)
                                                draggingId = n.id
                                                dragOffsetY = 0f
                                                dropTargetId = null
                                                dropKind = DropActionKind.CHILD
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffsetY += dragAmount.y
                                                val draggedInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == n.id }
                                                if (draggedInfo != null) {
                                                    val draggedCenterY = draggedInfo.offset + draggedInfo.size / 2f + dragOffsetY
                                                    val hoveredInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                                        info.key != n.id &&
                                                            draggedCenterY >= info.offset.toFloat() &&
                                                            draggedCenterY <= (info.offset + info.size).toFloat()
                                                    }
                                                    val candItem = hoveredInfo?.let { items.getOrNull(it.index) }
                                                    if (hoveredInfo != null && candItem != null && candItem.node.id !in blockedIds) {
                                                        dropTargetId = candItem.node.id
                                                        dropKind = if (candItem.depth == 0) {
                                                            DropActionKind.CHILD
                                                        } else {
                                                            val relY = (draggedCenterY - hoveredInfo.offset) / hoveredInfo.size.toFloat().coerceAtLeast(1f)
                                                            when {
                                                                relY < 0.25f -> DropActionKind.SIBLING_BEFORE
                                                                relY > 0.75f -> DropActionKind.SIBLING_AFTER
                                                                else -> DropActionKind.CHILD
                                                            }
                                                        }
                                                    } else {
                                                        dropTargetId = null
                                                    }
                                                }
                                            },
                                            onDragEnd = {
                                                val target = dropTargetId
                                                val kind = dropKind
                                                draggingId = null
                                                dragOffsetY = 0f
                                                dropTargetId = null
                                                dropKind = DropActionKind.CHILD
                                                if (target != null && target !in blockedIds) {
                                                    when (kind) {
                                                        DropActionKind.CHILD -> onReparentNode(n.id, target)
                                                        DropActionKind.SIBLING_BEFORE -> onMoveAsSibling(n.id, target, false)
                                                        DropActionKind.SIBLING_AFTER -> onMoveAsSibling(n.id, target, true)
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                draggingId = null
                                                dragOffsetY = 0f
                                                dropTargetId = null
                                                dropKind = DropActionKind.CHILD
                                            },
                                        )
                                    }
                                } else Modifier
                            ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (n.children.isNotEmpty()) {
                                IconButton(onClick = { onToggleCollapse(n.id) }, modifier = Modifier.size(24.dp)) {
                                    Icon(
                                        imageVector = if (n.collapsed) Icons.Default.ChevronRight else Icons.Default.ExpandMore,
                                        contentDescription = "Expandir/Recolher",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                Spacer(Modifier.width(24.dp))
                            }
                            if (n.task != null) {
                                IconButton(onClick = { onToggleTask(n.id) }, modifier = Modifier.size(24.dp)) {
                                    Icon(
                                        imageVector = if (n.task.completed) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                        contentDescription = "Tarefa",
                                        tint = if (n.task.completed) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Text(
                                text = (n.emojis.firstOrNull()?.let { "$it " } ?: "") + n.text,
                                style = if (item.depth == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                fontWeight = if (item.depth == 0 || n.style.bold) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (n.tags.isNotEmpty()) {
                                Text(
                                    text = n.tags.joinToString(" ") { "#$it" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            IconButton(onClick = { onAddChild(n.id) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Add, "Adicionar subtópico", Modifier.size(16.dp))
                            }
                        }
                    }
                    if (isActiveTarget && dropKind == DropActionKind.SIBLING_AFTER) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (item.depth * 20).dp, top = 2.dp)
                                .height(3.dp)
                                .background(Color(0xFF10B981), CircleShape)
                        )
                    }
                }
            }
        }

        if (draggingId != null) {
            val targetNode = dropTargetId?.let { MindMapTreeOps.findNode(root, it) }
            val bannerText = when {
                targetNode == null -> "Arraste sobre outro tópico (ou Tópico Central) para mover; solte fora para cancelar"
                dropKind == DropActionKind.SIBLING_BEFORE -> "Mover acima de \"${targetNode.text.ifBlank { "Tópico" }}\" (irmão)"
                dropKind == DropActionKind.SIBLING_AFTER -> "Mover abaixo de \"${targetNode.text.ifBlank { "Tópico" }}\" (irmão)"
                targetNode.id == root.id -> "Soltar no Tópico Central (virar tópico principal)"
                else -> "Soltar como filho de \"${targetNode.text.ifBlank { "Tópico" }}\""
            }
            Surface(
                shape = CircleShape,
                color = if (targetNode != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            ) {
                Text(
                    text = bannerText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (targetNode != null) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}
