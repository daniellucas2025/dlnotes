package com.daniellucas.dlnotes.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.daniellucas.dlnotes.data.MindMapMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daniellucas.dlnotes.browser.BrowserActivity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.daniellucas.dlnotes.data.PageStyle
import com.daniellucas.dlnotes.data.Note
import com.daniellucas.dlnotes.data.PaperTemplate
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichText
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditorDefaults
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

private val URL_IN_TEXT = Regex("""(?<![">=/])\b(https?://|www\.)[^\s<>"]+""", RegexOption.IGNORE_CASE)

/** Transforma URLs soltas em <a href> sem mexer nas que já são links. */
fun autoLinkHtml(html: String): String {
    val sb = StringBuilder(); var i = 0; var inAnchor = false
    val tag = Regex("<[^>]+>")
    for (m in tag.findAll(html)) {
        val text = html.substring(i, m.range.first)
        sb.append(if (inAnchor) text else URL_IN_TEXT.replace(text) { r ->
            val raw = r.value.trimEnd('.', ',', ')', ';', '!', '?')
            val tail = r.value.substring(raw.length)
            val href = if (raw.startsWith("www.", true)) "https://$raw" else raw
            "<a href=\"$href\">$raw</a>$tail"
        })
        val t = m.value.lowercase()
        if (t.startsWith("<a ") || t == "<a>") inAnchor = true
        if (t.startsWith("</a")) inAnchor = false
        sb.append(m.value); i = m.range.last + 1
    }
    val rest = html.substring(i)
    sb.append(if (inAnchor) rest else URL_IN_TEXT.replace(rest) { r ->
        val raw = r.value.trimEnd('.', ',', ')', ';', '!', '?')
        val href = if (raw.startsWith("www.", true)) "https://$raw" else raw
        "<a href=\"$href\">$raw</a>${r.value.substring(raw.length)}"
    })
    return sb.toString()
}

private enum class EditorMode { TEXT, PEN, READ }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    vm: NotesViewModel,
    noteId: String?,
    initialText: String?,
    onOpenNote: (String) -> Unit = {},
    onOpenMindMap: (String) -> Unit = onOpenNote,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val folders by vm.folders.collectAsStateWithLifecycle()
    val folderCounts by vm.folderCounts.collectAsStateWithLifecycle()
    val allNotes by vm.notes.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var note by remember { mutableStateOf<Note?>(null) }
    var mode by remember { mutableStateOf(if (noteId == null) EditorMode.TEXT else EditorMode.READ) }
    var lastEditMode by remember { mutableStateOf(EditorMode.PEN) }
    var folderMenu by remember { mutableStateOf(false) }
    var paperMenu by remember { mutableStateOf(false) }
    var insertMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var coverDialog by remember { mutableStateOf(false) }
    var shareDialog by remember { mutableStateOf(false) }
    var pageOrganizerPdf by remember { mutableStateOf<NoteAttachment.PdfItem?>(null) }
    var fullScreenMode by remember { mutableStateOf(false) }
    var pdfSearchOpen by remember { mutableStateOf(false) }
    var pdfSearchQuery by remember { mutableStateOf("") }
    var pdfSearchMatches by remember { mutableStateOf<List<PdfSearchMatch>>(emptyList()) }
    var pdfSearchIndex by remember { mutableIntStateOf(0) }
    var pdfSearching by remember { mutableStateOf(false) }
    var focusCheckId by remember { mutableStateOf<String?>(null) }
    var currentVisiblePdfPage by remember { mutableIntStateOf(0) }
    val notePages = remember(noteId) { mutableStateListOf(0) }
    var initialFingerprint by remember(noteId) { mutableStateOf<String?>(null) }
    var bottomPullPx by remember { mutableFloatStateOf(0f) }
    var pullHapticFired by remember { mutableStateOf(false) }
    val pullThresholdPx = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var targetPdfSearchPage by remember { mutableStateOf<Int?>(null) }
    var shapeFill by remember { mutableStateOf(false) }
    var activeLineStyle by remember { mutableStateOf(StrokeLineStyle.SOLID) }
    var lassoSelectionBounds by remember { mutableStateOf<Rect?>(null) }
    var lassoColorMenu by remember { mutableStateOf(false) }
    var copiedStrokes by remember { mutableStateOf<List<InkStroke>>(emptyList()) }
    var ocrDialogText by remember { mutableStateOf<String?>(null) }
    var ocrRunning by remember { mutableStateOf(false) }
    var pdfSidebarOpen by remember { mutableStateOf(false) }
    var pdfSidebarTab by remember { mutableIntStateOf(0) }
    var pdfOutline by remember { mutableStateOf<List<PdfOutlineEntry>>(emptyList()) }
    var twoPageSpread by remember { mutableStateOf(false) }
    var pdfScrollHorizontal by remember { mutableStateOf(settings.pdfScrollHorizontal) }
    var stickerDialog by remember { mutableStateOf(false) }
    var internalLinkDialog by remember { mutableStateOf(false) }
    var mindMapDialog by remember { mutableStateOf(false) }
    var pdfColorFilterMode by remember { mutableIntStateOf(0) }
    var snapshotMode by remember { mutableStateOf(false) }
    var pomodoroOpen by remember { mutableStateOf(false) }
    var pomodoroRunning by remember { mutableStateOf(false) }
    var pomodoroBreak by remember { mutableStateOf(false) }
    var pomodoroFocusMin by remember { mutableIntStateOf(25) }
    var pomodoroBreakMin by remember { mutableIntStateOf(5) }
    var pomodoroSecondsLeft by remember { mutableIntStateOf(25 * 60) }
    var pomodoroAlarmSound by remember { mutableStateOf("NOTIFY") }
    var pomodoroConfigOpen by remember { mutableStateOf(false) }
    var pomodoroOffset by remember { mutableStateOf(Offset(16f, 16f)) }
    var presentationMode by remember { mutableStateOf(false) }
    var splitNotePickerOpen by remember { mutableStateOf(false) }
    var splitSecondNoteId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val splitSecondNote = remember(splitSecondNoteId, allNotes) { allNotes.firstOrNull { it.id == splitSecondNoteId } }
    var savedElements by remember { mutableStateOf(loadSavedElements(ctx)) }
    var recordingStartMs by remember { mutableLongStateOf(-1L) }
    var activeGuideX by remember { mutableStateOf<Float?>(null) }
    var activeGuideY by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(pomodoroRunning, pomodoroOpen) {
        while (pomodoroOpen && pomodoroRunning) {
            kotlinx.coroutines.delay(1000L)
            if (pomodoroSecondsLeft > 0) {
                pomodoroSecondsLeft--
            } else {
                playPomodoroAlarm(ctx, pomodoroAlarmSound)
                pomodoroBreak = !pomodoroBreak
                pomodoroSecondsLeft = (if (pomodoroBreak) pomodoroBreakMin else pomodoroFocusMin) * 60
            }
        }
    }
    var editingTextBoxId by remember { mutableStateOf<String?>(null) }
    var readOnlyPanMode by remember { mutableStateOf(false) }
    var titleHeaderExpanded by remember { mutableStateOf(false) }
    var focusTitleOnText by remember { mutableStateOf(false) }
    var focusBodyOnText by remember { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val bodyFocus = remember { FocusRequester() }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var zoomLocked by remember { mutableStateOf(false) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var rootBoxBounds by remember { mutableStateOf(Rect.Zero) }
    var editorAreaBounds by remember { mutableStateOf(Rect.Zero) }
    var floatBarOffset by remember { mutableStateOf(Offset(24f, 180f)) }

    fun resolveDockFromRootDrop(rootPoint: Offset) {
        val rb = if (rootBoxBounds.width > 0f && rootBoxBounds.height > 0f) rootBoxBounds else return
        val rx = (rootPoint.x - rb.left) / rb.width
        val ry = (rootPoint.y - rb.top) / rb.height
        val next = when {
            ry < 0.22f -> "TOP"
            ry > 0.78f -> "BOTTOM"
            rx < 0.22f -> "LEFT"
            rx > 0.78f -> "RIGHT"
            else -> "FLOAT"
        }
        if (next == "FLOAT") {
            val eb = if (editorAreaBounds.width > 0f) editorAreaBounds else rb
            val maxX = (eb.width - 140f).coerceAtLeast(16f)
            val maxY = (eb.height - 80f).coerceAtLeast(16f)
            floatBarOffset = Offset(
                (rootPoint.x - eb.left - 80f).coerceIn(8f, maxX),
                (rootPoint.y - eb.top - 24f).coerceIn(8f, maxY)
            )
        }
        if (next != settings.toolbarDock) {
            vm.updateSettings { it.copy(toolbarDock = next) }
        }
    }
    val rich = rememberRichTextState()
    val scope = rememberCoroutineScope()

    // Anexos (PDF, imagens, áudios, checklists) e gravador de voz
    val attachments = remember { mutableStateListOf<NoteAttachment>() }
    LaunchedEffect(noteId, attachments.size) {
        val maxAttPage = attachments.maxOfOrNull { att ->
            when (att) {
                is NoteAttachment.StickerItem -> att.pageIndex
                is NoteAttachment.TextBoxItem -> att.pageIndex
                is NoteAttachment.StudyTapeItem -> att.pageIndex
                is NoteAttachment.LinkItem -> att.pageIndex
                else -> 0
            }
        } ?: 0
        while (notePages.size <= maxAttPage) {
            notePages.add(0)
        }
    }
    var recorder by remember { mutableStateOf<Pair<MediaRecorder, File>?>(null) }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val added = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    uris.map { uri ->
                        val (path, name) = copyUriToAttachments(ctx, uri, "pdf")
                        NoteAttachment.PdfItem(path = path, name = name)
                    }
                }
                attachments.addAll(added)
            }
        }
    }
    val imgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val added = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    uris.map { uri ->
                        val path = copyImageUriToAttachments(ctx, uri)
                        NoteAttachment.ImageItem(path = path)
                    }
                }
                attachments.addAll(added)
            }
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (path, name) = copyUriToAttachments(ctx, uri, "m4a")
            attachments.add(NoteAttachment.AudioItem(path = path, name = name))
        }
    }
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            val scanRes = com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult.fromActivityResultIntent(res.data)
            if (scanRes != null) {
                scope.launch {
                    val scanPdf = scanRes.pdf
                    if (scanPdf != null) {
                        val (path, name) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            copyUriToAttachments(ctx, scanPdf.uri, "pdf")
                        }
                        attachments.add(NoteAttachment.PdfItem(path = path, name = name.ifBlank { "Documento digitalizado.pdf" }))
                    } else {
                        scanRes.pages?.forEach { page ->
                            val (path, _) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                copyUriToAttachments(ctx, page.imageUri, "jpg")
                            }
                            attachments.add(NoteAttachment.ImageItem(path = path, pageIndex = if (attachments.any { it is NoteAttachment.PdfItem }) currentVisiblePdfPage else 0))
                        }
                    }
                }
            }
        }
    }
    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) recorder = runCatching { startVoiceRecording(ctx) }.getOrNull()
    }

    // Estado da S Pen / Caneta com configuração independente por ferramenta
    val strokes = remember { mutableStateListOf<InkStroke>() }
    val redoStack = remember { mutableStateListOf<InkStroke>() }
    var activePen by remember { mutableStateOf(PenType.BALLPOINT) }
    var penBeforeStylusHold by remember { mutableStateOf(PenType.BALLPOINT) }
    var activeShape by remember { mutableStateOf(DrawShape.FREE) }
    var eraserRadius by remember { mutableFloatStateOf(26f) }
    var eraserAreaMode by remember { mutableStateOf(false) }
    var eraseHighlighterOnly by remember { mutableStateOf(false) }
    var lassoRectMode by remember { mutableStateOf(false) }
    var lassoIncludePartial by remember { mutableStateOf(true) }
    val cfg = LocalConfiguration.current
    val isTabletDevice = cfg.smallestScreenWidthDp >= 600 || cfg.screenWidthDp >= 600
    val effectivePenOnly = settings.penOnly || isTabletDevice
    val density = LocalDensity.current
    val toolConfigs = remember {
        mutableStateMapOf<PenType, PenToolConfig>().apply {
            PenType.entries.forEach { put(it, defaultConfigFor(it)) }
        }
    }
    val curConfig = toolConfigs[activePen] ?: defaultConfigFor(activePen)
    val penColor = curConfig.color
    val penWidth = curConfig.width
    val penAlpha = curConfig.alpha
    val straightHighlighter = curConfig.straightLines
    val colorShortcuts = remember { mutableStateListOf(0xFFFACC15.toInt(), 0xFF22C55E.toInt(), 0xFF2563EB.toInt()) }
    val recentColors = remember { mutableStateListOf<Int>() }
    var selectedStrokeIndices by remember { mutableStateOf(emptySet<Int>()) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val favoritePens = remember {
        mutableStateListOf(
            PenPreset(PenType.BALLPOINT, defaultConfigFor(PenType.BALLPOINT).color, PenWidths[1]),
            PenPreset(PenType.FOUNTAIN, defaultConfigFor(PenType.FOUNTAIN).color, PenWidths[1]),
            PenPreset(PenType.HIGHLIGHTER, defaultConfigFor(PenType.HIGHLIGHTER).color, 26f),
        )
    }
    var penStateLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(settings.penStateJson) {
        if (!penStateLoaded && settings.penStateJson.isNotBlank()) {
            deserializePenState(settings.penStateJson)?.let { loaded ->
                activePen = loaded.activePen
                toolConfigs.putAll(loaded.configs)
                if (loaded.shortcuts.isNotEmpty()) { colorShortcuts.clear(); colorShortcuts.addAll(loaded.shortcuts) }
                if (loaded.recents.isNotEmpty()) { recentColors.clear(); recentColors.addAll(loaded.recents) }
                if (loaded.favorites.isNotEmpty()) { favoritePens.clear(); favoritePens.addAll(loaded.favorites) }
            }
            penStateLoaded = true
        }
    }
    fun persistPenState() {
        val json = serializePenState(activePen, toolConfigs, colorShortcuts, recentColors, favoritePens)
        vm.updateSettings { it.copy(penStateJson = json) }
    }
    LaunchedEffect(Unit) {
        SPenController.buttonEvents.collect { evt ->
            when (evt) {
                "ERASER_HOLD_START" -> {
                    if (mode == EditorMode.READ || (mode == EditorMode.TEXT && strokes.isNotEmpty())) {
                        mode = EditorMode.PEN
                    }
                    if (activePen != PenType.ERASER) {
                        penBeforeStylusHold = activePen
                        activePen = PenType.ERASER
                        selectedStrokeIndices = emptySet()
                    }
                }
                "ERASER_HOLD_END" -> {
                    if (activePen == PenType.ERASER && penBeforeStylusHold != PenType.ERASER) {
                        activePen = penBeforeStylusHold
                    }
                }
                "CYCLE_PEN" -> {
                    if (mode != EditorMode.PEN) {
                        mode = EditorMode.PEN
                        lastEditMode = EditorMode.PEN
                    }
                    val curIdx = WritingPenCycle.indexOf(activePen)
                    val nextPen = if (curIdx >= 0) {
                        WritingPenCycle[(curIdx + 1) % WritingPenCycle.size]
                    } else {
                        WritingPenCycle.first()
                    }
                    activePen = nextPen
                    penBeforeStylusHold = nextPen
                    selectedStrokeIndices = emptySet()
                    persistPenState()
                }
            }
        }
    }
    var recSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(recorder) {
        recSeconds = 0
        recordingStartMs = if (recorder != null) System.currentTimeMillis() else -1L
        while (recorder != null) {
            kotlinx.coroutines.delay(1000L)
            recSeconds++
        }
    }

    LaunchedEffect(noteId) {
        val n = noteId?.let { vm.load(it) } ?: vm.newNote(initialText)
        note = n
        rich.setHtml(autoLinkHtml(n.content.ifBlank { n.plain.replace("\n", "<br>") }))
        strokes.clear(); strokes.addAll(deserializeStrokes(n.strokes))
        attachments.clear(); attachments.addAll(deserializeAttachments(n.attachments))
        val firstPdfCfg = attachments.filterIsInstance<NoteAttachment.PdfItem>().firstOrNull()
        if (firstPdfCfg != null) {
            twoPageSpread = firstPdfCfg.twoPageSpread
            pdfScrollHorizontal = firstPdfCfg.scrollHorizontal
            pdfColorFilterMode = firstPdfCfg.colorFilterMode
        } else {
            twoPageSpread = false
            pdfScrollHorizontal = settings.pdfScrollHorizontal
            pdfColorFilterMode = 0
        }
        val initMode = if (attachments.any { it is NoteAttachment.PdfItem } || n.paper.startsWith("asset_pdf:") || n.paper.startsWith("custom_pdf:")) EditorMode.PEN else EditorMode.TEXT
        mode = initMode
        lastEditMode = initMode
        val savedOrder = attachments.filterIsInstance<NoteAttachment.PageOrderItem>().firstOrNull()?.pages
        if (!savedOrder.isNullOrEmpty()) {
            notePages.clear()
            notePages.addAll(savedOrder)
        } else {
            val tplCount = when {
                n.paper.startsWith("asset_pdf:") -> com.daniellucas.dlnotes.data.BuiltInPdfPlanners.findBySpec(n.paper)?.pageCount ?: 1
                n.paper.startsWith("custom_pdf:") -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    getPdfPageCount(n.paper.removePrefix("custom_pdf:")).coerceAtLeast(1)
                }
                else -> 1
            }
            notePages.clear()
            notePages.addAll((0 until tplCount).toList())
        }
        if (n.strokes.isBlank()) {
            val defaultPen = when (settings.penTipStyle) {
                "Ponta fina" -> PenType.FOUNTAIN
                "Esferográfica" -> PenType.BALLPOINT
                "Caligrafia" -> PenType.CALLIGRAPHY
                "Lápis" -> PenType.PENCIL
                "Pincel" -> PenType.BRUSH
                else -> activePen
            }
            activePen = defaultPen
            penBeforeStylusHold = defaultPen
        }
        val fpAtts = serializeAttachments(attachments.filterNot { it is NoteAttachment.PageOrderItem })
        initialFingerprint = listOf(
            n.title,
            htmlToPlain(rich.toHtml()),
            serializeStrokes(strokes),
            fpAtts,
            n.paper,
            n.color.toString(),
            n.cover.toString(),
            n.coverImage,
            n.folderId ?: "",
            n.pinned.toString(),
            n.isLocked.toString(),
            n.bookmarkedPages,
            notePages.joinToString(",")
        ).joinToString("\u0001")
    }
    val n = note ?: return
    val hasPdf = attachments.any { it is NoteAttachment.PdfItem }

    DisposableEffect(Unit) {
        onDispose { recorder?.let { (r, _) -> runCatching { r.stop(); r.release() } } }
    }

    val view = LocalView.current
    DisposableEffect(settings.keepScreenOn, mode) {
        view.keepScreenOn = settings.keepScreenOn && mode != EditorMode.READ
        onDispose { view.keepScreenOn = false }
    }

    fun syncPageOrderAttachment() {
        val idx = attachments.indexOfFirst { it is NoteAttachment.PageOrderItem }
        val order = NoteAttachment.PageOrderItem(pages = notePages.toList())
        if (idx >= 0) attachments[idx] = order else attachments.add(order)
    }

    fun hasRealChanges(): Boolean {
        if (noteId == null) return true
        val init = initialFingerprint ?: return false
        val fpAtts = serializeAttachments(attachments.filterNot { it is NoteAttachment.PageOrderItem })
        val cur = listOf(
            n.title,
            htmlToPlain(rich.toHtml()),
            serializeStrokes(strokes),
            fpAtts,
            n.paper,
            n.color.toString(),
            n.cover.toString(),
            n.coverImage,
            n.folderId ?: "",
            n.pinned.toString(),
            n.isLocked.toString(),
            n.bookmarkedPages,
            notePages.joinToString(",")
        ).joinToString("\u0001")
        return cur != init
    }

    fun current(): Note {
        syncPageOrderAttachment()
        return n.copy(
            content = autoLinkHtml(rich.toHtml()),
            strokes = serializeStrokes(strokes),
            attachments = serializeAttachments(attachments)
        )
    }
    fun saveAndBack() {
        if (hasRealChanges()) vm.save(current())
        onBack()
    }
    BackHandler { saveAndBack() }

    val uriHandler = remember(settings.openLinksInApp) {
        object : UriHandler {
            override fun openUri(uri: String) {
                if (settings.openLinksInApp) BrowserActivity.open(ctx, uri)
                else runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
            }
        }
    }

    val bg = NoteColors.getOrElse(n.color) { Color.Unspecified }
    val paper = runCatching { PaperTemplate.valueOf(n.paper) }.getOrDefault(PaperTemplate.BLANK)
    val builtInPlanner = remember(n.paper) { com.daniellucas.dlnotes.data.BuiltInPdfPlanners.findBySpec(n.paper) }
    val effectivePageAspect = when {
        builtInPlanner != null -> if (builtInPlanner.isLandscape) (841.89f / 595.28f) else (595.28f / 841.89f)
        settings.pageLandscape -> (1f / settings.pageSize.aspectRatio)
        else -> settings.pageSize.aspectRatio
    }
    var lastSyncedPaper by remember(noteId) { mutableStateOf(n.paper) }
    LaunchedEffect(n.paper) {
        if (n.paper != lastSyncedPaper) {
            lastSyncedPaper = n.paper
            val tplCount = when {
                n.paper.startsWith("asset_pdf:") -> com.daniellucas.dlnotes.data.BuiltInPdfPlanners.findBySpec(n.paper)?.pageCount ?: 1
                n.paper.startsWith("custom_pdf:") -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    getPdfPageCount(n.paper.removePrefix("custom_pdf:")).coerceAtLeast(1)
                }
                else -> 1
            }
            notePages.clear()
            notePages.addAll((0 until tplCount).toList())
            syncPageOrderAttachment()
        }
    }
    val baseStyle = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * settings.textScale, lineHeight = 28.sp * settings.textScale) }

    @Composable
    fun EditorPenToolbar() {
        PenToolbar(
            pen = activePen, shape = activeShape, shapeFill = shapeFill, lineStyle = activeLineStyle, straightHighlighter = straightHighlighter,
            color = penColor, width = penWidth, alpha = penAlpha,
            penOnly = effectivePenOnly,
            eraserRadius = eraserRadius,
            eraserAreaMode = eraserAreaMode,
            eraseHighlighterOnly = eraseHighlighterOnly,
            onEraserRadius = { eraserRadius = it },
            onEraserAreaMode = { eraserAreaMode = it },
            onEraseHighlighterOnly = { eraseHighlighterOnly = it },
            lassoRectMode = lassoRectMode,
            lassoIncludePartial = lassoIncludePartial,
            onLassoRectMode = { lassoRectMode = it },
            onLassoIncludePartial = { lassoIncludePartial = it },
            toolConfigs = toolConfigs,
            dock = settings.toolbarDock,
            onDockChange = { d -> vm.updateSettings { it.copy(toolbarDock = d) } },
            onFloatDrag = { delta ->
                val maxX = (boxSize.width - 120f).coerceAtLeast(24f)
                val maxY = (boxSize.height - 90f).coerceAtLeast(24f)
                floatBarOffset = Offset(
                    (floatBarOffset.x + delta.x).coerceIn(8f, maxX),
                    (floatBarOffset.y + delta.y).coerceIn(8f, maxY)
                )
            },
            onDragEndAtRoot = ::resolveDockFromRootDrop,
            fitToText = curConfig.fitToText,
            fitSize = curConfig.fitSize,
            readOnlyPanMode = zoomLocked,
            colorShortcuts = colorShortcuts,
            recentColors = recentColors,
            favorites = favoritePens, hasSelection = selectedStrokeIndices.isNotEmpty(),
            canUndo = strokes.isNotEmpty(), canRedo = redoStack.isNotEmpty(),
            onPen = { activePen = it; if (it != PenType.ERASER) penBeforeStylusHold = it; if (it != PenType.LASSO) selectedStrokeIndices = emptySet(); persistPenState() },
            onShape = { activeShape = it },
            onShapeFill = { shapeFill = it },
            onLineStyle = { activeLineStyle = it },
            onStraightHighlighter = { v -> toolConfigs[activePen] = curConfig.copy(straightLines = v); persistPenState() },
            onFitToText = { v ->
                val targetW = if (v) listOf(14f, 24f, 36f)[curConfig.fitSize] else curConfig.width
                toolConfigs[activePen] = curConfig.copy(fitToText = v, width = targetW)
                persistPenState()
            },
            onFitSize = { sz ->
                val targetW = listOf(14f, 24f, 36f).getOrElse(sz) { 24f }
                toolConfigs[activePen] = curConfig.copy(fitSize = sz, width = targetW)
                persistPenState()
            },
            onToggleReadOnlyPan = { zoomLocked = !zoomLocked },
            onColor = { c ->
                toolConfigs[activePen] = curConfig.copy(color = c)
                recentColors.remove(c)
                recentColors.add(0, c)
                if (recentColors.size > 6) recentColors.removeAt(recentColors.lastIndex)
                persistPenState()
            },
            onSaveColorShortcut = { c ->
                if (c !in colorShortcuts) {
                    if (colorShortcuts.size >= 7) colorShortcuts.removeAt(0)
                    colorShortcuts.add(c)
                    persistPenState()
                }
            },
            onWidth = { w -> toolConfigs[activePen] = curConfig.copy(width = w); persistPenState() },
            onAlpha = { a -> toolConfigs[activePen] = curConfig.copy(alpha = a); persistPenState() },
            onPenOnly = { v -> vm.updateSettings { it.copy(penOnly = v) } },
            onApplyFavorite = { fav ->
                activePen = fav.pen
                toolConfigs[fav.pen] = (toolConfigs[fav.pen] ?: defaultConfigFor(fav.pen)).copy(color = fav.color, width = fav.width)
                if (fav.pen != PenType.LASSO) selectedStrokeIndices = emptySet()
                persistPenState()
            },
            onSaveFavorite = {
                if (activePen != PenType.ERASER && activePen != PenType.LASSO && activePen != PenType.LASER) {
                    val preset = PenPreset(activePen, penColor, penWidth)
                    if (preset !in favoritePens) {
                        if (favoritePens.size >= 4) favoritePens.removeAt(0)
                        favoritePens.add(preset)
                        persistPenState()
                    }
                }
            },
            onRemoveFavorite = { fav ->
                if (favoritePens.remove(fav)) persistPenState()
            },
            onSwitchToText = {
                lastEditMode = EditorMode.TEXT
                focusBodyOnText = true
                mode = EditorMode.TEXT
                keyboard?.show()
            },
            onDeleteSelection = {
                val toKeep = strokes.filterIndexed { i, _ -> i !in selectedStrokeIndices }
                strokes.clear(); strokes.addAll(toKeep)
                selectedStrokeIndices = emptySet()
            },
            onUndo = { selectedStrokeIndices = emptySet(); if (strokes.isNotEmpty()) redoStack.add(strokes.removeAt(strokes.lastIndex)) },
            onRedo = { selectedStrokeIndices = emptySet(); if (redoStack.isNotEmpty()) strokes.add(redoStack.removeAt(redoStack.lastIndex)) },
            onClear = {
                selectedStrokeIndices = emptySet()
                if (eraseHighlighterOnly) {
                    strokes.removeAll { it.pen == PenType.HIGHLIGHTER }
                } else {
                    strokes.clear()
                    redoStack.clear()
                }
            }
        )
    }

    @Composable
    fun ActiveEditorToolbar() {
        if (!settings.showToolbar) return
        when (mode) {
            EditorMode.TEXT -> FormatToolbar(
                rich = rich,
                noteColor = n.color,
                dock = settings.toolbarDock,
                onDockChange = { d -> vm.updateSettings { it.copy(toolbarDock = d) } },
                onFloatDrag = { delta ->
                    val maxX = (boxSize.width - 120f).coerceAtLeast(24f)
                    val maxY = (boxSize.height - 90f).coerceAtLeast(24f)
                    floatBarOffset = Offset(
                        (floatBarOffset.x + delta.x).coerceIn(8f, maxX),
                        (floatBarOffset.y + delta.y).coerceIn(8f, maxY)
                    )
                },
                onDragEndAtRoot = ::resolveDockFromRootDrop,
                colorShortcuts = colorShortcuts,
                recentColors = recentColors,
                onSaveColorShortcut = { c ->
                    if (c !in colorShortcuts) {
                        if (colorShortcuts.size >= 7) colorShortcuts.removeAt(0)
                        colorShortcuts.add(c)
                    }
                    recentColors.remove(c)
                    recentColors.add(0, c)
                    if (recentColors.size > 6) recentColors.removeAt(recentColors.lastIndex)
                    persistPenState()
                },
                onNoteColor = { note = n.copy(color = it) },
                onSwitchToPen = {
                    lastEditMode = EditorMode.PEN
                    keyboard?.hide()
                    focusManager.clearFocus()
                    mode = EditorMode.PEN
                },
                onAddCheck = {
                    if (mode == EditorMode.TEXT) {
                        val txt = rich.annotatedString.text
                        val pos = rich.selection.start.coerceIn(0, txt.length)
                        val atLineStart = pos == 0 || txt.getOrNull(pos - 1) == '\n'
                        rich.addTextAfterSelection(if (atLineStart) "☐ " else "\n☐ ")
                    } else {
                        attachments.add(NoteAttachment.CheckItem(text = ""))
                    }
                }
            )
            EditorMode.PEN -> EditorPenToolbar()
            EditorMode.READ -> {}
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding().onGloballyPositioned { rootBoxBounds = it.boundsInRoot() },
        containerColor = if (bg != Color.Unspecified) bg else MaterialTheme.colorScheme.background,
        topBar = {
            if (!fullScreenMode && !presentationMode) {
            TopAppBar(
                navigationIcon = { IconButton(::saveAndBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } },
                title = {
                    val titleStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { titleHeaderExpanded = !titleHeaderExpanded }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                    ) {
                        Text(
                            text = n.title.ifBlank { "Sem título" },
                            style = titleStyle,
                            color = if (n.title.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            if (titleHeaderExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            "Detalhes do título e pasta",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton({ insertMenu = true }) { Icon(Icons.Default.AttachFile, "Inserir") }
                        DropdownMenu(insertMenu, { insertMenu = false }) {
                            DropdownMenuItem({ Text("Inserir PDF") }, leadingIcon = { Icon(Icons.Default.PictureAsPdf, null) },
                                onClick = { insertMenu = false; pdfPicker.launch(arrayOf("application/pdf")) })
                            DropdownMenuItem({ Text("Inserir imagem") }, leadingIcon = { Icon(Icons.Default.Image, null) },
                                onClick = { insertMenu = false; imgPicker.launch(arrayOf("image/*")) })
                            DropdownMenuItem({ Text("Digitalizar documento") }, leadingIcon = { Icon(Icons.Default.DocumentScanner, null) },
                                onClick = {
                                    insertMenu = false
                                    val act = ctx as? android.app.Activity ?: return@DropdownMenuItem
                                    val opts = com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
                                        .setGalleryImportAllowed(true)
                                        .setPageLimit(20)
                                        .setResultFormats(
                                            com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_PDF,
                                            com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
                                        )
                                        .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                                        .build()
                                    com.google.mlkit.vision.documentscanner.GmsDocumentScanning.getClient(opts)
                                        .getStartScanIntent(act)
                                        .addOnSuccessListener { intentSender ->
                                            scanLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(intentSender).build())
                                        }
                                })
                            DropdownMenuItem({ Text("Gravar áudio") }, leadingIcon = { Icon(Icons.Default.Mic, null) },
                                onClick = {
                                    insertMenu = false
                                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                        if (recorder == null) recorder = runCatching { startVoiceRecording(ctx) }.getOrNull()
                                    } else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                })
                            DropdownMenuItem({ Text("Inserir áudio (arquivo)") }, leadingIcon = { Icon(Icons.Default.AudioFile, null) },
                                onClick = { insertMenu = false; audioPicker.launch(arrayOf("audio/*")) })
                            DropdownMenuItem({ Text("Caixa de seleção") }, leadingIcon = { Icon(Icons.Default.CheckBox, null) },
                                onClick = {
                                    insertMenu = false
                                    if (mode == EditorMode.TEXT) {
                                        val txt = rich.annotatedString.text
                                        val pos = rich.selection.start.coerceIn(0, txt.length)
                                        val atLineStart = pos == 0 || txt.getOrNull(pos - 1) == '\n'
                                        rich.addTextAfterSelection(if (atLineStart) "☐ " else "\n☐ ")
                                    } else {
                                        attachments.add(NoteAttachment.CheckItem(text = ""))
                                    }
                                })
                            DropdownMenuItem({ Text("Nota adesiva / Texto na página") }, leadingIcon = { Icon(Icons.Default.StickyNote2, null) },
                                onClick = {
                                    insertMenu = false
                                    val tb = NoteAttachment.TextBoxItem(pageIndex = 0, text = "")
                                    attachments.add(tb)
                                    editingTextBoxId = tb.id
                                })
                            DropdownMenuItem(
                                { Text("Adesivos & Figuras (${StudyStickers.size})") },
                                leadingIcon = { Icon(Icons.Default.EmojiEmotions, null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = { insertMenu = false; stickerDialog = true }
                            )
                            DropdownMenuItem({ Text("Link interno (página ou nota)") }, leadingIcon = { Icon(Icons.Default.Link, null) },
                                onClick = { insertMenu = false; internalLinkDialog = true })
                            DropdownMenuItem({ Text("Mapa mental (${if (settings.mindMapMode == MindMapMode.MARKDOWN) "Markdown" else "XMind"})") }, leadingIcon = { Icon(Icons.Default.AccountTree, null) },
                                onClick = { insertMenu = false; mindMapDialog = true })
                            DropdownMenuItem({ Text("Converter nota em Mapa Mental") }, leadingIcon = { Icon(Icons.Default.AutoAwesome, null) },
                                onClick = {
                                    insertMenu = false
                                    scope.launch {
                                        val mapId = vm.convertNoteToMindMap(n.copy(content = rich.toHtml()))
                                        onOpenMindMap(mapId)
                                    }
                                })
                            val existingMaps = allNotes.filter { it.docType == "MINDMAP" && it.deletedAt == null }
                            if (existingMaps.isNotEmpty()) {
                                DropdownMenuItem({ Text("Vincular Mapa Mental existente") }, leadingIcon = { Icon(Icons.Default.Link, null) },
                                    onClick = {
                                        insertMenu = false
                                        val firstMap = existingMaps.first()
                                        attachments.add(
                                            NoteAttachment.LinkItem(
                                                pageIndex = 0,
                                                label = "🧠 ${firstMap.title.ifBlank { "Mapa Mental" }}",
                                                targetNoteId = firstMap.id,
                                            )
                                        )
                                    })
                            }
                            if (hasPdf) {
                                DropdownMenuItem({ Text("Recortar trecho do PDF (Snapshot)") }, leadingIcon = { Icon(Icons.Default.Crop, null) },
                                    onClick = { insertMenu = false; snapshotMode = true })
                            }
                            if (vm.copiedSnapshotPath.value != null) {
                                DropdownMenuItem({ Text("Colar recorte copiado") }, leadingIcon = { Icon(Icons.Default.ContentPaste, null) },
                                    onClick = {
                                        insertMenu = false
                                        val p = vm.copiedSnapshotPath.value ?: return@DropdownMenuItem
                                        attachments.add(NoteAttachment.ImageItem(path = p, pageIndex = targetPdfSearchPage ?: 0, widthFraction = 0.45f))
                                    })
                            }
                            HorizontalDivider()
                            DropdownMenuItem({ Text("Exportar como PDF") }, leadingIcon = { Icon(Icons.Default.FileUpload, null) },
                                onClick = {
                                    insertMenu = false
                                    scope.launch { exportAndSharePdf(ctx, n.title, htmlToPlain(rich.toHtml()), attachments, strokes, paperSpec = n.paper) }
                                })
                            DropdownMenuItem({ Text("Compartilhar Pacote (.dlnote)") }, leadingIcon = { Icon(Icons.Default.Share, null) },
                                onClick = {
                                    insertMenu = false
                                    scope.launch {
                                        val curNote = n.copy(
                                            content = rich.toHtml(),
                                            plain = htmlToPlain(rich.toHtml()),
                                            attachments = serializeAttachments(attachments),
                                            strokes = serializeStrokes(strokes)
                                        )
                                        val file = vm.exportDlNote(curNote)
                                        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                                        ctx.startActivity(android.content.Intent.createChooser(
                                            android.content.Intent(android.content.Intent.ACTION_SEND)
                                                .setType("application/octet-stream")
                                                .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                            "Compartilhar Caderno Completo"
                                        ))
                                    }
                                })
                            DropdownMenuItem({ Text("Exportar Markdown (.md)") }, leadingIcon = { Icon(Icons.Default.Description, null) },
                                onClick = {
                                    insertMenu = false
                                    scope.launch { exportAndShareMarkdown(ctx, n.title, htmlToPlain(rich.toHtml()), attachments) }
                                })
                            DropdownMenuItem({ Text("Exportar Imagem (PNG)") }, leadingIcon = { Icon(Icons.Default.Image, null) },
                                onClick = {
                                    insertMenu = false
                                    scope.launch { exportAndSharePng(ctx, n.title, htmlToPlain(rich.toHtml()), attachments, strokes, paperSpec = n.paper) }
                                })
                        }
                    }
                    val firstPdf = attachments.filterIsInstance<NoteAttachment.PdfItem>().firstOrNull()
                    if (firstPdf != null) {
                        IconButton({
                            pdfSearchOpen = !pdfSearchOpen
                            if (!pdfSearchOpen) {
                                pdfSearchQuery = ""
                                pdfSearchMatches = emptyList()
                                targetPdfSearchPage = null
                            }
                        }) {
                            Icon(Icons.Default.Search, "Pesquisar no PDF")
                        }
                    }
                    val hasStudyTapeStrokes = strokes.any { it.pen == PenType.TAPE }
                    if (hasStudyTapeStrokes) {
                        val allRevealed = strokes.filter { it.pen == PenType.TAPE }.all { it.revealed }
                        IconButton({
                            val nextRev = !allRevealed
                            for (i in strokes.indices) {
                                if (strokes[i].pen == PenType.TAPE) {
                                    strokes[i] = strokes[i].copy(revealed = nextRev)
                                }
                            }
                        }) {
                            Icon(
                                if (allRevealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                if (allRevealed) "Ocultar fitas de estudo" else "Revelar fitas de estudo",
                                tint = if (allRevealed) MaterialTheme.colorScheme.primary else LocalContentColor.current
                            )
                        }
                    }
                    IconButton({ pdfSidebarOpen = !pdfSidebarOpen }) {
                        Icon(
                            Icons.Default.ViewSidebar,
                            if (firstPdf != null) "Miniaturas, páginas e sumário" else "Miniaturas e páginas",
                            tint = if (pdfSidebarOpen) MaterialTheme.colorScheme.primary else LocalContentColor.current
                        )
                    }
                    IconButton({
                        if (mode == EditorMode.READ) {
                            mode = lastEditMode
                            if (lastEditMode == EditorMode.TEXT) {
                                focusBodyOnText = true
                                keyboard?.show()
                            }
                        } else {
                            lastEditMode = mode
                            rich.setHtml(autoLinkHtml(rich.toHtml()))
                            if (settings.autoSave) vm.save(current())
                            keyboard?.hide()
                            focusManager.clearFocus()
                            mode = EditorMode.READ
                        }
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            if (mode == EditorMode.READ) "Sair do modo leitura" else "Modo leitura",
                            tint = if (mode == EditorMode.READ) MaterialTheme.colorScheme.primary else LocalContentColor.current
                        )
                    }
                    Box {
                        IconButton({ moreMenu = true }) { Icon(Icons.Default.MoreVert, "Mais opções") }
                        DropdownMenu(moreMenu, { moreMenu = false }) {
                            DropdownMenuItem({ Text(if (n.pinned) "Remover dos favoritos" else "Favorita") },
                                leadingIcon = { Icon(if (n.pinned) Icons.Default.PushPin else Icons.Outlined.PushPin, null) },
                                onClick = { note = n.copy(pinned = !n.pinned); moreMenu = false })
                            DropdownMenuItem({ Text(if (n.isLocked) "Desbloquear nota" else "Bloquear nota") },
                                leadingIcon = { Icon(if (n.isLocked) Icons.Default.LockOpen else Icons.Default.Lock, null) },
                                onClick = { note = n.copy(isLocked = !n.isLocked); moreMenu = false })
                            DropdownMenuItem({ Text("Modelos de página") }, leadingIcon = { Icon(Icons.Default.GridOn, null) },
                                onClick = { moreMenu = false; paperMenu = true })
                            DropdownMenuItem({ Text("Capa da nota") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null) },
                                onClick = { moreMenu = false; coverDialog = true })
                            if (hasPdf) {
                                DropdownMenuItem(
                                    text = { Text(if (pdfScrollHorizontal) "Passar páginas: Vertical" else "Passar páginas: Horizontal (livro)") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null) },
                                    onClick = {
                                        moreMenu = false
                                        val next = !pdfScrollHorizontal
                                        pdfScrollHorizontal = next
                                        val idxPdf = attachments.indexOfFirst { it is NoteAttachment.PdfItem }
                                        if (idxPdf >= 0) {
                                            val curPdf = attachments[idxPdf] as NoteAttachment.PdfItem
                                            attachments[idxPdf] = curPdf.copy(scrollHorizontal = next)
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (twoPageSpread) "Página única" else "2 páginas lado a lado") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null) },
                                    onClick = {
                                        moreMenu = false
                                        val next = !twoPageSpread
                                        twoPageSpread = next
                                        val idxPdf = attachments.indexOfFirst { it is NoteAttachment.PdfItem }
                                        if (idxPdf >= 0) {
                                            val curPdf = attachments[idxPdf] as NoteAttachment.PdfItem
                                            attachments[idxPdf] = curPdf.copy(twoPageSpread = next)
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Filtro PDF: ${pdfColorFilterLabel(pdfColorFilterMode)}") },
                                    leadingIcon = { Icon(Icons.Default.Visibility, null) },
                                    onClick = {
                                        moreMenu = false
                                        val next = (pdfColorFilterMode + 1) % 4
                                        pdfColorFilterMode = next
                                        val idxPdf = attachments.indexOfFirst { it is NoteAttachment.PdfItem }
                                        if (idxPdf >= 0) {
                                            val curPdf = attachments[idxPdf] as NoteAttachment.PdfItem
                                            attachments[idxPdf] = curPdf.copy(colorFilterMode = next)
                                        }
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (splitSecondNoteId != null) "Fechar tela dividida" else "Tela dividida (2ª nota)") },
                                leadingIcon = { Icon(Icons.Default.ViewColumn, null) },
                                onClick = {
                                    moreMenu = false
                                    if (splitSecondNoteId != null) splitSecondNoteId = null else splitNotePickerOpen = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (pomodoroOpen) "Ocultar Pomodoro" else "Cronômetro Pomodoro") },
                                leadingIcon = { Icon(Icons.Default.Timer, null) },
                                onClick = { moreMenu = false; pomodoroOpen = !pomodoroOpen }
                            )
                            DropdownMenuItem(
                                text = { Text("Modo Apresentação (Laser)") },
                                leadingIcon = { Icon(Icons.Default.Slideshow, null) },
                                onClick = {
                                    moreMenu = false
                                    presentationMode = true
                                    mode = EditorMode.PEN
                                    activePen = PenType.LASER
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (fullScreenMode) "Sair da tela cheia" else "Tela cheia") },
                                leadingIcon = { Icon(if (fullScreenMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, null) },
                                onClick = { moreMenu = false; fullScreenMode = !fullScreenMode }
                            )
                            DropdownMenuItem({ Text("Mover para pasta") }, leadingIcon = { Icon(Icons.Default.Folder, null) },
                                onClick = { moreMenu = false; folderMenu = true })
                            DropdownMenuItem({ Text("Compartilhar / Imprimir / Exportar") }, leadingIcon = { Icon(Icons.Default.Share, null) },
                                onClick = { moreMenu = false; shareDialog = true })
                            if (noteId != null) {
                                val linkedMaps = allNotes.filter {
                                    it.docType == "MINDMAP" && it.deletedAt == null && it.mindMapData.contains(noteId)
                                }
                                if (linkedMaps.isNotEmpty()) {
                                    HorizontalDivider()
                                    linkedMaps.take(3).forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text("Mapa vinculado: ${m.title.ifBlank { "Mapa Mental" }}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            leadingIcon = { Icon(Icons.Default.AccountTree, null) },
                                            onClick = { moreMenu = false; onOpenMindMap(m.id) },
                                        )
                                    }
                                }
                                HorizontalDivider()
                                DropdownMenuItem({ Text("Mover para a lixeira") }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                                    onClick = { moreMenu = false; vm.moveToTrash(n); onBack() })
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
            }
        },
        bottomBar = {
            if (mode != EditorMode.READ && !presentationMode && settings.toolbarDock == "BOTTOM") {
                ActiveEditorToolbar()
            }
        }
    ) { pad ->
        CompositionLocalProvider(LocalUriHandler provides uriHandler) {
            val listState = rememberLazyListState()
            val activePageIndex by remember {
                derivedStateOf {
                    val info = listState.layoutInfo
                    val visible = info.visibleItemsInfo.filter { it.key != "add_page_footer" }
                    if (visible.isEmpty()) return@derivedStateOf 0
                    val vpH = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
                    // Conta a nova página assim que ela inicia na área visível (entrou >= 18% ou >= 96px)
                    val thresholdY = info.viewportEndOffset - (vpH * 0.18f).toInt().coerceAtLeast(96)
                    val entered = visible.lastOrNull { it.offset <= thresholdY }
                    (entered ?: visible.first()).index
                }
            }
            LaunchedEffect(activePageIndex, targetPdfSearchPage) {
                currentVisiblePdfPage = (targetPdfSearchPage ?: activePageIndex).coerceAtLeast(0)
            }
            val itemHeights = remember { mutableStateMapOf<Int, Int>() }
            val scrollOffsetY by remember {
                derivedStateOf {
                    var sum = 0f
                    for (i in 0 until listState.firstVisibleItemIndex) {
                        sum += (itemHeights[i] ?: 0)
                    }
                    sum + listState.firstVisibleItemScrollOffset
                }
            }
            // Monta lista plana de páginas de todos os PDFs para renderização sob demanda (evita estouro de Constraints/OOM)
            val pdfItems = attachments.filterIsInstance<NoteAttachment.PdfItem>()
            val pdfPageEntries = remember(pdfItems.map { it.id to it.pages }, pdfItems.size) {
                mutableStateListOf<Triple<NoteAttachment.PdfItem, PdfPageSpec, Int>>()
            }
            val mediaSyncTick by com.daniellucas.dlnotes.sync.DriveSync.mediaSyncTick.collectAsStateWithLifecycle()
            LaunchedEffect(pdfItems.map { Triple(it.id, it.path, it.pages) }, mediaSyncTick) {
                if (pdfItems.isEmpty()) {
                    pdfPageEntries.clear()
                    pdfOutline = emptyList()
                    return@LaunchedEffect
                }
                var built: List<Triple<NoteAttachment.PdfItem, PdfPageSpec, Int>> = emptyList()
                // Se o PDF ainda estiver sendo baixado pelo Google Drive, aguarda até o arquivo ficar pronto no disco
                for (attempt in 0..45) {
                    val ready = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val allPresent = pdfItems.all { pdf ->
                            pdf.pages.isNotEmpty() || getPdfPageCount(pdf.path) > 0
                        }
                        if (!allPresent && attempt < 45) null
                        else buildList<Triple<NoteAttachment.PdfItem, PdfPageSpec, Int>> {
                            var runningPage = 1
                            pdfItems.forEach { pdf ->
                                val specs = if (pdf.pages.isNotEmpty()) pdf.pages
                                else (0 until getPdfPageCount(pdf.path)).map { PdfPageSpec(it, 0) }
                                specs.forEach { spec -> add(Triple(pdf, spec, runningPage++)) }
                            }
                        }
                    }
                    if (ready != null) {
                        built = ready
                        break
                    }
                    kotlinx.coroutines.delay(700L)
                }
                pdfPageEntries.clear()
                pdfPageEntries.addAll(built)
                pdfOutline = extractPdfOutline(ctx, pdfItems)
            }
            LaunchedEffect(pdfSearchQuery, pdfItems.map { it.id to it.pages }) {
                if (!pdfSearchOpen || pdfSearchQuery.isBlank() || pdfItems.isEmpty()) {
                    pdfSearchMatches = emptyList()
                    pdfSearchIndex = 0
                    pdfSearching = false
                    return@LaunchedEffect
                }
                pdfSearching = true
                kotlinx.coroutines.delay(250L)
                val found = searchPdfOccurrences(ctx, pdfItems, pdfSearchQuery)
                pdfSearchMatches = found
                pdfSearchIndex = 0
                pdfSearching = false
                targetPdfSearchPage = found.firstOrNull()?.pageIndex
            }
            LaunchedEffect(targetPdfSearchPage, pdfScrollHorizontal) {
                val p = targetPdfSearchPage ?: return@LaunchedEffect
                if (!pdfScrollHorizontal && p >= 0) {
                    runCatching { listState.animateScrollToItem(p) }
                    targetPdfSearchPage = null
                }
            }
            fun clampPan(p: Offset, z: Float): Offset {
                if (boxSize.width == 0) return Offset.Zero
                if (z < 0.99f) return Offset(boxSize.width * (1f - z) / 2f, 0f)
                if (z <= 1.01f) return Offset.Zero
                val minX = -(boxSize.width * (z - 1f))
                val minY = -(boxSize.height * (z - 1f))
                return Offset(p.x.coerceIn(minX, 0f), p.y.coerceIn(minY, 0f))
            }
            fun setZoomAtCenter(targetZoom: Float) {
                val nz = targetZoom.coerceIn(0.6f, 5f)
                val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                val ratio = nz / zoom
                pan = clampPan((pan - center) * ratio + center, nz)
                zoom = nz
            }
            // Sistema de zoom estilo Samsung Notes: centrado nos dedos, com trava de zoom e pan limitado à página
            val pinchModifier = Modifier
                .onSizeChanged { boxSize = it }
                .pointerInput(zoomLocked) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed >= 2) {
                                val pd = event.calculatePan()
                                if (!zoomLocked) {
                                    val zf = event.calculateZoom()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    val nz = (zoom * zf).coerceIn(0.6f, 5f)
                                    val ratio = nz / zoom
                                    zoom = nz
                                    pan = clampPan((pan - centroid) * ratio + centroid + pd, nz)
                                } else {
                                    // Com o cadeado ativado, o zoom fica travado e 2 dedos movem a página livremente
                                    pan = clampPan(pan + pd, zoom)
                                }
                                event.changes.forEach { it.consume() }
                            } else if (pressed == 1 && zoom > 1.02f && !zoomLocked && mode == EditorMode.READ) {
                                val pd = event.calculatePan()
                                if (pd.x != 0f) {
                                    pan = clampPan(pan + Offset(pd.x, 0f), zoom)
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
            Column(Modifier.padding(pad).fillMaxSize()) {
                if (pdfSearchOpen && hasPdf && !fullScreenMode) {
                    val pdfSearchFocus = remember { FocusRequester() }
                    LaunchedEffect(pdfSearchOpen) {
                        if (pdfSearchOpen) {
                            runCatching { pdfSearchFocus.requestFocus(); keyboard?.show() }
                        }
                    }
                    Surface(
                        tonalElevation = 3.dp,
                        shadowElevation = 2.dp,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Box(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                                    if (pdfSearchQuery.isEmpty()) {
                                        Text("Buscar no PDF…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    BasicTextField(
                                        value = pdfSearchQuery,
                                        onValueChange = { pdfSearchQuery = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                                            if (pdfSearchMatches.isNotEmpty()) {
                                                pdfSearchIndex = (pdfSearchIndex + 1) % pdfSearchMatches.size
                                                targetPdfSearchPage = pdfSearchMatches[pdfSearchIndex].pageIndex
                                            }
                                        }),
                                        modifier = Modifier.fillMaxWidth().focusRequester(pdfSearchFocus)
                                    )
                                }
                                if (pdfSearching) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(
                                        if (pdfSearchMatches.isEmpty()) "0" else "${pdfSearchIndex + 1}/${pdfSearchMatches.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (pdfSearchMatches.isNotEmpty()) {
                                            pdfSearchIndex = (pdfSearchIndex - 1 + pdfSearchMatches.size) % pdfSearchMatches.size
                                            targetPdfSearchPage = pdfSearchMatches[pdfSearchIndex].pageIndex
                                        }
                                    },
                                    enabled = pdfSearchMatches.isNotEmpty(),
                                    modifier = Modifier.size(28.dp)
                                ) { Icon(Icons.Default.KeyboardArrowUp, "Ocorrência anterior", Modifier.size(18.dp)) }
                                IconButton(
                                    onClick = {
                                        if (pdfSearchMatches.isNotEmpty()) {
                                            pdfSearchIndex = (pdfSearchIndex + 1) % pdfSearchMatches.size
                                            targetPdfSearchPage = pdfSearchMatches[pdfSearchIndex].pageIndex
                                        }
                                    },
                                    enabled = pdfSearchMatches.isNotEmpty(),
                                    modifier = Modifier.size(28.dp)
                                ) { Icon(Icons.Default.KeyboardArrowDown, "Próxima ocorrência", Modifier.size(18.dp)) }
                                IconButton(
                                    onClick = {
                                        pdfSearchOpen = false
                                        pdfSearchQuery = ""
                                        pdfSearchMatches = emptyList()
                                        targetPdfSearchPage = null
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) { Icon(Icons.Default.Close, "Fechar busca", Modifier.size(18.dp)) }
                            }
                            if (pdfSearchMatches.isNotEmpty()) {
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    pdfSearchMatches.take(20).forEachIndexed { mIdx, m ->
                                        FilterChip(
                                            selected = mIdx == pdfSearchIndex,
                                            onClick = {
                                                pdfSearchIndex = mIdx
                                                targetPdfSearchPage = m.pageIndex
                                            },
                                            label = { Text("Pág. ${m.pageIndex + 1}: ${m.snippet.take(22)}", maxLines = 1, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // Painel expansível compacto ao tocar no título do PDF/nota
                if (titleHeaderExpanded && !fullScreenMode) {
                    val folderObj = folders.firstOrNull { it.id == n.folderId }
                    val folderLabel = folderObj?.name ?: "Sem pasta"
                    val fColor = folderObj?.let { FolderColors.getOrElse(it.color) { Color.Unspecified } } ?: Color.Unspecified
                    val modFmt = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(n.updatedAt))
                    val crFmt = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(n.createdAt))
                    Surface(
                        tonalElevation = 2.dp,
                        shadowElevation = 3.dp,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(Modifier.weight(1f).padding(vertical = 2.dp)) {
                                    if (n.title.isEmpty()) {
                                        Text(
                                            "Título da nota",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    BasicTextField(
                                        value = n.title,
                                        onValueChange = { newTitle ->
                                            note = n.copy(title = newTitle)
                                            val pdfIdx = attachments.indexOfFirst { it is NoteAttachment.PdfItem }
                                            if (pdfIdx >= 0 && attachments.count { it is NoteAttachment.PdfItem } == 1) {
                                                val pdf = attachments[pdfIdx] as NoteAttachment.PdfItem
                                                attachments[pdfIdx] = pdf.copy(name = newTitle)
                                            }
                                        },
                                        textStyle = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        maxLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                IconButton(
                                    onClick = { titleHeaderExpanded = false },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, "Recolher cabeçalho", Modifier.size(18.dp))
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { note = n.copy(pinned = !n.pinned) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        if (n.pinned) Icons.Default.Star else Icons.Default.StarBorder,
                                        "Favoritar",
                                        tint = if (n.pinned) Color(0xFFFACC15) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(" | ", color = MaterialTheme.colorScheme.outlineVariant, style = MaterialTheme.typography.labelMedium)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(MaterialTheme.shapes.small)
                                        .clickable { folderMenu = true }
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                ) {
                                    Icon(
                                        Icons.Default.FolderOpen,
                                        "Pasta",
                                        tint = if (fColor != Color.Unspecified) fColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(folderLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.width(2.dp))
                                    Icon(Icons.Default.ArrowDropDown, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Mod. $modFmt • $crFmt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(6.dp))
                                IconButton(
                                    onClick = { coverDialog = true },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.MenuBook, "Editar capa", Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }
                if (mode != EditorMode.READ && settings.toolbarDock == "TOP") ActiveEditorToolbar()
                val realTotalNotePages = when {
                    hasPdf -> pdfPageEntries.size
                    else -> notePages.size.coerceAtLeast(1)
                }
                fun addBlankOrNextNotePage() {
                    val tplCount = builtInPlanner?.pageCount ?: 1
                    val nextTplIdx = if (tplCount > 1) (notePages.size % tplCount) else 0
                    notePages.add(nextTplIdx)
                    syncPageOrderAttachment()
                }
                fun duplicateNotePage(pIdx: Int) {
                    if (pIdx !in notePages.indices) return
                    val srcTpl = notePages[pIdx]
                    notePages.add(pIdx + 1, srcTpl)
                    // Duplica adesivos/notas/links dessa página para a página copiada e desloca páginas seguintes
                    val updatedAtts = mutableListOf<NoteAttachment>()
                    val duplicatedAtts = mutableListOf<NoteAttachment>()
                    attachments.forEach { att ->
                        when (att) {
                            is NoteAttachment.TextBoxItem -> {
                                updatedAtts.add(if (att.pageIndex > pIdx) att.copy(pageIndex = att.pageIndex + 1) else att)
                                if (att.pageIndex == pIdx) duplicatedAtts.add(att.copy(id = java.util.UUID.randomUUID().toString(), pageIndex = pIdx + 1))
                            }
                            is NoteAttachment.StickerItem -> {
                                updatedAtts.add(if (att.pageIndex > pIdx) att.copy(pageIndex = att.pageIndex + 1) else att)
                                if (att.pageIndex == pIdx) duplicatedAtts.add(att.copy(id = java.util.UUID.randomUUID().toString(), pageIndex = pIdx + 1))
                            }
                            is NoteAttachment.LinkItem -> {
                                updatedAtts.add(if (att.pageIndex > pIdx) att.copy(pageIndex = att.pageIndex + 1) else att)
                                if (att.pageIndex == pIdx) duplicatedAtts.add(att.copy(id = java.util.UUID.randomUUID().toString(), pageIndex = pIdx + 1))
                            }
                            is NoteAttachment.StudyTapeItem -> {
                                updatedAtts.add(if (att.pageIndex > pIdx) att.copy(pageIndex = att.pageIndex + 1) else att)
                                if (att.pageIndex == pIdx) duplicatedAtts.add(att.copy(id = java.util.UUID.randomUUID().toString(), pageIndex = pIdx + 1))
                            }
                            else -> updatedAtts.add(att)
                        }
                    }
                    attachments.clear()
                    attachments.addAll(updatedAtts)
                    attachments.addAll(duplicatedAtts)
                    val curBm = n.bookmarkedPages.split(',').mapNotNull { it.trim().toIntOrNull() }
                    val shiftedBm = curBm.map { if (it > pIdx) it + 1 else it }.distinct().sorted()
                    note = n.copy(bookmarkedPages = shiftedBm.joinToString(","))
                    syncPageOrderAttachment()
                }
                fun deleteNotePage(pIdx: Int) {
                    if (notePages.size <= 1 || pIdx !in notePages.indices) return
                    notePages.removeAt(pIdx)
                    val updatedAtts = attachments.mapNotNull { att ->
                        when (att) {
                            is NoteAttachment.TextBoxItem -> when {
                                att.pageIndex == pIdx -> null
                                att.pageIndex > pIdx -> att.copy(pageIndex = att.pageIndex - 1)
                                else -> att
                            }
                            is NoteAttachment.StickerItem -> when {
                                att.pageIndex == pIdx -> null
                                att.pageIndex > pIdx -> att.copy(pageIndex = att.pageIndex - 1)
                                else -> att
                            }
                            is NoteAttachment.LinkItem -> when {
                                att.pageIndex == pIdx -> null
                                att.pageIndex > pIdx -> att.copy(pageIndex = att.pageIndex - 1)
                                else -> att
                            }
                            is NoteAttachment.StudyTapeItem -> when {
                                att.pageIndex == pIdx -> null
                                att.pageIndex > pIdx -> att.copy(pageIndex = att.pageIndex - 1)
                                else -> att
                            }
                            else -> att
                        }
                    }
                    attachments.clear()
                    attachments.addAll(updatedAtts)
                    val curBm = n.bookmarkedPages.split(',').mapNotNull { it.trim().toIntOrNull() }
                    val shiftedBm = curBm.filter { it != pIdx }.map { if (it > pIdx) it - 1 else it }.distinct().sorted()
                    note = n.copy(bookmarkedPages = shiftedBm.joinToString(","))
                    syncPageOrderAttachment()
                }
                fun moveNotePage(from: Int, to: Int) {
                    if (from == to || from !in notePages.indices || to !in notePages.indices) return
                    val moved = notePages.removeAt(from)
                    notePages.add(to, moved)
                    fun remapIdx(oldIdx: Int): Int {
                        if (oldIdx == from) return to
                        return if (from < to) {
                            if (oldIdx in (from + 1)..to) oldIdx - 1 else oldIdx
                        } else {
                            if (oldIdx in to until from) oldIdx + 1 else oldIdx
                        }
                    }
                    val updatedAtts = attachments.map { att ->
                        when (att) {
                            is NoteAttachment.TextBoxItem -> att.copy(pageIndex = remapIdx(att.pageIndex))
                            is NoteAttachment.StickerItem -> att.copy(pageIndex = remapIdx(att.pageIndex))
                            is NoteAttachment.LinkItem -> att.copy(pageIndex = remapIdx(att.pageIndex))
                            is NoteAttachment.StudyTapeItem -> att.copy(pageIndex = remapIdx(att.pageIndex))
                            else -> att
                        }
                    }
                    attachments.clear()
                    attachments.addAll(updatedAtts)
                    val curBm = n.bookmarkedPages.split(',').mapNotNull { it.trim().toIntOrNull() }
                    val remappedBm = curBm.map { remapIdx(it) }.distinct().sorted()
                    note = n.copy(bookmarkedPages = remappedBm.joinToString(","))
                    syncPageOrderAttachment()
                }
                Row(Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.animation.AnimatedVisibility(visible = pdfSidebarOpen && !fullScreenMode) {
                    val primaryPdf = pdfItems.firstOrNull()
                    Surface(
                        tonalElevation = 3.dp,
                        shadowElevation = 4.dp,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.width(216.dp).fillMaxHeight()
                    ) {
                        Column(Modifier.fillMaxSize()) {
                            if (!hasPdf) {
                                val totalNotePages = realTotalNotePages
                                val bmNoteSet = remember(n.bookmarkedPages) {
                                    n.bookmarkedPages.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
                                }
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        "Miniaturas",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { addBlankOrNextNotePage() },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.NoteAdd, "Nova página", Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { paperMenu = true },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.GridOn, "Modelos de página", Modifier.size(17.dp))
                                    }
                                    Text(
                                        "$totalNotePages pág.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                var draggingNoteThumbIdx by remember { mutableStateOf<Int?>(null) }
                                var targetNoteDropIdx by remember { mutableStateOf<Int?>(null) }
                                var noteDragVisualY by remember { mutableFloatStateOf(0f) }
                                var noteThumbHeightPx by remember { mutableFloatStateOf(165f) }
                                val noteThumbHaptic = LocalHapticFeedback.current
                                LazyColumn(
                                    Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    lazyItemsIndexed(notePages, key = { idx, tplPg -> "note_thumb_${idx}_${tplPg}" }) { pIdx, tplPageIdx ->
                                        val isCurrent = listState.firstVisibleItemIndex == pIdx
                                        val isBm = pIdx in bmNoteSet
                                        val isDragging = draggingNoteThumbIdx == pIdx
                                        val isDropTarget = targetNoteDropIdx == pIdx && draggingNoteThumbIdx != null && targetNoteDropIdx != draggingNoteThumbIdx
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .zIndex(if (isDragging) 1f else 0f)
                                                .graphicsLayer {
                                                    if (isDragging) {
                                                        translationY = noteDragVisualY
                                                        scaleX = 1.03f
                                                        scaleY = 1.03f
                                                    }
                                                }
                                        ) {
                                            if (isDropTarget && (targetNoteDropIdx ?: 0) < (draggingNoteThumbIdx ?: 0)) {
                                                HorizontalDivider(thickness = 3.dp, color = MaterialTheme.colorScheme.primary)
                                                Spacer(Modifier.height(4.dp))
                                            }
                                            Surface(
                                                shape = MaterialTheme.shapes.small,
                                                tonalElevation = if (isDragging) 6.dp else if (isCurrent) 4.dp else 1.dp,
                                                shadowElevation = if (isDragging) 8.dp else 0.dp,
                                                border = androidx.compose.foundation.BorderStroke(
                                                    if (isCurrent || isDragging) 2.dp else 1.dp,
                                                    if (isCurrent || isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .onSizeChanged { if (it.height > 0) noteThumbHeightPx = it.height.toFloat() }
                                                    .pointerInput(pIdx, notePages.size) {
                                                        detectDragGesturesAfterLongPress(
                                                            onDragStart = {
                                                                noteThumbHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                draggingNoteThumbIdx = pIdx
                                                                targetNoteDropIdx = pIdx
                                                                noteDragVisualY = 0f
                                                            },
                                                            onDrag = { change, dragAmount ->
                                                                change.consume()
                                                                noteDragVisualY += dragAmount.y
                                                                val stepH = (noteThumbHeightPx + 16f).coerceAtLeast(80f)
                                                                val delta = (noteDragVisualY / stepH).roundToInt()
                                                                targetNoteDropIdx = (pIdx + delta).coerceIn(0, notePages.lastIndex)
                                                            },
                                                            onDragEnd = {
                                                                val from = draggingNoteThumbIdx
                                                                val to = targetNoteDropIdx
                                                                if (from != null && to != null && from != to) {
                                                                    moveNotePage(from, to)
                                                                    scope.launch { runCatching { listState.animateScrollToItem(to) } }
                                                                }
                                                                draggingNoteThumbIdx = null
                                                                targetNoteDropIdx = null
                                                                noteDragVisualY = 0f
                                                            },
                                                            onDragCancel = {
                                                                draggingNoteThumbIdx = null
                                                                targetNoteDropIdx = null
                                                                noteDragVisualY = 0f
                                                            }
                                                        )
                                                    }
                                                    .clickable {
                                                        scope.launch {
                                                            runCatching { listState.animateScrollToItem(pIdx) }
                                                        }
                                                    }
                                            ) {
                                                Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Box(Modifier.fillMaxWidth().height(112.dp).clip(MaterialTheme.shapes.extraSmall)) {
                                                        PaperBackground(paper, Modifier.matchParentSize(), customSpec = n.paper, pageIndex = tplPageIdx, previewMode = true)
                                                        if (isBm) {
                                                            Icon(
                                                                Icons.Default.Bookmark,
                                                                null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp)
                                                            )
                                                        }
                                                    }
                                                    Row(
                                                        Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            "Pág. ${pIdx + 1}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            IconButton(
                                                                onClick = { duplicateNotePage(pIdx) },
                                                                modifier = Modifier.size(22.dp)
                                                            ) {
                                                                Icon(Icons.Default.ContentCopy, "Duplicar página", Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                            }
                                                            IconButton(
                                                                onClick = {
                                                                    val nextSet = if (isBm) bmNoteSet - pIdx else bmNoteSet + pIdx
                                                                    note = n.copy(bookmarkedPages = nextSet.sorted().joinToString(","))
                                                                },
                                                                modifier = Modifier.size(22.dp)
                                                            ) {
                                                                Icon(
                                                                    if (isBm) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                                                    "Favoritar página",
                                                                    Modifier.size(14.dp),
                                                                    tint = if (isBm) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                            if (notePages.size > 1) {
                                                                IconButton(
                                                                    onClick = { deleteNotePage(pIdx) },
                                                                    modifier = Modifier.size(22.dp)
                                                                ) {
                                                                    Icon(Icons.Default.DeleteOutline, "Apagar página", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (isDropTarget && (targetNoteDropIdx ?: 0) > (draggingNoteThumbIdx ?: 0)) {
                                                Spacer(Modifier.height(4.dp))
                                                HorizontalDivider(thickness = 3.dp, color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            } else {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = pdfSidebarTab == 0,
                                    onClick = { pdfSidebarTab = 0 },
                                    label = { Text("Miniaturas", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = pdfSidebarTab == 1,
                                    onClick = { pdfSidebarTab = 1 },
                                    label = { Text("Sumário", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = pdfSidebarTab == 2,
                                    onClick = { pdfSidebarTab = 2 },
                                    label = { Text("Notas", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pdfSidebarTab == 0 && primaryPdf != null) {
                                fun mutatePdfPages(block: (MutableList<PdfPageSpec>) -> Unit) {
                                    val idxPdf = attachments.indexOfFirst { it.id == primaryPdf.id }
                                    if (idxPdf < 0) return
                                    val base = if (primaryPdf.pages.isNotEmpty()) primaryPdf.pages
                                    else (0 until getPdfPageCount(primaryPdf.path)).map { PdfPageSpec(it, 0) }
                                    val mut = base.toMutableList()
                                    block(mut)
                                    attachments[idxPdf] = primaryPdf.copy(pages = mut)
                                }
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = { mutatePdfPages { it.add(PdfPageSpec(-1, 0)) } },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.NoteAdd, "Adicionar página em branco", Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { pageOrganizerPdf = primaryPdf },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.GridView, "Organizar em grade", Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { pdfSearchOpen = !pdfSearchOpen },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Search,
                                            "Pesquisar texto no PDF",
                                            Modifier.size(18.dp),
                                            tint = if (pdfSearchOpen) MaterialTheme.colorScheme.primary else LocalContentColor.current
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        "${pdfPageEntries.size} pág.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                val bmSet = remember(n.bookmarkedPages) {
                                    n.bookmarkedPages.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
                                }
                                val thumbListState = rememberLazyListState()
                                val thumbCache = remember(primaryPdf.id) { android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(72) }
                                LaunchedEffect(pdfSidebarOpen) {
                                    if (pdfSidebarOpen && pdfPageEntries.isNotEmpty()) {
                                        val cur = (targetPdfSearchPage ?: currentVisiblePdfPage).coerceIn(0, pdfPageEntries.lastIndex)
                                        runCatching { thumbListState.scrollToItem(cur) }
                                    }
                                }
                                if (pdfPageEntries.size > 8) {
                                    var quickSlider by remember(pdfPageEntries.size) { mutableFloatStateOf(0f) }
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        IconButton(
                                            onClick = { scope.launch { runCatching { thumbListState.scrollToItem(0) } } },
                                            modifier = Modifier.size(24.dp)
                                        ) { Icon(Icons.Default.KeyboardArrowUp, "Ir para a 1ª página", Modifier.size(16.dp)) }
                                        Slider(
                                            value = quickSlider,
                                            onValueChange = { v ->
                                                quickSlider = v
                                                val target = (v * pdfPageEntries.lastIndex).roundToInt().coerceIn(0, pdfPageEntries.lastIndex)
                                                scope.launch { runCatching { thumbListState.scrollToItem(target) } }
                                            },
                                            modifier = Modifier.weight(1f).height(24.dp)
                                        )
                                        IconButton(
                                            onClick = { scope.launch { runCatching { thumbListState.scrollToItem(pdfPageEntries.lastIndex) } } },
                                            modifier = Modifier.size(24.dp)
                                        ) { Icon(Icons.Default.KeyboardArrowDown, "Ir para a última página", Modifier.size(16.dp)) }
                                    }
                                }
                                var draggingThumbIdx by remember { mutableStateOf<Int?>(null) }
                                var targetDropIdx by remember { mutableStateOf<Int?>(null) }
                                var dragVisualY by remember { mutableFloatStateOf(0f) }
                                var thumbItemHeightPx by remember { mutableFloatStateOf(180f) }
                                val thumbHaptic = LocalHapticFeedback.current
                                LazyColumn(
                                    state = thumbListState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    lazyItemsIndexed(pdfPageEntries, key = { idx, e -> "thumb_${e.first.id}_${e.second.srcPage}_${e.second.rotation}_$idx" }) { idx, (pdf, spec, pageNum) ->
                                        val isBm = idx in bmSet
                                        val isDragging = draggingThumbIdx == idx
                                        val isDropTarget = targetDropIdx == idx && draggingThumbIdx != null && targetDropIdx != draggingThumbIdx
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .zIndex(if (isDragging) 1f else 0f)
                                                .graphicsLayer {
                                                    if (isDragging) {
                                                        translationY = dragVisualY
                                                        scaleX = 1.03f
                                                        scaleY = 1.03f
                                                    }
                                                }
                                        ) {
                                            if (isDropTarget && (targetDropIdx ?: 0) < (draggingThumbIdx ?: 0)) {
                                                HorizontalDivider(thickness = 3.dp, color = MaterialTheme.colorScheme.primary)
                                                Spacer(Modifier.height(4.dp))
                                            }
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            tonalElevation = if (isDragging) 6.dp else 1.dp,
                                            shadowElevation = if (isDragging) 8.dp else 0.dp,
                                            border = androidx.compose.foundation.BorderStroke(
                                                if (isDragging) 2.dp else 1.dp,
                                                if (isDragging || targetPdfSearchPage == idx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .onSizeChanged { if (it.height > 0) thumbItemHeightPx = it.height.toFloat() }
                                                .let { m ->
                                                    if (pdf.id == primaryPdf.id) m.pointerInput(idx, pdfPageEntries.size) {
                                                        detectDragGesturesAfterLongPress(
                                                            onDragStart = {
                                                                thumbHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                draggingThumbIdx = idx
                                                                targetDropIdx = idx
                                                                dragVisualY = 0f
                                                            },
                                                            onDrag = { change, dragAmount ->
                                                                change.consume()
                                                                dragVisualY += dragAmount.y
                                                                val stepH = (thumbItemHeightPx + 16f).coerceAtLeast(80f)
                                                                val delta = (dragVisualY / stepH).roundToInt()
                                                                targetDropIdx = (idx + delta).coerceIn(0, pdfPageEntries.lastIndex)
                                                            },
                                                            onDragEnd = {
                                                                val from = draggingThumbIdx
                                                                val to = targetDropIdx
                                                                if (from != null && to != null && from != to) {
                                                                    mutatePdfPages { list ->
                                                                        if (from in list.indices && to in list.indices) {
                                                                            val item = list.removeAt(from)
                                                                            list.add(to, item)
                                                                        }
                                                                    }
                                                                    targetPdfSearchPage = to
                                                                }
                                                                draggingThumbIdx = null
                                                                targetDropIdx = null
                                                                dragVisualY = 0f
                                                            },
                                                            onDragCancel = {
                                                                draggingThumbIdx = null
                                                                targetDropIdx = null
                                                                dragVisualY = 0f
                                                            }
                                                        )
                                                    } else m
                                                }
                                                .clickable { targetPdfSearchPage = idx }
                                        ) {
                                            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Box(Modifier.fillMaxWidth().height(112.dp).clip(MaterialTheme.shapes.extraSmall).background(Color.White)) {
                                                    if (spec.srcPage < 0) {
                                                        PaperBackground(paper, Modifier.matchParentSize(), customSpec = n.paper)
                                                    } else {
                                                        val cacheKey = "${pdf.path}:${spec.srcPage}:${spec.rotation}"
                                                        var thumbBmp by remember(cacheKey) { mutableStateOf(thumbCache.get(cacheKey)) }
                                                        LaunchedEffect(cacheKey) {
                                                            if (thumbBmp == null) {
                                                                val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                                    renderPdfPageThumbnail(pdf.path, spec.srcPage, 220, spec.rotation)?.asImageBitmap()
                                                                }
                                                                if (loaded != null) {
                                                                    thumbCache.put(cacheKey, loaded)
                                                                    thumbBmp = loaded
                                                                }
                                                            }
                                                        }
                                                        if (thumbBmp != null) {
                                                            Image(
                                                                bitmap = thumbBmp!!,
                                                                contentDescription = "Página $pageNum",
                                                                contentScale = ContentScale.Fit,
                                                                colorFilter = pdfReadingColorFilter(pdfColorFilterMode),
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        }
                                                    }
                                                    if (pdf.id == primaryPdf.id && pdfPageEntries.size > 1) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                                            tonalElevation = 2.dp,
                                                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(24.dp)
                                                        ) {
                                                            IconButton(
                                                                onClick = {
                                                                    mutatePdfPages { list ->
                                                                        if (list.size > 1 && idx in list.indices) list.removeAt(idx)
                                                                    }
                                                                },
                                                                modifier = Modifier.fillMaxSize()
                                                            ) {
                                                                Icon(Icons.Default.DeleteOutline, "Excluir página", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
                                                            }
                                                        }
                                                    }
                                                    if (isBm) {
                                                        Icon(
                                                            Icons.Default.Bookmark,
                                                            null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp)
                                                        )
                                                    }
                                                }
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        if (spec.srcPage < 0) "Pág. $pageNum • Branco" else "Pág. $pageNum",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    if (pdf.id == primaryPdf.id) {
                                                        Row {
                                                            IconButton(
                                                                onClick = {
                                                                    mutatePdfPages { list ->
                                                                        if (idx > 0 && idx in list.indices) {
                                                                            val item = list.removeAt(idx)
                                                                            list.add(idx - 1, item)
                                                                        }
                                                                    }
                                                                },
                                                                enabled = idx > 0,
                                                                modifier = Modifier.size(20.dp)
                                                            ) { Icon(Icons.Default.KeyboardArrowUp, "Mover acima", Modifier.size(14.dp)) }
                                                            IconButton(
                                                                onClick = {
                                                                    mutatePdfPages { list ->
                                                                        if (idx in 0 until list.lastIndex) {
                                                                            val item = list.removeAt(idx)
                                                                            list.add(idx + 1, item)
                                                                        }
                                                                    }
                                                                },
                                                                enabled = idx < pdfPageEntries.lastIndex,
                                                                modifier = Modifier.size(20.dp)
                                                            ) { Icon(Icons.Default.KeyboardArrowDown, "Mover abaixo", Modifier.size(14.dp)) }
                                                            IconButton(
                                                                onClick = {
                                                                    mutatePdfPages { list ->
                                                                        if (idx in list.indices) list[idx] = list[idx].copy(rotation = (list[idx].rotation + 90) % 360)
                                                                    }
                                                                },
                                                                modifier = Modifier.size(20.dp)
                                                            ) { Icon(Icons.Default.RotateRight, "Girar", Modifier.size(13.dp)) }
                                                            IconButton(
                                                                onClick = {
                                                                    mutatePdfPages { list ->
                                                                        if (idx in list.indices) list.add(idx + 1, list[idx])
                                                                    }
                                                                },
                                                                modifier = Modifier.size(20.dp)
                                                            ) { Icon(Icons.Default.ContentCopy, "Duplicar", Modifier.size(12.dp)) }
                                                            IconButton(
                                                                onClick = {
                                                                    val nextSet = if (isBm) bmSet - idx else bmSet + idx
                                                                    note = n.copy(bookmarkedPages = nextSet.sorted().joinToString(","))
                                                                },
                                                                modifier = Modifier.size(20.dp)
                                                            ) {
                                                                Icon(
                                                                    if (isBm) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                                                    "Favoritar",
                                                                    Modifier.size(13.dp),
                                                                    tint = if (isBm) MaterialTheme.colorScheme.primary else LocalContentColor.current
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                            if (isDropTarget && (targetDropIdx ?: 0) > (draggingThumbIdx ?: 0)) {
                                                Spacer(Modifier.height(4.dp))
                                                HorizontalDivider(thickness = 3.dp, color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            } else if (pdfSidebarTab == 1) {
                                if (pdfOutline.isEmpty()) {
                                    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            "Este PDF não possui sumário / índice embutido.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        lazyItemsIndexed(pdfOutline) { _, entry ->
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .clip(MaterialTheme.shapes.small)
                                                    .clickable { targetPdfSearchPage = entry.pageIndex }
                                                    .padding(start = (8 + entry.level * 12).dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    entry.title,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    "${entry.pageIndex + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Lista consolidada de Marcações, Notas adesivas, Adesivos e Links do PDF
                                val bmPages = remember(n.bookmarkedPages) {
                                    n.bookmarkedPages.split(',').mapNotNull { it.trim().toIntOrNull() }.sorted()
                                }
                                val tbItems = attachments.filterIsInstance<NoteAttachment.TextBoxItem>()
                                val stItems = attachments.filterIsInstance<NoteAttachment.StickerItem>()
                                val lkItems = attachments.filterIsInstance<NoteAttachment.LinkItem>()
                                if (bmPages.isEmpty() && tbItems.isEmpty() && stItems.isEmpty() && lkItems.isEmpty()) {
                                    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            "Nenhuma marcação, nota adesiva, adesivo ou link ainda.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (bmPages.isNotEmpty()) {
                                            item { Text("Páginas favoritadas", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                                            lazyItemsIndexed(bmPages) { _, pIdx ->
                                                Surface(
                                                    shape = MaterialTheme.shapes.small,
                                                    tonalElevation = 1.dp,
                                                    modifier = Modifier.fillMaxWidth().clickable { targetPdfSearchPage = pIdx }
                                                ) {
                                                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Icon(Icons.Default.Bookmark, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                                                        Text("Página ${pIdx + 1}", style = MaterialTheme.typography.bodySmall)
                                                    }
                                                }
                                            }
                                        }
                                        if (tbItems.isNotEmpty()) {
                                            item { Text("Notas adesivas", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                                            lazyItemsIndexed(tbItems) { _, tb ->
                                                Surface(
                                                    shape = MaterialTheme.shapes.small,
                                                    tonalElevation = 1.dp,
                                                    modifier = Modifier.fillMaxWidth().clickable { targetPdfSearchPage = tb.pageIndex; editingTextBoxId = tb.id }
                                                ) {
                                                    Column(Modifier.padding(8.dp)) {
                                                        Text("Pág. ${tb.pageIndex + 1} • ${tb.title.ifBlank { "Nota" }}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                                        if (tb.text.isNotBlank()) Text(tb.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                        if (stItems.isNotEmpty() || lkItems.isNotEmpty()) {
                                            item { Text("Adesivos & Links", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                                            lazyItemsIndexed(stItems) { _, st ->
                                                Surface(
                                                    shape = MaterialTheme.shapes.small,
                                                    tonalElevation = 1.dp,
                                                    modifier = Modifier.fillMaxWidth().clickable { targetPdfSearchPage = st.pageIndex }
                                                ) {
                                                    Text("Pág. ${st.pageIndex + 1} • Adesivo: ${st.kind}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                                                }
                                            }
                                            lazyItemsIndexed(lkItems) { _, lk ->
                                                Surface(
                                                    shape = MaterialTheme.shapes.small,
                                                    tonalElevation = 1.dp,
                                                    modifier = Modifier.fillMaxWidth().clickable {
                                                        if (lk.targetNoteId != null) onOpenNote(lk.targetNoteId)
                                                        else if (lk.targetPageIndex != null) targetPdfSearchPage = lk.targetPageIndex
                                                    }
                                                ) {
                                                    Text("Pág. ${lk.pageIndex + 1} • Link: ${lk.label}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().onGloballyPositioned { editorAreaBounds = it.boundsInRoot() }.then(pinchModifier)) {
                Box(Modifier.layout { m, c ->
                    // Zoom reduzido (60%–100%): a área da nota cresce na vertical para mostrar mais páginas, como no Samsung Notes
                    val w = c.maxWidth
                    val hBase = c.maxHeight
                    val h = if (zoom < 0.999f) (hBase / zoom.coerceAtLeast(0.1f)).toInt() else hBase
                    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                    layout(w, hBase) { p.place(0, 0) }
                }.graphicsLayer(
                    transformOrigin = TransformOrigin(0f, 0f),
                    scaleX = zoom, scaleY = zoom,
                    translationX = pan.x, translationY = pan.y
                )) {
                    val richColors = RichTextEditorDefaults.richTextEditorColors(
                        containerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                    val curFontSp = (rich.currentSpanStyle.fontSize.value.takeIf { !it.isNaN() && it > 0f } ?: 15f)
                    val lineStepPx = with(density) { (curFontSp * 1.65f * settings.textScale).sp.toPx().coerceAtLeast(24f) }

                    fun jumpCursorToClickedLine(tapY: Float) {
                        SPenController.dismissPopups()
                        val targetLine = (tapY / lineStepPx).toInt().coerceIn(0, 60)
                        val plainNow = htmlToPlain(rich.toHtml())
                        val curLineCount = if (plainNow.isEmpty()) 0 else plainNow.count { it == '\n' } + 1
                        if (targetLine > curLineCount) {
                            val needed = (targetLine - curLineCount).coerceIn(1, 45)
                            val curHtml = rich.toHtml()
                            rich.setHtml(curHtml + "<br>".repeat(needed))
                        }
                        runCatching { bodyFocus.requestFocus() }
                        keyboard?.show()
                    }

                    val bottomHoldConn = remember(hasPdf, pdfItems.size, settings.pageStyle, pullThresholdPx) {
                        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                            override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput && bottomPullPx > 0f && available.y > 0f) {
                                    val reduce = available.y.coerceAtMost(bottomPullPx)
                                    bottomPullPx = (bottomPullPx - reduce).coerceAtLeast(0f)
                                    if (bottomPullPx < pullThresholdPx) pullHapticFired = false
                                    return Offset(0f, reduce)
                                }
                                return Offset.Zero
                            }
                            override fun onPostScroll(consumed: Offset, available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) {
                                    if (!listState.canScrollForward && available.y < -0.5f) {
                                        bottomPullPx = (bottomPullPx + (-available.y * 0.55f)).coerceAtMost(pullThresholdPx * 1.35f)
                                        if (bottomPullPx >= pullThresholdPx && !pullHapticFired) {
                                            pullHapticFired = true
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        }
                                        return Offset(0f, available.y)
                                    } else if (listState.canScrollForward && consumed.y > 4f) {
                                        bottomPullPx = 0f
                                        pullHapticFired = false
                                    }
                                }
                                return Offset.Zero
                            }
                            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                                if (bottomPullPx > 0f) {
                                    if (bottomPullPx >= pullThresholdPx) {
                                        if (hasPdf) {
                                            val firstIdx = attachments.indexOfFirst { it is NoteAttachment.PdfItem }
                                            if (firstIdx >= 0) {
                                                val pdf = attachments[firstIdx] as NoteAttachment.PdfItem
                                                val base = if (pdf.pages.isNotEmpty()) pdf.pages
                                                else (0 until getPdfPageCount(pdf.path)).map { PdfPageSpec(it, 0) }
                                                attachments[firstIdx] = pdf.copy(pages = base + PdfPageSpec(-1, 0))
                                            }
                                        } else {
                                            addBlankOrNextNotePage()
                                        }
                                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                        scope.launch {
                                            kotlinx.coroutines.delay(100L)
                                            runCatching { listState.animateScrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1) }
                                        }
                                    }
                                    bottomPullPx = 0f
                                    pullHapticFired = false
                                }
                                return super.onPreFling(available)
                            }
                            override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                                bottomPullPx = 0f
                                pullHapticFired = false
                                return super.onPostFling(consumed, available)
                            }
                        }
                    }
                    @Composable
                    fun BoxScope.FreePageOverlays(pageIdx: Int, pageBoxSize: IntSize) {
                        val editableOverlay = mode != EditorMode.READ && !readOnlyPanMode
                        attachments.forEach { att ->
                            when (att) {
                                is NoteAttachment.TextBoxItem -> if (att.pageIndex == pageIdx) {
                                    val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                    val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                    Box(Modifier.offset { IntOffset(pxX, pxY) }) {
                                        StickyTextBoxCard(
                                            item = att,
                                            editable = editableOverlay,
                                            onClick = { editingTextBoxId = att.id },
                                            onToggleCollapse = {
                                                val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                if (curIdx >= 0) attachments[curIdx] = att.copy(collapsed = !att.collapsed)
                                            },
                                            onDelete = { attachments.removeAll { it.id == att.id } },
                                            onMove = { dx, dy ->
                                                val rawX = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.92f)
                                                val rawY = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.94f)
                                                val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = rawX, yNorm = rawY)
                                            }
                                        )
                                    }
                                }
                                is NoteAttachment.StudyTapeItem -> if (att.pageIndex == pageIdx) {
                                    val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                    val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                    Box(Modifier.offset { IntOffset(pxX, pxY) }) {
                                        DraggableStudyTapeCard(
                                            item = att,
                                            pageWidthPx = pageBoxSize.width.coerceAtLeast(600),
                                            editable = editableOverlay,
                                            onToggleReveal = {
                                                val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                if (curIdx >= 0) attachments[curIdx] = att.copy(revealed = !att.revealed)
                                            },
                                            onUpdate = { updated ->
                                                val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                if (curIdx >= 0) attachments[curIdx] = updated
                                            },
                                            onMove = { dx, dy ->
                                                val rawX = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.92f)
                                                val rawY = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.95f)
                                                val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = rawX, yNorm = rawY)
                                            },
                                            onDragEnd = {},
                                            onDelete = { attachments.removeAll { it.id == att.id } }
                                        )
                                    }
                                }
                                is NoteAttachment.StickerItem -> if (att.pageIndex == pageIdx) {
                                    val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                    val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                    Box(Modifier.offset { IntOffset(pxX, pxY) }) {
                                        DraggableStickerCard(
                                            item = att,
                                            editable = editableOverlay,
                                            onMove = { dx, dy ->
                                                val rawX = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.92f)
                                                val rawY = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.95f)
                                                val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = rawX, yNorm = rawY)
                                            },
                                            onDragEnd = {},
                                            onDelete = { attachments.removeAll { it.id == att.id } }
                                        )
                                    }
                                }
                                is NoteAttachment.LinkItem -> if (att.pageIndex == pageIdx) {
                                    val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                    val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                    Box(Modifier.offset { IntOffset(pxX, pxY) }) {
                                        DraggableLinkChip(
                                            item = att,
                                            editable = editableOverlay,
                                            onClick = {
                                                if (att.targetNoteId != null) onOpenNote(att.targetNoteId)
                                            },
                                            onMove = { dx, dy ->
                                                val rawX = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.90f)
                                                val rawY = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.95f)
                                                val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = rawX, yNorm = rawY)
                                            },
                                            onDragEnd = {},
                                            onDelete = { attachments.removeAll { it.id == att.id } }
                                        )
                                    }
                                }
                                else -> {}
                            }
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp)
                            .nestedScroll(bottomHoldConn)
                            .graphicsLayer { translationY = -bottomPullPx * 0.45f },
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        if (!hasPdf) {
                            item(key = "header") {
                            val pagedMode = !hasPdf && settings.pageStyle == PageStyle.PAGES
                            val headerPageAspect = effectivePageAspect
                            val pageBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            val pagedModifier = Modifier
                                .padding(vertical = 6.dp)
                                .layout { measurable, constraints ->
                                    // Folhas dimensionadas como múltiplos inteiros da página (A4/A5/Carta), para que o papel role junto com o texto e traços S Pen!
                                    val w = constraints.maxWidth
                                    val pageH = (w / headerPageAspect).toInt().coerceAtLeast(1)
                                    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                                    val minPages = 1
                                    val n = ((p.height + pageH - 1) / pageH).coerceAtLeast(minPages)
                                    val h = n * pageH
                                    val pp = if (p.height == h) p else measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                                    layout(w, h) { pp.place(0, 0) }
                                }
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, pageBorderColor, MaterialTheme.shapes.small)
                                .drawBehind {
                                    val pageH = size.width / headerPageAspect
                                    var y = pageH
                                    while (y < size.height - 2f) {
                                        drawLine(pageBorderColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 3f)
                                        y += pageH
                                    }
                                }
                            var headerPageSize by remember { mutableStateOf(IntSize(800, 1100)) }
                            Box(pagedModifier.fillMaxWidth().onSizeChanged {
                                itemHeights[0] = it.height
                                if (it.width > 0 && it.height > 0) headerPageSize = it
                            }) {
                                if (!hasPdf) {
                                    PaperBackground(paper, Modifier.matchParentSize(), customSpec = n.paper, pageIndex = notePages.firstOrNull() ?: 0)
                                }
                                Column(Modifier.fillMaxWidth()) {
                                    val hasMedia = attachments.any { it is NoteAttachment.PdfItem || it is NoteAttachment.ImageItem }
                                    val hasBodyText = htmlToPlain(rich.toHtml()).isNotBlank()
                                    if (!hasPdf) {
                                        // Título único no topo: o corpo da nota exibe apenas o conteúdo de texto/anexos
                                        if (mode == EditorMode.TEXT) {
                                            LaunchedEffect(focusBodyOnText) {
                                                if (focusBodyOnText) {
                                                    runCatching { bodyFocus.requestFocus() }
                                                    focusBodyOnText = false
                                                }
                                            }
                                            Box(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = if (hasMedia || settings.pageStyle == PageStyle.PAGES) 140.dp else 540.dp)
                                                    .pointerInput(lineStepPx) {
                                                        detectTapGestures { pos ->
                                                            jumpCursorToClickedLine(pos.y)
                                                        }
                                                    }
                                            ) {
                                                RichTextEditor(
                                                    state = rich, textStyle = baseStyle, colors = richColors,
                                                    modifier = Modifier.fillMaxWidth().focusRequester(bodyFocus)
                                                        .heightIn(min = if (hasMedia || settings.pageStyle == PageStyle.PAGES) 140.dp else 540.dp)
                                                )
                                            }
                                        } else {
                                            if (!hasMedia || hasBodyText) {
                                                RichText(state = rich, style = baseStyle, modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth()
                                                    .heightIn(min = if (attachments.isEmpty() && settings.pageStyle != PageStyle.PAGES) 520.dp else 32.dp)
                                                    .let { m ->
                                                        if (mode == EditorMode.READ) m.clickable {
                                                            lastEditMode = EditorMode.TEXT
                                                            focusBodyOnText = true
                                                            mode = EditorMode.TEXT
                                                            keyboard?.show()
                                                        } else m
                                                    })
                                            }
                                        }
                                    }

                                    recorder?.let { (rec, file) ->
                                        Card(Modifier.fillMaxWidth().padding(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Default.FiberManualRecord, null, tint = Color.Red)
                                                Spacer(Modifier.width(8.dp))
                                                Text(String.format("Gravando áudio • %02d:%02d", recSeconds / 60, recSeconds % 60), modifier = Modifier.weight(1f))
                                                Button({
                                                    runCatching { rec.stop(); rec.release() }
                                                    recorder = null
                                                    val label = "Gravação " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
                                                    attachments.add(NoteAttachment.AudioItem(path = file.absolutePath, name = label))
                                                }) { Text("Parar") }
                                            }
                                        }
                                    }

                                    if (!hasPdf) {
                                        val editableAtt = mode != EditorMode.READ
                                        attachments.forEachIndexed { idx, item ->
                                            when (item) {
                                                is NoteAttachment.CheckItem -> CheckAttachmentRow(item, editableAtt,
                                                    onToggle = { attachments[idx] = item.copy(done = !item.done) },
                                                    onText = { t -> attachments[idx] = item.copy(text = t) },
                                                    onAddBelow = {
                                                        val nb = NoteAttachment.CheckItem(text = "")
                                                        attachments.add(idx + 1, nb)
                                                        focusCheckId = nb.id
                                                    },
                                                    onRemove = { attachments.removeAt(idx) },
                                                    requestFocus = item.id == focusCheckId)
                                                is NoteAttachment.AudioItem -> AudioAttachmentView(item, editableAtt) { attachments.removeAt(idx) }
                                                is NoteAttachment.ImageItem -> ImageAttachmentView(
                                                    item = item,
                                                    editable = editableAtt,
                                                    onUpdate = { updated -> attachments[idx] = updated },
                                                    onRemove = { attachments.removeAt(idx) }
                                                )
                                                else -> {}
                                            }
                                        }
                                    }
                                }
                                if (!hasPdf) {
                                    FreePageOverlays(pageIdx = 0, pageBoxSize = headerPageSize)
                                }
                            }
                        }
                        }
                        val bookmarkedSet = n.bookmarkedPages.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()

                        @Composable
                        fun PdfPageOverlayContent(
                            idx: Int,
                            pdf: NoteAttachment.PdfItem,
                            spec: PdfPageSpec,
                            pageNum: Int,
                            onMeasured: (IntSize) -> Unit = {}
                        ) {
                            var pageBoxSize by remember { mutableStateOf(IntSize(1080, 1528)) }
                            val isBookmarked = idx in bookmarkedSet
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .onSizeChanged {
                                        onMeasured(it)
                                        if (it.width > 0 && it.height > 0) pageBoxSize = it
                                    }
                            ) {
                                PdfPageTile(pdf.path, spec, pageNum, colorFilter = pdfReadingColorFilter(pdfColorFilterMode))
                                // Destaque visual das ocorrências da busca dentro do texto do PDF
                                val pageMatches = remember(pdfSearchMatches, idx) {
                                    pdfSearchMatches.filter { it.pageIndex == idx }
                                }
                                if (pageMatches.isNotEmpty()) {
                                    val activeMatch = pdfSearchMatches.getOrNull(pdfSearchIndex)
                                    androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                                        pageMatches.forEach { m ->
                                            val isFocused = m === activeMatch
                                            val fillCol = if (isFocused) Color(0x99FF6D00) else Color(0x66FACC15)
                                            m.rects.forEach { nr ->
                                                val left = nr.left * size.width
                                                val top = nr.top * size.height
                                                val rw = ((nr.right - nr.left) * size.width).coerceAtLeast(6f)
                                                val rh = ((nr.bottom - nr.top) * size.height).coerceAtLeast(8f)
                                                drawRect(
                                                    color = fillCol,
                                                    topLeft = Offset(left, top),
                                                    size = androidx.compose.ui.geometry.Size(rw, rh)
                                                )
                                            }
                                        }
                                    }
                                }
                                // Em notas com PDF, aplica o modelo de página somente em páginas em branco adicionadas ao PDF (spec.srcPage < 0)
                                if (spec.srcPage < 0) {
                                    PaperBackground(paper, Modifier.matchParentSize(), customSpec = n.paper)
                                }
                                // Camada de texto, checklists e anexos diretamente SOBRE o PDF (nunca antes nem depois do PDF)
                                if (idx == 0) {
                                    Column(Modifier.matchParentSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
                                        val editableAtt = mode != EditorMode.READ
                                        attachments.forEachIndexed { aIdx, item ->
                                            when (item) {
                                                is NoteAttachment.CheckItem -> CheckAttachmentRow(item, editableAtt,
                                                    onToggle = { attachments[aIdx] = item.copy(done = !item.done) },
                                                    onText = { t -> attachments[aIdx] = item.copy(text = t) },
                                                    onAddBelow = {
                                                        val nb = NoteAttachment.CheckItem(text = "")
                                                        attachments.add(aIdx + 1, nb)
                                                        focusCheckId = nb.id
                                                    },
                                                    onRemove = { attachments.removeAt(aIdx) },
                                                    requestFocus = item.id == focusCheckId)
                                                is NoteAttachment.AudioItem -> AudioAttachmentView(item, editableAtt) { attachments.removeAt(aIdx) }
                                                is NoteAttachment.ImageItem -> ImageAttachmentView(
                                                    item = item,
                                                    editable = editableAtt,
                                                    onUpdate = { updated -> attachments[aIdx] = updated },
                                                    onRemove = { attachments.removeAt(aIdx) }
                                                )
                                                else -> {}
                                            }
                                        }
                                        if (mode == EditorMode.TEXT) {
                                            LaunchedEffect(focusBodyOnText, mode) {
                                                if (focusBodyOnText) {
                                                    runCatching { bodyFocus.requestFocus() }
                                                    focusBodyOnText = false
                                                }
                                            }
                                            Box(
                                                Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth()
                                                    .pointerInput(lineStepPx) {
                                                        detectTapGestures { pos ->
                                                            jumpCursorToClickedLine(pos.y)
                                                        }
                                                    }
                                            ) {
                                                RichTextEditor(
                                                    state = rich,
                                                    textStyle = baseStyle,
                                                    colors = richColors,
                                                    modifier = Modifier.fillMaxSize().focusRequester(bodyFocus)
                                                )
                                            }
                                        } else if (htmlToPlain(rich.toHtml()).isNotBlank()) {
                                            RichText(
                                                state = rich,
                                                style = baseStyle,
                                                modifier = Modifier.weight(1f).fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                                // Botão de favorito (marcador de página) estilo Samsung Notes
                                Row(
                                    Modifier.align(Alignment.TopEnd).padding(6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            val tb = NoteAttachment.TextBoxItem(pageIndex = idx, text = "")
                                            attachments.add(tb)
                                            editingTextBoxId = tb.id
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.StickyNote2, "Adicionar nota na página", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            val next = if (isBookmarked) bookmarkedSet - idx else bookmarkedSet + idx
                                            note = n.copy(bookmarkedPages = next.sorted().joinToString(","))
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                            "Favoritar página",
                                            tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                // Notas adesivas / caixas de texto posicionáveis sobre a página do PDF
                                attachments.forEachIndexed { aIdx, att ->
                                    val editableOverlay = mode != EditorMode.READ && !readOnlyPanMode
                                    if (att is NoteAttachment.TextBoxItem && att.pageIndex == idx) {
                                        val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                        val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                        Box(Modifier.offset { IntOffset(pxX, pxY) }) {
                                            StickyTextBoxCard(
                                                item = att,
                                                editable = editableOverlay,
                                                onClick = { editingTextBoxId = att.id },
                                                onToggleCollapse = {
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = att.copy(collapsed = !att.collapsed)
                                                },
                                                onDelete = { attachments.removeAll { it.id == att.id } },
                                                onMove = { dx, dy ->
                                                    val rawX = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.85f)
                                                    val rawY = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.90f)
                                                    val others = attachments.filter { it.id != att.id }.mapNotNull {
                                                        when (it) {
                                                            is NoteAttachment.TextBoxItem -> if (it.pageIndex == idx) it.xNorm to it.yNorm else null
                                                            is NoteAttachment.StickerItem -> if (it.pageIndex == idx) it.xNorm to it.yNorm else null
                                                            is NoteAttachment.LinkItem -> if (it.pageIndex == idx) it.xNorm to it.yNorm else null
                                                            else -> null
                                                        }
                                                    }
                                                    val snap = computeMagneticSnap(rawX, rawY, others)
                                                    activeGuideX = snap.guideX
                                                    activeGuideY = snap.guideY
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = snap.xNorm, yNorm = snap.yNorm)
                                                }
                                            )
                                        }
                                    } else if (att is NoteAttachment.StickerItem && att.pageIndex == idx) {
                                        val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                        val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                        Box(Modifier.offset { IntOffset(pxX, pxY) }) {
                                            DraggableStickerCard(
                                                item = att,
                                                editable = editableOverlay,
                                                onMove = { dx, dy ->
                                                    val rawX = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.88f)
                                                    val rawY = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.92f)
                                                    val snap = computeMagneticSnap(rawX, rawY, emptyList())
                                                    activeGuideX = snap.guideX
                                                    activeGuideY = snap.guideY
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = snap.xNorm, yNorm = snap.yNorm)
                                                },
                                                onDragEnd = { activeGuideX = null; activeGuideY = null },
                                                onDelete = { attachments.removeAll { it.id == att.id } }
                                            )
                                        }
                                    } else if (att is NoteAttachment.LinkItem && att.pageIndex == idx) {
                                        val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                        val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                        Box(Modifier.offset { IntOffset(pxX, pxY) }) {
                                            DraggableLinkChip(
                                                item = att,
                                                editable = editableOverlay,
                                                onClick = {
                                                    if (att.targetNoteId != null) onOpenNote(att.targetNoteId)
                                                    else if (att.targetPageIndex != null) targetPdfSearchPage = att.targetPageIndex
                                                },
                                                onMove = { dx, dy ->
                                                    val rawX = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.85f)
                                                    val rawY = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.92f)
                                                    val snap = computeMagneticSnap(rawX, rawY, emptyList())
                                                    activeGuideX = snap.guideX
                                                    activeGuideY = snap.guideY
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = snap.xNorm, yNorm = snap.yNorm)
                                                },
                                                onDragEnd = { activeGuideX = null; activeGuideY = null },
                                                onDelete = { attachments.removeAll { it.id == att.id } }
                                            )
                                        }
                                    } else if (att is NoteAttachment.StudyTapeItem && att.pageIndex == idx) {
                                        val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                        val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                        Box(Modifier.offset { IntOffset(pxX, pxY) }) {
                                            DraggableStudyTapeCard(
                                                item = att,
                                                pageWidthPx = pageBoxSize.width,
                                                editable = editableOverlay,
                                                onToggleReveal = {
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = att.copy(revealed = !att.revealed)
                                                },
                                                onUpdate = { updated ->
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = updated
                                                },
                                                onMove = { dx, dy ->
                                                    val rawX = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.88f)
                                                    val rawY = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.94f)
                                                    val snap = computeMagneticSnap(rawX, rawY, emptyList())
                                                    activeGuideX = snap.guideX; activeGuideY = snap.guideY
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = snap.xNorm, yNorm = snap.yNorm)
                                                },
                                                onDragEnd = { activeGuideX = null; activeGuideY = null },
                                                onDelete = { attachments.removeAll { it.id == att.id } }
                                            )
                                        }
                                    } else if (att is NoteAttachment.ImageItem && att.pageIndex == idx && idx > 0) {
                                        val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                        val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                        Box(Modifier.offset { IntOffset(pxX, pxY) }) {
                                            FloatingPdfImageCard(
                                                item = att,
                                                pageWidthPx = pageBoxSize.width,
                                                editable = editableOverlay,
                                                onUpdate = { updated ->
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = updated
                                                },
                                                onMove = { dx, dy ->
                                                    val rawX = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.85f)
                                                    val rawY = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.90f)
                                                    val snap = computeMagneticSnap(rawX, rawY, emptyList())
                                                    activeGuideX = snap.guideX; activeGuideY = snap.guideY
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = snap.xNorm, yNorm = snap.yNorm)
                                                },
                                                onDragEnd = { activeGuideX = null; activeGuideY = null },
                                                onCopy = { vm.copiedSnapshotPath.value = att.path },
                                                onDelete = { attachments.removeAll { it.id == att.id } }
                                            )
                                        }
                                    }
                                }
                                AlignmentGuideLinesOverlay(activeGuideX, activeGuideY, Modifier.matchParentSize())
                            }
                        }

                        if (hasPdf && twoPageSpread && pdfPageEntries.isNotEmpty()) {
                            item(key = "pdf_two_page_spread") {
                                val spreads = remember(pdfPageEntries.toList()) { pdfPageEntries.chunked(2) }
                                val pagerState = rememberPagerState(pageCount = { spreads.size })
                                LaunchedEffect(targetPdfSearchPage) {
                                    val p = targetPdfSearchPage ?: return@LaunchedEffect
                                    val spreadIdx = (p / 2).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                                    pagerState.animateScrollToPage(spreadIdx)
                                }
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier.fillParentMaxWidth().fillParentMaxHeight(),
                                    userScrollEnabled = mode != EditorMode.PEN || effectivePenOnly || readOnlyPanMode
                                ) { sIdx ->
                                    val pair = spreads[sIdx]
                                    Row(
                                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        pair.forEachIndexed { offsetInPair, (pdf, spec, pageNum) ->
                                            val globalIdx = sIdx * 2 + offsetInPair
                                            Box(Modifier.weight(1f)) {
                                                PdfPageOverlayContent(globalIdx, pdf, spec, pageNum)
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        } else if (hasPdf && pdfScrollHorizontal && pdfPageEntries.isNotEmpty()) {
                            item(key = "pdf_horizontal_book") {
                                val pagerState = rememberPagerState(pageCount = { pdfPageEntries.size })
                                LaunchedEffect(targetPdfSearchPage) {
                                    val p = targetPdfSearchPage ?: return@LaunchedEffect
                                    if (p in 0 until pdfPageEntries.size) pagerState.animateScrollToPage(p)
                                }
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier.fillParentMaxWidth().fillParentMaxHeight(),
                                    userScrollEnabled = mode != EditorMode.PEN || effectivePenOnly || readOnlyPanMode
                                ) { idx ->
                                    val (pdf, spec, pageNum) = pdfPageEntries[idx]
                                    Box(
                                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        PdfPageOverlayContent(idx, pdf, spec, pageNum)
                                    }
                                }
                            }
                        } else if (!hasPdf) {
                            val pageAspect = effectivePageAspect
                            val extraNotePages = if (notePages.size > 1) notePages.drop(1) else emptyList()
                            lazyItemsIndexed(extraNotePages, key = { idx, tplPg -> "note_page_${idx + 1}_$tplPg" }) { idx, tplPageIdx ->
                                val realPageIdx = idx + 1
                                var subPageSize by remember { mutableStateOf(IntSize(800, 1100)) }
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    tonalElevation = 1.dp,
                                    shadowElevation = 2.dp,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = if (settings.pageStyle == PageStyle.PAGES) 6.dp else 4.dp)
                                        .aspectRatio(pageAspect)
                                        .onSizeChanged {
                                            itemHeights[realPageIdx] = it.height
                                            if (it.width > 0 && it.height > 0) subPageSize = it
                                        }
                                ) {
                                    Box(Modifier.fillMaxSize()) {
                                        PaperBackground(paper, Modifier.matchParentSize(), customSpec = n.paper, pageIndex = tplPageIdx)
                                        FreePageOverlays(pageIdx = realPageIdx, pageBoxSize = subPageSize)
                                        if (settings.pageStyle == PageStyle.PAGES) {
                                            Text(
                                                "Pág. ${realPageIdx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            item(key = "add_page_footer") {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp, horizontal = 24.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            addBlankOrNextNotePage()
                                            scope.launch {
                                                kotlinx.coroutines.delay(80L)
                                                runCatching { listState.animateScrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1) }
                                            }
                                        }
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Default.Add, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "Toque ou arraste a página para cima para adicionar",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else if (pdfPageEntries.isEmpty()) {
                            item(key = "pdf_downloading") {
                                Box(
                                    Modifier.fillParentMaxWidth().padding(vertical = 80.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
                                        Text("Baixando PDF da nuvem...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        } else {
                            lazyItemsIndexed(pdfPageEntries, key = { idx, e -> "${e.first.id}_${e.second.srcPage}_${e.second.rotation}_$idx" }) { idx, (pdf, spec, pageNum) ->
                                PdfPageOverlayContent(idx, pdf, spec, pageNum) { measured ->
                                    itemHeights[idx] = measured.height
                                }
                            }
                        }
                    }
                }
                // Camada de desenho S Pen fora do graphicsLayer para alinhamento 1:1 com a ponta da S Pen em qualquer zoom
                InkCanvas(
                    strokes = strokes,
                    enabled = mode == EditorMode.PEN,
                    penOnly = effectivePenOnly,
                    pen = activePen, shape = activeShape, shapeFill = shapeFill, lineStyle = activeLineStyle, straightHighlighter = straightHighlighter,
                    color = penColor, width = penWidth, alpha = penAlpha,
                    eraserRadius = eraserRadius,
                    lassoRectMode = lassoRectMode,
                    lassoIncludePartial = lassoIncludePartial,
                    scrollOffsetY = scrollOffsetY,
                    zoom = zoom,
                    pan = pan,
                    selectedIndices = selectedStrokeIndices,
                    onSelectStrokes = { selectedStrokeIndices = it; lassoColorMenu = false },
                    onSelectionBoundsChange = { lassoSelectionBounds = it },
                    recordedAudioElapsedMs = {
                        if (recorder != null && recordingStartMs > 0L) System.currentTimeMillis() - recordingStartMs else -1L
                    },
                    scribbleToErase = settings.scribbleToErase,
                    onEraseInBounds = { minX, minY, maxX, maxY ->
                        val r = Rect(minX, minY, maxX, maxY)
                        val kept = strokes.filterNot { s -> s.points.any { p -> r.contains(Offset(p.x, p.y)) } }
                        if (kept.size != strokes.size) { strokes.clear(); strokes.addAll(kept) }
                    },
                    onToggleTapeAt = { tx, ty ->
                        val hitIdx = strokes.indexOfLast { s ->
                            s.pen == PenType.TAPE && s.points.any { p -> hypot(p.x - tx, p.y - ty) <= (s.width * 0.7f + 16f) }
                        }
                        if (hitIdx >= 0) {
                            strokes[hitIdx] = strokes[hitIdx].copy(revealed = !strokes[hitIdx].revealed)
                            true
                        } else false
                    },
                    onMoveSelected = { dx, dy ->
                        selectedStrokeIndices.forEach { idx ->
                            val s = strokes.getOrNull(idx) ?: return@forEach
                            strokes[idx] = s.copy(points = s.points.map { it.copy(x = it.x + dx, y = it.y + dy) })
                        }
                    },
                    onAddStroke = { strokes.add(it); redoStack.clear() },
                    onEraseAt = { x, y ->
                        val kept = eraseHitTest(strokes, x, y, eraserRadius, eraserAreaMode, eraseHighlighterOnly)
                        if (kept != strokes) { strokes.clear(); strokes.addAll(kept) }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                // HUD de zoom estilo Samsung Notes: minimapa + barra (- | % | + | cadeado)
                if (zoom > 1.02f || zoom < 0.98f || zoomLocked) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                    ) {
                        if (zoom > 1.02f && boxSize.width > 0) {
                            // Minimapa da área visível
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                tonalElevation = 4.dp,
                                modifier = Modifier.size(54.dp, 72.dp).border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
                            ) {
                                val accent = MaterialTheme.colorScheme.primary
                                Canvas(Modifier.fillMaxSize()) {
                                    val vw = size.width / zoom
                                    val vh = size.height / zoom
                                    val vx = (-pan.x / (boxSize.width * zoom)) * size.width
                                    val vy = (-pan.y / (boxSize.height * zoom)) * size.height
                                    drawRect(accent.copy(alpha = 0.25f), Offset(vx, vy), androidx.compose.ui.geometry.Size(vw, vh))
                                    drawRect(accent, Offset(vx, vy), androidx.compose.ui.geometry.Size(vw, vh), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
                                }
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                            tonalElevation = 6.dp
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)) {
                                IconButton({ setZoomAtCenter(((zoom * 10f).roundToInt() - 1) / 10f) }, Modifier.size(30.dp), enabled = !zoomLocked && zoom > 0.61f) {
                                    Icon(Icons.Default.Remove, "Diminuir zoom", Modifier.size(18.dp))
                                }
                                Text(
                                    "${(zoom * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.clickable(enabled = !zoomLocked) { zoom = 1f; pan = Offset.Zero }.padding(horizontal = 4.dp)
                                )
                                IconButton({ setZoomAtCenter(((zoom * 10f).roundToInt() + 1) / 10f) }, Modifier.size(30.dp), enabled = !zoomLocked && zoom < 4.99f) {
                                    Icon(Icons.Default.Add, "Aumentar zoom", Modifier.size(18.dp))
                                }
                                Text(" | ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                IconButton({ zoom = 1f; pan = Offset.Zero }, Modifier.size(30.dp), enabled = !zoomLocked) {
                                    Icon(Icons.Default.ZoomOutMap, "Ajustar à tela", Modifier.size(18.dp))
                                }
                                IconButton({ zoomLocked = !zoomLocked }, Modifier.size(30.dp)) {
                                    Icon(
                                        if (zoomLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                        if (zoomLocked) "Destravar zoom" else "Travar zoom",
                                        tint = if (zoomLocked) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                if (mode != EditorMode.READ && settings.toolbarDock == "LEFT") {
                    Box(Modifier.align(Alignment.CenterStart).padding(start = 6.dp)) { ActiveEditorToolbar() }
                }
                if (mode != EditorMode.READ && settings.toolbarDock == "RIGHT") {
                    Box(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)) { ActiveEditorToolbar() }
                }
                if (mode != EditorMode.READ && settings.toolbarDock == "FLOAT") {
                    Box(Modifier.offset { IntOffset(floatBarOffset.x.roundToInt(), floatBarOffset.y.roundToInt()) }) {
                        ActiveEditorToolbar()
                    }
                }
                // Menu contextual flutuante do Laço perto da seleção (Copiar, Duplicar, Cor/Espessura, Redimensionar, OCR, Excluir)
                if (mode == EditorMode.PEN && selectedStrokeIndices.isNotEmpty() && lassoSelectionBounds != null) {
                    val b = lassoSelectionBounds!!
                    val menuX = ((b.left * zoom + pan.x).coerceIn(12f, (boxSize.width - 340f).coerceAtLeast(12f))).roundToInt()
                    val rawTop = b.top * zoom + pan.y - 128f
                    val menuY = (if (rawTop < 12f) (b.bottom * zoom + pan.y + 12f) else rawTop)
                        .coerceIn(12f, (boxSize.height - 140f).coerceAtLeast(12f)).roundToInt()
                    val selectedList = selectedStrokeIndices.mapNotNull { strokes.getOrNull(it) }
                    fun scaleSelected(factor: Float) {
                        val cx = b.center.x
                        val cy = b.center.y + scrollOffsetY
                        selectedStrokeIndices.forEach { idx ->
                            val s = strokes.getOrNull(idx) ?: return@forEach
                            strokes[idx] = s.copy(
                                width = (s.width * factor).coerceIn(2f, 60f),
                                points = s.points.map { pt ->
                                    pt.copy(x = cx + (pt.x - cx) * factor, y = cy + (pt.y - cy) * factor)
                                }
                            )
                        }
                    }
                    Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                        tonalElevation = 8.dp,
                        shadowElevation = 10.dp,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.offset { IntOffset(menuX, menuY) }
                    ) {
                        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(
                                    onClick = { copiedStrokes = selectedList.map { it.copy() } },
                                    modifier = Modifier.size(32.dp)
                                ) { Icon(Icons.Default.ContentCopy, "Copiar traços", Modifier.size(17.dp)) }
                                IconButton(
                                    onClick = {
                                        val startIdx = strokes.size
                                        selectedList.forEach { s ->
                                            strokes.add(s.copy(points = s.points.map { it.copy(x = it.x + 28f, y = it.y + 28f) }))
                                        }
                                        selectedStrokeIndices = (startIdx until strokes.size).toSet()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) { Icon(Icons.Default.LibraryAdd, "Duplicar traços", Modifier.size(17.dp)) }
                                IconButton(
                                    onClick = { lassoColorMenu = !lassoColorMenu },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Palette,
                                        "Cor e espessura",
                                        Modifier.size(17.dp),
                                        tint = if (lassoColorMenu) MaterialTheme.colorScheme.primary else LocalContentColor.current
                                    )
                                }
                                IconButton(onClick = { scaleSelected(0.86f) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.ZoomOut, "Diminuir seleção", Modifier.size(16.dp))
                                }
                                IconButton(onClick = { scaleSelected(1.16f) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.ZoomIn, "Aumentar seleção", Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (!ocrRunning && selectedList.isNotEmpty()) {
                                            ocrRunning = true
                                            scope.launch {
                                                val txt = recognizeStrokesText(selectedList)
                                                ocrRunning = false
                                                ocrDialogText = txt.ifBlank { "Nenhum texto manuscrito reconhecido." }
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    if (ocrRunning) CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                                    else Icon(Icons.Default.TextFields, "Converter escrita em texto (OCR)", Modifier.size(17.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (selectedList.isNotEmpty()) {
                                            saveNormalizedElement(ctx, "Elemento ${savedElements.size + 1}", selectedList)
                                            savedElements = loadSavedElements(ctx)
                                            selectedStrokeIndices = emptySet()
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) { Icon(Icons.Default.BookmarkAdd, "Salvar em Elementos", Modifier.size(17.dp)) }
                                IconButton(
                                    onClick = {
                                        val rem = selectedStrokeIndices.sortedDescending()
                                        for (i in rem) if (i in strokes.indices) strokes.removeAt(i)
                                        selectedStrokeIndices = emptySet()
                                        lassoColorMenu = false
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) { Icon(Icons.Default.Delete, "Excluir seleção", Modifier.size(17.dp), tint = MaterialTheme.colorScheme.error) }
                            }
                            if (lassoColorMenu) {
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    PenPalette.take(8).forEach { col ->
                                        Box(
                                            Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(Color(col))
                                                .border(1.dp, Color.Gray.copy(alpha = 0.6f), CircleShape)
                                                .clickable {
                                                    selectedStrokeIndices.forEach { idx ->
                                                        strokes.getOrNull(idx)?.let { strokes[idx] = it.copy(color = col) }
                                                    }
                                                }
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            selectedStrokeIndices.forEach { idx ->
                                                strokes.getOrNull(idx)?.let { strokes[idx] = it.copy(width = (it.width - 2f).coerceAtLeast(2f)) }
                                            }
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) { Icon(Icons.Default.Remove, "Afinar traço", Modifier.size(15.dp)) }
                                    IconButton(
                                        onClick = {
                                            selectedStrokeIndices.forEach { idx ->
                                                strokes.getOrNull(idx)?.let { strokes[idx] = it.copy(width = (it.width + 2f).coerceAtMost(50f)) }
                                            }
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) { Icon(Icons.Default.Add, "Engrossar traço", Modifier.size(15.dp)) }
                                }
                            }
                        }
                    }
                } else if (mode == EditorMode.PEN && activePen == PenType.LASSO && copiedStrokes.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            val startIdx = strokes.size
                            copiedStrokes.forEach { s ->
                                strokes.add(s.copy(points = s.points.map { it.copy(x = it.x + 24f, y = it.y + 24f) }))
                            }
                            selectedStrokeIndices = (startIdx until strokes.size).toSet()
                        },
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Colar traços")
                    }
                }
                if (bottomPullPx > 4f) {
                    val pullProgress = (bottomPullPx / pullThresholdPx).coerceIn(0f, 1f)
                    val readyToAdd = pullProgress >= 1f
                    Surface(
                        shape = CircleShape,
                        color = if (readyToAdd) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(26.dp)) {
                                CircularProgressIndicator(
                                    progress = { pullProgress },
                                    modifier = Modifier.fillMaxSize(),
                                    strokeWidth = 3.dp,
                                    color = if (readyToAdd) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = if (readyToAdd) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                if (readyToAdd) "Solte para adicionar página" else "Arraste para cima para adicionar página",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (readyToAdd) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (readyToAdd) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (fullScreenMode) {
                    FilledTonalIconButton(
                        onClick = { fullScreenMode = false },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(10.dp)
                            .size(36.dp)
                    ) {
                        Icon(Icons.Default.FullscreenExit, "Sair da tela cheia", modifier = Modifier.size(18.dp))
                    }
                }
                if (pomodoroOpen && !presentationMode) {
                    PomodoroCornerWidget(
                        secondsLeft = pomodoroSecondsLeft,
                        running = pomodoroRunning,
                        isBreak = pomodoroBreak,
                        onToggleRun = { pomodoroRunning = !pomodoroRunning },
                        onReset = {
                            pomodoroRunning = false
                            pomodoroBreak = false
                            pomodoroSecondsLeft = pomodoroFocusMin * 60
                        },
                        onOpenConfig = { pomodoroConfigOpen = true },
                        onDrag = { dx, dy ->
                            val maxX = (boxSize.width - 220f).coerceAtLeast(24f)
                            val maxY = (boxSize.height - 60f).coerceAtLeast(24f)
                            pomodoroOffset = Offset(
                                (pomodoroOffset.x + dx).coerceIn(8f, maxX),
                                (pomodoroOffset.y + dy).coerceIn(8f, maxY)
                            )
                        },
                        onClose = { pomodoroOpen = false; pomodoroRunning = false },
                        modifier = Modifier.offset { IntOffset(pomodoroOffset.x.roundToInt(), pomodoroOffset.y.roundToInt()) }
                    )
                }
                if (snapshotMode && hasPdf) {
                    PdfSnapshotOverlay(
                        onCropDone = { l, t, r, b ->
                            snapshotMode = false
                            val curPageIdx = (targetPdfSearchPage ?: activePageIndex).coerceIn(0, (pdfPageEntries.size - 1).coerceAtLeast(0))
                            val entry = pdfPageEntries.getOrNull(curPageIdx)
                            if (entry != null) {
                                scope.launch {
                                    val path = capturePdfRectSnapshot(ctx, entry.first, entry.second, l, t, r, b)
                                    if (path != null) {
                                        attachments.add(NoteAttachment.ImageItem(path = path, pageIndex = curPageIdx))
                                    }
                                }
                            }
                        },
                        onCancel = { snapshotMode = false }
                    )
                }
                if (presentationMode) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                        tonalElevation = 6.dp,
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(14.dp)
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(
                                onClick = {
                                    val cur = targetPdfSearchPage ?: 0
                                    if (cur > 0) targetPdfSearchPage = cur - 1
                                },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.ChevronLeft, "Página anterior") }
                            Text("Apresentação • Laser", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            IconButton(
                                onClick = {
                                    val cur = targetPdfSearchPage ?: 0
                                    if (cur < pdfPageEntries.lastIndex) targetPdfSearchPage = cur + 1
                                },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.ChevronRight, "Próxima página") }
                            IconButton(
                                onClick = { presentationMode = false },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.Close, "Sair da apresentação") }
                        }
                    }
                }
                if (!presentationMode && !fullScreenMode && realTotalNotePages > 1) {
                    val indicatorCurPage = ((if (hasPdf) (targetPdfSearchPage ?: activePageIndex) else activePageIndex) + 1).coerceIn(1, realTotalNotePages)
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                        tonalElevation = 4.dp,
                        shadowElevation = 3.dp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 12.dp, bottom = 12.dp)
                            .clip(CircleShape)
                            .clickable { pdfSidebarOpen = !pdfSidebarOpen }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.ViewSidebar, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                "Pág. $indicatorCurPage / $realTotalNotePages",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                if (pdfSidebarOpen && !fullScreenMode) {
                    // Tocar fora da barra lateral de miniaturas fecha ela e mostra o conteúdo em tamanho normal
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Color.Black.copy(alpha = 0.08f))
                            .pointerInput(Unit) {
                                detectTapGestures { pdfSidebarOpen = false }
                            }
                    )
                }
                }
                if (splitSecondNote != null && !presentationMode) {
                    SplitSecondNotePane(
                        note = splitSecondNote!!,
                        colorFilter = pdfReadingColorFilter(pdfColorFilterMode),
                        onOpenFull = {
                            val targetId = splitSecondNoteId
                            splitSecondNoteId = null
                            if (targetId != null) onOpenNote(targetId)
                        },
                        onClose = { splitSecondNoteId = null },
                        modifier = Modifier.weight(0.85f).fillMaxHeight()
                    )
                }
                }
            }
        }
    }
    ocrDialogText?.let { initialOcr ->
        var editableOcr by remember(initialOcr) { mutableStateOf(initialOcr) }
        val clipMgr = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { ocrDialogText = null },
            title = { Text("Texto reconhecido (OCR)") },
            text = {
                OutlinedTextField(
                    value = editableOcr,
                    onValueChange = { editableOcr = it },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        clipMgr.setText(androidx.compose.ui.text.AnnotatedString(editableOcr))
                        ocrDialogText = null
                    }) { Text("Copiar") }
                    Button(onClick = {
                        val curPlain = htmlToPlain(rich.toHtml())
                        val sep = if (curPlain.isBlank()) "" else "<br>"
                        rich.setHtml(rich.toHtml() + sep + editableOcr.replace("\n", "<br>"))
                        ocrDialogText = null
                    }) { Text("Inserir na nota") }
                }
            },
            dismissButton = {
                TextButton(onClick = { ocrDialogText = null }) { Text("Fechar") }
            }
        )
    }
    if (stickerDialog) {
        StickerPickerDialog(
            savedElements = savedElements,
            onPick = { spec ->
                attachments.add(NoteAttachment.StickerItem(pageIndex = if (hasPdf) currentVisiblePdfPage else 0, kind = spec.kind, color = spec.defaultColor))
                stickerDialog = false
            },
            onPickElement = { el ->
                el.strokes.forEach { s ->
                    strokes.add(s.copy(points = s.points.map { it.copy(x = it.x + 80f, y = it.y + 160f) }))
                }
                stickerDialog = false
            },
            onDeleteElement = { id ->
                deleteSavedElement(ctx, id)
                savedElements = loadSavedElements(ctx)
            },
            onDismiss = { stickerDialog = false }
        )
    }
    if (internalLinkDialog) {
        InternalLinkDialog(
            notes = allNotes.filter { it.id != noteId },
            totalPages = attachments.filterIsInstance<NoteAttachment.PdfItem>().sumOf { it.pages.size.coerceAtLeast(1) }.coerceAtLeast(1),
            onCreate = { lbl, targetNoteId, targetPage ->
                attachments.add(
                    NoteAttachment.LinkItem(
                        pageIndex = targetPdfSearchPage ?: 0,
                        label = lbl,
                        targetNoteId = targetNoteId,
                        targetPageIndex = targetPage
                    )
                )
                internalLinkDialog = false
            },
            onDismiss = { internalLinkDialog = false }
        )
    }
    val splitPdfImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val (path, name) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { copyUriToAttachments(ctx, uri, "pdf") }
                val newId = vm.createPdfNote(path, name)
                splitSecondNoteId = newId
                splitNotePickerOpen = false
            }
        }
    }
    if (splitNotePickerOpen) {
        SplitNotePickerDialog(
            notes = allNotes,
            folders = folders,
            currentNoteId = noteId,
            onPick = { picked ->
                splitSecondNoteId = picked.id
                splitNotePickerOpen = false
            },
            onImportPdf = { splitPdfImportLauncher.launch(arrayOf("application/pdf")) },
            onDismiss = { splitNotePickerOpen = false }
        )
    }
    if (pomodoroConfigOpen) {
        PomodoroConfigDialog(
            focusMinutes = pomodoroFocusMin,
            breakMinutes = pomodoroBreakMin,
            alarmSound = pomodoroAlarmSound,
            onApply = { fm, bm, snd ->
                pomodoroFocusMin = fm
                pomodoroBreakMin = bm
                pomodoroAlarmSound = snd
                if (!pomodoroRunning) {
                    pomodoroBreak = false
                    pomodoroSecondsLeft = fm * 60
                }
                pomodoroConfigOpen = false
            },
            onDismiss = { pomodoroConfigOpen = false }
        )
    }
    if (mindMapDialog) {
        MindMapDialog(
            initialMode = settings.mindMapMode,
            onInsert = { imgPath, mdText ->
                attachments.add(NoteAttachment.ImageItem(path = imgPath, pageIndex = 0, widthFraction = 0.92f))
                if (!mdText.isNullOrBlank()) {
                    val htmlAdd = mdText.lines().joinToString("<br>") {
                        android.text.TextUtils.htmlEncode(it)
                    }
                    rich.setHtml(rich.toHtml() + "<br>" + htmlAdd)
                }
                mindMapDialog = false
            },
            onDismiss = { mindMapDialog = false }
        )
    }
    if (paperMenu) {
        TemplatesPickerDialog(
            selected = paper,
            currentSpec = n.paper,
            onPick = { pickedSpec ->
                note = n.copy(paper = pickedSpec)
                paperMenu = false
            },
            onDismiss = { paperMenu = false }
        )
    }
    if (shareDialog) {
        ShareNoteDialog(
            title = n.title.ifBlank { "Sem título" },
            plain = htmlToPlain(rich.toHtml()),
            onShareText = {
                shareDialog = false
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, n.title + "\n\n" + htmlToPlain(rich.toHtml())), "Compartilhar"))
            },
            onSavePng = {
                shareDialog = false
                scope.launch { exportAndSharePng(ctx, n.title, htmlToPlain(rich.toHtml()), attachments, strokes, paperSpec = n.paper) }
            },
            onPrint = {
                shareDialog = false
                scope.launch { printNoteAsPdf(ctx, n.title, htmlToPlain(rich.toHtml()), attachments, strokes, paperSpec = n.paper) }
            },
            onExportPdf = {
                shareDialog = false
                scope.launch { exportAndSharePdf(ctx, n.title, htmlToPlain(rich.toHtml()), attachments, strokes, paperSpec = n.paper) }
            },
            onDismiss = { shareDialog = false }
        )
    }
    if (coverDialog) {
        CoverPickerDialog(
            selected = n.cover,
            coverImage = n.coverImage,
            onPick = { c, img -> note = n.copy(cover = c, coverImage = img); coverDialog = false },
            onDismiss = { coverDialog = false }
        )
    }

    if (folderMenu) {
        MoveToFolderSheet(
            folders = folders,
            counts = folderCounts,
            currentFolderId = n.folderId,
            itemCount = 1,
            onMove = { destId, _ ->
                note = n.copy(folderId = destId)
                vm.save(current().copy(folderId = destId))
                folderMenu = false
            },
            onCreateAndMove = { newName, color, parentId ->
                scope.launch {
                    val newId = vm.createFolder(newName, color, parentId)
                    if (newId != null) {
                        note = n.copy(folderId = newId)
                        vm.save(current().copy(folderId = newId))
                    }
                    folderMenu = false
                }
            },
            onDismiss = { folderMenu = false }
        )
    }

    pageOrganizerPdf?.let { pdf ->
        PageOrganizerDialog(
            pdf = pdf,
            onApply = { newPages ->
                val idx = attachments.indexOfFirst { it.id == pdf.id }
                if (idx >= 0) attachments[idx] = pdf.copy(pages = newPages)
                pageOrganizerPdf = null
            },
            onRemovePdf = {
                attachments.removeAll { it.id == pdf.id }
                pageOrganizerPdf = null
            },
            onDismiss = { pageOrganizerPdf = null }
        )
    }

    editingTextBoxId?.let { tbId ->
        val tb = attachments.filterIsInstance<NoteAttachment.TextBoxItem>().firstOrNull { it.id == tbId }
        if (tb != null) {
            TextBoxEditDialog(
                item = tb,
                onSave = { updated ->
                    val idx = attachments.indexOfFirst { it.id == tbId }
                    if (idx >= 0) attachments[idx] = updated
                    editingTextBoxId = null
                },
                onDelete = {
                    attachments.removeAll { it.id == tbId }
                    editingTextBoxId = null
                },
                onDismiss = {
                    if (tb.text.isBlank()) attachments.removeAll { it.id == tbId }
                    editingTextBoxId = null
                }
            )
        } else {
            editingTextBoxId = null
        }
    }
}

private data class OrganizerPageEntry(
    val uid: String = java.util.UUID.randomUUID().toString(),
    val spec: PdfPageSpec,
)

@Composable
private fun PageOrganizerDialog(
    pdf: NoteAttachment.PdfItem,
    onApply: (List<PdfPageSpec>) -> Unit,
    onRemovePdf: () -> Unit,
    onDismiss: () -> Unit,
) {
    val pages = remember { mutableStateListOf<OrganizerPageEntry>() }
    var confirmDeletePdf by remember { mutableStateOf(false) }

    LaunchedEffect(pdf.id, pdf.path) {
        val initial = if (pdf.pages.isNotEmpty()) {
            pdf.pages
        } else {
            val count = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { getPdfPageCount(pdf.path) }
            (0 until count).map { PdfPageSpec(it, 0) }
        }
        pages.clear()
        initial.forEach { pages.add(OrganizerPageEntry(spec = it)) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Organizar páginas (${pages.size})", modifier = Modifier.weight(1f))
                IconButton({ confirmDeletePdf = true }) {
                    Icon(Icons.Default.DeleteForever, "Excluir PDF", tint = MaterialTheme.colorScheme.error)
                }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 440.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    FilledTonalButton(
                        onClick = { pages.add(OrganizerPageEntry(spec = PdfPageSpec(-1, 0))) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Página em branco")
                    }
                }
                val pageBounds = remember { mutableStateMapOf<String, Rect>() }
                var draggingUid by remember { mutableStateOf<String?>(null) }
                var dragOffset by remember { mutableStateOf(Offset.Zero) }
                var pointerInRoot by remember { mutableStateOf(Offset.Zero) }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    userScrollEnabled = draggingUid == null,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(pages, key = { _, item -> item.uid }) { idx, entry ->
                        val isDragging = draggingUid == entry.uid
                        val currentIdx by rememberUpdatedState(idx)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragging) 10f else 0f)
                                .graphicsLayer {
                                    if (isDragging) {
                                        translationX = dragOffset.x
                                        translationY = dragOffset.y
                                        scaleX = 1.05f
                                        scaleY = 1.05f
                                    }
                                }
                                .onGloballyPositioned { pageBounds[entry.uid] = it.boundsInRoot() }
                                .pointerInput(entry.uid) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { local ->
                                            draggingUid = entry.uid
                                            dragOffset = Offset.Zero
                                            pointerInRoot = (pageBounds[entry.uid]?.topLeft ?: Offset.Zero) + local
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragOffset += amount
                                            pointerInRoot += amount
                                            val targetUid = pageBounds.entries.firstOrNull { (u, r) ->
                                                u != entry.uid && r.contains(pointerInRoot)
                                            }?.key
                                            if (targetUid != null) {
                                                val from = pages.indexOfFirst { it.uid == entry.uid }
                                                val to = pages.indexOfFirst { it.uid == targetUid }
                                                if (from >= 0 && to >= 0 && from != to) {
                                                    val item = pages.removeAt(from)
                                                    pages.add(to, item)
                                                }
                                            }
                                        },
                                        onDragEnd = { draggingUid = null; dragOffset = Offset.Zero },
                                        onDragCancel = { draggingUid = null; dragOffset = Offset.Zero }
                                    )
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isDragging) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.fillMaxWidth().height(110.dp).background(Color.White)) {
                                    if (entry.spec.srcPage < 0) {
                                        Text("Em branco", style = MaterialTheme.typography.labelSmall, color = Color.Gray,
                                            modifier = Modifier.align(Alignment.Center))
                                    } else {
                                        var bmp by remember(pdf.path, entry.spec.srcPage) { mutableStateOf<ImageBitmap?>(null) }
                                        LaunchedEffect(pdf.path, entry.spec.srcPage) {
                                            bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                renderPdfPageThumbnail(pdf.path, entry.spec.srcPage, 220)?.asImageBitmap()
                                            }
                                        }
                                        if (bmp != null) {
                                            Image(
                                                bmp!!, "Página ${idx + 1}",
                                                Modifier.fillMaxSize().graphicsLayer(rotationZ = entry.spec.rotation.toFloat()),
                                                contentScale = ContentScale.Fit
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                                    ) {
                                        Text("${idx + 1}", color = Color.White, style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                    IconButton({
                                        val i = currentIdx
                                        if (i > 0) { val item = pages.removeAt(i); pages.add(i - 1, item) }
                                    }, Modifier.size(28.dp), enabled = idx > 0) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Mover antes", Modifier.size(15.dp))
                                    }
                                    IconButton({
                                        val i = currentIdx
                                        if (i < pages.lastIndex) { val item = pages.removeAt(i); pages.add(i + 1, item) }
                                    }, Modifier.size(28.dp), enabled = idx < pages.lastIndex) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Mover depois", Modifier.size(15.dp))
                                    }
                                    IconButton({
                                        val i = currentIdx
                                        val cur = pages[i]
                                        pages[i] = cur.copy(spec = cur.spec.copy(rotation = (cur.spec.rotation + 90) % 360))
                                    }, Modifier.size(28.dp)) {
                                        Icon(Icons.AutoMirrored.Filled.RotateRight, "Girar", Modifier.size(15.dp))
                                    }
                                    IconButton({
                                        val i = currentIdx
                                        pages.add(i + 1, entry.copy(uid = java.util.UUID.randomUUID().toString()))
                                    }, Modifier.size(28.dp)) {
                                        Icon(Icons.Default.ContentCopy, "Duplicar", Modifier.size(15.dp))
                                    }
                                    IconButton({
                                        val i = currentIdx
                                        if (pages.size > 1 && i in pages.indices) pages.removeAt(i)
                                    }, Modifier.size(28.dp), enabled = pages.size > 1) {
                                        Icon(Icons.Default.Delete, "Excluir página", Modifier.size(15.dp))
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
                enabled = pages.isNotEmpty(),
                onClick = { onApply(pages.map { it.spec }) }
            ) { Text("Aplicar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } }
    )

    if (confirmDeletePdf) {
        AlertDialog(
            onDismissRequest = { confirmDeletePdf = false },
            title = { Text("Remover PDF da nota?") },
            text = { Text("O arquivo \"${pdf.name}\" será removido desta nota.") },
            confirmButton = { TextButton({ confirmDeletePdf = false; onRemovePdf() }) { Text("Remover") } },
            dismissButton = { TextButton({ confirmDeletePdf = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun ManageAttachmentsDialog(
    attachments: List<NoteAttachment>,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<NoteAttachment?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gerenciar anexos") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val visibleAttachments = attachments.filterNot { it is NoteAttachment.PageOrderItem }
                if (visibleAttachments.isEmpty()) {
                    Text("Nenhum anexo nesta nota.")
                } else {
                    visibleAttachments.forEach { a ->
                        val (icon, label) = when (a) {
                            is NoteAttachment.PdfItem -> Icons.Default.PictureAsPdf to a.name
                            is NoteAttachment.ImageItem -> Icons.Default.Image to "Imagem"
                            is NoteAttachment.AudioItem -> Icons.Default.AudioFile to a.name
                            is NoteAttachment.CheckItem -> Icons.Default.CheckBox to a.text.ifBlank { "Item de lista" }
                            is NoteAttachment.TextBoxItem -> Icons.Default.StickyNote2 to a.text.ifBlank { "Nota na página ${a.pageIndex + 1}" }
                            is NoteAttachment.StickerItem -> Icons.Default.Star to "Adesivo: ${a.kind}"
                            is NoteAttachment.LinkItem -> Icons.Default.Link to "Link: ${a.label}"
                            is NoteAttachment.StudyTapeItem -> Icons.Default.VisibilityOff to "Fita de estudo"
                            is NoteAttachment.PageOrderItem -> Icons.Default.AutoStories to "Ordem de páginas"
                        }
                        ListItem(
                            headlineContent = { Text(label, maxLines = 1) },
                            leadingContent = { Icon(icon, null) },
                            trailingContent = {
                                IconButton({ pendingDelete = a }) {
                                    Icon(Icons.Default.Delete, "Remover", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Fechar") } }
    )
    pendingDelete?.let { a ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remover anexo?") },
            text = { Text("Deseja remover este anexo da nota?") },
            confirmButton = { TextButton({ onRemove(a.id); pendingDelete = null }) { Text("Remover") } },
            dismissButton = { TextButton({ pendingDelete = null }) { Text("Cancelar") } }
        )
    }
}

private val TextColors = listOf(Color.Unspecified, Color(0xFF111827), Color(0xFF1D4ED8), Color(0xFFDC2626), Color(0xFF15803D), Color(0xFF7E22CE))
private val HighlightColors = listOf(Color.Unspecified, Color(0x80FFEB3B), Color(0x80A7F3D0), Color(0x80BFDBFE), Color(0x80FBCFE8))

/** Barra de formatação completa para texto digitado (estilo Samsung Notes - Imagens 2 e 6, encaixável em baixo/topo/lados ao segurar e arrastar). */
@Composable
private fun FormatToolbar(
    rich: RichTextState,
    noteColor: Int,
    dock: String = "BOTTOM",
    onDockChange: (String) -> Unit = {},
    onFloatDrag: (Offset) -> Unit = {},
    onDragEndAtRoot: (Offset) -> Unit = {},
    colorShortcuts: List<Int> = emptyList(),
    recentColors: List<Int> = emptyList(),
    onSaveColorShortcut: (Int) -> Unit = {},
    onNoteColor: (Int) -> Unit,
    onSwitchToPen: () -> Unit = {},
    onAddCheck: () -> Unit = {},
) {
    var palette by remember { mutableStateOf<String?>(null) } // "note" | "text" | "highlight" | "style" | "size"
    var colorPage by remember { mutableIntStateOf(1) }
    var fullPickerMode by remember { mutableStateOf<String?>(null) } // "text" | "highlight"
    var linkDialog by remember { mutableStateOf(false) }
    var isDraggingBar by remember { mutableStateOf(false) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    var barRootPos by remember { mutableStateOf(Offset.Zero) }
    var pointerRoot by remember { mutableStateOf(Offset.Zero) }
    val haptic = LocalHapticFeedback.current
    val isVertical = dock == "LEFT" || dock == "RIGHT"
    val s = rich.currentSpanStyle
    val p = rich.currentParagraphStyle
    val currentFontSize = (s.fontSize.value.takeIf { !it.isNaN() && it > 0f } ?: 15f).toInt()
    val fontSizes = listOf(8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 20, 22, 24, 28, 32, 36, 42, 48)

    // Fecha automaticamente qualquer janela aberta na barra de teclado ao tocar fora ou começar a escrever
    val dismissSignal = SPenController.dismissPopupsTrigger.intValue
    LaunchedEffect(dismissSignal) {
        if (dismissSignal > 0) palette = null
    }
    LaunchedEffect(palette) {
        if (palette == null) SPenController.activePopupBounds = null
    }

    val barDragModifier = Modifier
        .onGloballyPositioned { barRootPos = it.positionInRoot() }
        .pointerInput(dock) {
            detectDragGesturesAfterLongPress(
                onDragStart = { localOffset ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    isDraggingBar = true
                    dragDelta = Offset.Zero
                    pointerRoot = barRootPos + localOffset
                },
                onDrag = { change, amount ->
                    change.consume()
                    dragDelta += amount
                    pointerRoot += amount
                    if (dock == "FLOAT") onFloatDrag(amount)
                },
                onDragEnd = {
                    isDraggingBar = false
                    if (hypot(dragDelta.x, dragDelta.y) > 40f) {
                        onDragEndAtRoot(pointerRoot)
                    }
                    dragDelta = Offset.Zero
                },
                onDragCancel = {
                    isDraggingBar = false
                    dragDelta = Offset.Zero
                }
            )
        }

    @Composable
    fun FormatPalettePopup(modifier: Modifier = Modifier) {
        if (palette == null) return
        Box(modifier = Modifier.onGloballyPositioned { SPenController.activePopupBounds = it.boundsInRoot() }) {
        when (palette) {
            "note" -> ColorRow(NoteColors, NoteColors.getOrElse(noteColor) { Color.Unspecified }) { i -> onNoteColor(i) }
            "text", "highlight" -> {
                val isHighlight = palette == "highlight"
                val activeColor = if (isHighlight) s.background else s.color
                fun applyColor(c: Color) {
                    if (isHighlight) {
                        val hc = if (c == Color.Unspecified) Color.Unspecified else c.copy(alpha = 0.45f)
                        rich.toggleSpanStyle(SpanStyle(background = hc))
                    } else {
                        rich.toggleSpanStyle(SpanStyle(color = c))
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.large,
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(30.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .border(if (activeColor == Color.Unspecified) 2.5.dp else 1.dp,
                                        if (activeColor == Color.Unspecified) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                    .clickable { applyColor(Color.Unspecified) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.FormatColorReset, "Sem cor / padrão", Modifier.size(16.dp))
                            }

                            if (colorPage == 0) {
                                val slots = (colorShortcuts + List(7) { 0 }).take(7)
                                slots.forEach { sc ->
                                    if (sc != 0) {
                                        val sel = activeColor != Color.Unspecified && (activeColor.toArgb() and 0xFFFFFF) == (sc and 0xFFFFFF)
                                        Box(
                                            Modifier.size(30.dp).clip(CircleShape).background(Color(sc))
                                                .border(if (sel) 2.5.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                                .clickable { applyColor(Color(sc)) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (sel) Icon(Icons.Default.Check, null, tint = if (sc == 0xFFFFFFFF.toInt() || sc == 0xFFFACC15.toInt()) Color.Black else Color.White, modifier = Modifier.size(16.dp))
                                        }
                                    } else {
                                        val curInt = if (activeColor != Color.Unspecified) activeColor.toArgb() else 0xFF2563EB.toInt()
                                        Box(
                                            Modifier.size(30.dp).clip(CircleShape)
                                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape)
                                                .clickable { onSaveColorShortcut(curInt) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Add, "Salvar cor atual nos atalhos", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            } else {
                                val pageColors = ColorPages.getOrElse(colorPage - 1) { ColorPages[0] }
                                pageColors.forEach { c ->
                                    val sel = activeColor != Color.Unspecified && (activeColor.toArgb() and 0xFFFFFF) == (c and 0xFFFFFF)
                                    Box(
                                        Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                                            .border(if (sel) 2.5.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                            .clickable { applyColor(Color(c)) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (sel) {
                                            val checkTint = if (c == 0xFFFFFFFF.toInt() || c == 0xFFFACC15.toInt() || c == 0xFFFDE047.toInt()) Color.Black else Color.White
                                            Icon(Icons.Default.Check, null, tint = checkTint, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                            Box(
                                Modifier.size(30.dp).clip(CircleShape)
                                    .background(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                                    .border(1.5.dp, Color.White, CircleShape)
                                    .clickable { fullPickerMode = palette },
                                contentAlignment = Alignment.Center
                            ) {
                                val centerCol = if (activeColor != Color.Unspecified) activeColor else MaterialTheme.colorScheme.primary
                                Box(Modifier.size(12.dp).clip(CircleShape).background(centerCol).border(1.dp, Color.White, CircleShape))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ colorPage = 0 }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Schedule, "Atalhos de cores", Modifier.size(16.dp),
                                    tint = if (colorPage == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            (1..ColorPages.size).forEach { pIdx ->
                                Box(
                                    Modifier.padding(horizontal = 5.dp).size(if (colorPage == pIdx) 9.dp else 7.dp)
                                        .clip(CircleShape)
                                        .background(if (colorPage == pIdx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                                        .clickable { colorPage = pIdx }
                                )
                            }
                        }
                    }
                }
            }
            "style" -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Título" to 24.sp, "Subtítulo" to 19.sp, "Cabeçalho" to 17.sp, "Corpo" to 15.sp).forEach { (lbl, sp) ->
                    FilterChip(s.fontSize == sp, { rich.toggleSpanStyle(SpanStyle(fontSize = sp)); palette = null }, { Text(lbl) })
                }
            }
            "size" -> Surface(
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 6.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tamanho:", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 4.dp))
                    fontSizes.forEach { sz ->
                        val sel = currentFontSize == sz
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clip(MaterialTheme.shapes.small).clickable {
                                rich.toggleSpanStyle(SpanStyle(fontSize = sz.sp))
                            }
                        ) {
                            Text(
                                "$sz",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
        }
    }

    @Composable
    fun FormatItems() {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (isDraggingBar) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                .then(barDragModifier),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.DragIndicator, "Segure e arraste para mover a barra", Modifier.size(17.dp),
                tint = if (isDraggingBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(
            onClick = onSwitchToPen,
            modifier = Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Icon(Icons.Default.Gesture, "Modo S Pen / Desenho", Modifier.size(17.dp))
        }
        IconButton(onAddCheck, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.CheckBox, "Caixa de seleção", Modifier.size(18.dp)) }

        Box(
            Modifier.clip(MaterialTheme.shapes.small)
                .background(if (palette == "text") MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                .clickable { palette = if (palette == "text") null else "text" }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("A", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Box(
                    Modifier.size(18.dp, 3.dp).clip(CircleShape)
                        .background(if (s.color != Color.Unspecified) s.color else MaterialTheme.colorScheme.primary)
                )
            }
        }

        Box(
            Modifier.clip(MaterialTheme.shapes.small)
                .background(if (palette == "highlight") MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                .clickable { palette = if (palette == "highlight") null else "highlight" }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.FormatColorFill, "Cor de fundo do texto", Modifier.size(20.dp))
                Box(
                    Modifier.size(18.dp, 3.dp).clip(CircleShape)
                        .background(if (s.background != Color.Unspecified) s.background else Color(0xFFFACC15))
                )
            }
        }

        TextButton({ palette = if (palette == "style") null else "style" }) { Text("Aa ▾") }

        Surface(
            shape = MaterialTheme.shapes.small,
            color = if (palette == "size") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { palette = if (palette == "size") null else "size" }
        ) {
            Text(
                "$currentFontSize ▾",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        ToggleIcon(Icons.Default.FormatBold, "Negrito", s.fontWeight == FontWeight.Bold) { rich.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)) }
        ToggleIcon(Icons.Default.FormatItalic, "Itálico", s.fontStyle == FontStyle.Italic) { rich.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic)) }
        ToggleIcon(Icons.Default.FormatUnderlined, "Sublinhado", s.textDecoration?.contains(TextDecoration.Underline) == true) { rich.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.Underline)) }
        ToggleIcon(Icons.Default.StrikethroughS, "Tachado", s.textDecoration?.contains(TextDecoration.LineThrough) == true) { rich.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) }
        ToggleIcon(Icons.AutoMirrored.Filled.FormatAlignLeft, "Alinhar à esquerda", p.textAlign == TextAlign.Start) { rich.toggleParagraphStyle(ParagraphStyle(textAlign = TextAlign.Start)) }
        ToggleIcon(Icons.Default.FormatAlignCenter, "Centralizar", p.textAlign == TextAlign.Center) { rich.toggleParagraphStyle(ParagraphStyle(textAlign = TextAlign.Center)) }
        ToggleIcon(Icons.AutoMirrored.Filled.FormatAlignRight, "Alinhar à direita", p.textAlign == TextAlign.End) { rich.toggleParagraphStyle(ParagraphStyle(textAlign = TextAlign.End)) }
        ToggleIcon(Icons.AutoMirrored.Filled.FormatListBulleted, "Marcadores", rich.isUnorderedList) { rich.toggleUnorderedList() }
        ToggleIcon(Icons.Default.FormatListNumbered, "Numeração", rich.isOrderedList) { rich.toggleOrderedList() }
        IconButton({ linkDialog = true }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.AddLink, "Inserir link", Modifier.size(18.dp)) }
        ToggleIcon(Icons.Default.Palette, "Cor da nota", palette == "note") { palette = if (palette == "note") null else "note" }
        IconButton(
            onClick = {
                val order = listOf("BOTTOM", "RIGHT", "LEFT", "TOP", "FLOAT")
                val next = order[(order.indexOf(dock).coerceAtLeast(0) + 1) % order.size]
                onDockChange(next)
            },
            modifier = Modifier.size(30.dp)
        ) {
            Icon(
                if (dock == "FLOAT") Icons.Default.Dock else Icons.Default.OpenWith,
                "Alternar posição da barra (Embaixo / Lateral / Topo / Flutuante)",
                Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (dock == "FLOAT") {
        Column(Modifier.widthIn(max = 320.dp)) {
            Surface(
                shape = CircleShape,
                tonalElevation = if (isDraggingBar) 12.dp else 8.dp,
                shadowElevation = if (isDraggingBar) 14.dp else 8.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                modifier = barDragModifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), CircleShape)
            ) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FormatItems()
                }
            }
            FormatPalettePopup(Modifier.widthIn(max = 310.dp))
        }
    } else if (isVertical) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.navigationBarsPadding().padding(vertical = 6.dp)
        ) {
            if (dock == "RIGHT") FormatPalettePopup(Modifier.widthIn(max = 290.dp))
            Surface(
                shape = MaterialTheme.shapes.large,
                tonalElevation = if (isDraggingBar) 12.dp else 6.dp,
                shadowElevation = if (isDraggingBar) 12.dp else 6.dp,
                modifier = barDragModifier
            ) {
                Column(
                    Modifier.width(46.dp).heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FormatItems()
                }
            }
            if (dock == "LEFT") FormatPalettePopup(Modifier.widthIn(max = 290.dp))
        }
    } else {
        Column(Modifier.fillMaxWidth().let { if (dock == "BOTTOM") it.navigationBarsPadding() else it }) {
            if (dock == "BOTTOM") FormatPalettePopup(Modifier.fillMaxWidth())
            Surface(
                tonalElevation = if (isDraggingBar) 10.dp else 4.dp,
                shadowElevation = if (isDraggingBar) 8.dp else 0.dp,
                modifier = barDragModifier
            ) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FormatItems()
                }
            }
            if (dock == "TOP") FormatPalettePopup(Modifier.fillMaxWidth())
        }
    }

    fullPickerMode?.let { modeKey ->
        val isHi = modeKey == "highlight"
        val cur = if (isHi) s.background else s.color
        val initInt = if (cur != Color.Unspecified) cur.toArgb() else 0xFF2563EB.toInt()
        FullColorPickerDialog(
            initialColor = initInt,
            recentColors = recentColors,
            onConfirm = { picked ->
                val col = Color(picked)
                if (isHi) rich.toggleSpanStyle(SpanStyle(background = col.copy(alpha = 0.45f)))
                else rich.toggleSpanStyle(SpanStyle(color = col))
                onSaveColorShortcut(picked)
                fullPickerMode = null
            },
            onDismiss = { fullPickerMode = null }
        )
    }

    if (linkDialog) {
        var txt by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("https://") }
        AlertDialog(onDismissRequest = { linkDialog = false },
            title = { Text("Inserir link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(txt, { txt = it }, singleLine = true, label = { Text("Texto (opcional)") })
                    OutlinedTextField(url, { url = it }, singleLine = true, label = { Text("URL") })
                }
            },
            confirmButton = {
                TextButton({
                    val clean = url.trim().let { if (it.startsWith("http", true)) it else "https://$it" }
                    if (clean.length > 8) rich.addLink(txt.ifBlank { clean }, clean)
                    linkDialog = false
                }) { Text("Inserir") }
            },
            dismissButton = { TextButton({ linkDialog = false }) { Text("Cancelar") } })
    }
}

@Composable
private fun ColorRow(colors: List<Color>, selected: Color, onPick: (Int) -> Unit) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEachIndexed { i, c ->
            val bg = if (c == Color.Unspecified) MaterialTheme.colorScheme.surfaceVariant else c
            Box(Modifier.size(26.dp).clip(CircleShape).background(bg)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape)
                .clickable { onPick(i) }) {
                if (selected == c) Icon(Icons.Default.Check, null, Modifier.padding(4.dp), tint = Color.Black)
            }
        }
    }
}

@Composable
private fun ToggleIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, on: Boolean, onClick: () -> Unit) {
    IconToggleButton(checked = on, onCheckedChange = { onClick() }) { Icon(icon, desc) }
}

/** Fundo de papel adaptável ao Modo Claro e Escuro + suporte a modelo customizado por Imagem (PNG/JPG), PDF ou Planners nativos em PDF. */
@Composable
fun PaperBackground(t: PaperTemplate, modifier: Modifier, customSpec: String = "", pageIndex: Int = 0, previewMode: Boolean = false) {
    if (customSpec.startsWith("custom_img:") || customSpec.startsWith("custom_pdf:") || customSpec.startsWith("asset_pdf:")) {
        val ctx = LocalContext.current
        val isAssetPdf = customSpec.startsWith("asset_pdf:")
        val isPdf = customSpec.startsWith("custom_pdf:") || isAssetPdf
        var bmp by remember(customSpec, pageIndex, previewMode) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(customSpec, pageIndex, previewMode) {
            bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val path = if (isAssetPdf) {
                        com.daniellucas.dlnotes.data.BuiltInPdfPlanners.resolveFile(ctx, customSpec).absolutePath
                    } else {
                        customSpec.substringAfter(":")
                    }
                    if (isPdf) {
                        val total = getPdfPageCount(path).coerceAtLeast(1)
                        val targetIdx = pageIndex.coerceAtLeast(0) % total
                        val renderW = if (previewMode) 280 else 1080
                        cachedPdfPageBitmap(path, targetIdx, renderW, 0)
                    } else android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap()
                }.getOrNull()
            }
        }
        val img = bmp
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = "Modelo personalizado",
                modifier = modifier,
                contentScale = if (isAssetPdf) ContentScale.FillBounds else ContentScale.FillWidth,
                alpha = if (isAssetPdf) 1f else 0.92f
            )
            return
        }
    }
    if (t == PaperTemplate.BLANK) return
    val onBg = MaterialTheme.colorScheme.onBackground
    val isDarkBg = (onBg.red + onBg.green + onBg.blue) / 3f > 0.5f
    val line = if (isDarkBg) Color.White.copy(alpha = 0.16f) else Color(0xFF475569).copy(alpha = 0.24f)
    val accent = MaterialTheme.colorScheme.primary.copy(alpha = if (isDarkBg) 0.42f else 0.35f)
    Canvas(modifier) {
        val step = 28.dp.toPx()
        val w = size.width
        val h = size.height
        val isFullPage = w > 180.dp.toPx()
        val textColor = if (isDarkBg) Color.White.copy(alpha = 0.65f) else Color(0xFF1E293B).copy(alpha = 0.72f)
        fun drawLabel(txt: String, x: Float, y: Float, sizeDp: Float = 9.5f, bold: Boolean = true, alignCenter: Boolean = false) {
            if (!isFullPage) return
            drawContext.canvas.nativeCanvas.apply {
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = textColor.toArgb()
                    textSize = sizeDp.dp.toPx()
                    isFakeBoldText = bold
                    textAlign = if (alignCenter) android.graphics.Paint.Align.CENTER else android.graphics.Paint.Align.LEFT
                }
                drawText(txt, x, y, p)
            }
        }
        when (t) {
            PaperTemplate.LINED -> {
                val marginX = (w * 0.11f).coerceIn(8.dp.toPx(), 34.dp.toPx())
                drawLine(accent.copy(alpha = 0.35f), Offset(marginX, 0f), Offset(marginX, h), 1.2.dp.toPx())
                val lineStep = if (isFullPage) step else h / 9f
                var y = lineStep * 2f
                while (y < h) { drawLine(line, Offset(0f, y), Offset(w, y), 1.dp.toPx()); y += lineStep }
            }
            PaperTemplate.GRID -> {
                val gStep = if (isFullPage) step else w / 6f
                var y = 0f; while (y < h) { drawLine(line, Offset(0f, y), Offset(w, y), 1f); y += gStep }
                var x = 0f; while (x < w) { drawLine(line, Offset(x, 0f), Offset(x, h), 1f); x += gStep }
            }
            PaperTemplate.DOTTED -> {
                val dStep = if (isFullPage) step else w / 6f
                val r = if (isFullPage) 1.6.dp.toPx() else 1.1.dp.toPx()
                var y = dStep; while (y < h) { var x = dStep; while (x < w) { drawCircle(line, r, Offset(x, y)); x += dStep }; y += dStep }
            }
            PaperTemplate.CHECKLIST -> {
                val padX = w * 0.06f
                val boxSz = (w * 0.045f).coerceIn(5.dp.toPx(), 13.dp.toPx())
                val rStep = if (isFullPage) step * 1.25f else h / 8f
                var y = rStep * 1.8f
                drawLabel("LISTA DE TAREFAS & CHECKLIST", padX, rStep * 1.1f, 10f)
                while (y < h - rStep * 0.5f) {
                    drawRect(accent, Offset(padX, y - boxSz * 0.85f), androidx.compose.ui.geometry.Size(boxSz, boxSz), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
                    drawLine(line, Offset(padX + boxSz + padX * 0.6f, y), Offset(w - padX, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.TWO_COLUMN_LIST -> {
                val padX = w * 0.04f
                val midX = w * 0.5f
                val boxSz = (w * 0.04f).coerceIn(4.dp.toPx(), 11.dp.toPx())
                val topY = h * 0.12f
                val hdrH = (h * 0.045f).coerceIn(8.dp.toPx(), 22.dp.toPx())
                drawRect(accent.copy(alpha = 0.20f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(w - padX * 2, hdrH))
                drawLabel("PRIORIDADES / URGENTE", padX + 6.dp.toPx(), topY - hdrH * 0.28f)
                drawLabel("IMPORTANTES / ROTINA", midX + 6.dp.toPx(), topY - hdrH * 0.28f)
                drawLine(accent, Offset(midX, topY - hdrH), Offset(midX, h - padX), 1.3.dp.toPx())
                val rStep = if (isFullPage) step * 1.25f else (h - topY) / 7f
                var y = topY + rStep * 0.8f
                while (y < h - padX) {
                    drawRect(accent, Offset(padX, y - boxSz * 0.85f), androidx.compose.ui.geometry.Size(boxSz, boxSz), style = androidx.compose.ui.graphics.drawscope.Stroke(1.3.dp.toPx()))
                    drawLine(line, Offset(padX + boxSz + 4.dp.toPx(), y), Offset(midX - padX, y), 1.dp.toPx())
                    drawRect(accent, Offset(midX + padX, y - boxSz * 0.85f), androidx.compose.ui.geometry.Size(boxSz, boxSz), style = androidx.compose.ui.graphics.drawscope.Stroke(1.3.dp.toPx()))
                    drawLine(line, Offset(midX + padX + boxSz + 4.dp.toPx(), y), Offset(w - padX, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.DAILY_PLANNER -> {
                val padX = w * 0.04f
                val topBoxY = h * 0.04f
                val topBoxH = h * 0.13f
                // Cabeçalho de Prioridades do Dia
                drawRect(accent.copy(alpha = 0.16f), Offset(padX, topBoxY), androidx.compose.ui.geometry.Size(w - padX * 2, topBoxH))
                drawRect(accent, Offset(padX, topBoxY), androidx.compose.ui.geometry.Size(w - padX * 2, topBoxH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
                drawLabel("PRIORIDADES & FOCO DO DIA", padX + 8.dp.toPx(), topBoxY + 15.dp.toPx())
                // Divisão Horários (Esquerda 38%) vs Tarefas do Dia (Direita 62%)
                val splitX = w * 0.38f
                val bodyTop = topBoxY + topBoxH + h * 0.03f
                drawLabel("HORÁRIO (06h - 22h)", padX + 4.dp.toPx(), bodyTop + 10.dp.toPx())
                drawLabel("BLOCOS DE TAREFAS & NOTAS", splitX + 8.dp.toPx(), bodyTop + 10.dp.toPx())
                drawLine(accent, Offset(splitX, bodyTop), Offset(splitX, h - padX), 1.4.dp.toPx())
                val rStep = if (isFullPage) step * 1.15f else (h - bodyTop) / 7f
                var y = bodyTop + rStep
                var hour = 7
                while (y < h - padX) {
                    drawLine(line, Offset(padX, y), Offset(splitX - 4.dp.toPx(), y), 1.dp.toPx())
                    if (isFullPage && hour <= 22) {
                        drawLabel(String.format("%02d:00", hour), padX + 4.dp.toPx(), y - 5.dp.toPx(), 8.5f, bold = false)
                        hour++
                    }
                    val cR = (w * 0.015f).coerceIn(2.dp.toPx(), 4.dp.toPx())
                    drawCircle(accent.copy(alpha = 0.6f), cR, Offset(splitX + padX * 0.8f, y - cR), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                    drawLine(line, Offset(splitX + padX * 1.5f, y), Offset(w - padX, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.WEEKLY_PLANNER -> {
                val padX = w * 0.04f
                val topY = h * 0.06f
                val cols = 2
                val rows = 4
                val gap = w * 0.025f
                val cellW = (w - padX * 2 - gap) / cols
                val cellH = (h - topY - padX - gap * (rows - 1)) / rows
                val hdrH = (cellH * 0.22f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                val days = listOf("SEGUNDA-FEIRA", "TERÇA-FEIRA", "QUARTA-FEIRA", "QUINTA-FEIRA", "SEXTA-FEIRA", "SÁBADO", "DOMINGO", "METAS DA SEMANA")
                var dIdx = 0
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val cx = padX + c * (cellW + gap)
                        val cy = topY + r * (cellH + gap)
                        drawRect(accent.copy(alpha = 0.22f), Offset(cx, cy), androidx.compose.ui.geometry.Size(cellW, hdrH))
                        drawRect(line, Offset(cx, cy), androidx.compose.ui.geometry.Size(cellW, cellH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                        drawLabel(days.getOrElse(dIdx++) { "" }, cx + 6.dp.toPx(), cy + hdrH * 0.72f, 8.5f)
                        val lStep = (cellH - hdrH) / 4f
                        for (l in 1..3) {
                            val ly = cy + hdrH + l * lStep
                            drawLine(line.copy(alpha = 0.16f), Offset(cx + 4.dp.toPx(), ly), Offset(cx + cellW - 4.dp.toPx(), ly), 0.8.dp.toPx())
                        }
                    }
                }
            }
            PaperTemplate.MONTHLY_PLANNER -> {
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.04f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                val cols = 7
                val rows = 5
                val gridW = w - padX * 2
                val gridH = h - topY - padX * 1.5f
                val cw = gridW / cols
                val ch = gridH / rows
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(gridW, hdrH))
                val weekDays = listOf("SEG", "TER", "QUA", "QUI", "SEX", "SÁB", "DOM")
                for (c in 0 until cols) {
                    drawLabel(weekDays[c], padX + c * cw + cw * 0.5f, topY - hdrH * 0.25f, 8.5f, alignCenter = true)
                }
                for (r in 0..rows) {
                    val ry = topY + r * ch
                    drawLine(line, Offset(padX, ry), Offset(padX + gridW, ry), 1.dp.toPx())
                }
                for (c in 0..cols) {
                    val cx = padX + c * cw
                    drawLine(line, Offset(cx, topY - hdrH), Offset(cx, topY + gridH), 1.dp.toPx())
                }
            }
            PaperTemplate.STUDY_PLANNER -> {
                // Cronograma de Estudos: Matéria (34%), Teoria (20%), Questões (20%), Revisões D1, D7, D30 (26%)
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.045f).coerceIn(7.dp.toPx(), 22.dp.toPx())
                val fullW = w - padX * 2
                drawRect(accent.copy(alpha = 0.24f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(fullW, hdrH))
                val c1 = padX + fullW * 0.34f
                val c2 = c1 + fullW * 0.20f
                val c3 = c2 + fullW * 0.20f
                drawLabel("MATÉRIA / ASSUNTO", padX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("TEORIA", c1 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("QUESTÕES", c2 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("REVISÃO D1/D7/D30", c3 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                val rStep = if (isFullPage) 28.dp.toPx() else (h - topY - padX) / 7f
                var y = topY
                val revW = (padX + fullW - c3) / 3f
                val cR = (revW * 0.22f).coerceIn(1.8.dp.toPx(), 4.5.dp.toPx())
                while (y + rStep <= h - padX) {
                    drawLine(line, Offset(padX, y + rStep), Offset(padX + fullW, y + rStep), 1.dp.toPx())
                    for (i in 0 until 3) {
                        val rx = c3 + i * revW + revW * 0.5f
                        drawCircle(accent.copy(alpha = 0.55f), cR, Offset(rx, y + rStep * 0.5f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.1.dp.toPx()))
                    }
                    y += rStep
                }
                drawLine(accent, Offset(c1, topY - hdrH), Offset(c1, y), 1.2.dp.toPx())
                drawLine(accent, Offset(c2, topY - hdrH), Offset(c2, y), 1.2.dp.toPx())
                drawLine(accent, Offset(c3, topY - hdrH), Offset(c3, y), 1.2.dp.toPx())
            }
            PaperTemplate.FINANCIAL_PLANNER -> {
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.045f).coerceIn(7.dp.toPx(), 22.dp.toPx())
                val midX = w * 0.5f
                val botY = h * 0.80f
                val fullW = w - padX * 2
                // Top header
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(fullW, hdrH))
                drawLabel("ENTRADAS & RECEITAS (+)", padX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("SAÍDAS & DESPESAS (-)", midX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                // Coluna Receitas (esquerda) vs Despesas (direita)
                drawLine(accent, Offset(midX, topY - hdrH), Offset(midX, botY), 1.4.dp.toPx())
                val rStep = if (isFullPage) 26.dp.toPx() else (botY - topY) / 6f
                var y = topY + rStep
                while (y < botY) {
                    drawLine(line, Offset(padX, y), Offset(padX + fullW, y), 1.dp.toPx())
                    y += rStep
                }
                // Rodapé de Balanço e Saldo Final
                val footH = h - botY - padX * 1.2f
                drawRect(accent.copy(alpha = 0.16f), Offset(padX, botY + 4.dp.toPx()), androidx.compose.ui.geometry.Size(fullW, footH))
                drawRect(accent, Offset(padX, botY + 4.dp.toPx()), androidx.compose.ui.geometry.Size(fullW, footH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
                drawLabel("BALANÇO MENSAL & SALDO LÍQUIDO (R$):", padX + 8.dp.toPx(), botY + 20.dp.toPx(), 9.5f)
            }
            PaperTemplate.KANBAN_BOARD -> {
                val padX = w * 0.04f
                val topY = h * 0.07f
                val cols = 3
                val gap = w * 0.02f
                val colW = (w - padX * 2 - gap * 2) / cols
                val colH = h - topY - padX * 1.5f
                val hdrH = (colH * 0.07f).coerceIn(8.dp.toPx(), 24.dp.toPx())
                val titles = listOf("A FAZER", "FAZENDO", "FEITO")
                for (c in 0 until cols) {
                    val cx = padX + c * (colW + gap)
                    drawRect(accent.copy(alpha = 0.08f), Offset(cx, topY), androidx.compose.ui.geometry.Size(colW, colH))
                    drawRect(accent.copy(alpha = 0.24f), Offset(cx, topY), androidx.compose.ui.geometry.Size(colW, hdrH))
                    drawRect(line, Offset(cx, topY), androidx.compose.ui.geometry.Size(colW, colH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                    drawLabel(titles[c], cx + colW * 0.5f, topY + hdrH * 0.7f, 8.5f, alignCenter = true)
                    val cardH = (colH - hdrH) / 5.5f
                    var cardY = topY + hdrH + cardH * 0.2f
                    val padC = colW * 0.08f
                    while (cardY + cardH < topY + colH) {
                        drawRect(line.copy(alpha = 0.45f), Offset(cx + padC, cardY), androidx.compose.ui.geometry.Size(colW - padC * 2, cardH * 0.8f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                        cardY += cardH
                    }
                }
            }
            PaperTemplate.EISENHOWER_MATRIX -> {
                val padX = w * 0.04f
                val topY = h * 0.07f
                val matW = w - padX * 2
                val matH = h - topY - padX * 1.5f
                val midX = padX + matW * 0.5f
                val midY = topY + matH * 0.5f
                val hdrH = (matH * 0.06f).coerceIn(6.dp.toPx(), 22.dp.toPx())
                // Cabeçalhos dos 4 quadrantes
                drawRect(accent.copy(alpha = 0.24f), Offset(padX, topY), androidx.compose.ui.geometry.Size(matW * 0.5f, hdrH))
                drawRect(accent.copy(alpha = 0.16f), Offset(midX, topY), androidx.compose.ui.geometry.Size(matW * 0.5f, hdrH))
                drawRect(accent.copy(alpha = 0.16f), Offset(padX, midY), androidx.compose.ui.geometry.Size(matW * 0.5f, hdrH))
                drawRect(accent.copy(alpha = 0.09f), Offset(midX, midY), androidx.compose.ui.geometry.Size(matW * 0.5f, hdrH))
                drawLabel("1. URGENTE & IMPORTANTE (FAÇA)", padX + 6.dp.toPx(), topY + hdrH * 0.72f, 8.2f)
                drawLabel("2. NÃO URGENTE & IMP. (AGENDE)", midX + 6.dp.toPx(), topY + hdrH * 0.72f, 8.2f)
                drawLabel("3. URGENTE & NÃO IMP. (DELEGUE)", padX + 6.dp.toPx(), midY + hdrH * 0.72f, 8.2f)
                drawLabel("4. NÃO URGENTE / NÃO IMP. (ELIMINE)", midX + 6.dp.toPx(), midY + hdrH * 0.72f, 8.2f)
                // Borda externa e cruz central
                drawRect(accent, Offset(padX, topY), androidx.compose.ui.geometry.Size(matW, matH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx()))
                drawLine(accent, Offset(midX, topY), Offset(midX, topY + matH), 1.6.dp.toPx())
                drawLine(accent, Offset(padX, midY), Offset(padX + matW, midY), 1.6.dp.toPx())
            }
            PaperTemplate.VOCABULARY_LIST -> {
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.045f).coerceIn(7.dp.toPx(), 22.dp.toPx())
                val listW = w - padX * 2
                val c1 = padX + listW * 0.28f
                val c2 = c1 + listW * 0.42f
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(listW, hdrH))
                drawLabel("TERMO / CONCEITO", padX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("DEFINIÇÃO / SIGNIFICADO", c1 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("APLICAÇÃO / EXEMPLO", c2 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLine(accent, Offset(c1, topY - hdrH), Offset(c1, h - padX), 1.2.dp.toPx())
                drawLine(accent, Offset(c2, topY - hdrH), Offset(c2, h - padX), 1.2.dp.toPx())
                val rStep = if (isFullPage) 28.dp.toPx() else (h - topY - padX) / 7f
                var y = topY + rStep
                while (y < h - padX) {
                    drawLine(line, Offset(padX, y), Offset(padX + listW, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.CORNELL -> {
                val headerY = h * 0.11f
                val footerY = h * 0.80f
                val cueX = w * 0.30f
                // Cabeçalho de Tópico / Matéria / Data
                drawRect(accent.copy(alpha = 0.14f), Offset(0f, 0f), androidx.compose.ui.geometry.Size(w, headerY))
                drawLine(accent, Offset(0f, headerY), Offset(w, headerY), 1.8.dp.toPx())
                drawLabel("MÉTODO CORNELL • TEMA / DISCIPLINA:", 14.dp.toPx(), headerY * 0.62f, 9.5f)
                // Coluna de palavras-chave à esquerda
                drawLine(accent, Offset(cueX, headerY), Offset(cueX, footerY), 1.6.dp.toPx())
                drawLabel("TÓPICOS / CUE", 10.dp.toPx(), headerY + 16.dp.toPx(), 8.5f)
                drawLabel("ANOTAÇÕES & DESENVOLVIMENTO", cueX + 10.dp.toPx(), headerY + 16.dp.toPx(), 8.5f)
                // Linha divisória de Resumo no rodapé
                drawLine(accent, Offset(0f, footerY), Offset(w, footerY), 1.8.dp.toPx())
                drawRect(accent.copy(alpha = 0.10f), Offset(0f, footerY), androidx.compose.ui.geometry.Size(w, h - footerY))
                drawLabel("SÍNTESE & RESUMO FINAL", 14.dp.toPx(), footerY + 16.dp.toPx(), 8.5f)
                val rStep = if (isFullPage) step * 0.95f else (footerY - headerY) / 6f
                var y = headerY + rStep * 1.2f
                while (y < footerY) {
                    drawLine(line, Offset(cueX + 6.dp.toPx(), y), Offset(w - 8.dp.toPx(), y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.LAW_NOTEBOOK -> {
                // Caderno de Legislação & Artigos: Cabeçalho Lei/Artigo + 3 colunas (Artigo | Doutrina | Banca)
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.045f).coerceIn(7.dp.toPx(), 22.dp.toPx())
                val fullW = w - padX * 2
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(fullW, hdrH))
                val c1 = padX + fullW * 0.34f
                val c2 = c1 + fullW * 0.38f
                drawLabel("DISPOSITIVO / ARTIGO", padX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("DOUTRINA & INTERPRETAÇÃO", c1 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("ALERTA DE BANCA", c2 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLine(accent, Offset(c1, topY - hdrH), Offset(c1, h - padX), 1.4.dp.toPx())
                drawLine(accent, Offset(c2, topY - hdrH), Offset(c2, h - padX), 1.4.dp.toPx())
                val rStep = if (isFullPage) 28.dp.toPx() else (h - topY - padX) / 7f
                var y = topY + rStep
                while (y < h - padX) {
                    drawLine(line, Offset(padX, y), Offset(padX + fullW, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.ERROR_NOTEBOOK -> {
                // Caderno de Erros & Simulado: Cards de erro (Questão/Banca | Meu Erro vs Fundamentação)
                val padX = w * 0.04f
                val topY = h * 0.06f
                val boxW = w - padX * 2
                val gap = h * 0.025f
                val cardH = (h - topY - padX - gap * 2) / 3f
                val hdrH = (cardH * 0.22f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                for (i in 0 until 3) {
                    val cy = topY + i * (cardH + gap)
                    drawRect(accent.copy(alpha = 0.20f), Offset(padX, cy), androidx.compose.ui.geometry.Size(boxW, hdrH))
                    drawRect(line, Offset(padX, cy), androidx.compose.ui.geometry.Size(boxW, cardH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.3.dp.toPx()))
                    val midX = padX + boxW * 0.48f
                    drawLabel("QUESTÃO #${i + 1} • DIAGNÓSTICO DO ERRO", padX + 6.dp.toPx(), cy + hdrH * 0.72f, 8.2f)
                    drawLabel("FUNDAMENTAÇÃO CORRETA / GABARITO", midX + 6.dp.toPx(), cy + hdrH * 0.72f, 8.2f)
                    drawLine(accent.copy(alpha = 0.65f), Offset(midX, cy + hdrH), Offset(midX, cy + cardH), 1.2.dp.toPx())
                    val lStep = (cardH - hdrH) / 4f
                    for (l in 1..3) {
                        val ly = cy + hdrH + l * lStep
                        drawLine(line.copy(alpha = 0.16f), Offset(padX + 4.dp.toPx(), ly), Offset(padX + boxW - 4.dp.toPx(), ly), 0.8.dp.toPx())
                    }
                }
            }
            PaperTemplate.CASE_LAW -> {
                // Fichamento de Súmulas & Informativos
                val padX = w * 0.04f
                val boxY = h * 0.05f
                val boxH = h * 0.18f
                val fullW = w - padX * 2
                val hdrH = (boxH * 0.28f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                drawRect(accent.copy(alpha = 0.16f), Offset(padX, boxY), androidx.compose.ui.geometry.Size(fullW, boxH))
                drawRect(accent, Offset(padX, boxY), androidx.compose.ui.geometry.Size(fullW, boxH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                drawLine(accent.copy(alpha = 0.5f), Offset(padX, boxY + hdrH), Offset(padX + fullW, boxY + hdrH), 1.dp.toPx())
                drawLabel("SÚMULA / INFORMATIVO STF-STJ • TESE FIXADA", padX + 8.dp.toPx(), boxY + hdrH * 0.72f, 8.8f)
                val bodyTop = boxY + boxH + h * 0.03f
                val footerY = h * 0.78f
                drawLabel("FUNDAMENTOS & ANÁLISE DO PRECEDENTE", padX + 4.dp.toPx(), bodyTop, 8.5f)
                val rStep = if (isFullPage) step * 0.95f else (footerY - bodyTop) / 5f
                var y = bodyTop + rStep
                while (y < footerY) {
                    drawLine(line, Offset(padX, y), Offset(padX + fullW, y), 1.dp.toPx())
                    y += rStep
                }
                val footH = h - footerY - padX * 1.2f
                drawRect(accent.copy(alpha = 0.12f), Offset(padX, footerY), androidx.compose.ui.geometry.Size(fullW, footH))
                drawRect(line, Offset(padX, footerY), androidx.compose.ui.geometry.Size(fullW, footH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                drawLabel("JULGADOS CORRELATOS / DISTINÇÃO (DISTINGUISHING)", padX + 8.dp.toPx(), footerY + 16.dp.toPx(), 8.5f)
            }
            PaperTemplate.SYLLABUS_CYCLE -> {
                // Ciclo de Estudos & Metas de Edital
                val padX = w * 0.04f
                val fullW = w - padX * 2
                val topY = h * 0.05f
                val cycleH = h * 0.14f
                val bGap = w * 0.02f
                val bW = (fullW - bGap * 3) / 4f
                for (b in 0 until 4) {
                    val bx = padX + b * (bW + bGap)
                    drawRect(accent.copy(alpha = 0.15f), Offset(bx, topY), androidx.compose.ui.geometry.Size(bW, cycleH))
                    drawRect(accent, Offset(bx, topY), androidx.compose.ui.geometry.Size(bW, cycleH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                    drawLabel("CICLO ${b + 1}", bx + bW * 0.5f, topY + 15.dp.toPx(), 8.2f, alignCenter = true)
                }
                val tblY = topY + cycleH + h * 0.03f
                val hdrH = (h * 0.045f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, tblY), androidx.compose.ui.geometry.Size(fullW, hdrH))
                val c1 = padX + fullW * 0.52f
                val c2 = c1 + fullW * 0.24f
                drawLabel("TÓPICO DO EDITAL VERTICALIZADO", padX + 6.dp.toPx(), tblY + hdrH * 0.72f, 8.5f)
                drawLabel("CUMPRIDO", c1 + 6.dp.toPx(), tblY + hdrH * 0.72f, 8.5f)
                drawLabel("% ACERTO", c2 + 6.dp.toPx(), tblY + hdrH * 0.72f, 8.5f)
                val rStep = if (isFullPage) 24.dp.toPx() else (h - tblY - hdrH - padX) / 6f
                var y = tblY + hdrH
                val boxSz = (rStep * 0.45f).coerceIn(3.dp.toPx(), 11.dp.toPx())
                while (y + rStep <= h - padX) {
                    drawLine(line, Offset(padX, y + rStep), Offset(padX + fullW, y + rStep), 1.dp.toPx())
                    drawRect(accent, Offset(c1 + (c2 - c1 - boxSz) * 0.5f, y + (rStep - boxSz) * 0.5f), androidx.compose.ui.geometry.Size(boxSz, boxSz), style = androidx.compose.ui.graphics.drawscope.Stroke(1.1.dp.toPx()))
                    y += rStep
                }
                drawLine(line, Offset(c1, tblY), Offset(c1, y), 1.dp.toPx())
                drawLine(line, Offset(c2, tblY), Offset(c2, y), 1.dp.toPx())
            }
            PaperTemplate.ESSAY_SHEET -> {
                // Caderno de Redação & Peças Práticas
                val padX = w * 0.04f
                val leftM = w * 0.14f
                val rightM = w - padX
                val topY = h * 0.06f
                val botY = h * 0.80f
                drawLabel("FOLHA DE REDAÇÃO OFICIAL & PEÇA PRÁTICA (1 A 30 LINHAS)", padX + 4.dp.toPx(), topY - 6.dp.toPx(), 8.8f)
                drawRect(line, Offset(padX, topY), androidx.compose.ui.geometry.Size(rightM - padX, botY - topY), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
                drawLine(accent, Offset(leftM, topY), Offset(leftM, botY), 1.4.dp.toPx())
                val rStep = if (isFullPage) step * 0.9f else (botY - topY) / 9f
                var y = topY + rStep
                var lineNum = 1
                while (y < botY) {
                    drawLine(line, Offset(padX, y), Offset(rightM, y), 1.dp.toPx())
                    if (isFullPage && lineNum <= 30) {
                        drawLabel(String.format("%02d", lineNum++), padX + (leftM - padX) * 0.5f, y - 4.dp.toPx(), 8f, bold = false, alignCenter = true)
                    } else {
                        drawCircle(accent.copy(alpha = 0.45f), 1.6.dp.toPx(), Offset(padX + (leftM - padX) * 0.5f, y - rStep * 0.45f))
                    }
                    y += rStep
                }
                val footH = h - botY - padX * 1.5f
                drawRect(accent.copy(alpha = 0.14f), Offset(padX, botY + 6.dp.toPx()), androidx.compose.ui.geometry.Size(rightM - padX, footH))
                drawRect(accent, Offset(padX, botY + 6.dp.toPx()), androidx.compose.ui.geometry.Size(rightM - padX, footH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                drawLabel("ESPELHO DE CORREÇÃO • COMPETÊNCIAS & NOTA FINAL:", padX + 8.dp.toPx(), botY + 22.dp.toPx(), 8.8f)
            }
            else -> {}
        }
    }
}

private sealed class UnifiedTemplateChoice(
    val spec: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val pageCount: Int,
    val isLandscape: Boolean,
    val proceduralTemplate: PaperTemplate? = null,
) {
    class PdfPlannerChoice(p: com.daniellucas.dlnotes.data.BuiltInPdfPlanner) : UnifiedTemplateChoice(
        spec = p.paperSpec,
        title = p.title,
        subtitle = p.subtitle,
        category = p.category,
        pageCount = p.pageCount,
        isLandscape = p.isLandscape,
        proceduralTemplate = null
    )

    class ProceduralChoice(tpl: PaperTemplate) : UnifiedTemplateChoice(
        spec = tpl.name,
        title = tpl.label,
        subtitle = tpl.category,
        category = "Básicos",
        pageCount = 1,
        isLandscape = false,
        proceduralTemplate = tpl
    )
}

@Composable
fun TemplatesPickerDialog(
    selected: PaperTemplate,
    currentSpec: String = "",
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cat by remember { mutableStateOf("Todos") }
    var searchQuery by remember { mutableStateOf("") }
    var tempSpec by remember(selected, currentSpec) {
        mutableStateOf(
            if (currentSpec.startsWith("custom_") || currentSpec.startsWith("asset_pdf:")) currentSpec
            else selected.name
        )
    }
    val imgTemplateLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    copyImageUriToAttachments(ctx, uri)
                }
                onPick("custom_img:$path")
            }
        }
    }
    val pdfTemplateLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val (path, _) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    copyUriToAttachments(ctx, uri, "pdf")
                }
                onPick("custom_pdf:$path")
            }
        }
    }
    val categories = com.daniellucas.dlnotes.data.BuiltInPdfPlanners.categories
    val allChoices = remember {
        val pdfChoices = com.daniellucas.dlnotes.data.BuiltInPdfPlanners.all.map { UnifiedTemplateChoice.PdfPlannerChoice(it) }
        val basicChoices = PaperTemplate.entries.map { UnifiedTemplateChoice.ProceduralChoice(it) }
        pdfChoices + basicChoices
    }
    val filtered = remember(cat, searchQuery) {
        val q = searchQuery.trim()
        allChoices.filter { item ->
            val matchCat = cat == "Todos" || item.category == cat
            val matchSearch = q.isEmpty() ||
                item.title.contains(q, ignoreCase = true) ||
                item.subtitle.contains(q, ignoreCase = true) ||
                item.category.contains(q, ignoreCase = true)
            matchCat && matchSearch
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Planners & Modelos de Página", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${filtered.size} modelos", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Botões para importar modelo personalizado por Imagem (PNG/JPG/JPEG) ou PDF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { imgTemplateLauncher.launch(arrayOf("image/*")) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Image, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Importar Imagem", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { pdfTemplateLauncher.launch(arrayOf("application/pdf")) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Importar PDF", style = MaterialTheme.typography.labelMedium)
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar planner, matéria ou cor (ex: Dark, Matcha, Creme)...", style = MaterialTheme.typography.bodySmall) },
                    leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(18.dp)) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, "Limpar", Modifier.size(16.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { c ->
                        val isSel = cat == c
                        FilterChip(
                            selected = isSel,
                            onClick = { cat = c },
                            label = { Text(c, style = MaterialTheme.typography.labelMedium) },
                            shape = CircleShape
                        )
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth().height(380.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(filtered, key = { _, it -> it.spec }) { idx, item ->
                        val isSel = tempSpec == item.spec
                        val isLockedTest = com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx) && (
                            (item.proceduralTemplate != null && item.proceduralTemplate !in setOf(PaperTemplate.BLANK, PaperTemplate.LINED, PaperTemplate.DAILY_PLANNER, PaperTemplate.WEEKLY_PLANNER)) ||
                            (item.proceduralTemplate == null && idx >= 4)
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (isLockedTest) {
                                        android.widget.Toast.makeText(ctx, "Disponível na versão completa", android.widget.Toast.LENGTH_SHORT).show()
                                    } else {
                                        tempSpec = item.spec
                                    }
                                }
                                .padding(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.74f),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    shadowElevation = 2.dp,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .border(
                                            if (isSel) 2.5.dp else 1.dp,
                                            if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            RoundedCornerShape(10.dp)
                                        )
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        if (item.proceduralTemplate != null) {
                                            PaperBackground(item.proceduralTemplate, Modifier.fillMaxSize())
                                        } else {
                                            PaperBackground(
                                                PaperTemplate.BLANK,
                                                modifier = if (item.isLandscape) Modifier.fillMaxWidth().aspectRatio(1.414f) else Modifier.fillMaxSize(),
                                                customSpec = item.spec,
                                                pageIndex = 0,
                                                previewMode = true
                                            )
                                        }
                                    }
                                }
                                if (item.pageCount > 1) {
                                    Surface(
                                        shape = RoundedCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 0.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Text(
                                            text = "${item.pageCount} pág.",
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                } else if (isLockedTest) {
                                    Surface(
                                        shape = RoundedCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 0.dp),
                                        color = Color(0xFFFF8F00),
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Icon(
                                            Icons.Default.Lock,
                                            contentDescription = "Bloqueado na versão de teste",
                                            tint = Color.White,
                                            modifier = Modifier.padding(3.dp).size(11.dp)
                                        )
                                    }
                                } else if (item.isLandscape) {
                                    Surface(
                                        shape = RoundedCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 0.dp),
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Text(
                                            text = "Paisagem",
                                            fontSize = 7.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondary,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                item.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                onClick = { onPick(tempSpec) },
                shape = CircleShape
            ) { Text("Aplicar") }
        }
    )
}

@Composable
private fun ShareNoteDialog(
    title: String,
    plain: String,
    onShareText: () -> Unit,
    onSavePng: () -> Unit,
    onPrint: () -> Unit,
    onExportPdf: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        title = {
            Text("Compartilhar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Pré-visualização central da nota estilo Tela 8 da referência
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .width(170.dp)
                        .height(210.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                ) {
                    Column(Modifier.fillMaxSize().padding(14.dp)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2
                        )
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(8.dp))
                        Text(
                            plain.ifBlank { "Documento / Anotações S Pen" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 7
                        )
                    }
                }

                // 4 ações circulares inspiradas na Tela 8 (Compartilhar texto, Salvar imagem, Imprimir, Exportar PDF)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Top
                ) {
                    @Composable
                    fun ShareCircleBtn(
                        icon: androidx.compose.ui.graphics.vector.ImageVector,
                        bgColor: Color,
                        label: String,
                        onClick: () -> Unit
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(68.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onClick)
                                .padding(vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(bgColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, label, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2
                            )
                        }
                    }

                    ShareCircleBtn(Icons.Default.Share, Color(0xFF2563EB), "Texto / Link", onShareText)
                    ShareCircleBtn(Icons.Default.Image, Color(0xFF16A34A), "Imagem PNG", onSavePng)
                    ShareCircleBtn(Icons.Default.Print, Color(0xFF1E3A8A), "Imprimir", onPrint)
                    ShareCircleBtn(Icons.Default.PictureAsPdf, Color(0xFFE11D48), "Exportar PDF", onExportPdf)
                }
            }
        },
        confirmButton = {
            FilledTonalButton(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
private fun StickyTextBoxCard(
    item: NoteAttachment.TextBoxItem,
    editable: Boolean,
    onClick: () -> Unit,
    onToggleCollapse: () -> Unit = {},
    onDelete: () -> Unit = {},
    onMove: (Float, Float) -> Unit,
) {
    val bg = Color(item.bgColor)
    val fg = Color(item.textColor)
    val curMove by rememberUpdatedState(onMove)
    val dragMod = if (editable) Modifier.pointerInput(item.id) {
        detectDragGestures { change, dragAmount ->
            change.consume()
            curMove(dragAmount.x, dragAmount.y)
        }
    } else Modifier

    if (item.collapsed) {
        Surface(
            shape = CircleShape,
            color = if (bg.alpha > 0.2f) bg else MaterialTheme.colorScheme.secondaryContainer,
            shadowElevation = 4.dp,
            modifier = dragMod.clickable { onToggleCollapse() }
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.StickyNote2, null, tint = fg, modifier = Modifier.size(15.dp))
                Text(
                    text = item.title.ifBlank { item.text.ifBlank { "Nota" } },
                    color = fg,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 120.dp)
                )
                Icon(Icons.Default.KeyboardArrowDown, "Expandir nota", tint = fg, modifier = Modifier.size(16.dp))
            }
        }
        return
    }

    Surface(
        shape = MaterialTheme.shapes.small,
        color = bg,
        shadowElevation = if (bg.alpha > 0.2f) 4.dp else 0.dp,
        modifier = Modifier
            .widthIn(min = 120.dp, max = 240.dp)
            .then(dragMod)
            .clickable(enabled = editable) { onClick() }
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.DragIndicator, null, tint = fg.copy(alpha = 0.55f), modifier = Modifier.size(13.dp))
                Text(
                    text = item.title.ifBlank { "Resumo" },
                    color = fg.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onToggleCollapse, modifier = Modifier.size(20.dp)) {
                    Icon(Icons.Default.KeyboardArrowUp, "Recolher nota", tint = fg.copy(alpha = 0.75f), modifier = Modifier.size(15.dp))
                }
                if (editable) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(20.dp)) {
                        Icon(Icons.Default.Close, "Excluir nota", tint = fg.copy(alpha = 0.75f), modifier = Modifier.size(14.dp))
                    }
                }
            }
            Text(
                text = item.text.ifBlank { "Toque para escrever…" },
                color = fg,
                fontSize = item.fontSizeSp.sp,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun TextBoxEditDialog(
    item: NoteAttachment.TextBoxItem,
    onSave: (NoteAttachment.TextBoxItem) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(item.id) { mutableStateOf(item.title) }
    var text by remember(item.id) { mutableStateOf(item.text) }
    var collapsed by remember(item.id) { mutableStateOf(item.collapsed) }
    var bgColor by remember(item.id) { mutableIntStateOf(item.bgColor) }
    var textColor by remember(item.id) { mutableIntStateOf(item.textColor) }
    val bgChoices = listOf(
        0xFFFFF59D.toInt() to 0xFF1E1E1E.toInt(), // Amarelo
        0xFFBAE6FD.toInt() to 0xFF0F172A.toInt(), // Azul
        0xFFFBCFE8.toInt() to 0xFF1F2937.toInt(), // Rosa
        0xFFBBF7D0.toInt() to 0xFF14532D.toInt(), // Verde
        0xFFFFFFFF.toInt() to 0xFF111827.toInt(), // Branco
        0x00000000 to 0xFF111827.toInt(),         // Transparente
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nota adesiva / Resumo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título / rótulo (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Digite seu resumo ou anotação…") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    bgChoices.forEach { (bg, fg) ->
                        val sel = bgColor == bg
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (bg == 0) Color.Transparent else Color(bg))
                                .border(if (sel) 2.5.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                .clickable { bgColor = bg; textColor = fg },
                            contentAlignment = Alignment.Center
                        ) {
                            if (bg == 0) Text("T", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Recolher ao salvar (mostrar só selo)", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = collapsed, onCheckedChange = { collapsed = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(item.copy(title = title.trim(), text = text, collapsed = collapsed, bgColor = bgColor, textColor = textColor)) }) {
                Text("Salvar")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Excluir", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
}
