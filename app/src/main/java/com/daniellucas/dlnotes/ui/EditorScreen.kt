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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
import androidx.compose.material.icons.automirrored.filled.*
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
    var resolvedNoteId by androidx.compose.runtime.saveable.rememberSaveable(noteId) { mutableStateOf(noteId) }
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
    var pdfTextSelection by remember { mutableStateOf<PdfTextSelection?>(null) }
    var pdfSelectionMoreMenu by remember { mutableStateOf(false) }
    var pdfEmptyAreaMenu by remember { mutableStateOf<Triple<Int, Offset, Offset>?>(null) }
    var pdfSelectionPageSizes by remember { mutableStateOf<Map<Int, IntSize>>(emptyMap()) }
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
    var jumpToPageDialog by remember { mutableStateOf(false) }
    var pdfExportRangeDialog by remember { mutableStateOf(false) }
    var toolbarMinimized by remember { mutableStateOf(false) }
    var exportMenu by remember { mutableStateOf(false) }
    var readLaserActive by remember { mutableStateOf(true) }
    var readLaserMenu by remember { mutableStateOf(false) }
    var stabilizerEnabled by remember { mutableStateOf(false) }
    var zoomBoxEnabled by remember { mutableStateOf(false) }
    var zoomBoxAutoAdvance by remember { mutableStateOf(true) }
    var activeLayerId by remember { mutableIntStateOf(0) }
    var hiddenLayers by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var layersDialog by remember { mutableStateOf(false) }
    var eyedropperMode by remember { mutableStateOf(false) }
    var addTabDialog by remember { mutableStateOf(false) }
    var flashcardsDialog by remember { mutableStateOf(false) }
    var saveAsTemplateDialog by remember { mutableStateOf(false) }
    var versionHistoryDialog by remember { mutableStateOf(false) }
    var pdfRegionCropDialog by remember { mutableStateOf(false) }
    var reviewReminderDialog by remember { mutableStateOf(false) }
    var extractedHighlightsText by remember { mutableStateOf<String?>(null) }
    var extractingHighlights by remember { mutableStateOf(false) }
    var textOutlineDialog by remember { mutableStateOf(false) }
    var pageBgColorDialog by remember { mutableStateOf(false) }
    var insertPdfVirtualPageDialog by remember { mutableStateOf(false) }
    var insertPdfAnchorPage by remember { mutableStateOf<Int?>(null) }
    var pendingInkInvertToWhite by remember { mutableStateOf<Boolean?>(null) }
    var insertSpaceMode by remember { mutableStateOf(false) }
    var insertSpaceLineY by remember { mutableFloatStateOf(360f) }
    var virtualRulerState by remember { mutableStateOf(VirtualRulerState()) }
    var elementsLibraryDialog by remember { mutableStateOf(false) }
    var backlinksDialog by remember { mutableStateOf(false) }
    var studyProgressDialog by remember { mutableStateOf(false) }
    var splitRatio by remember { mutableFloatStateOf(0.55f) }
    var splitSwapped by remember { mutableStateOf(false) }
    var ambientSoundType by remember { mutableStateOf(AmbientSoundType.OFF) }
    var ambientVolume by remember { mutableFloatStateOf(0.45f) }
    val ambientEngine = remember { AmbientNoiseEngine() }
    var ttsVisible by remember { mutableStateOf(false) }
    var ttsSpeaking by remember { mutableStateOf(false) }
    var ttsRate by remember { mutableFloatStateOf(1.0f) }
    var ttsLabel by remember { mutableStateOf("Leitura em voz alta") }
    var ttsLastText by remember { mutableStateOf("") }
    var ttsReadingPageIdx by remember { mutableIntStateOf(0) }
    var ttsReadingParagraphIdx by remember { mutableIntStateOf(0) }
    var ttsPickPageDialog by remember { mutableStateOf(false) }
    var ttsAutoAdvanceTick by remember { mutableIntStateOf(0) }
    var ttsAutoScrollEnabled by remember { mutableStateOf(false) }
    var ttsAutoScrollSpeed by remember { mutableFloatStateOf(1.0f) }
    val ttsController = remember {
        TtsReaderController(
            context = ctx,
            onStateChanged = { speaking -> ttsSpeaking = speaking },
            onFinished = { ttsAutoAdvanceTick++ }
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            ambientEngine.stop()
            ttsController.shutdown()
        }
    }
    var pomodoroFocusSecondsAcc by remember { mutableIntStateOf(0) }
    var handwritingSearchOpen by remember { mutableStateOf(false) }
    var handwritingText by remember { mutableStateOf<String?>(null) }
    var handwritingScanning by remember { mutableStateOf(false) }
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
                if (!pomodoroBreak) {
                    pomodoroFocusSecondsAcc++
                    if (pomodoroFocusSecondsAcc >= 60) {
                        pomodoroFocusSecondsAcc = 0
                        StudyStatsStore.recordFocusMinutes(ctx, 1)
                    }
                }
            } else {
                playPomodoroAlarm(ctx, pomodoroAlarmSound)
                pomodoroBreak = !pomodoroBreak
                pomodoroSecondsLeft = (if (pomodoroBreak) pomodoroBreakMin else pomodoroFocusMin) * 60
            }
        }
    }
    var editingTextBoxId by remember { mutableStateOf<String?>(null) }
    var readOnlyPanMode by remember { mutableStateOf(false) }
    var handPanBannerVisible by remember { mutableStateOf(false) }
    LaunchedEffect(readOnlyPanMode) {
        if (readOnlyPanMode) {
            handPanBannerVisible = true
            kotlinx.coroutines.delay(1500)
            handPanBannerVisible = false
        } else {
            handPanBannerVisible = false
        }
    }
    var titleHeaderExpanded by remember { mutableStateOf(false) }
    var focusTitleOnText by remember { mutableStateOf(false) }
    var focusBodyOnText by remember { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val bodyFocus = remember { FocusRequester() }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var zoomLocked by remember { mutableStateOf(false) }
    var zoomHudVisible by remember { mutableStateOf(false) }
    var zoomHudTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(zoomHudVisible, zoomHudTick) {
        if (zoomHudVisible) {
            kotlinx.coroutines.delay(2200)
            zoomHudVisible = false
        }
    }
    var pageIndicatorVisible by remember { mutableStateOf(false) }
    var pageIndicatorTick by remember { mutableLongStateOf(0L) }
    var editingBookmarkPage by remember { mutableStateOf<Int?>(null) }
    var tagsDialogOpen by remember { mutableStateOf(false) }
    var insertTableDialog by remember { mutableStateOf(false) }
    var moreSubmenu by remember { mutableStateOf<String?>(null) }
    var createLockPassDialog by remember { mutableStateOf(false) }
    var verifyUnlockPassDialog by remember { mutableStateOf(false) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var rootBoxBounds by remember { mutableStateOf(Rect.Zero) }
    var editorAreaBounds by remember { mutableStateOf(Rect.Zero) }
    val isLandscapeOrient = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    var floatBarOffsetPortrait by remember { mutableStateOf(Offset(24f, 180f)) }
    var floatBarOffsetLandscape by remember { mutableStateOf(Offset(24f, 120f)) }
    var floatBarOffset by remember { mutableStateOf(if (isLandscapeOrient) floatBarOffsetLandscape else floatBarOffsetPortrait) }
    LaunchedEffect(isLandscapeOrient) {
        floatBarOffset = if (isLandscapeOrient) floatBarOffsetLandscape else floatBarOffsetPortrait
    }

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
    val voiceDictationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                rich.addTextAfterSelection("$spoken ")
            }
        }
    }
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
    val batchUndoSnapshots = remember { mutableStateListOf<List<InkStroke>>() }
    val batchRedoSnapshots = remember { mutableStateListOf<List<InkStroke>>() }
    val tableUndoSnapshots = remember { mutableStateListOf<List<NoteAttachment.TableItem>>() }
    val tableRedoSnapshots = remember { mutableStateListOf<List<NoteAttachment.TableItem>>() }
    val textHistory = remember(noteId) { TextHistoryBuffer(maxEntries = 30) }
    var textHistoryTick by remember(noteId) { mutableIntStateOf(0) }
    var ignoreNextTextHistory by remember { mutableStateOf(false) }
    var lastTableUndoAtMs by remember { mutableLongStateOf(0L) }
    fun pushBatchStrokeUndo() {
        if (batchUndoSnapshots.size >= 15) batchUndoSnapshots.removeAt(0)
        batchUndoSnapshots.add(strokes.toList())
        batchRedoSnapshots.clear()
        redoStack.clear()
    }
    fun pushTableUndo(debounce: Boolean = false) {
        val now = System.currentTimeMillis()
        if (debounce && now - lastTableUndoAtMs < 650L) return
        lastTableUndoAtMs = now
        if (tableUndoSnapshots.size >= 25) tableUndoSnapshots.removeAt(0)
        tableUndoSnapshots.add(attachments.filterIsInstance<NoteAttachment.TableItem>())
        tableRedoSnapshots.clear()
    }
    fun restoreTableSnapshot(target: List<NoteAttachment.TableItem>) {
        attachments.removeAll { it is NoteAttachment.TableItem }
        attachments.addAll(target)
    }
    fun undoTableEdit(): Boolean {
        if (tableUndoSnapshots.isEmpty()) return false
        tableRedoSnapshots.add(attachments.filterIsInstance<NoteAttachment.TableItem>())
        val prev = tableUndoSnapshots.removeAt(tableUndoSnapshots.lastIndex)
        restoreTableSnapshot(prev)
        return true
    }
    fun redoTableEdit(): Boolean {
        if (tableRedoSnapshots.isEmpty()) return false
        tableUndoSnapshots.add(attachments.filterIsInstance<NoteAttachment.TableItem>())
        val next = tableRedoSnapshots.removeAt(tableRedoSnapshots.lastIndex)
        restoreTableSnapshot(next)
        return true
    }
    LaunchedEffect(splitSecondNoteId) {
        if (splitSecondNoteId != null) {
            pdfSidebarOpen = false
            twoPageSpread = false
        }
    }
    LaunchedEffect(twoPageSpread) {
        if (twoPageSpread && splitSecondNoteId != null) {
            splitSecondNoteId = null
        }
    }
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
    // Regra absoluta: nunca exibir teclado no modo Stylus/Caneta, Mãozinha (Pan) ou Leitura
    LaunchedEffect(mode, readOnlyPanMode) {
        if (mode != EditorMode.TEXT || readOnlyPanMode) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }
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
        val effectiveId = resolvedNoteId ?: noteId
        val n = effectiveId?.let { vm.load(it) } ?: vm.newNote(initialText).also { created ->
            resolvedNoteId = created.id
        }
        note = n
        val loadedHtml = autoLinkHtml(n.content.ifBlank { n.plain.replace("\n", "<br>") })
        ignoreNextTextHistory = true
        rich.setHtml(loadedHtml)
        textHistory.reset(rich.toHtml())
        textHistoryTick++
        val (loadedStrokes, loadedAttachments) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            deserializeStrokes(n.strokes) to deserializeAttachments(n.attachments)
        }
        strokes.clear(); strokes.addAll(loadedStrokes)
        attachments.clear(); attachments.addAll(loadedAttachments)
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
        if (noteId != null) {
            val viewPrefs = ctx.getSharedPreferences("dlnotes_note_view_state", android.content.Context.MODE_PRIVATE)
            val savedZ = viewPrefs.getFloat("zoom_$noteId", 1f).coerceIn(0.6f, 5f)
            val savedPx = viewPrefs.getFloat("panX_$noteId", 0f)
            val savedPy = viewPrefs.getFloat("panY_$noteId", 0f)
            val savedPg = viewPrefs.getInt("page_$noteId", 0).coerceAtLeast(0)
            zoom = savedZ
            pan = Offset(savedPx, savedPy)
            if (settings.reopenAtLastPage && savedPg > 0) {
                currentVisiblePdfPage = savedPg
                targetPdfSearchPage = savedPg
            } else {
                currentVisiblePdfPage = 0
                targetPdfSearchPage = null
            }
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
            n.tags,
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
            n.tags,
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

    // Auto-save contínuo enquanto desenha ou digita (450ms após a última alteração) para sincronizar quase em tempo real
    var strokeMutationTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(n.id, strokes.size, strokeMutationTick, attachments.size, rich.annotatedString.text, n.title, n.paper, n.color) {
        if (!settings.autoSave) return@LaunchedEffect
        kotlinx.coroutines.delay(450L)
        if (hasRealChanges()) {
            val snap = current()
            val stamped = snap.copy(updatedAt = System.currentTimeMillis())
            note = stamped
            vm.save(stamped)
        }
    }

    // Atualização ao vivo quando outro aparelho sincroniza alterações para esta mesma nota aberta
    val remoteSyncTick by com.daniellucas.dlnotes.sync.DriveSync.remoteNotesUpdatedTick.collectAsStateWithLifecycle()
    LaunchedEffect(remoteSyncTick) {
        if (remoteSyncTick == 0L) return@LaunchedEffect
        val cur = note ?: return@LaunchedEffect
        val fresh = vm.load(cur.id) ?: return@LaunchedEffect
        if (fresh.updatedAt > cur.updatedAt) {
            note = fresh
            if (fresh.strokes != cur.strokes) {
                val nextStrokes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    deserializeStrokes(fresh.strokes)
                }
                strokes.clear(); strokes.addAll(nextStrokes)
            }
            if (fresh.attachments != cur.attachments) {
                val nextAtts = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    deserializeAttachments(fresh.attachments)
                }
                attachments.clear(); attachments.addAll(nextAtts)
            }
            if (fresh.content != cur.content) {
                val nextHtml = autoLinkHtml(fresh.content.ifBlank { fresh.plain.replace("\n", "<br>") })
                ignoreNextTextHistory = true
                rich.setHtml(nextHtml)
            }
        }
    }
    fun persistViewState() {
        val id = resolvedNoteId ?: noteId ?: return
        val pageToSave = currentVisiblePdfPage.coerceAtLeast(0)
        ctx.getSharedPreferences("dlnotes_note_view_state", android.content.Context.MODE_PRIVATE)
            .edit()
            .putFloat("zoom_$id", zoom)
            .putFloat("panX_$id", pan.x)
            .putFloat("panY_$id", pan.y)
            .putInt("page_$id", pageToSave)
            .apply()
    }
    fun saveAndBack() {
        // Se estiver gravando áudio, finaliza e anexa automaticamente para nunca perder a gravação
        recorder?.let { (rec, file) ->
            runCatching { rec.stop(); rec.release() }
            recorder = null
            if (file.exists() && file.length() > 0L) {
                val label = "Gravação " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
                attachments.add(NoteAttachment.AudioItem(path = file.absolutePath, name = label))
            }
        }
        ttsController.stop()
        ambientEngine.stop()
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        persistViewState()
        if (hasRealChanges()) vm.save(current())
        onBack()
    }
    BackHandler {
        when {
            snapshotMode -> snapshotMode = false
            insertSpaceMode -> insertSpaceMode = false
            presentationMode -> presentationMode = false
            fullScreenMode -> fullScreenMode = false
            pdfSidebarOpen -> pdfSidebarOpen = false
            selectedStrokeIndices.isNotEmpty() -> selectedStrokeIndices = emptySet()
            virtualRulerState.visible -> virtualRulerState = virtualRulerState.copy(visible = false)
            else -> saveAndBack()
        }
    }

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
        paper == PaperTemplate.INFINITE_CANVAS -> 0.40f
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
            handPanMode = readOnlyPanMode,
            colorShortcuts = colorShortcuts,
            recentColors = recentColors,
            favorites = favoritePens, hasSelection = selectedStrokeIndices.isNotEmpty(),
            canUndo = strokes.isNotEmpty() || batchUndoSnapshots.isNotEmpty() || tableUndoSnapshots.isNotEmpty(),
            canRedo = redoStack.isNotEmpty() || batchRedoSnapshots.isNotEmpty() || tableRedoSnapshots.isNotEmpty(),
            onPen = { readOnlyPanMode = false; activePen = it; if (it != PenType.ERASER) penBeforeStylusHold = it; if (it != PenType.LASSO) selectedStrokeIndices = emptySet(); persistPenState() },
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
            onToggleHandPan = { readOnlyPanMode = !readOnlyPanMode },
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
                        if (favoritePens.size >= 5) favoritePens.removeAt(0)
                        favoritePens.add(preset)
                        persistPenState()
                        android.widget.Toast.makeText(ctx, "Caneta salva nos favoritos (${favoritePens.size}/5)", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        android.widget.Toast.makeText(ctx, "Esta caneta já está nos favoritos", android.widget.Toast.LENGTH_SHORT).show()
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
            onUndo = {
                selectedStrokeIndices = emptySet()
                if (batchUndoSnapshots.isNotEmpty()) {
                    batchRedoSnapshots.add(strokes.toList())
                    val prev = batchUndoSnapshots.removeAt(batchUndoSnapshots.lastIndex)
                    strokes.clear(); strokes.addAll(prev)
                } else if (strokes.isNotEmpty()) {
                    redoStack.add(strokes.removeAt(strokes.lastIndex))
                } else {
                    undoTableEdit()
                }
            },
            onRedo = {
                selectedStrokeIndices = emptySet()
                if (batchRedoSnapshots.isNotEmpty()) {
                    batchUndoSnapshots.add(strokes.toList())
                    val next = batchRedoSnapshots.removeAt(batchRedoSnapshots.lastIndex)
                    strokes.clear(); strokes.addAll(next)
                } else if (redoStack.isNotEmpty()) {
                    strokes.add(redoStack.removeAt(redoStack.lastIndex))
                } else {
                    redoTableEdit()
                }
            },
            onClear = {
                selectedStrokeIndices = emptySet()
                if (strokes.isNotEmpty()) pushBatchStrokeUndo()
                if (eraseHighlighterOnly) {
                    strokes.removeAll { it.pen == PenType.HIGHLIGHTER }
                } else {
                    strokes.clear()
                    redoStack.clear()
                }
            },
            hasStudyTapes = strokes.any { it.pen == PenType.TAPE } || attachments.any { it is NoteAttachment.StudyTapeItem },
            allTapesRevealed = run {
                val strokeTapes = strokes.filter { it.pen == PenType.TAPE }
                val cardTapes = attachments.filterIsInstance<NoteAttachment.StudyTapeItem>()
                val total = strokeTapes.size + cardTapes.size
                total > 0 && strokeTapes.all { it.revealed } && cardTapes.all { it.revealed }
            },
            onToggleRevealTapes = {
                val strokeTapes = strokes.filter { it.pen == PenType.TAPE }
                val cardTapes = attachments.filterIsInstance<NoteAttachment.StudyTapeItem>()
                val total = strokeTapes.size + cardTapes.size
                if (total > 0) {
                    val nextRev = !(strokeTapes.all { it.revealed } && cardTapes.all { it.revealed })
                    for (i in strokes.indices) {
                        if (strokes[i].pen == PenType.TAPE) {
                            strokes[i] = strokes[i].copy(revealed = nextRev)
                        }
                    }
                    for (i in attachments.indices) {
                        val att = attachments[i]
                        if (att is NoteAttachment.StudyTapeItem) {
                            attachments[i] = att.copy(revealed = nextRev)
                        }
                    }
                    val msg = if (nextRev) "$total fita(s) revelada(s)" else "$total fita(s) oculta(s) para revisão"
                    android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            minimized = toolbarMinimized,
            onToggleMinimize = { toolbarMinimized = !toolbarMinimized },
            stabilizerEnabled = stabilizerEnabled,
            onToggleStabilizer = { stabilizerEnabled = !stabilizerEnabled },
            zoomBoxEnabled = zoomBoxEnabled,
            onToggleZoomBox = {
                zoomBoxEnabled = !zoomBoxEnabled
                if (zoomBoxEnabled && zoom < 1.8f) zoom = 2.0f
            },
            onStartEyedropper = { eyedropperMode = true }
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
                    pdfTextSelection = null
                    pdfSelectionMoreMenu = false
                    mode = EditorMode.PEN
                },
                canUndo = textHistoryTick >= 0 && (tableUndoSnapshots.isNotEmpty() || textHistory.canUndo),
                canRedo = textHistoryTick >= 0 && (tableRedoSnapshots.isNotEmpty() || textHistory.canRedo),
                onUndo = {
                    if (!undoTableEdit()) {
                        val prevHtml = textHistory.undo(rich.toHtml())
                        if (prevHtml != null) {
                            ignoreNextTextHistory = true
                            rich.setHtml(prevHtml)
                            textHistoryTick++
                        }
                    }
                },
                onRedo = {
                    if (!redoTableEdit()) {
                        val nextHtml = textHistory.redo(rich.toHtml())
                        if (nextHtml != null) {
                            ignoreNextTextHistory = true
                            rich.setHtml(nextHtml)
                            textHistoryTick++
                        }
                    }
                },
                onDictateVoice = {
                    runCatching {
                        val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                            putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Fale agora para transcrever na nota…")
                        }
                        voiceDictationLauncher.launch(intent)
                    }.onFailure {
                        android.widget.Toast.makeText(ctx, "Reconhecimento de voz não disponível neste aparelho.", android.widget.Toast.LENGTH_SHORT).show()
                    }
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
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .onGloballyPositioned { rootBoxBounds = it.boundsInRoot() }
            .onPreviewKeyEvent { ev ->
                if (ev.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                val ctrl = ev.nativeKeyEvent.isCtrlPressed
                val shift = ev.nativeKeyEvent.isShiftPressed
                when {
                    ctrl && ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_Z && !shift -> {
                        if (mode == EditorMode.PEN && strokes.isNotEmpty()) {
                            selectedStrokeIndices = emptySet()
                            redoStack.add(strokes.removeAt(strokes.lastIndex))
                            true
                        } else false
                    }
                    (ctrl && ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_Y) ||
                        (ctrl && shift && ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_Z) -> {
                        if (mode == EditorMode.PEN && redoStack.isNotEmpty()) {
                            selectedStrokeIndices = emptySet()
                            strokes.add(redoStack.removeAt(redoStack.lastIndex))
                            true
                        } else false
                    }
                    ctrl && ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_F && hasPdf -> {
                        pdfSearchOpen = !pdfSearchOpen
                        true
                    }
                    ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE -> {
                        if (pdfSearchOpen) { pdfSearchOpen = false; true }
                        else if (pdfSidebarOpen) { pdfSidebarOpen = false; true }
                        else false
                    }
                    else -> false
                }
            },
        containerColor = if (bg != Color.Unspecified) bg else MaterialTheme.colorScheme.background,
        topBar = {
            if (!fullScreenMode && !presentationMode) {
            val isTabletTopBar = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
            val backBtnSize = if (isTabletTopBar) 42.dp else 34.dp
            val backIconSize = if (isTabletTopBar) 22.dp else 20.dp
            val actionBtnSize = if (isTabletTopBar) 42.dp else 30.dp
            val actionIconSize = if (isTabletTopBar) 22.dp else 19.dp
            TopAppBar(
                navigationIcon = {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides backBtnSize) {
                        TipIconButton("Voltar", ::saveAndBack, modifier = Modifier.size(backBtnSize)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", modifier = Modifier.size(backIconSize))
                        }
                    }
                },
                title = {
                    val titleStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { titleHeaderExpanded = !titleHeaderExpanded }
                            .padding(vertical = 4.dp, horizontal = 2.dp)
                    ) {
                        Text(
                            text = n.title.ifBlank { "Sem título" },
                            style = titleStyle,
                            color = if (n.title.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (hasRealChanges()) {
                            Spacer(Modifier.width(5.dp))
                            Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        }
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
                    val canTextUndo = textHistoryTick >= 0 && (tableUndoSnapshots.isNotEmpty() || textHistory.canUndo)
                    val canTextRedo = textHistoryTick >= 0 && (tableRedoSnapshots.isNotEmpty() || textHistory.canRedo)
                    if (mode == EditorMode.TEXT && (canTextUndo || canTextRedo)) {
                        TipIconButton("Desfazer", {
                            if (!undoTableEdit()) {
                                val prevHtml = textHistory.undo(rich.toHtml())
                                if (prevHtml != null) {
                                    ignoreNextTextHistory = true
                                    rich.setHtml(prevHtml)
                                    textHistoryTick++
                                }
                            }
                        }, modifier = Modifier.size(actionBtnSize)) {
                            Icon(
                                Icons.AutoMirrored.Filled.Undo,
                                "Desfazer",
                                modifier = Modifier.size(actionIconSize),
                                tint = if (canTextUndo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            )
                        }
                        if (canTextRedo) {
                            TipIconButton("Refazer", {
                                if (!redoTableEdit()) {
                                    val nextHtml = textHistory.redo(rich.toHtml())
                                    if (nextHtml != null) {
                                        ignoreNextTextHistory = true
                                        rich.setHtml(nextHtml)
                                        textHistoryTick++
                                    }
                                }
                            }, modifier = Modifier.size(actionBtnSize)) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Redo,
                                    "Refazer",
                                    modifier = Modifier.size(actionIconSize),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides actionBtnSize) {
                    Box {
                        TipIconButton("Inserir na página", { insertMenu = true }, modifier = Modifier.size(actionBtnSize)) { Icon(Icons.Default.AttachFile, "Inserir", modifier = Modifier.size(actionIconSize)) }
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
                            DropdownMenuItem({ Text("Inserir tabela") }, leadingIcon = { Icon(Icons.Default.TableChart, null) },
                                onClick = { insertMenu = false; insertTableDialog = true })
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
                            DropdownMenuItem({ Text("Nota adesiva / Texto na página") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.StickyNote2, null) },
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
                            if (vm.copiedSnapshotPath.value != null) {
                                DropdownMenuItem({ Text("Colar recorte copiado") }, leadingIcon = { Icon(Icons.Default.ContentPaste, null) },
                                    onClick = {
                                        insertMenu = false
                                        val p = vm.copiedSnapshotPath.value ?: return@DropdownMenuItem
                                        attachments.add(NoteAttachment.ImageItem(path = p, pageIndex = targetPdfSearchPage ?: 0, widthFraction = 0.45f))
                                    })
                            }



                        }
                    }
                    val firstPdf = attachments.filterIsInstance<NoteAttachment.PdfItem>().firstOrNull()
                    if (firstPdf != null) {
                        TipIconButton("Pesquisar no PDF", {
                            pdfSearchOpen = !pdfSearchOpen
                            if (!pdfSearchOpen) {
                                pdfSearchQuery = ""
                                pdfSearchMatches = emptyList()
                                targetPdfSearchPage = null
                            }
                        }, modifier = Modifier.size(actionBtnSize)) {
                            Icon(Icons.Default.Search, "Pesquisar no PDF", modifier = Modifier.size(actionIconSize))
                        }
                    }
                    TipIconButton(if (firstPdf != null) "Miniaturas, páginas e sumário" else "Miniaturas e páginas", { pdfSidebarOpen = !pdfSidebarOpen }, modifier = Modifier.size(actionBtnSize)) {
                        Icon(
                            Icons.AutoMirrored.Filled.ViewSidebar,
                            if (firstPdf != null) "Miniaturas, páginas e sumário" else "Miniaturas e páginas",
                            modifier = Modifier.size(actionIconSize),
                            tint = if (pdfSidebarOpen) MaterialTheme.colorScheme.primary else LocalContentColor.current
                        )
                    }
                    TipIconButton(if (mode == EditorMode.READ) "Sair do modo leitura" else "Modo leitura", {
                        if (mode == EditorMode.READ) {
                            mode = lastEditMode
                            if (activePen == PenType.LASER) activePen = penBeforeStylusHold
                            if (lastEditMode == EditorMode.TEXT) {
                                focusBodyOnText = true
                                keyboard?.show()
                            }
                        } else {
                            lastEditMode = mode
                            if (activePen != PenType.LASER && activePen != PenType.ERASER) penBeforeStylusHold = activePen
                            rich.setHtml(autoLinkHtml(rich.toHtml()))
                            if (settings.autoSave) vm.save(current())
                            keyboard?.hide()
                            focusManager.clearFocus()
                            activePen = PenType.LASER
                            readLaserActive = true
                            mode = EditorMode.READ
                        }
                    }, modifier = Modifier.size(actionBtnSize)) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            if (mode == EditorMode.READ) "Sair do modo leitura" else "Modo leitura",
                            modifier = Modifier.size(actionIconSize),
                            tint = if (mode == EditorMode.READ) MaterialTheme.colorScheme.primary else LocalContentColor.current
                        )
                    }
                    if (mode == EditorMode.READ) {
                        val laserColorInt = (toolConfigs[PenType.LASER]?.color ?: 0xFFEF4444.toInt())
                        val laserWidth = (toolConfigs[PenType.LASER]?.width ?: 10f)
                        Box {
                            TipIconButton("Laser (toque para configurar)", {
                                readLaserMenu = true
                            }, modifier = Modifier.size(actionBtnSize)) {
                                Box(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(if (readLaserActive) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    PenIllustration(PenType.LASER, Color(laserColorInt))
                                }
                            }
                            DropdownMenu(readLaserMenu, { readLaserMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(if (readLaserActive) "Desativar Laser (rolar com 1 dedo)" else "Ativar Laser") },
                                    leadingIcon = { Icon(if (readLaserActive) Icons.Default.VisibilityOff else Icons.Default.Visibility, null) },
                                    onClick = {
                                        readLaserActive = !readLaserActive
                                        if (readLaserActive) activePen = PenType.LASER
                                        readLaserMenu = false
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("Cor:", style = MaterialTheme.typography.labelMedium)
                                            listOf(0xFFEF4444.toInt(), 0xFFF97316.toInt(), 0xFF10B981.toInt(), 0xFF3B82F6.toInt(), 0xFFA855F7.toInt()).forEach { cInt ->
                                                Box(
                                                    Modifier
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(cInt))
                                                        .border(if (laserColorInt == cInt) 2.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                        .clickable {
                                                            val cur = toolConfigs[PenType.LASER] ?: PenToolConfig(cInt, laserWidth, 1f)
                                                            toolConfigs[PenType.LASER] = cur.copy(color = cInt)
                                                            activePen = PenType.LASER
                                                            readLaserActive = true
                                                            persistPenState()
                                                        }
                                                )
                                            }
                                        }
                                    },
                                    onClick = {}
                                )
                                DropdownMenuItem(
                                    text = {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("Espessura:", style = MaterialTheme.typography.labelMedium)
                                            listOf("Fina" to 6f, "Média" to 10f, "Grossa" to 16f).forEach { (lbl, wVal) ->
                                                FilterChip(
                                                    selected = kotlin.math.abs(laserWidth - wVal) < 2f,
                                                    onClick = {
                                                        val cur = toolConfigs[PenType.LASER] ?: PenToolConfig(laserColorInt, wVal, 1f)
                                                        toolConfigs[PenType.LASER] = cur.copy(width = wVal)
                                                        activePen = PenType.LASER
                                                        readLaserActive = true
                                                        persistPenState()
                                                    },
                                                    label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                                                )
                                            }
                                        }
                                    },
                                    onClick = {}
                                )
                            }
                        }
                    }
                    Box {
                        TipIconButton("Exportar e compartilhar", { exportMenu = true }, modifier = Modifier.size(actionBtnSize)) {
                            Icon(Icons.Default.IosShare, "Exportar e compartilhar", modifier = Modifier.size(actionIconSize))
                        }
                        DropdownMenu(exportMenu, { exportMenu = false }) {
                            DropdownMenuItem(
                                { Text("Exportar como PDF") },
                                leadingIcon = { Icon(Icons.Default.PictureAsPdf, null) },
                                onClick = {
                                    exportMenu = false
                                    pdfExportRangeDialog = true
                                }
                            )
                            DropdownMenuItem(
                                { Text("Imagem única contínua (Long PNG)") },
                                leadingIcon = { Icon(Icons.Default.Image, null) },
                                onClick = {
                                    exportMenu = false
                                    val bgColor = resolveNotePageBg(n.color, Color.White)
                                    val bgArgb = android.graphics.Color.rgb(
                                        (bgColor.red * 255f).toInt().coerceIn(0, 255),
                                        (bgColor.green * 255f).toInt().coerceIn(0, 255),
                                        (bgColor.blue * 255f).toInt().coerceIn(0, 255)
                                    )
                                    scope.launch {
                                        exportAndShareLongImage(
                                            ctx = ctx,
                                            title = n.title,
                                            plain = htmlToPlain(rich.toHtml()),
                                            attachments = attachments.toList(),
                                            strokes = strokes.toList(),
                                            paperTemplate = paper,
                                            pageBgArgb = bgArgb,
                                        )
                                    }
                                }
                            )
                            if (hasPdf) {
                                DropdownMenuItem(
                                    { Text("PDF de Revisão (só páginas anotadas)") },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesome, null) },
                                    onClick = {
                                        exportMenu = false
                                        val annotated = mutableSetOf<Int>()
                                        annotated.addAll(parseNamedBookmarks(n.bookmarkedPages).keys)
                                        attachments.forEach { att ->
                                            when (att) {
                                                is NoteAttachment.TextBoxItem -> annotated.add(att.pageIndex)
                                                is NoteAttachment.StickerItem -> annotated.add(att.pageIndex)
                                                is NoteAttachment.StudyTapeItem -> annotated.add(att.pageIndex)
                                                is NoteAttachment.LinkItem -> annotated.add(att.pageIndex)
                                                is NoteAttachment.ImageItem -> annotated.add(att.pageIndex)
                                                is NoteAttachment.TableItem -> annotated.add(att.pageIndex)
                                                else -> {}
                                            }
                                        }
                                        val avgPageH = 1528f
                                        strokes.forEach { st ->
                                            st.points.firstOrNull()?.let { pt ->
                                                val pIdx = (pt.y / avgPageH).toInt().coerceAtLeast(0)
                                                annotated.add(pIdx)
                                            }
                                        }
                                        if (annotated.isEmpty()) {
                                            android.widget.Toast.makeText(ctx, "Nenhuma página anotada ou marcada ainda.", android.widget.Toast.LENGTH_SHORT).show()
                                        } else {
                                            android.widget.Toast.makeText(ctx, "Gerando PDF de Revisão (${annotated.size} pág.)...", android.widget.Toast.LENGTH_SHORT).show()
                                            scope.launch {
                                                exportAndSharePdf(
                                                    ctx,
                                                    "${n.title.ifBlank { "Nota" }}_Revisao",
                                                    htmlToPlain(rich.toHtml()),
                                                    attachments,
                                                    strokes,
                                                    paperSpec = n.paper,
                                                    onlyPages = annotated
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                            DropdownMenuItem(
                                { Text("Exportar Markdown (.md)") },
                                leadingIcon = { Icon(Icons.Default.Description, null) },
                                onClick = {
                                    exportMenu = false
                                    scope.launch { exportAndShareMarkdown(ctx, n.title, htmlToPlain(rich.toHtml()), attachments) }
                                }
                            )
                            DropdownMenuItem(
                                { Text("Exportar Imagem (PNG)") },
                                leadingIcon = { Icon(Icons.Default.Image, null) },
                                onClick = {
                                    exportMenu = false
                                    scope.launch { exportAndSharePng(ctx, n.title, htmlToPlain(rich.toHtml()), attachments, strokes, paperSpec = n.paper) }
                                }
                            )
                            DropdownMenuItem(
                                { Text("Imprimir") },
                                leadingIcon = { Icon(Icons.Default.Print, null) },
                                onClick = {
                                    exportMenu = false
                                    scope.launch { printNoteAsPdf(ctx, n.title, htmlToPlain(rich.toHtml()), attachments, strokes, paperSpec = n.paper) }
                                }
                            )
                        }
                    }
                    Box {
                        TipIconButton("Mais opções", { moreSubmenu = null; moreMenu = true }, modifier = Modifier.size(actionBtnSize)) { Icon(Icons.Default.MoreVert, "Mais opções", modifier = Modifier.size(actionIconSize)) }
                        DropdownMenu(moreMenu, { moreMenu = false; moreSubmenu = null }) {
                            val activeNoteId = resolvedNoteId ?: noteId
                            val linkedMaps = if (activeNoteId != null) allNotes.filter {
                                it.docType == "MINDMAP" && it.deletedAt == null && it.mindMapData.contains(activeNoteId)
                            } else emptyList()
                            when (moreSubmenu) {
                                null -> {
                                    DropdownMenuItem(
                                        text = { Text("Página e Visualização") },
                                        leadingIcon = { Icon(Icons.Default.GridOn, null) },
                                        trailingIcon = { Icon(Icons.Default.ChevronRight, null) },
                                        onClick = { moreSubmenu = "page" }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Estudo e Revisão") },
                                        leadingIcon = { Icon(Icons.Default.Style, null) },
                                        trailingIcon = { Icon(Icons.Default.ChevronRight, null) },
                                        onClick = { moreSubmenu = "study" }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Apresentação e Multitarefa") },
                                        leadingIcon = { Icon(Icons.Default.ViewColumn, null) },
                                        trailingIcon = { Icon(Icons.Default.ChevronRight, null) },
                                        onClick = { moreSubmenu = "present" }
                                    )
                                    if (linkedMaps.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("Mapas vinculados (${linkedMaps.size})") },
                                            leadingIcon = { Icon(Icons.Default.AccountTree, null) },
                                            trailingIcon = { Icon(Icons.Default.ChevronRight, null) },
                                            onClick = { moreSubmenu = "maps" }
                                        )
                                    }
                                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TipIconButton(
                                            if (fullScreenMode) "Sair da tela cheia" else "Tela cheia",
                                            { moreMenu = false; moreSubmenu = null; fullScreenMode = !fullScreenMode }
                                        ) {
                                            Icon(
                                                if (fullScreenMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                                if (fullScreenMode) "Sair da tela cheia" else "Tela cheia"
                                            )
                                        }
                                        TipIconButton(
                                            "Mover para pasta",
                                            { moreMenu = false; moreSubmenu = null; folderMenu = true }
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, "Mover para pasta")
                                        }
                                        TipIconButton(
                                            if (n.isLocked) "Desbloquear nota" else "Bloquear nota",
                                            {
                                                moreMenu = false; moreSubmenu = null
                                                if (n.isLocked) {
                                                    if (hasNoteLockPassword(ctx)) verifyUnlockPassDialog = true
                                                    else note = n.copy(isLocked = false)
                                                } else {
                                                    if (hasNoteLockPassword(ctx)) note = n.copy(isLocked = true)
                                                    else createLockPassDialog = true
                                                }
                                            }
                                        ) {
                                            Icon(
                                                if (n.isLocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                                if (n.isLocked) "Desbloquear nota" else "Bloquear nota",
                                                tint = if (n.isLocked) MaterialTheme.colorScheme.primary else LocalContentColor.current
                                            )
                                        }
                                        if ((resolvedNoteId ?: noteId) != null) {
                                            TipIconButton(
                                                "Mover para a lixeira",
                                                { moreMenu = false; moreSubmenu = null; vm.moveToTrash(n); onBack() }
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    "Mover para a lixeira",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                                "page" -> {
                                    DropdownMenuItem(
                                        text = { Text("Voltar", fontWeight = FontWeight.SemiBold) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) },
                                        onClick = { moreSubmenu = null }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem({ Text("Modelos de página") }, leadingIcon = { Icon(Icons.Default.GridOn, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; paperMenu = true })
                                    DropdownMenuItem({ Text("Salvar como \"Meu Modelo\"") }, leadingIcon = { Icon(Icons.Default.BookmarkAdd, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; saveAsTemplateDialog = true })
                                    DropdownMenuItem({ Text("Histórico de versões") }, leadingIcon = { Icon(Icons.Default.History, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; versionHistoryDialog = true })
                                    if (!hasPdf) {
                                        DropdownMenuItem({ Text("Cor de fundo da folha") }, leadingIcon = { Icon(Icons.Default.FormatColorFill, null) },
                                            onClick = { moreMenu = false; moreSubmenu = null; pageBgColorDialog = true })
                                        DropdownMenuItem({ Text("Sumário automático (H1–H3)") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Toc, null) },
                                            onClick = { moreMenu = false; moreSubmenu = null; textOutlineDialog = true })
                                    }
                                    if (hasPdf) {
                                        DropdownMenuItem({ Text("Inserir folha no meio do PDF...") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, null) },
                                            onClick = { moreMenu = false; moreSubmenu = null; insertPdfAnchorPage = null; insertPdfVirtualPageDialog = true })
                                    }
                                    DropdownMenuItem({ Text(if (virtualRulerState.visible) "Ocultar régua virtual" else "Régua virtual (0°–90°)") }, leadingIcon = { Icon(Icons.Default.Straighten, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            virtualRulerState = virtualRulerState.copy(visible = !virtualRulerState.visible)
                                            if (virtualRulerState.visible) mode = EditorMode.PEN
                                        })
                                    DropdownMenuItem({ Text(if (zoomLocked) "Destravar zoom" else "Travar zoom (${(zoom * 100).roundToInt()}%)") }, leadingIcon = { Icon(if (zoomLocked) Icons.Default.LockOpen else Icons.Default.Lock, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            zoomLocked = !zoomLocked
                                            android.widget.Toast.makeText(ctx, if (zoomLocked) "Zoom travado em ${(zoom * 100).roundToInt()}%" else "Zoom destravado", android.widget.Toast.LENGTH_SHORT).show()
                                        })
                                    DropdownMenuItem({ Text("Adicionar espaço vertical") }, leadingIcon = { Icon(Icons.Default.Expand, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            pushBatchStrokeUndo()
                                            insertSpaceLineY = 360f
                                            insertSpaceMode = true
                                        })
                                    DropdownMenuItem({ Text("Duplicar página atual") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            if (!hasPdf) {
                                                val curIdx = currentVisiblePdfPage.coerceIn(0, (notePages.size - 1).coerceAtLeast(0))
                                                val curTpl = notePages.getOrElse(curIdx) { 0 }
                                                val insertIdx = (curIdx + 1).coerceIn(1, notePages.size)
                                                notePages.add(insertIdx, curTpl)
                                                android.widget.Toast.makeText(ctx, "Página duplicada (${notePages.size} páginas)", android.widget.Toast.LENGTH_SHORT).show()
                                            } else {
                                                val targetGlobal = currentVisiblePdfPage.coerceAtLeast(0)
                                                var offset = 0
                                                var duplicated = false
                                                for (i in attachments.indices) {
                                                    val pdf = attachments[i] as? NoteAttachment.PdfItem ?: continue
                                                    val curPages = if (pdf.pages.isNotEmpty()) pdf.pages.toMutableList()
                                                    else (0 until getPdfPageCount(pdf.path).coerceAtLeast(1)).map { PdfPageSpec(it, 0) }.toMutableList()
                                                    val localIdx = targetGlobal - offset
                                                    if (localIdx in curPages.indices) {
                                                        curPages.add(localIdx + 1, curPages[localIdx])
                                                        attachments[i] = pdf.copy(pages = curPages)
                                                        duplicated = true
                                                        break
                                                    }
                                                    offset += curPages.size
                                                }
                                                if (duplicated) {
                                                    android.widget.Toast.makeText(ctx, "Página do PDF duplicada!", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        })
                                    DropdownMenuItem({ Text("Limpar traços desta página") }, leadingIcon = { Icon(Icons.Default.CleaningServices, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            val targetPg = currentVisiblePdfPage.coerceAtLeast(0)
                                            val pageH = 1528f
                                            val yStart = targetPg * pageH
                                            val yEnd = (targetPg + 1) * pageH
                                            val before = strokes.size
                                            if (strokes.any { (it.points.firstOrNull()?.y ?: -1f) in yStart..yEnd }) {
                                                pushBatchStrokeUndo()
                                            }
                                            strokes.removeAll { s ->
                                                val cy = s.points.firstOrNull()?.y ?: -1f
                                                cy in yStart..yEnd
                                            }
                                            val removed = before - strokes.size
                                            android.widget.Toast.makeText(
                                                ctx,
                                                if (removed > 0) "$removed traço(s) removido(s) da página ${targetPg + 1}" else "Nenhum traço nesta página.",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        })
                                    DropdownMenuItem({ Text("Adicionar à tela inicial") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            if (androidx.core.content.pm.ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)) {
                                                val launchIntent = android.content.Intent(ctx, com.daniellucas.dlnotes.MainActivity::class.java).apply {
                                                    action = android.content.Intent.ACTION_VIEW
                                                    putExtra("open_note_id", n.id)
                                                }
                                                val shortcut = androidx.core.content.pm.ShortcutInfoCompat.Builder(ctx, "note_${n.id}")
                                                    .setShortLabel(n.title.ifBlank { "Nota DL Notes" }.take(24))
                                                    .setLongLabel(n.title.ifBlank { "Nota DL Notes" })
                                                    .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(ctx, com.daniellucas.dlnotes.R.mipmap.ic_launcher))
                                                    .setIntent(launchIntent)
                                                    .build()
                                                androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(ctx, shortcut, null)
                                                android.widget.Toast.makeText(ctx, "Atalho enviado para a tela inicial!", android.widget.Toast.LENGTH_SHORT).show()
                                            } else {
                                                android.widget.Toast.makeText(ctx, "Seu launcher não suporta atalhos fixados.", android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        })
                                    DropdownMenuItem({ Text("Capa da nota") }, leadingIcon = { Icon(Icons.Default.PhotoLibrary, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; coverDialog = true })
                                    if (hasPdf) {
                                        DropdownMenuItem(
                                            text = { Text(if (pdfScrollHorizontal) "Passar páginas: Vertical" else "Passar páginas: Horizontal (livro)") },
                                            leadingIcon = { Icon(Icons.Default.SwapHoriz, null) },
                                            onClick = {
                                                moreMenu = false; moreSubmenu = null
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
                                            leadingIcon = { Icon(Icons.Default.AutoStories, null) },
                                            onClick = {
                                                moreMenu = false; moreSubmenu = null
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
                                            leadingIcon = { Icon(Icons.Default.InvertColors, null) },
                                            onClick = {
                                                moreMenu = false; moreSubmenu = null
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
                                }
                                "study" -> {
                                    DropdownMenuItem(
                                        text = { Text("Voltar", fontWeight = FontWeight.SemiBold) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) },
                                        onClick = { moreSubmenu = null }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Enviar para Baralho de Flashcards") },
                                        leadingIcon = { Icon(Icons.Default.Style, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; flashcardsDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Camadas de Anotação (Ocultar/Mostrar)") },
                                        leadingIcon = { Icon(Icons.Default.Layers, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; layersDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Abrir outro documento em Aba") },
                                        leadingIcon = { Icon(Icons.Default.Tab, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; addTabDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (zoomBoxEnabled) "Fechar Zoom Box (Auto-avanço)" else "Zoom Box (Escrita ampliada)") },
                                        leadingIcon = { Icon(Icons.Default.ZoomIn, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            zoomBoxEnabled = !zoomBoxEnabled
                                            if (zoomBoxEnabled && zoom < 1.8f) zoom = 2.0f
                                            if (zoomBoxEnabled) mode = EditorMode.PEN
                                        }
                                    )
                                    if (hasPdf) {
                                        DropdownMenuItem(
                                            text = { Text("Recortar região do PDF (Print)") },
                                            leadingIcon = { Icon(Icons.Default.Crop, null) },
                                            onClick = { moreMenu = false; moreSubmenu = null; pdfRegionCropDialog = true }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Extrair texto dos grifos") },
                                            leadingIcon = { Icon(Icons.Default.Highlight, null) },
                                            onClick = {
                                                moreMenu = false; moreSubmenu = null
                                                extractingHighlights = true
                                                scope.launch {
                                                    val res = extractHighlightedPdfText(
                                                        ctx = ctx,
                                                        pdfItems = attachments.filterIsInstance<NoteAttachment.PdfItem>(),
                                                        strokes = strokes.toList(),
                                                    )
                                                    extractingHighlights = false
                                                    extractedHighlightsText = res
                                                }
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Lembrar de revisar (1 / 7 / 15 / 30d)") },
                                        leadingIcon = { Icon(Icons.Default.NotificationsActive, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; reviewReminderDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Buscar na escrita à mão (OCR)") },
                                        leadingIcon = { Icon(Icons.Default.TextFields, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            handwritingSearchOpen = true
                                            handwritingScanning = true
                                            scope.launch {
                                                val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                                    if (strokes.isEmpty()) null
                                                    else {
                                                        val b = android.graphics.Bitmap.createBitmap(1080, 1528, android.graphics.Bitmap.Config.ARGB_8888)
                                                        val c = android.graphics.Canvas(b)
                                                        c.drawColor(android.graphics.Color.WHITE)
                                                        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                                            color = android.graphics.Color.BLACK
                                                            strokeWidth = 6f
                                                            style = android.graphics.Paint.Style.STROKE
                                                        }
                                                        strokes.forEach { st ->
                                                            for (i in 1 until st.points.size) {
                                                                val a = st.points[i - 1]; val pt = st.points[i]
                                                                if (a.y in 0f..1528f && pt.y in 0f..1528f) c.drawLine(a.x, a.y, pt.x, pt.y, p)
                                                            }
                                                        }
                                                        b
                                                    }
                                                }
                                                if (bmp == null) {
                                                    handwritingText = ""
                                                    handwritingScanning = false
                                                } else {
                                                    val img = com.google.mlkit.vision.common.InputImage.fromBitmap(bmp, 0)
                                                    com.google.mlkit.vision.text.TextRecognition.getClient(
                                                        com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
                                                    ).process(img)
                                                        .addOnSuccessListener { res ->
                                                            handwritingText = res.text
                                                            com.daniellucas.dlnotes.data.NoteOcrIndexStore.save(ctx, resolvedNoteId ?: n.id, res.text)
                                                            handwritingScanning = false
                                                        }
                                                        .addOnFailureListener {
                                                            handwritingText = ""
                                                            handwritingScanning = false
                                                        }
                                                }
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (pomodoroOpen) "Ocultar Pomodoro" else "Cronômetro Pomodoro") },
                                        leadingIcon = { Icon(Icons.Default.Timer, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; pomodoroOpen = !pomodoroOpen }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(if (ttsVisible) "Fechar leitura em voz alta" else "Ouvir nota / PDF (Voz alta)") },
                                        leadingIcon = { Icon(Icons.Default.RecordVoiceOver, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            if (ttsVisible) {
                                                ttsController.stop()
                                                ttsVisible = false
                                            } else {
                                                ttsVisible = true
                                                if (hasPdf) {
                                                    val startPg = currentVisiblePdfPage.coerceAtLeast(0)
                                                    ttsReadingPageIdx = startPg
                                                    scope.launch {
                                                        val pdfs = attachments.filterIsInstance<NoteAttachment.PdfItem>()
                                                        val (totalPgs, extracted) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                            var off = 0
                                                            var total = 0
                                                            var found = ""
                                                            for (pdf in pdfs) {
                                                                val specs = if (pdf.pages.isNotEmpty()) pdf.pages else (0 until getPdfPageCount(pdf.path)).map { PdfPageSpec(it, 0) }
                                                                val local = startPg - off
                                                                if (local in specs.indices) {
                                                                    val sp = specs[local]
                                                                    if (sp.srcPage >= 0) {
                                                                        found = runCatching {
                                                                            com.tom_roush.pdfbox.pdmodel.PDDocument.load(java.io.File(pdf.path)).use { doc ->
                                                                                com.tom_roush.pdfbox.text.PDFTextStripper().apply {
                                                                                    startPage = sp.srcPage + 1
                                                                                    endPage = sp.srcPage + 1
                                                                                }.getText(doc)
                                                                            }
                                                                        }.getOrDefault("")
                                                                    }
                                                                }
                                                                off += specs.size
                                                                total += specs.size
                                                            }
                                                            total to found
                                                        }
                                                        ttsLabel = "PDF • Pág. ${startPg + 1}/${totalPgs.coerceAtLeast(1)}"
                                                        val textToRead = extracted.ifBlank { htmlToPlain(rich.toHtml()) }
                                                        ttsLastText = textToRead
                                                        if (textToRead.isBlank()) {
                                                            android.widget.Toast.makeText(ctx, "Nenhum texto encontrado na página ${startPg + 1}.", android.widget.Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            ttsController.speak(textToRead, ttsRate)
                                                        }
                                                    }
                                                } else {
                                                    val fullPlain = rich.annotatedString.text.ifBlank { htmlToPlain(rich.toHtml()) }
                                                    val cursorPos = runCatching { rich.selection.start }.getOrDefault(0)
                                                    val (paraIdx, fromCursor) = extractTextFromCursorParagraph(fullPlain, cursorPos)
                                                    val totalParas = splitNoteParagraphs(fullPlain).size.coerceAtLeast(1)
                                                    ttsReadingParagraphIdx = paraIdx
                                                    ttsLabel = if (paraIdx > 0) "Trecho ${paraIdx + 1}/$totalParas" else n.title.ifBlank { "Leitura da nota" }
                                                    ttsLastText = fromCursor
                                                    if (fromCursor.isBlank()) {
                                                        android.widget.Toast.makeText(ctx, "Nenhum texto encontrado na nota para ler.", android.widget.Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        ttsController.speak(fromCursor, ttsRate)
                                                    }
                                                }
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Biblioteca de Elementos") },
                                        leadingIcon = { Icon(Icons.Default.CollectionsBookmark, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; elementsLibraryDialog = true }
                                    )
                                    val backlinkCount = remember(n.id, n.title, allNotes) {
                                        findBacklinksForNote(n.id, n.title, allNotes).size
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Backlinks ($backlinkCount)") },
                                        leadingIcon = { Icon(Icons.Default.Link, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; backlinksDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Progresso de Estudo (Streak)") },
                                        leadingIcon = { Icon(Icons.Default.EmojiEvents, null) },
                                        onClick = { moreMenu = false; moreSubmenu = null; studyProgressDialog = true }
                                    )
                                }
                                "present" -> {
                                    DropdownMenuItem(
                                        text = { Text("Voltar", fontWeight = FontWeight.SemiBold) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) },
                                        onClick = { moreSubmenu = null }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(if (splitSecondNoteId != null) "Fechar tela dividida" else "Tela dividida (2ª nota)") },
                                        leadingIcon = { Icon(Icons.Default.ViewColumn, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            if (splitSecondNoteId != null) splitSecondNoteId = null else splitNotePickerOpen = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Modo Apresentação (Laser)") },
                                        leadingIcon = { Icon(Icons.Default.Slideshow, null) },
                                        onClick = {
                                            moreMenu = false; moreSubmenu = null
                                            presentationMode = true
                                            mode = EditorMode.PEN
                                            activePen = PenType.LASER
                                        }
                                    )
                                }
                                "maps" -> {
                                    DropdownMenuItem(
                                        text = { Text("Voltar", fontWeight = FontWeight.SemiBold) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) },
                                        onClick = { moreSubmenu = null }
                                    )
                                    HorizontalDivider()
                                    linkedMaps.take(5).forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m.title.ifBlank { "Mapa Mental" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            leadingIcon = { Icon(Icons.Default.AccountTree, null) },
                                            onClick = { moreMenu = false; moreSubmenu = null; onOpenMindMap(m.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                },
                expandedHeight = 46.dp,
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
            LaunchedEffect(listState.isScrollInProgress) {
                if (listState.isScrollInProgress) {
                    zoomHudVisible = true
                    zoomHudTick = System.currentTimeMillis()
                }
            }
            LaunchedEffect(listState.isScrollInProgress, listState.firstVisibleItemIndex) {
                if (listState.isScrollInProgress) {
                    pageIndicatorVisible = true
                    pageIndicatorTick = System.currentTimeMillis()
                }
            }
            LaunchedEffect(pageIndicatorVisible, pageIndicatorTick, listState.isScrollInProgress) {
                if (pageIndicatorVisible && !listState.isScrollInProgress) {
                    kotlinx.coroutines.delay(2200)
                    pageIndicatorVisible = false
                }
            }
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
            LaunchedEffect(rich.annotatedString.text) {
                if (ignoreNextTextHistory) {
                    ignoreNextTextHistory = false
                    return@LaunchedEffect
                }
                kotlinx.coroutines.delay(650L)
                textHistory.record(rich.toHtml())
                textHistoryTick++
            }
            LaunchedEffect(activePageIndex, targetPdfSearchPage, pdfScrollHorizontal, twoPageSpread) {
                if (hasPdf && (pdfScrollHorizontal || twoPageSpread)) {
                    targetPdfSearchPage?.let { currentVisiblePdfPage = it.coerceAtLeast(0) }
                } else {
                    currentVisiblePdfPage = (targetPdfSearchPage ?: activePageIndex).coerceAtLeast(0)
                }
            }
            val itemHeights = remember { mutableStateMapOf<Int, Int>() }
            LaunchedEffect(listState) {
                snapshotFlow {
                    listState.layoutInfo.visibleItemsInfo.map { it.index to it.size }
                }.collect { visibleSizes ->
                    for ((idx, sz) in visibleSizes) {
                        if (sz > 0 && itemHeights[idx] != sz) {
                            itemHeights[idx] = sz
                        }
                    }
                }
            }
            val scrollOffsetY by remember {
                derivedStateOf {
                    val spacing = listState.layoutInfo.mainAxisItemSpacing.toFloat()
                    val avgH = if (itemHeights.isNotEmpty()) {
                        itemHeights.values.average().toFloat()
                    } else {
                        1528f
                    }
                    if (hasPdf && (pdfScrollHorizontal || twoPageSpread)) {
                        currentVisiblePdfPage * avgH
                    } else {
                        var sum = 0f
                        val firstIdx = listState.firstVisibleItemIndex
                        for (i in 0 until firstIdx) {
                            sum += (itemHeights[i]?.toFloat() ?: avgH) + spacing
                        }
                        sum + listState.firstVisibleItemScrollOffset + (bottomPullPx * 0.45f)
                    }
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
            LaunchedEffect(boxSize) {
                if (boxSize.width > 0 && boxSize.height > 0) {
                    pan = clampPan(pan, zoom)
                }
            }
            fun setZoomAtCenter(targetZoom: Float) {
                val nz = targetZoom.coerceIn(0.6f, 5f)
                val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                val ratio = nz / zoom
                pan = clampPan((pan - center) * ratio + center, nz)
                zoom = nz
            }
            // Sistema de zoom avançado: centrado nos dedos, com trava de zoom e pan limitado à página
            val pinchModifier = Modifier
                .onSizeChanged { boxSize = it }
                .pointerInput(zoomLocked, mode) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val downAt = System.currentTimeMillis()
                        var maxPressed = 1
                        var totalPanDist = 0f
                        var zoomChanged = false
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed > maxPressed) maxPressed = pressed
                            if (pressed >= 2) {
                                val pd = event.calculatePan()
                                totalPanDist += hypot(pd.x, pd.y)
                                val zf = event.calculateZoom()
                                if (abs(zf - 1f) > 0.03f) zoomChanged = true
                                if (totalPanDist > 12f || zoomChanged) {
                                    zoomHudVisible = true
                                    zoomHudTick = System.currentTimeMillis()
                                    if (!zoomLocked) {
                                        val centroid = event.calculateCentroid(useCurrent = true)
                                        val nz = (zoom * zf).coerceIn(0.6f, 5f)
                                        val ratio = nz / zoom
                                        zoom = nz
                                        pan = clampPan((pan - centroid) * ratio + centroid + pd, nz)
                                    } else {
                                        pan = clampPan(pan + pd, zoom)
                                    }
                                }
                                event.changes.forEach { it.consume() }
                            } else if (pressed == 1 && zoom > 1.02f && !zoomLocked && mode == EditorMode.READ) {
                                val pd = event.calculatePan()
                                if (pd.x != 0f) {
                                    pan = clampPan(pan + Offset(pd.x, 0f), zoom)
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        val elapsed = System.currentTimeMillis() - downAt
                        if (elapsed in 30L..280L && totalPanDist < 24f && !zoomChanged && mode == EditorMode.PEN) {
                            if (maxPressed == 2 && strokes.isNotEmpty()) {
                                selectedStrokeIndices = emptySet()
                                redoStack.add(strokes.removeAt(strokes.lastIndex))
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            } else if (maxPressed >= 3 && redoStack.isNotEmpty()) {
                                selectedStrokeIndices = emptySet()
                                strokes.add(redoStack.removeAt(redoStack.lastIndex))
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
                }
            LaunchedEffect(n.id, n.title, hasPdf) {
                OpenDocumentTabsStore.registerOpen(n.id, n.title, hasPdf)
            }
            Column(Modifier.padding(pad).fillMaxSize()) {
                if (!fullScreenMode) {
                    OpenDocumentTabStrip(
                        activeNoteId = n.id,
                        onSelectTab = { targetId ->
                            persistViewState()
                            if (hasRealChanges()) {
                                val snap = current()
                                vm.save(snap.copy(updatedAt = System.currentTimeMillis()))
                            }
                            onOpenNote(targetId)
                        },
                        onCloseTab = { closeId ->
                            val fallbackId = OpenDocumentTabsStore.closeTab(closeId)
                            if (closeId == n.id) {
                                if (fallbackId != null && fallbackId != n.id) onOpenNote(fallbackId)
                                else onBack()
                            }
                        },
                        onAddTabClick = { addTabDialog = true }
                    )
                }
                if ((activeLayerId != 0 || hiddenLayers.isNotEmpty()) && !fullScreenMode) {
                    val activeMeta = DefaultInkLayers.firstOrNull { it.id == activeLayerId } ?: DefaultInkLayers[0]
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Layers, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                "Camada: ${activeMeta.name}" + if (hiddenLayers.isNotEmpty()) " • ${hiddenLayers.size} oculta(s)" else "",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    hiddenLayers = if (1 in hiddenLayers) hiddenLayers - 1 else hiddenLayers + 1
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(26.dp)
                            ) {
                                Text(if (1 in hiddenLayers) "Mostrar Respostas" else "Ocultar Respostas", style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(
                                onClick = { layersDialog = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(26.dp)
                            ) {
                                Text("Gerenciar", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                if (pdfSearchOpen && hasPdf && !fullScreenMode) {
                    BackHandler(enabled = pdfSearchOpen) {
                        pdfSearchOpen = false
                        pdfSearchQuery = ""
                        pdfSearchMatches = emptyList()
                        targetPdfSearchPage = null
                    }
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
                                        if (pdfSearchMatches.isEmpty()) "0 resultados" else "Resultado ${pdfSearchIndex + 1} de ${pdfSearchMatches.size}",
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
                                TextButton(
                                    onClick = { tagsDialogOpen = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Label, null, Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    val tagCount = n.tags.split(' ', ',').count { it.trim().startsWith("#") }
                                    Text(if (tagCount > 0) "Tags ($tagCount)" else "Tags", style = MaterialTheme.typography.labelSmall)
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
                val splitVerticalStack = cfg.screenWidthDp < 600
                if (splitSecondNote != null && !presentationMode && splitVerticalStack && splitSwapped) {
                    SplitSecondNotePane(
                        note = splitSecondNote!!,
                        colorFilter = pdfReadingColorFilter(pdfColorFilterMode),
                        onSwapSides = { splitSwapped = !splitSwapped },
                        onOpenFull = {
                            val targetId = splitSecondNoteId
                            splitSecondNoteId = null
                            if (targetId != null) onOpenNote(targetId)
                        },
                        onClose = { splitSecondNoteId = null },
                        modifier = Modifier.weight((1f - splitRatio).coerceIn(0.28f, 0.72f)).fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
                            .pointerInput(Unit) {
                                detectVerticalDragGestures { change, dragAmount ->
                                    change.consume()
                                    val totalH = boxSize.height.coerceAtLeast(400).toFloat() * 1.6f
                                    splitRatio = (splitRatio - dragAmount / totalH).coerceIn(0.28f, 0.72f)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .width(36.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                        )
                    }
                }
                Row(
                    Modifier
                        .weight(if (splitSecondNote != null && !presentationMode && splitVerticalStack) splitRatio.coerceIn(0.28f, 0.72f) else 1f)
                        .fillMaxWidth()
                ) {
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
                                    TipIconButton(
                                        "Nova página abaixo",
                                        onClick = {
                                            val insertAt = (activePageIndex + 1).coerceIn(0, notePages.size)
                                            val tpl = notePages.getOrElse(activePageIndex) { 0 }
                                            notePages.add(insertAt, tpl)
                                            syncPageOrderAttachment()
                                            scope.launch {
                                                kotlinx.coroutines.delay(60L)
                                                runCatching { listState.animateScrollToItem(insertAt) }
                                            }
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.NoteAdd, "Nova página", Modifier.size(18.dp))
                                    }
                                    TipIconButton(
                                        "Modelos de página",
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
                                        val isCurrent = activePageIndex == pIdx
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
                                        onClick = {
                                            var insertedIdx = 0
                                            mutatePdfPages { list ->
                                                val insertAt = (currentVisiblePdfPage + 1).coerceIn(0, list.size)
                                                list.add(insertAt, PdfPageSpec(-1, 0))
                                                insertedIdx = insertAt
                                            }
                                            targetPdfSearchPage = insertedIdx
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.NoteAdd, "Adicionar página em branco abaixo", Modifier.size(18.dp))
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
                                        val isCurrentThumb = idx == currentVisiblePdfPage
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            tonalElevation = if (isDragging) 6.dp else if (isCurrentThumb) 3.dp else 1.dp,
                                            shadowElevation = if (isDragging) 8.dp else 0.dp,
                                            border = androidx.compose.foundation.BorderStroke(
                                                if (isDragging || isCurrentThumb) 2.dp else 1.dp,
                                                if (isDragging || isCurrentThumb) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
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
                                                        val vThumbTpl = virtualPaperTemplateFor(spec.srcPage, paper)
                                                        PaperBackground(vThumbTpl, Modifier.matchParentSize(), customSpec = vThumbTpl.name)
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
                                                        if (spec.srcPage < 0) "Pág. $pageNum • ${virtualPaperShortLabel(spec.srcPage)}" else "Pág. $pageNum",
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
                                                                    insertPdfAnchorPage = idx
                                                                    insertPdfVirtualPageDialog = true
                                                                },
                                                                modifier = Modifier.size(20.dp)
                                                            ) { Icon(Icons.AutoMirrored.Filled.NoteAdd, "Inserir folha aqui", Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary) }
                                                            IconButton(
                                                                onClick = {
                                                                    mutatePdfPages { list ->
                                                                        if (idx in list.indices) list[idx] = list[idx].copy(rotation = (list[idx].rotation + 90) % 360)
                                                                    }
                                                                },
                                                                modifier = Modifier.size(20.dp)
                                                            ) { Icon(Icons.AutoMirrored.Filled.RotateRight, "Girar", Modifier.size(13.dp)) }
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
                                val bmMap = remember(n.bookmarkedPages) { parseNamedBookmarks(n.bookmarkedPages) }
                                val bmPages = remember(bmMap) { bmMap.keys.sorted() }
                                val highlightGroups = remember(strokes.size) {
                                    strokes.filter { it.pen == PenType.HIGHLIGHTER || it.pen == PenType.TAPE }
                                        .groupBy { it.color }
                                        .entries
                                        .sortedByDescending { it.value.size }
                                }
                                val tbItems = attachments.filterIsInstance<NoteAttachment.TextBoxItem>()
                                val stItems = attachments.filterIsInstance<NoteAttachment.StickerItem>()
                                val lkItems = attachments.filterIsInstance<NoteAttachment.LinkItem>()
                                if (bmPages.isEmpty() && highlightGroups.isEmpty() && tbItems.isEmpty() && stItems.isEmpty() && lkItems.isEmpty()) {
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
                                            item { Text("Marcadores de página", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                                            lazyItemsIndexed(bmPages) { _, pIdx ->
                                                val bmName = bmMap[pIdx].orEmpty()
                                                Surface(
                                                    shape = MaterialTheme.shapes.small,
                                                    tonalElevation = 1.dp,
                                                    modifier = Modifier.fillMaxWidth().clickable { targetPdfSearchPage = pIdx }
                                                ) {
                                                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Icon(Icons.Default.Bookmark, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                                                        Text(
                                                            if (bmName.isNotBlank()) "Pág. ${pIdx + 1} • $bmName" else "Página ${pIdx + 1}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        IconButton(
                                                            onClick = { editingBookmarkPage = pIdx },
                                                            modifier = Modifier.size(22.dp)
                                                        ) {
                                                            Icon(Icons.Default.Edit, "Nomear marcador", Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        if (highlightGroups.isNotEmpty()) {
                                            item { Text("Destaques & Grifos por cor", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                                            lazyItemsIndexed(highlightGroups) { _, (colorInt, list) ->
                                                val firstPage = ((list.firstOrNull()?.points?.firstOrNull()?.y ?: 0f) / 1528f).toInt().coerceAtLeast(0)
                                                Surface(
                                                    shape = MaterialTheme.shapes.small,
                                                    tonalElevation = 1.dp,
                                                    modifier = Modifier.fillMaxWidth().clickable {
                                                        if (hasPdf) targetPdfSearchPage = firstPage
                                                        else scope.launch { runCatching { listState.animateScrollToItem(firstPage) } }
                                                    }
                                                ) {
                                                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(colorInt)))
                                                        Text("${list.size} grifo(s) • a partir da pág. ${firstPage + 1}", style = MaterialTheme.typography.bodySmall)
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
                if (splitSecondNote != null && !presentationMode && !splitVerticalStack && splitSwapped) {
                    SplitSecondNotePane(
                        note = splitSecondNote!!,
                        colorFilter = pdfReadingColorFilter(pdfColorFilterMode),
                        onSwapSides = { splitSwapped = !splitSwapped },
                        onOpenFull = {
                            val targetId = splitSecondNoteId
                            splitSecondNoteId = null
                            if (targetId != null) onOpenNote(targetId)
                        },
                        onClose = { splitSecondNoteId = null },
                        modifier = Modifier.weight((1f - splitRatio).coerceIn(0.28f, 0.72f)).fillMaxHeight()
                    )
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures { change, dragAmount ->
                                    change.consume()
                                    val totalW = boxSize.width.coerceAtLeast(360).toFloat() * 1.6f
                                    splitRatio = (splitRatio - dragAmount / totalW).coerceIn(0.28f, 0.72f)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                        )
                    }
                }
                Box(Modifier.weight(if (splitSecondNote != null && !presentationMode && !splitVerticalStack) splitRatio.coerceIn(0.28f, 0.72f) else 1f).fillMaxHeight().clipToBounds().onGloballyPositioned { editorAreaBounds = it.boundsInRoot() }.then(pinchModifier)) {
                Box(Modifier.layout { m, c ->
                    // Zoom reduzido (60%–100%): a área da nota cresce na vertical para mostrar mais páginas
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
                    val effectivePaperBg = resolveNotePageBg(n.color, MaterialTheme.colorScheme.surface)
                    val isDarkCustomPaper = (effectivePaperBg.red * 0.299f + effectivePaperBg.green * 0.587f + effectivePaperBg.blue * 0.114f) < 0.42f
                    val autoContrastTextColor = if (n.color == 0) MaterialTheme.colorScheme.onSurface
                    else if (isDarkCustomPaper) Color(0xFFF8FAFC) else Color(0xFF111827)
                    val richColors = RichTextEditorDefaults.richTextEditorColors(
                        containerColor = Color.Transparent,
                        textColor = autoContrastTextColor,
                        cursorColor = if (isDarkCustomPaper) Color(0xFF60A5FA) else MaterialTheme.colorScheme.primary,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                    val curFontSp = (rich.currentSpanStyle.fontSize.value.takeIf { !it.isNaN() && it > 0f } ?: 15f)
                    val lineStepPx = with(density) { (curFontSp * 1.65f * settings.textScale).sp.toPx().coerceAtLeast(24f) }

                    fun jumpCursorToClickedLine(tapY: Float) {
                        SPenController.dismissPopups()
                        val targetLine = (tapY / lineStepPx).toInt().coerceIn(0, 60)
                        val textNow = rich.annotatedString.text
                        val curLineCount = if (textNow.isEmpty()) 1 else textNow.count { it == '\n' } + 1
                        if (targetLine >= curLineCount) {
                            val needed = (targetLine - curLineCount + 1).coerceIn(1, 45)
                            val curHtml = rich.toHtml()
                            rich.setHtml(curHtml + "<br>".repeat(needed))
                            val endPos = rich.annotatedString.length
                            runCatching { rich.selection = androidx.compose.ui.text.TextRange(endPos) }
                        } else {
                            val lineStart = findLineStartOffset(textNow, targetLine)
                            runCatching { rich.selection = androidx.compose.ui.text.TextRange(lineStart) }
                        }
                        runCatching { bodyFocus.requestFocus() }
                        keyboard?.show()
                        // Mantém o cursor visível acima da barra de formatação ao tocar perto da base da tela
                        if (boxSize.height > 0 && tapY > boxSize.height * 0.65f) {
                            scope.launch {
                                runCatching { listState.scrollBy(lineStepPx * 2.5f) }
                            }
                        }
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
                                is NoteAttachment.TableItem -> if (att.pageIndex == pageIdx) {
                                    val allowTableKeyboard = mode == EditorMode.TEXT && !readOnlyPanMode
                                    val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                    val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                    Box(
                                        Modifier
                                            .offset { IntOffset(pxX, pxY) }
                                            .fillMaxWidth(att.widthFraction.coerceIn(0.45f, 1.0f))
                                    ) {
                                        EditableTableCard(
                                            table = att,
                                            editable = allowTableKeyboard,
                                            onUpdate = { updated ->
                                                val isCellTextOnly = updated.rows.size == att.rows.size &&
                                                    updated.rows.firstOrNull()?.size == att.rows.firstOrNull()?.size &&
                                                    updated.colWeights == att.colWeights &&
                                                    updated.rowHeights == att.rowHeights &&
                                                    updated.widthFraction == att.widthFraction
                                                pushTableUndo(debounce = isCellTextOnly)
                                                val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                if (curIdx >= 0) attachments[curIdx] = updated
                                            },
                                            onDelete = {
                                                pushTableUndo(debounce = false)
                                                attachments.removeAll { it.id == att.id }
                                            },
                                            onDragStart = { pushTableUndo(debounce = false) },
                                            onDragDelta = { dx, dy ->
                                                val maxX = (1f - att.widthFraction).coerceAtLeast(0f)
                                                val nx = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, maxX)
                                                val ny = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.92f)
                                                val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = nx, yNorm = ny)
                                            }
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
                            val notePageBg = resolveNotePageBg(n.color, MaterialTheme.colorScheme.surface)
                            val pagedModifier = Modifier
                                .layout { measurable, constraints ->
                                    // Folhas dimensionadas como múltiplos inteiros da página (A4/A5/Carta) com espaçamento vertical proporcional à largura
                                    val w = constraints.maxWidth
                                    val padV = (w * 0.005f).roundToInt().coerceAtLeast(2)
                                    val pageH = (w / headerPageAspect).toInt().coerceAtLeast(1)
                                    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                                    val minPages = 1
                                    val n = ((p.height + pageH - 1) / pageH).coerceAtLeast(minPages)
                                    val h = n * pageH
                                    val pp = if (p.height == h) p else measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                                    layout(w, h + padV * 2) { pp.place(0, padV) }
                                }
                                .clip(MaterialTheme.shapes.small)
                                .background(notePageBg)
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
                            Box(
                                pagedModifier
                                    .fillMaxWidth()
                                    .onSizeChanged {
                                        if (it.width > 0 && it.height > 0) headerPageSize = it
                                    }
                                    .pointerInput(mode, hasPdf, lineStepPx) {
                                        if (mode == EditorMode.TEXT && !hasPdf) {
                                            detectTapGestures { pos ->
                                                jumpCursorToClickedLine(pos.y)
                                            }
                                        }
                                    }
                            ) {
                                if (!hasPdf) {
                                    PaperBackground(
                                        paper,
                                        Modifier.matchParentSize(),
                                        customSpec = n.paper,
                                        pageIndex = notePages.firstOrNull() ?: 0,
                                        darkPaperOverride = if (n.color == 0) null else isDarkCustomPaper
                                    )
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
                                                    .heightIn(min = 140.dp)
                                                    .pointerInput(lineStepPx) {
                                                        detectTapGestures { pos ->
                                                            jumpCursorToClickedLine(pos.y)
                                                        }
                                                    }
                                            ) {
                                                RichTextEditor(
                                                    state = rich, textStyle = baseStyle.copy(color = autoContrastTextColor), colors = richColors,
                                                    modifier = Modifier.fillMaxWidth().focusRequester(bodyFocus)
                                                        .heightIn(min = 140.dp)
                                                )
                                            }
                                        } else {
                                            if (!hasMedia || hasBodyText) {
                                                RichText(state = rich, style = baseStyle.copy(color = autoContrastTextColor), modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth()
                                                    .heightIn(min = 32.dp)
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
                                        val editableAtt = mode == EditorMode.TEXT && !readOnlyPanMode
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
                                                    editable = mode != EditorMode.READ && !readOnlyPanMode,
                                                    onUpdate = { updated -> attachments[idx] = updated },
                                                    onRemove = { attachments.removeAt(idx) }
                                                )
                                                is NoteAttachment.TableItem -> {
                                                    // Renderizado em FreePageOverlays com mobilidade livre (x, y) pela folha
                                                }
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
                            val canSelectPdfText = mode != EditorMode.PEN || readOnlyPanMode || effectivePenOnly
                            var pageLinks by remember(pdf.path, spec) { mutableStateOf<List<PdfInternalLink>>(emptyList()) }
                            LaunchedEffect(pdf.path, spec) {
                                pageLinks = extractPdfPageLinks(ctx, pdf.path, spec)
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .layout { measurable, constraints ->
                                        val padV = (constraints.maxWidth * 0.005f).roundToInt().coerceAtLeast(2)
                                        val p = measurable.measure(constraints)
                                        layout(p.width, p.height + padV * 2) { p.place(0, padV) }
                                    }
                                    .onSizeChanged {
                                        onMeasured(it)
                                        if (it.width > 0 && it.height > 0) {
                                            pageBoxSize = it
                                            if (pdfSelectionPageSizes[idx] != it) {
                                                pdfSelectionPageSizes = pdfSelectionPageSizes + (idx to it)
                                            }
                                        }
                                    }
                                    .pointerInput(idx, pdf.path, spec, pageBoxSize, canSelectPdfText, pdfTextSelection?.globalPageIdx, pageLinks) {
                                        if (!canSelectPdfText) return@pointerInput
                                        detectTapGestures(
                                            onLongPress = { pos ->
                                                val w = pageBoxSize.width.toFloat().coerceAtLeast(1f)
                                                val h = pageBoxSize.height.toFloat().coerceAtLeast(1f)
                                                val xN = (pos.x / w).coerceIn(0f, 1f)
                                                val yN = (pos.y / h).coerceIn(0f, 1f)
                                                scope.launch {
                                                    val words = extractPdfPageWords(ctx, pdf.path, spec)
                                                    val hit = findNearestPdfWordIndex(words, xN, yN)
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    if (hit >= 0) {
                                                        pdfEmptyAreaMenu = null
                                                        pdfSelectionMoreMenu = false
                                                        pdfTextSelection = PdfTextSelection(idx, words, hit, hit)
                                                    } else {
                                                        pdfTextSelection = null
                                                        pdfSelectionMoreMenu = false
                                                        pdfEmptyAreaMenu = Triple(idx, Offset(xN, yN), pos)
                                                    }
                                                }
                                            },
                                            onTap = { pos ->
                                                if (pdfTextSelection != null || pdfEmptyAreaMenu != null) {
                                                    pdfTextSelection = null
                                                    pdfSelectionMoreMenu = false
                                                    pdfEmptyAreaMenu = null
                                                    return@detectTapGestures
                                                }
                                                // Hiperlinks clicáveis nativos do PDF (sumários, planners e links externos — C6)
                                                if (pageLinks.isNotEmpty()) {
                                                    val w = pageBoxSize.width.toFloat().coerceAtLeast(1f)
                                                    val h = pageBoxSize.height.toFloat().coerceAtLeast(1f)
                                                    val hitLink = findPdfLinkAt(pageLinks, (pos.x / w).coerceIn(0f, 1f), (pos.y / h).coerceIn(0f, 1f))
                                                    if (hitLink != null) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        if (hitLink.targetSrcPage != null) {
                                                            val targetGlobal = pdfPageEntries.indexOfFirst { (item, sp, _) ->
                                                                item.id == pdf.id && sp.srcPage == hitLink.targetSrcPage
                                                            }.takeIf { it >= 0 } ?: hitLink.targetSrcPage.coerceIn(0, (pdfPageEntries.size - 1).coerceAtLeast(0))
                                                            currentVisiblePdfPage = targetGlobal
                                                            targetPdfSearchPage = targetGlobal
                                                            scope.launch {
                                                                runCatching { listState.animateScrollToItem(targetGlobal) }
                                                            }
                                                            android.widget.Toast.makeText(ctx, "Pág. ${targetGlobal + 1}", android.widget.Toast.LENGTH_SHORT).show()
                                                        } else if (!hitLink.uri.isNullOrBlank()) {
                                                            runCatching {
                                                                ctx.startActivity(
                                                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(hitLink.uri))
                                                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    }
                            ) {
                                PdfPageTile(
                                    pdf.path,
                                    spec,
                                    pageNum,
                                    colorFilter = pdfReadingColorFilter(pdfColorFilterMode),
                                    renderWidthPx = if (zoom >= 1.4f) 1280 else 760
                                )
                                // Destaque visual da seleção direta de texto no PDF + alças gota arrastáveis na borda
                                val activePageSel = pdfTextSelection?.takeIf { it.globalPageIdx == idx }
                                if (activePageSel != null) {
                                    val selRects = remember(activePageSel) { activePageSel.lineRects }
                                    androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                                        val fillCol = Color(0x453B82F6)
                                        selRects.forEach { nr ->
                                            val left = nr.left * size.width
                                            val top = nr.top * size.height
                                            val rw = ((nr.right - nr.left) * size.width).coerceAtLeast(8f)
                                            val rh = ((nr.bottom - nr.top) * size.height).coerceAtLeast(10f)
                                            drawRoundRect(
                                                color = fillCol,
                                                topLeft = Offset(left, top),
                                                size = androidx.compose.ui.geometry.Size(rw, rh),
                                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                                            )
                                        }
                                    }
                                    val firstNr = selRects.firstOrNull()
                                    val lastNr = selRects.lastOrNull()
                                    val handleTouchPx = with(LocalDensity.current) { 44.dp.toPx() }
                                    val halfTouch = handleTouchPx * 0.5f
                                    val curSelState by rememberUpdatedState(activePageSel)
                                    val curPageSizeState by rememberUpdatedState(pageBoxSize)
                                    if (firstNr != null) {
                                        val startX = firstNr.left * pageBoxSize.width
                                        val startY = firstNr.bottom * pageBoxSize.height
                                        Box(
                                            modifier = Modifier
                                                .offset { IntOffset((startX - halfTouch - 6f).roundToInt(), (startY - 6f).roundToInt()) }
                                                .size(44.dp)
                                                .pointerInput(idx, "start_handle") {
                                                    var dragX = 0f
                                                    var dragY = 0f
                                                    detectDragGestures(
                                                        onDragStart = {
                                                            val s = curSelState
                                                            val r = s.words.getOrNull(s.safeStart)?.rect
                                                            dragX = (r?.left ?: 0f) * curPageSizeState.width
                                                            dragY = (r?.centerY ?: 0f) * curPageSizeState.height
                                                        },
                                                        onDrag = { change, amount ->
                                                            change.consume()
                                                            dragX += amount.x
                                                            dragY += amount.y
                                                            val pw = curPageSizeState.width.toFloat().coerceAtLeast(1f)
                                                            val ph = curPageSizeState.height.toFloat().coerceAtLeast(1f)
                                                            val s = curSelState
                                                            val hit = findClosestPdfWordForDrag(s.words, (dragX / pw).coerceIn(0f, 1f), (dragY / ph).coerceIn(0f, 1f))
                                                            if (hit >= 0 && hit != s.startIdx) {
                                                                pdfTextSelection = s.copy(startIdx = hit)
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                        }
                                                    )
                                                },
                                            contentAlignment = Alignment.TopCenter
                                        ) {
                                            androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
                                                // Gota azul apontando para o canto inferior esquerdo da primeira palavra
                                                val drop = androidx.compose.ui.graphics.Path().apply {
                                                    moveTo(size.width * 0.92f, 0f)
                                                    cubicTo(size.width * 0.15f, size.height * 0.05f, 0f, size.height * 0.85f, size.width * 0.48f, size.height * 0.96f)
                                                    cubicTo(size.width * 0.95f, size.height * 1.02f, size.width * 1.05f, size.height * 0.42f, size.width * 0.92f, 0f)
                                                    close()
                                                }
                                                drawPath(drop, Color(0xFF2563EB))
                                            }
                                        }
                                    }
                                    if (lastNr != null) {
                                        val endX = lastNr.right * pageBoxSize.width
                                        val endY = lastNr.bottom * pageBoxSize.height
                                        Box(
                                            modifier = Modifier
                                                .offset { IntOffset((endX - halfTouch + 6f).roundToInt(), (endY - 6f).roundToInt()) }
                                                .size(44.dp)
                                                .pointerInput(idx, "end_handle") {
                                                    var dragX = 0f
                                                    var dragY = 0f
                                                    detectDragGestures(
                                                        onDragStart = {
                                                            val s = curSelState
                                                            val r = s.words.getOrNull(s.safeEnd)?.rect
                                                            dragX = (r?.right ?: 0f) * curPageSizeState.width
                                                            dragY = (r?.centerY ?: 0f) * curPageSizeState.height
                                                        },
                                                        onDrag = { change, amount ->
                                                            change.consume()
                                                            dragX += amount.x
                                                            dragY += amount.y
                                                            val pw = curPageSizeState.width.toFloat().coerceAtLeast(1f)
                                                            val ph = curPageSizeState.height.toFloat().coerceAtLeast(1f)
                                                            val s = curSelState
                                                            val hit = findClosestPdfWordForDrag(s.words, (dragX / pw).coerceIn(0f, 1f), (dragY / ph).coerceIn(0f, 1f))
                                                            if (hit >= 0 && hit != s.endIdx) {
                                                                pdfTextSelection = s.copy(endIdx = hit)
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                        }
                                                    )
                                                },
                                            contentAlignment = Alignment.TopCenter
                                        ) {
                                            androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
                                                // Gota azul apontando para o canto inferior direito da última palavra
                                                val drop = androidx.compose.ui.graphics.Path().apply {
                                                    moveTo(size.width * 0.08f, 0f)
                                                    cubicTo(size.width * 0.85f, size.height * 0.05f, size.width, size.height * 0.85f, size.width * 0.52f, size.height * 0.96f)
                                                    cubicTo(size.width * 0.05f, size.height * 1.02f, -size.width * 0.05f, size.height * 0.42f, size.width * 0.08f, 0f)
                                                    close()
                                                }
                                                drawPath(drop, Color(0xFF2563EB))
                                            }
                                        }
                                    }
                                }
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
                                // Em notas com PDF, aplica o modelo específico (lisa, pautada, quadriculada, pontilhada, Cornell) em páginas inseridas (spec.srcPage < 0)
                                if (spec.srcPage < 0) {
                                    val vTpl = virtualPaperTemplateFor(spec.srcPage, paper)
                                    PaperBackground(vTpl, Modifier.matchParentSize(), customSpec = vTpl.name)
                                }
                                // Camada de texto, checklists e anexos diretamente SOBRE o PDF (nunca antes nem depois do PDF)
                                if (idx == 0) {
                                    Column(Modifier.matchParentSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
                                        val editableAtt = mode == EditorMode.TEXT && !readOnlyPanMode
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
                                                    textStyle = baseStyle.copy(color = autoContrastTextColor),
                                                    colors = richColors,
                                                    modifier = Modifier.fillMaxSize().focusRequester(bodyFocus)
                                                )
                                            }
                                        } else if (htmlToPlain(rich.toHtml()).isNotBlank()) {
                                            RichText(
                                                state = rich,
                                                style = baseStyle.copy(color = autoContrastTextColor),
                                                modifier = Modifier.weight(1f).fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                                // Botão de favorito (marcador de página)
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
                                        Icon(Icons.AutoMirrored.Filled.StickyNote2, "Adicionar nota na página", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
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
                                    } else if (att is NoteAttachment.TableItem && att.pageIndex == idx) {
                                        val allowTableKeyboard = mode == EditorMode.TEXT && !readOnlyPanMode
                                        val pxX = (att.xNorm * pageBoxSize.width).roundToInt()
                                        val pxY = (att.yNorm * pageBoxSize.height).roundToInt()
                                        Box(
                                            Modifier
                                                .offset { IntOffset(pxX, pxY) }
                                                .fillMaxWidth(att.widthFraction.coerceIn(0.45f, 1.0f))
                                        ) {
                                            EditableTableCard(
                                                table = att,
                                                editable = allowTableKeyboard,
                                                onUpdate = { updated ->
                                                    val isCellTextOnly = updated.rows.size == att.rows.size &&
                                                        updated.rows.firstOrNull()?.size == att.rows.firstOrNull()?.size &&
                                                        updated.colWeights == att.colWeights &&
                                                        updated.rowHeights == att.rowHeights &&
                                                        updated.widthFraction == att.widthFraction
                                                    pushTableUndo(debounce = isCellTextOnly)
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = updated
                                                },
                                                onDelete = {
                                                    pushTableUndo(debounce = false)
                                                    attachments.removeAll { it.id == att.id }
                                                },
                                                onDragStart = { pushTableUndo(debounce = false) },
                                                onDragDelta = { dx, dy ->
                                                    val maxX = (1f - att.widthFraction).coerceAtLeast(0f)
                                                    val nx = (att.xNorm + dx / pageBoxSize.width.coerceAtLeast(1)).coerceIn(0f, maxX)
                                                    val ny = (att.yNorm + dy / pageBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.92f)
                                                    val curIdx = attachments.indexOfFirst { it.id == att.id }
                                                    if (curIdx >= 0) attachments[curIdx] = att.copy(xNorm = nx, yNorm = ny)
                                                }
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
                                val initSpread = remember(spreads.size) {
                                    (currentVisiblePdfPage / 2).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                                }
                                val pagerState = rememberPagerState(initialPage = initSpread, pageCount = { spreads.size })
                                LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
                                    currentVisiblePdfPage = (pagerState.currentPage * 2).coerceIn(0, (pdfPageEntries.size - 1).coerceAtLeast(0))
                                    if (pagerState.isScrollInProgress) {
                                        pageIndicatorVisible = true
                                        pageIndicatorTick = System.currentTimeMillis()
                                    }
                                }
                                LaunchedEffect(targetPdfSearchPage) {
                                    val p = targetPdfSearchPage ?: return@LaunchedEffect
                                    val spreadIdx = (p / 2).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                                    pagerState.animateScrollToPage(spreadIdx)
                                    targetPdfSearchPage = null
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
                                val initPage = remember(pdfPageEntries.size) {
                                    currentVisiblePdfPage.coerceIn(0, (pdfPageEntries.size - 1).coerceAtLeast(0))
                                }
                                val pagerState = rememberPagerState(initialPage = initPage, pageCount = { pdfPageEntries.size })
                                LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
                                    currentVisiblePdfPage = pagerState.currentPage.coerceIn(0, (pdfPageEntries.size - 1).coerceAtLeast(0))
                                    if (pagerState.isScrollInProgress) {
                                        pageIndicatorVisible = true
                                        pageIndicatorTick = System.currentTimeMillis()
                                    }
                                }
                                LaunchedEffect(targetPdfSearchPage) {
                                    val p = targetPdfSearchPage ?: return@LaunchedEffect
                                    if (p in 0 until pdfPageEntries.size) pagerState.animateScrollToPage(p)
                                    targetPdfSearchPage = null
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
                                    color = resolveNotePageBg(n.color, MaterialTheme.colorScheme.surface),
                                    tonalElevation = 1.dp,
                                    shadowElevation = 2.dp,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .layout { measurable, constraints ->
                                            val padV = (constraints.maxWidth * 0.005f).roundToInt().coerceAtLeast(2)
                                            val p = measurable.measure(constraints)
                                            layout(p.width, p.height + padV * 2) { p.place(0, padV) }
                                        }
                                        .aspectRatio(pageAspect)
                                        .onSizeChanged {
                                            if (it.width > 0 && it.height > 0) subPageSize = it
                                        }
                                ) {
                                    Box(Modifier.fillMaxSize()) {
                                        PaperBackground(
                                            paper,
                                            Modifier.matchParentSize(),
                                            customSpec = n.paper,
                                            pageIndex = tplPageIdx,
                                            darkPaperOverride = if (n.color == 0) null else isDarkCustomPaper
                                        )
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
                                PdfPageOverlayContent(idx, pdf, spec, pageNum) { _ -> }
                            }
                        }
                    }
                }
                // Camada de desenho S Pen fora do graphicsLayer para alinhamento 1:1 com a ponta da S Pen em qualquer zoom
                val inkHorizontalInsetPx = with(LocalDensity.current) { 8.dp.toPx() }
                var inkPageContentWidthPx by remember { mutableFloatStateOf(0f) }
                InkCanvas(
                    strokes = strokes,
                    enabled = (mode == EditorMode.PEN && !readOnlyPanMode) || (mode == EditorMode.READ && readLaserActive && activePen == PenType.LASER),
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
                    stabilizerEnabled = stabilizerEnabled,
                    onTapAudioStroke = if (attachments.any { it is NoteAttachment.AudioItem }) {
                        { ms -> AudioBookmarkBus.seekRequestMs.value = ms }
                    } else null,
                    rulerState = virtualRulerState,
                    pageHorizontalInsetPx = inkHorizontalInsetPx,
                    onPageContentWidthChange = { inkPageContentWidthPx = it },
                    activeLayerId = activeLayerId,
                    hiddenLayers = hiddenLayers,
                    onStrokeFinishedAtDocX = { maxDocX ->
                        if (zoomBoxEnabled && zoomBoxAutoAdvance && zoom > 1.2f && boxSize.width > 0) {
                            val endScreenX = maxDocX * zoom + pan.x
                            if (endScreenX > boxSize.width * 0.72f) {
                                val nextPanX = (pan.x - boxSize.width * 0.42f).coerceAtLeast(-(boxSize.width * (zoom - 1f)))
                                pan = clampPan(Offset(nextPanX, pan.y), zoom)
                            }
                        }
                    },
                    onEraseInBounds = { minX, minY, maxX, maxY ->
                        val r = Rect(minX, minY, maxX, maxY)
                        val kept = strokes.filterNot { s ->
                            s.layerId !in hiddenLayers &&
                                s.points.any { p -> r.contains(strokePointToDoc(p, s, inkPageContentWidthPx, inkHorizontalInsetPx)) }
                        }
                        if (kept.size != strokes.size) { strokes.clear(); strokes.addAll(kept); strokeMutationTick++ }
                    },
                    onToggleTapeAt = { tx, ty ->
                        val hitIdx = strokes.indexOfLast { s ->
                            s.layerId !in hiddenLayers &&
                                isPointNearTapeStroke(s, tx, ty, pageContentWidthPx = inkPageContentWidthPx, pageHorizontalInsetPx = inkHorizontalInsetPx)
                        }
                        if (hitIdx >= 0) {
                            strokes[hitIdx] = strokes[hitIdx].copy(revealed = !strokes[hitIdx].revealed)
                            strokeMutationTick++
                            true
                        } else false
                    },
                    onMoveSelected = { dx, dy ->
                        selectedStrokeIndices.forEach { idx ->
                            val s = strokes.getOrNull(idx) ?: return@forEach
                            val sc = strokeScaleForCanvas(s, inkPageContentWidthPx)
                            strokes[idx] = s.copy(points = s.points.map { it.copy(x = it.x + dx / sc, y = it.y + dy / sc) })
                        }
                        strokeMutationTick++
                    },
                    onAddStroke = { strokes.add(it); redoStack.clear(); strokeMutationTick++ },
                    onEraseAt = { x, y ->
                        val kept = eraseHitTest(
                            strokes, x, y, eraserRadius, eraserAreaMode, eraseHighlighterOnly,
                            pageContentWidthPx = inkPageContentWidthPx, pageHorizontalInsetPx = inkHorizontalInsetPx,
                            hiddenLayers = hiddenLayers
                        )
                        if (kept != strokes) { strokes.clear(); strokes.addAll(kept); strokeMutationTick++ }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                // Ferramenta "Adicionar Espaço": arraste a divisória azul para empurrar os traços abaixo
                if (insertSpaceMode) {
                    val dividerY = insertSpaceLineY.coerceIn(80f, 1600f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(0, dividerY.roundToInt()) }
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val dy = dragAmount.y
                                    if (kotlin.math.abs(dy) > 0.5f) {
                                        val cutDocY = (insertSpaceLineY - pan.y) / zoom.coerceAtLeast(0.1f) + scrollOffsetY
                                        val deltaDocY = dy / zoom.coerceAtLeast(0.1f)
                                        for (i in strokes.indices) {
                                            val s = strokes[i]
                                            val sc = strokeScaleForCanvas(s, inkPageContentWidthPx)
                                            val cutLocalY = cutDocY / sc
                                            val deltaLocalY = deltaDocY / sc
                                            if (s.points.any { it.y >= cutLocalY }) {
                                                strokes[i] = s.copy(points = s.points.map { pt -> pt.copy(y = (pt.y + deltaLocalY).coerceAtLeast(0f)) })
                                            }
                                        }
                                        strokeMutationTick++
                                        insertSpaceLineY = (insertSpaceLineY + dy).coerceIn(80f, 1600f)
                                    }
                                }
                            }
                    ) {
                        HorizontalDivider(
                            thickness = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.Center)
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 6.dp,
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Expand, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                                Text(
                                    "Arraste para abrir espaço",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                TextButton(
                                    onClick = { insertSpaceMode = false },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("Concluir", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
                                }
                            }
                        }
                    }
                }
                // HUD de zoom: oculto por padrão; aparece só ao usar pinça de 2 dedos
                if (zoomLocked && !zoomHudVisible) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                        tonalElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                            .clip(CircleShape)
                            .clickable { zoomHudVisible = true; zoomHudTick = System.currentTimeMillis() }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Lock, "Zoom travado", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("${(zoom * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
                if (zoomHudVisible) {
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
                                IconButton({ setZoomAtCenter(((zoom * 10f).roundToInt() - 1) / 10f); zoomHudTick = System.currentTimeMillis() }, Modifier.size(30.dp), enabled = !zoomLocked && zoom > 0.61f) {
                                    Icon(Icons.Default.Remove, "Diminuir zoom", Modifier.size(18.dp))
                                }
                                Text(
                                    "${(zoom * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.clickable(enabled = !zoomLocked) { zoom = 1f; pan = Offset.Zero; zoomHudTick = System.currentTimeMillis() }.padding(horizontal = 4.dp)
                                )
                                IconButton({ setZoomAtCenter(((zoom * 10f).roundToInt() + 1) / 10f); zoomHudTick = System.currentTimeMillis() }, Modifier.size(30.dp), enabled = !zoomLocked && zoom < 4.99f) {
                                    Icon(Icons.Default.Add, "Aumentar zoom", Modifier.size(18.dp))
                                }
                                Text(" | ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                IconButton({ zoom = 1f; pan = Offset.Zero; zoomHudTick = System.currentTimeMillis() }, Modifier.size(30.dp), enabled = !zoomLocked) {
                                    Icon(Icons.Default.ZoomOutMap, "Ajustar à tela", Modifier.size(18.dp))
                                }
                                IconButton({ zoomLocked = !zoomLocked; zoomHudTick = System.currentTimeMillis() }, Modifier.size(30.dp)) {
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
                // Menu flutuante limpo sobre o texto selecionado no PDF (estilo pílula + submenu ⋮ com IAs e Web)
                pdfTextSelection?.let { sel ->
                    val selText = sel.selectedText
                    val pSize = pdfSelectionPageSizes[sel.globalPageIdx] ?: IntSize(inkPageContentWidthPx.roundToInt().coerceAtLeast(1080), 1528)
                    val pW = pSize.width.toFloat().coerceAtLeast(100f)
                    val pH = pSize.height.toFloat().coerceAtLeast(100f)
                    val padV = (pW * 0.005f).roundToInt().coerceAtLeast(2).toFloat()
                    val avgH = if (itemHeights.isNotEmpty()) itemHeights.values.average().toFloat() else (pH + padV * 2f)
                    var pageTopDocY = 0f
                    for (i in 0 until sel.globalPageIdx) {
                        pageTopDocY += itemHeights[i]?.toFloat() ?: avgH
                    }
                    val selRects = sel.lineRects
                    val firstNr = selRects.firstOrNull()
                    val lastNr = selRects.lastOrNull()
                    val densityCur = LocalDensity.current
                    val isPhoneViewport = with(densityCur) { boxSize.width.toDp() } < 600.dp
                    val pillHpx = with(densityCur) { 46.dp.toPx() }
                    val subMenuWdp = if (isPhoneViewport) 200.dp else 216.dp
                    val subMenuMaxHdp = if (isPhoneViewport) 236.dp else 264.dp
                    val subMenuHpx = with(densityCur) { subMenuMaxHdp.toPx() }
                    val bottomSafePx = with(densityCur) { 74.dp.toPx() }
                    val selTopY = ((pageTopDocY + padV + (firstNr?.top ?: 0.2f) * pH) - scrollOffsetY) * zoom + pan.y
                    val selBotY = ((pageTopDocY + padV + (lastNr?.bottom ?: 0.24f) * pH) - scrollOffsetY) * zoom + pan.y
                    val selCenterX = (inkHorizontalInsetPx + (firstNr?.centerX ?: 0.5f) * pW) * zoom + pan.x
                    val targetY = if (!pdfSelectionMoreMenu) {
                        val above = selTopY - pillHpx - 14f
                        (if (above >= 12f) above else selBotY + 34f)
                            .coerceIn(12f, (boxSize.height - pillHpx - bottomSafePx).coerceAtLeast(12f))
                    } else {
                        val below = selBotY + 12f
                        val fitsBelow = below + subMenuHpx <= boxSize.height - bottomSafePx
                        val rawY = if (fitsBelow) below else (selTopY - subMenuHpx - 10f)
                        rawY.coerceIn(12f, (boxSize.height - subMenuHpx - bottomSafePx).coerceAtLeast(12f))
                    }
                    val estW = with(densityCur) { if (pdfSelectionMoreMenu) subMenuWdp.toPx() else 282.dp.toPx() }
                    val targetX = (selCenterX - estW * 0.5f)
                        .coerceIn(10f, (boxSize.width - estW - 10f).coerceAtLeast(10f))

                    fun applyPdfTextMarkup(style: StrokeLineStyle, strikeMiddle: Boolean = false) {
                        val targetColor = if (penColor == 0xFFFFFFFF.toInt()) 0xFFFACC15.toInt() else penColor
                        val effectivePageW = if (inkPageContentWidthPx > 0f) inkPageContentWidthPx else pW
                        for (nr in selRects) {
                            val x0 = inkHorizontalInsetPx + nr.left * pW
                            val x1 = inkHorizontalInsetPx + nr.right * pW
                            val lineH = ((nr.bottom - nr.top) * pH).coerceAtLeast(14f)
                            val yDoc = when {
                                strikeMiddle -> pageTopDocY + padV + nr.centerY * pH
                                style == StrokeLineStyle.UNDERLINE -> pageTopDocY + padV + nr.bottom * pH + 2f
                                style == StrokeLineStyle.WAVY -> pageTopDocY + padV + nr.bottom * pH + 4f
                                else -> pageTopDocY + padV + nr.centerY * pH
                            }
                            val widthPx = when {
                                strikeMiddle -> (lineH * 0.16f).coerceIn(3f, 7f)
                                style == StrokeLineStyle.UNDERLINE || style == StrokeLineStyle.WAVY -> (lineH * 0.85f).coerceIn(14f, 24f)
                                else -> (lineH * 0.92f).coerceIn(16f, 44f)
                            }
                            val penType = if (strikeMiddle) PenType.BALLPOINT else PenType.HIGHLIGHTER
                            val strokeStyle = if (strikeMiddle) StrokeLineStyle.SOLID else style
                            val pts = listOf(InkPoint(x0, yDoc, 0.5f), InkPoint(x1, yDoc, 0.5f))
                            strokes.add(
                                docPointsToCanonicalStroke(
                                    pen = penType,
                                    color = targetColor,
                                    widthPx = widthPx,
                                    docPoints = pts,
                                    alpha = 1f,
                                    filled = false,
                                    recordedAtMs = -1L,
                                    lineStyle = strokeStyle,
                                    pageContentWidthPx = effectivePageW,
                                    pageHorizontalInsetPx = inkHorizontalInsetPx,
                                )
                            )
                        }
                        redoStack.clear()
                        strokeMutationTick++
                        pdfTextSelection = null
                        pdfSelectionMoreMenu = false
                    }

                    if (!pdfSelectionMoreMenu) {
                        Surface(
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                            tonalElevation = 6.dp,
                            shadowElevation = 10.dp,
                            color = MaterialTheme.colorScheme.surface,
                            border = androidx.compose.foundation.BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
                        ) {
                            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides androidx.compose.ui.unit.Dp.Unspecified) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    // 1. Copiar
                                    HoverTip("Copiar") {
                                        IconButton(
                                            onClick = {
                                                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                cm.setPrimaryClip(android.content.ClipData.newPlainText("PDF", selText))
                                                android.widget.Toast.makeText(ctx, "Texto copiado!", android.widget.Toast.LENGTH_SHORT).show()
                                                pdfTextSelection = null
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) { Icon(Icons.Default.ContentCopy, "Copiar", Modifier.size(18.dp)) }
                                    }
                                    // 2. Grifar (letra A sobre faixa amarela de marca-texto — super intuitivo)
                                    HoverTip("Grifar") {
                                        IconButton(
                                            onClick = { applyPdfTextMarkup(StrokeLineStyle.SOLID) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(22.dp)
                                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp))
                                                    .background(Color(0xBBFACC15)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    "A",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color(0xFF111827)
                                                )
                                            }
                                        }
                                    }
                                    // 3. Sublinhar reto
                                    HoverTip("Sublinhar") {
                                        IconButton(
                                            onClick = { applyPdfTextMarkup(StrokeLineStyle.UNDERLINE) },
                                            modifier = Modifier.size(36.dp)
                                        ) { Icon(Icons.Default.FormatUnderlined, "Sublinhar", Modifier.size(19.dp)) }
                                    }
                                    // 4. Sublinhado ondulado (letra U com linha ondulada logo abaixo — inconfundível)
                                    HoverTip("Sublinhado ondulado") {
                                        IconButton(
                                            onClick = { applyPdfTextMarkup(StrokeLineStyle.WAVY) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            val waveTint = MaterialTheme.colorScheme.primary
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    "U",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                androidx.compose.foundation.Canvas(Modifier.width(16.dp).height(5.dp)) {
                                                    val p = androidx.compose.ui.graphics.Path().apply {
                                                        moveTo(0f, size.height * 0.5f)
                                                        quadraticTo(size.width * 0.25f, 0f, size.width * 0.5f, size.height * 0.5f)
                                                        quadraticTo(size.width * 0.75f, size.height, size.width, size.height * 0.5f)
                                                    }
                                                    drawPath(
                                                        p,
                                                        color = waveTint,
                                                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                                                            width = 2.4f,
                                                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    // 5. Riscar
                                    HoverTip("Riscar") {
                                        IconButton(
                                            onClick = { applyPdfTextMarkup(StrokeLineStyle.SOLID, strikeMiddle = true) },
                                            modifier = Modifier.size(36.dp)
                                        ) { Icon(Icons.Default.FormatStrikethrough, "Riscar", Modifier.size(19.dp)) }
                                    }
                                    // 6. Compartilhar
                                    HoverTip("Compartilhar") {
                                        IconButton(
                                            onClick = {
                                                runCatching {
                                                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                        type = "text/plain"
                                                        putExtra(android.content.Intent.EXTRA_TEXT, selText)
                                                    }
                                                    ctx.startActivity(android.content.Intent.createChooser(share, "Compartilhar trecho").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                                                }
                                                pdfTextSelection = null
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) { Icon(Icons.Default.Share, "Compartilhar", Modifier.size(18.dp)) }
                                    }
                                    Box(
                                        Modifier
                                            .padding(horizontal = 2.dp)
                                            .width(1.dp)
                                            .height(18.dp)
                                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                                    )
                                    // 7. Mais opções (IA & Web)
                                    HoverTip("Pesquisar com IA e Web") {
                                        IconButton(
                                            onClick = { pdfSelectionMoreMenu = true },
                                            modifier = Modifier.size(36.dp)
                                        ) { Icon(Icons.Default.MoreVert, "Pesquisar com IA e Web", Modifier.size(18.dp)) }
                                    }
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                            tonalElevation = 8.dp,
                            shadowElevation = 12.dp,
                            color = MaterialTheme.colorScheme.surface,
                            border = androidx.compose.foundation.BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
                                .width(subMenuWdp)
                                .heightIn(max = subMenuMaxHdp)
                        ) {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { pdfSelectionMoreMenu = false }
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Icon(Icons.Default.ChevronLeft, "Voltar", Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "Pesquisar / IA",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                PdfWebSearchProvider.entries.forEach { provider ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                pdfSelectionMoreMenu = false
                                                openPdfSelectionInWebSearch(ctx, provider, selText)
                                                pdfTextSelection = null
                                            }
                                            .padding(horizontal = 11.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            when (provider) {
                                                PdfWebSearchProvider.GEMINI, PdfWebSearchProvider.CHATGPT, PdfWebSearchProvider.PERPLEXITY -> Icons.Default.AutoAwesome
                                                PdfWebSearchProvider.TRANSLATE -> Icons.Default.Translate
                                                PdfWebSearchProvider.DICTIONARY -> Icons.AutoMirrored.Filled.MenuBook
                                                else -> Icons.Default.Search
                                            },
                                            null,
                                            Modifier.size(16.dp),
                                            tint = if (provider.badge == "IA") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            provider.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (provider.badge == "IA") {
                                            Surface(
                                                shape = androidx.compose.foundation.shape.RoundedCornerShape(5.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    "IA",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val nx = (firstNr?.left ?: 0.1f).coerceIn(0.04f, 0.72f)
                                            val ny = ((lastNr?.bottom ?: 0.25f) + 0.02f).coerceIn(0.05f, 0.85f)
                                            attachments.add(
                                                NoteAttachment.TextBoxItem(
                                                    text = selText,
                                                    pageIndex = sel.globalPageIdx,
                                                    xNorm = nx,
                                                    yNorm = ny,
                                                )
                                            )
                                            pdfSelectionMoreMenu = false
                                            pdfTextSelection = null
                                        }
                                        .padding(horizontal = 11.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Default.TextFields, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Adicionar caixa de texto", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Flashcard", selText))
                                            pdfSelectionMoreMenu = false
                                            pdfTextSelection = null
                                            flashcardsDialog = true
                                        }
                                        .padding(horizontal = 11.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Default.Style, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Enviar para Flashcards", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                // Pílula minimalista ao segurar em área vazia (sem texto) no PDF: Colar + Caixa de Texto
                pdfEmptyAreaMenu?.let { (pageIdx, normPos, _) ->
                    val pSize = pdfSelectionPageSizes[pageIdx] ?: IntSize(inkPageContentWidthPx.roundToInt().coerceAtLeast(1080), 1528)
                    val pW = pSize.width.toFloat().coerceAtLeast(100f)
                    val pH = pSize.height.toFloat().coerceAtLeast(100f)
                    val padV = (pW * 0.005f).roundToInt().coerceAtLeast(2).toFloat()
                    val avgH = if (itemHeights.isNotEmpty()) itemHeights.values.average().toFloat() else (pH + padV * 2f)
                    var pageTopDocY = 0f
                    for (i in 0 until pageIdx) {
                        pageTopDocY += itemHeights[i]?.toFloat() ?: avgH
                    }
                    val densityCur = LocalDensity.current
                    val pillWpx = with(densityCur) { 104.dp.toPx() }
                    val pillHpx = with(densityCur) { 46.dp.toPx() }
                    val bottomSafePx = with(densityCur) { 74.dp.toPx() }
                    val tapScreenX = (inkHorizontalInsetPx + normPos.x * pW) * zoom + pan.x
                    val tapScreenY = ((pageTopDocY + padV + normPos.y * pH) - scrollOffsetY) * zoom + pan.y
                    val emptyX = (tapScreenX - pillWpx * 0.5f).coerceIn(10f, (boxSize.width - pillWpx - 10f).coerceAtLeast(10f))
                    val emptyY = (tapScreenY - pillHpx - 14f).coerceIn(12f, (boxSize.height - pillHpx - bottomSafePx).coerceAtLeast(12f))
                    Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        tonalElevation = 6.dp,
                        shadowElevation = 10.dp,
                        color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.offset { IntOffset(emptyX.roundToInt(), emptyY.roundToInt()) }
                    ) {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides androidx.compose.ui.unit.Dp.Unspecified) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                HoverTip("Colar") {
                                    IconButton(
                                        onClick = {
                                            if (copiedStrokes.isNotEmpty()) {
                                                val targetDocX = inkHorizontalInsetPx + normPos.x * pW
                                                val targetDocY = pageTopDocY + padV + normPos.y * pH
                                                val first = copiedStrokes.firstOrNull()?.points?.firstOrNull()
                                                if (first != null) {
                                                    val refS = copiedStrokes.first()
                                                    val refSc = strokeScaleForCanvas(refS, inkPageContentWidthPx)
                                                    val refOx = strokeOffsetXForCanvas(refS, inkHorizontalInsetPx)
                                                    val dxDoc = targetDocX - (first.x * refSc + refOx)
                                                    val dyDoc = targetDocY - (first.y * refSc)
                                                    copiedStrokes.forEach { s ->
                                                        val sc = strokeScaleForCanvas(s, inkPageContentWidthPx)
                                                        strokes.add(s.copy(points = s.points.map { pt -> pt.copy(x = pt.x + dxDoc / sc, y = pt.y + dyDoc / sc) }))
                                                    }
                                                    strokeMutationTick++
                                                    android.widget.Toast.makeText(ctx, "Traços colados!", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            } else {
                                                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                                if (clipText.isNotBlank()) {
                                                    attachments.add(
                                                        NoteAttachment.TextBoxItem(
                                                            text = clipText,
                                                            pageIndex = pageIdx,
                                                            xNorm = normPos.x.coerceIn(0.04f, 0.70f),
                                                            yNorm = normPos.y.coerceIn(0.04f, 0.85f),
                                                        )
                                                    )
                                                    android.widget.Toast.makeText(ctx, "Colado na folha!", android.widget.Toast.LENGTH_SHORT).show()
                                                } else {
                                                    android.widget.Toast.makeText(ctx, "Nada copiado na área de transferência.", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                            pdfEmptyAreaMenu = null
                                        },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.Default.ContentPaste, "Colar", Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(18.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                                )
                                HoverTip("Caixa de texto") {
                                    IconButton(
                                        onClick = {
                                            val created = NoteAttachment.TextBoxItem(
                                                text = "",
                                                pageIndex = pageIdx,
                                                xNorm = normPos.x.coerceIn(0.04f, 0.70f),
                                                yNorm = normPos.y.coerceIn(0.04f, 0.85f),
                                            )
                                            attachments.add(created)
                                            editingTextBoxId = created.id
                                            pdfEmptyAreaMenu = null
                                        },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.Default.TextFields, "Caixa de texto", Modifier.size(19.dp))
                                    }
                                }
                            }
                        }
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
                        val cxDoc = b.center.x
                        val cyDoc = b.center.y + scrollOffsetY
                        selectedStrokeIndices.forEach { idx ->
                            val s = strokes.getOrNull(idx) ?: return@forEach
                            val sc = strokeScaleForCanvas(s, inkPageContentWidthPx)
                            val ox = strokeOffsetXForCanvas(s, inkHorizontalInsetPx)
                            val cxLocal = (cxDoc - ox) / sc
                            val cyLocal = cyDoc / sc
                            strokes[idx] = s.copy(
                                width = (s.width * factor).coerceIn(1f, 60f),
                                points = s.points.map { pt ->
                                    pt.copy(x = cxLocal + (pt.x - cxLocal) * factor, y = cyLocal + (pt.y - cyLocal) * factor)
                                }
                            )
                        }
                        strokeMutationTick++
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
                                        pushBatchStrokeUndo()
                                        val aligned = straightenSelectedStrokes(strokes.toList(), selectedStrokeIndices)
                                        strokes.clear()
                                        strokes.addAll(aligned)
                                        android.widget.Toast.makeText(ctx, "Escrita alinhada!", android.widget.Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) { Icon(Icons.Default.Straighten, "Alinhar escrita", Modifier.size(16.dp)) }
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
                            val curPageIdx = currentVisiblePdfPage.coerceIn(0, (pdfPageEntries.size - 1).coerceAtLeast(0))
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
                                    val cur = currentVisiblePdfPage.coerceAtLeast(0)
                                    if (cur > 0) {
                                        currentVisiblePdfPage = cur - 1
                                        targetPdfSearchPage = cur - 1
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.ChevronLeft, "Página anterior") }
                            Text("Apresentação • Laser", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            IconButton(
                                onClick = {
                                    val cur = currentVisiblePdfPage.coerceAtLeast(0)
                                    if (cur < pdfPageEntries.lastIndex) {
                                        currentVisiblePdfPage = cur + 1
                                        targetPdfSearchPage = cur + 1
                                    }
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
                androidx.compose.animation.AnimatedVisibility(
                    visible = pageIndicatorVisible && !presentationMode && !fullScreenMode && realTotalNotePages > 1,
                    enter = androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = 12.dp)
                ) {
                    val indicatorCurPage = ((if (hasPdf) (targetPdfSearchPage ?: activePageIndex) else activePageIndex) + 1).coerceIn(1, realTotalNotePages)
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                        tonalElevation = 4.dp,
                        shadowElevation = 3.dp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { jumpToPageDialog = true }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val readPct = ((indicatorCurPage * 100f) / realTotalNotePages.coerceAtLeast(1)).roundToInt().coerceIn(0, 100)
                            Icon(Icons.AutoMirrored.Filled.ViewSidebar, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                "Pág. $indicatorCurPage / $realTotalNotePages",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "• $readPct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = handPanBannerVisible && !presentationMode,
                    enter = androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.90f),
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.PanTool, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.inverseOnSurface)
                            Text(
                                "Modo Mão: 1 dedo rola",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                if (jumpToPageDialog) {
                    val curPage = ((if (hasPdf) currentVisiblePdfPage else activePageIndex) + 1).coerceIn(1, realTotalNotePages.coerceAtLeast(1))
                    JumpToPageDialog(
                        currentPage = curPage,
                        totalPages = realTotalNotePages.coerceAtLeast(1),
                        onJump = { targetIdx ->
                            jumpToPageDialog = false
                            if (hasPdf) {
                                targetPdfSearchPage = targetIdx
                            } else {
                                scope.launch { runCatching { listState.animateScrollToItem(targetIdx) } }
                            }
                        },
                        onOpenSidebar = {
                            jumpToPageDialog = false
                            pdfSidebarOpen = true
                        },
                        onDismiss = { jumpToPageDialog = false }
                    )
                }
                if (pdfExportRangeDialog) {
                    val curPage = (currentVisiblePdfPage + 1).coerceIn(1, realTotalNotePages.coerceAtLeast(1))
                    PdfExportRangeDialog(
                        currentPage = curPage,
                        totalPages = realTotalNotePages.coerceAtLeast(1),
                        onExportAll = { includeAnnotations ->
                            pdfExportRangeDialog = false
                            val exportAtts = if (includeAnnotations) attachments else attachments.filterIsInstance<NoteAttachment.PdfItem>()
                            val exportStrokes = if (includeAnnotations) strokes.filter { it.layerId !in hiddenLayers } else emptyList()
                            val exportPlain = if (includeAnnotations || !hasPdf) htmlToPlain(rich.toHtml()) else ""
                            scope.launch { exportAndSharePdf(ctx, n.title, exportPlain, exportAtts, exportStrokes, paperSpec = n.paper) }
                        },
                        onExportRange = { range, includeAnnotations ->
                            pdfExportRangeDialog = false
                            val exportAtts = if (includeAnnotations) attachments else attachments.filterIsInstance<NoteAttachment.PdfItem>()
                            val exportStrokes = if (includeAnnotations) strokes.filter { it.layerId !in hiddenLayers } else emptyList()
                            val exportPlain = if (includeAnnotations || !hasPdf) htmlToPlain(rich.toHtml()) else ""
                            scope.launch { exportAndSharePdf(ctx, n.title, exportPlain, exportAtts, exportStrokes, paperSpec = n.paper, pageRange = range) }
                        },
                        onDismiss = { pdfExportRangeDialog = false }
                    )
                }
                if (flashcardsDialog) {
                    val cards = buildList {
                        attachments.filterIsInstance<NoteAttachment.TextBoxItem>().forEach { tb ->
                            if (tb.text.isNotBlank()) {
                                add(
                                    FlashcardItem(
                                        pageIndex = tb.pageIndex,
                                        prompt = tb.title.ifBlank { "Caixa de texto • Pág. ${tb.pageIndex + 1}" },
                                        answer = tb.text,
                                        category = "Caixa de Texto"
                                    )
                                )
                            }
                        }
                        attachments.filterIsInstance<NoteAttachment.StudyTapeItem>().forEach { st ->
                            add(
                                FlashcardItem(
                                    pageIndex = st.pageIndex,
                                    prompt = "Fita de estudo • Pág. ${st.pageIndex + 1} (${if (st.revealed) "Revelada" else "Oculta"})",
                                    answer = "Tente lembrar o conteúdo coberto pela fita na página ${st.pageIndex + 1} e toque em 'Ir para página' para conferir.",
                                    category = "Fita de Estudo"
                                )
                            )
                        }
                        attachments.filterIsInstance<NoteAttachment.TableItem>().forEach { tbl ->
                            if (tbl.rows.size >= 2) {
                                val header = tbl.rows.first()
                                tbl.rows.drop(1).forEach { row ->
                                    val key = row.firstOrNull()?.trim().orEmpty()
                                    val details = row.drop(1).mapIndexedNotNull { colIdx, cell ->
                                        val v = cell.trim()
                                        if (v.isBlank()) null
                                        else {
                                            val h = header.getOrNull(colIdx + 1)?.trim().orEmpty()
                                            if (h.isNotBlank()) "$h: $v" else v
                                        }
                                    }.joinToString("\n")
                                    if (key.isNotBlank() && details.isNotBlank()) {
                                        val h0 = header.firstOrNull()?.trim().orEmpty()
                                        val promptText = if (h0.isNotBlank()) "$h0: $key" else key
                                        add(FlashcardItem(tbl.pageIndex, promptText, details, category = "Tabela"))
                                    }
                                }
                            }
                        }
                        parseNamedBookmarks(n.bookmarkedPages).forEach { (pIdx, label) ->
                            if (label.isNotBlank()) {
                                add(
                                    FlashcardItem(
                                        pageIndex = pIdx,
                                        prompt = "Marcador: $label",
                                        answer = "Revise os pontos-chave marcados na página ${pIdx + 1}.",
                                        category = "Marcador"
                                    )
                                )
                            }
                        }
                        val hlByPage = strokes
                            .filter { it.pen == PenType.HIGHLIGHTER }
                            .groupBy { ((it.points.firstOrNull()?.y ?: 0f) / 1528f).toInt().coerceAtLeast(0) }
                            .toSortedMap()
                        hlByPage.forEach { (pIdx, list) ->
                            add(
                                FlashcardItem(
                                    pageIndex = pIdx,
                                    prompt = "Grifos da página ${pIdx + 1}",
                                    answer = "${list.size} trecho(s) grifado(s) nesta página. Tente recordar os conceitos destacados antes de abrir a página.",
                                    category = "Grifos"
                                )
                            )
                        }
                    }
                    SendToFlashcardDeckDialog(
                        vm = vm,
                        cardsToSend = cards.map { fc ->
                            DeckCard(
                                front = fc.prompt,
                                back = fc.answer,
                                category = fc.category,
                                sourceNoteId = resolvedNoteId ?: n.id,
                                sourceLabel = "${n.title.ifBlank { "Nota" }}${if (fc.pageIndex >= 0) " • Pág. ${fc.pageIndex + 1}" else ""}",
                                sourcePageIndex = fc.pageIndex,
                            )
                        },
                        suggestedDeckTitle = n.title.ifBlank { "Baralho da Nota" },
                        onDismiss = { flashcardsDialog = false },
                        onSent = { _, count ->
                            android.widget.Toast.makeText(ctx, "$count cartão(ões) enviado(s) para o Baralho!", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    )
                }
                if (saveAsTemplateDialog) {
                    SaveAsMyTemplateDialog(
                        defaultName = n.title,
                        onSave = { tplName ->
                            val curHtml = rich.toHtml()
                            val snapshotNote = n.copy(
                                content = curHtml,
                                plain = htmlToPlain(curHtml),
                                strokes = serializeStrokes(strokes),
                                attachments = serializeAttachments(attachments),
                            )
                            com.daniellucas.dlnotes.data.UserNoteTemplatesStore.saveFromNote(ctx, tplName, snapshotNote)
                            saveAsTemplateDialog = false
                            android.widget.Toast.makeText(ctx, "Modelo \"$tplName\" salvo em Meus Modelos!", android.widget.Toast.LENGTH_LONG).show()
                        },
                        onDismiss = { saveAsTemplateDialog = false }
                    )
                }
                if (versionHistoryDialog) {
                    val snapshots = remember(n.id, versionHistoryDialog) {
                        com.daniellucas.dlnotes.data.NoteVersionHistoryStore.load(ctx, n.id)
                    }
                    NoteVersionHistoryDialog(
                        snapshots = snapshots,
                        onRestore = { snap ->
                            val curHtml = rich.toHtml()
                            val currentBackup = n.copy(
                                content = curHtml,
                                plain = htmlToPlain(curHtml),
                                strokes = serializeStrokes(strokes),
                                attachments = serializeAttachments(attachments),
                            )
                            com.daniellucas.dlnotes.data.NoteVersionHistoryStore.recordIfChanged(ctx, currentBackup, force = true)
                            rich.setHtml(snap.content)
                            strokes.clear()
                            strokes.addAll(deserializeStrokes(snap.strokes))
                            attachments.clear()
                            attachments.addAll(deserializeAttachments(snap.attachments))
                            redoStack.clear()
                            val restored = n.copy(
                                title = snap.title,
                                content = snap.content,
                                plain = snap.plain,
                                strokes = snap.strokes,
                                attachments = snap.attachments,
                                paper = snap.paper,
                            )
                            note = restored
                            vm.save(restored)
                            versionHistoryDialog = false
                            android.widget.Toast.makeText(ctx, "Versão restaurada com sucesso!", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onDismiss = { versionHistoryDialog = false }
                    )
                }
                if (pdfRegionCropDialog && hasPdf) {
                    val entry = pdfPageEntries.getOrNull(currentVisiblePdfPage) ?: pdfPageEntries.firstOrNull()
                    if (entry != null) {
                        val (pdfItem, spec, _) = entry
                        PdfRegionCropDialog(
                            pdfPath = pdfItem.path,
                            srcPageIndex = spec.srcPage,
                            rotationDeg = spec.rotation,
                            currentNoteId = n.id,
                            allNotes = allNotes,
                            onSendToCurrentNote = { imgPath ->
                                attachments.add(NoteAttachment.ImageItem(path = imgPath, pageIndex = currentVisiblePdfPage))
                                pdfRegionCropDialog = false
                                android.widget.Toast.makeText(ctx, "Recorte inserido na página ${currentVisiblePdfPage + 1}!", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            onSendToExistingNote = { targetId, imgPath ->
                                pdfRegionCropDialog = false
                                val srcLbl = "📎 ${n.title.ifBlank { "PDF" }} • Pág. ${currentVisiblePdfPage + 1}"
                                scope.launch {
                                    val ok = vm.appendImageToNote(targetId, imgPath, sourceNoteId = n.id, sourceLabel = srcLbl)
                                    val msg = if (ok) "Recorte + link de origem enviados para a nota!" else "Não foi possível enviar o recorte."
                                    android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            onCreateNewNote = { cropTitle, imgPath ->
                                pdfRegionCropDialog = false
                                val srcLbl = "📎 ${n.title.ifBlank { "PDF" }} • Pág. ${currentVisiblePdfPage + 1}"
                                scope.launch {
                                    vm.createNoteWithImage(cropTitle, imgPath, sourceNoteId = n.id, sourceLabel = srcLbl)
                                    android.widget.Toast.makeText(ctx, "Nova nota criada com recorte + link de origem!", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            onSendToMindMap = { mmId, cropTitle, imgPath ->
                                pdfRegionCropDialog = false
                                scope.launch {
                                    val ok = vm.appendImageToMindMap(mmId, cropTitle, imgPath)
                                    val msg = if (ok) "Recorte adicionado ao Mapa Mental!" else "Não foi possível adicionar ao Mapa Mental."
                                    android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            onDismiss = { pdfRegionCropDialog = false }
                        )
                    } else {
                        pdfRegionCropDialog = false
                    }
                }
                if (reviewReminderDialog) {
                    val intervals = listOf(1 to "Amanhã (1 dia)", 3 to "Em 3 dias", 7 to "Em 7 dias", 15 to "Em 15 dias", 30 to "Em 30 dias")
                    AlertDialog(
                        onDismissRequest = { reviewReminderDialog = false },
                        icon = { Icon(Icons.Default.NotificationsActive, null, tint = MaterialTheme.colorScheme.primary) },
                        title = { Text("Revisão Espaçada", fontWeight = FontWeight.SemiBold) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Escolha quando deseja receber uma notificação local para revisar esta nota:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                intervals.forEach { (days, label) ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        tonalElevation = 2.dp,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                                            com.daniellucas.dlnotes.sync.ReviewReminderScheduler.schedule(
                                                ctx = ctx,
                                                noteId = n.id,
                                                noteTitle = n.title.ifBlank { "Nota sem título" },
                                                days = days
                                            )
                                            reviewReminderDialog = false
                                            android.widget.Toast.makeText(ctx, "Lembrete agendado para $label!", android.widget.Toast.LENGTH_LONG).show()
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Icon(Icons.Default.Schedule, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { reviewReminderDialog = false }) { Text("Cancelar") } }
                    )
                }
                if (extractingHighlights || extractedHighlightsText != null) {
                    AlertDialog(
                        onDismissRequest = { if (!extractingHighlights) extractedHighlightsText = null },
                        title = { Text("Texto dos Grifos do PDF", fontWeight = FontWeight.SemiBold) },
                        text = {
                            if (extractingHighlights) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                    Text("Lendo trechos grifados no PDF...", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                val txt = extractedHighlightsText.orEmpty()
                                if (txt.isBlank()) {
                                    Text(
                                        "Nenhum texto encontrado sob os marca-textos. Verifique se o PDF possui texto selecionável (não apenas imagem escaneada) e grifos com a ferramenta Marca-texto.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                                        Text(txt, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            val txt = extractedHighlightsText.orEmpty()
                            if (!extractingHighlights && txt.isNotBlank()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = {
                                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("Grifos PDF", txt))
                                        android.widget.Toast.makeText(ctx, "Resumo copiado!", android.widget.Toast.LENGTH_SHORT).show()
                                    }) { Text("Copiar") }
                                    Button(onClick = {
                                        extractedHighlightsText = null
                                        scope.launch {
                                            val newId = vm.createNoteFromMarkdown("Resumo de Grifos - ${n.title.ifBlank { "PDF" }}", txt)
                                            android.widget.Toast.makeText(ctx, "Nota de resumo criada!", android.widget.Toast.LENGTH_SHORT).show()
                                            onOpenNote(newId)
                                        }
                                    }) { Text("Criar nota") }
                                }
                            } else if (!extractingHighlights) {
                                TextButton(onClick = { extractedHighlightsText = null }) { Text("Fechar") }
                            }
                        },
                        dismissButton = {
                            if (!extractingHighlights && !extractedHighlightsText.isNullOrBlank()) {
                                TextButton(onClick = { extractedHighlightsText = null }) { Text("Fechar") }
                            }
                        }
                    )
                }
                if (textOutlineDialog) {
                    val headings = remember(textOutlineDialog) {
                        val h = rich.toHtml()
                        extractOutlineHeadingsFromHtml(h, htmlToPlain(h))
                    }
                    AlertDialog(
                        onDismissRequest = { textOutlineDialog = false },
                        title = { Text("Sumário da Nota", fontWeight = FontWeight.SemiBold) },
                        text = {
                            if (headings.isEmpty()) {
                                Text(
                                    "Nenhum título encontrado. Use formatação de Título (H1/H2/H3) ou comece linhas com '# ', '## ' ou '### ' para gerar o sumário automático.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    headings.forEach { item ->
                                        Text(
                                            text = item.text,
                                            style = when (item.level) {
                                                1 -> MaterialTheme.typography.titleSmall
                                                2 -> MaterialTheme.typography.bodyMedium
                                                else -> MaterialTheme.typography.bodySmall
                                            },
                                            fontWeight = if (item.level == 1) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(start = ((item.level - 1) * 14).dp, top = 2.dp, bottom = 2.dp)
                                        )
                                    }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { textOutlineDialog = false }) { Text("Fechar") } }
                    )
                }
                if (pageBgColorDialog) {
                    PageBackgroundColorDialog(
                        currentColorCode = n.color,
                        hasStrokes = strokes.isNotEmpty(),
                        onSelectColor = { code, swatch ->
                            val updated = n.copy(color = code)
                            note = updated
                            vm.save(updated)
                            val isDarkPaper = (swatch.red * 0.299f + swatch.green * 0.587f + swatch.blue * 0.114f) < 0.35f
                            if (isDarkPaper && strokes.any { s -> s.pen != PenType.HIGHLIGHTER && s.pen != PenType.TAPE && android.graphics.Color.red(s.color) < 80 && android.graphics.Color.green(s.color) < 80 && android.graphics.Color.blue(s.color) < 80 }) {
                                pendingInkInvertToWhite = true
                            } else if (!isDarkPaper && strokes.any { s -> s.pen != PenType.HIGHLIGHTER && s.pen != PenType.TAPE && android.graphics.Color.red(s.color) > 210 && android.graphics.Color.green(s.color) > 210 && android.graphics.Color.blue(s.color) > 210 }) {
                                pendingInkInvertToWhite = false
                            }
                        },
                        onInvertInkNow = {
                            pushBatchStrokeUndo()
                            for (i in strokes.indices) {
                                val s = strokes[i]
                                if (s.pen != PenType.HIGHLIGHTER && s.pen != PenType.TAPE) {
                                    val r = android.graphics.Color.red(s.color)
                                    val g = android.graphics.Color.green(s.color)
                                    val b = android.graphics.Color.blue(s.color)
                                    if (r < 90 && g < 90 && b < 90) {
                                        strokes[i] = s.copy(color = 0xFFF8FAFC.toInt())
                                    } else if (r > 200 && g > 200 && b > 200) {
                                        strokes[i] = s.copy(color = 0xFF111827.toInt())
                                    }
                                }
                            }
                            android.widget.Toast.makeText(ctx, "Cores da tinta invertidas (Preto ↔ Branco)!", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onDismiss = { pageBgColorDialog = false }
                    )
                }
                pendingInkInvertToWhite?.let { toWhite ->
                    InkInvertConfirmDialog(
                        toWhite = toWhite,
                        onConfirm = {
                            for (i in strokes.indices) {
                                val s = strokes[i]
                                if (s.pen != PenType.HIGHLIGHTER && s.pen != PenType.TAPE) {
                                    val r = android.graphics.Color.red(s.color)
                                    val g = android.graphics.Color.green(s.color)
                                    val b = android.graphics.Color.blue(s.color)
                                    if (toWhite && r < 90 && g < 90 && b < 90) {
                                        strokes[i] = s.copy(color = 0xFFF8FAFC.toInt())
                                    } else if (!toWhite && r > 200 && g > 200 && b > 200) {
                                        strokes[i] = s.copy(color = 0xFF111827.toInt())
                                    }
                                }
                            }
                            pendingInkInvertToWhite = null
                            android.widget.Toast.makeText(ctx, "Traços atualizados!", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onDismiss = { pendingInkInvertToWhite = null }
                    )
                }
                if (insertPdfVirtualPageDialog && hasPdf) {
                    val anchorPage = (insertPdfAnchorPage ?: currentVisiblePdfPage).coerceAtLeast(0)
                    InsertPdfVirtualPageDialog(
                        anchorPageIndex = anchorPage,
                        onInsert = { selectedTplCode, insertAfter, pageCountToInsert ->
                            var offset = 0
                            var insertedGlobalIdx = anchorPage
                            for (i in attachments.indices) {
                                val pdf = attachments[i] as? NoteAttachment.PdfItem ?: continue
                                val curPages = if (pdf.pages.isNotEmpty()) pdf.pages.toMutableList()
                                else (0 until getPdfPageCount(pdf.path).coerceAtLeast(1)).map { PdfPageSpec(it, 0) }.toMutableList()
                                val localIdx = anchorPage - offset
                                if (localIdx in curPages.indices || i == attachments.indexOfLast { it is NoteAttachment.PdfItem }) {
                                    val safeLocal = localIdx.coerceIn(0, curPages.lastIndex.coerceAtLeast(0))
                                    val insertPos = if (insertAfter) (safeLocal + 1).coerceAtMost(curPages.size) else safeLocal
                                    val newSpecs = List(pageCountToInsert) { PdfPageSpec(srcPage = selectedTplCode, rotation = 0) }
                                    curPages.addAll(insertPos, newSpecs)
                                    attachments[i] = pdf.copy(pages = curPages)
                                    insertedGlobalIdx = offset + insertPos
                                    break
                                }
                                offset += curPages.size
                            }
                            insertPdfAnchorPage = null
                            targetPdfSearchPage = insertedGlobalIdx
                            android.widget.Toast.makeText(
                                ctx,
                                "$pageCountToInsert folha(s) inserida(s) na página ${insertedGlobalIdx + 1}!",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        },
                        onDismiss = {
                            insertPdfAnchorPage = null
                            insertPdfVirtualPageDialog = false
                        }
                    )
                }
                if (createLockPassDialog) {
                    CreateNotePasswordDialog(
                        onCreated = {
                            note = n.copy(isLocked = true)
                            createLockPassDialog = false
                        },
                        onDismiss = { createLockPassDialog = false }
                    )
                }
                if (verifyUnlockPassDialog) {
                    VerifyNotePasswordDialog(
                        title = "Desbloquear nota",
                        confirmLabel = "Desbloquear",
                        onVerified = {
                            note = n.copy(isLocked = false)
                            verifyUnlockPassDialog = false
                        },
                        onDismiss = { verifyUnlockPassDialog = false }
                    )
                }
                editingBookmarkPage?.let { pIdx ->
                    val bmMap = parseNamedBookmarks(n.bookmarkedPages).toMutableMap()
                    var bmLabel by remember(pIdx) { mutableStateOf(bmMap[pIdx] ?: "") }
                    AlertDialog(
                        onDismissRequest = { editingBookmarkPage = null },
                        title = { Text("Nomear marcador (Pág. ${pIdx + 1})") },
                        text = {
                            OutlinedTextField(
                                value = bmLabel,
                                onValueChange = { bmLabel = it },
                                label = { Text("Ex.: Art. 37 CF, Prazos...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                bmMap[pIdx] = bmLabel.trim()
                                note = n.copy(bookmarkedPages = serializeNamedBookmarks(bmMap))
                                editingBookmarkPage = null
                            }) { Text("Salvar") }
                        },
                        dismissButton = {
                            TextButton(onClick = { editingBookmarkPage = null }) { Text("Cancelar") }
                        }
                    )
                }
                if (insertTableDialog) {
                    InsertTableDialog(
                        onConfirm = { r, c ->
                            val rows = List(r) { ri -> List(c) { ci -> if (ri == 0) "Coluna ${ci + 1}" else "" } }
                            attachments.add(NoteAttachment.TableItem(pageIndex = if (hasPdf) currentVisiblePdfPage else 0, rows = rows))
                            insertTableDialog = false
                        },
                        onDismiss = { insertTableDialog = false }
                    )
                }
                if (tagsDialogOpen) {
                    val curTags = remember(n.tags) {
                        n.tags.split(' ', ',').map { it.trim() }.filter { it.startsWith("#") && it.length > 1 }.toMutableStateList()
                    }
                    var newTag by remember { mutableStateOf("") }
                    val presets = listOf("#Revisar", "#Prova", "#Importante", "#Resumo", "#Dúvida")
                    AlertDialog(
                        onDismissRequest = { tagsDialogOpen = false },
                        title = { Text("Etiquetas (Tags)") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newTag,
                                        onValueChange = { newTag = it },
                                        label = { Text("Nova tag (ex: #Direito)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilledTonalButton(onClick = {
                                        val clean = newTag.trim().replace(" ", "_")
                                        if (clean.isNotBlank()) {
                                            val formatted = if (clean.startsWith("#")) clean else "#$clean"
                                            if (formatted !in curTags) curTags.add(formatted)
                                            newTag = ""
                                        }
                                    }) { Text("+") }
                                }
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    presets.forEach { pt ->
                                        val sel = pt in curTags
                                        FilterChip(
                                            selected = sel,
                                            onClick = { if (sel) curTags.remove(pt) else curTags.add(pt) },
                                            label = { Text(pt, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                                if (curTags.isNotEmpty()) {
                                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        curTags.forEach { tg ->
                                            InputChip(
                                                selected = true,
                                                onClick = { curTags.remove(tg) },
                                                label = { Text(tg, style = MaterialTheme.typography.labelSmall) },
                                                trailingIcon = { Icon(Icons.Default.Close, null, Modifier.size(14.dp)) }
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                note = n.copy(tags = curTags.joinToString(" "))
                                tagsDialogOpen = false
                            }) { Text("Aplicar") }
                        },
                        dismissButton = {
                            TextButton(onClick = { tagsDialogOpen = false }) { Text("Cancelar") }
                        }
                    )
                }
                if (handwritingSearchOpen) {
                    HandwritingOcrDialog(
                        recognizedText = handwritingText,
                        scanning = handwritingScanning,
                        onDismiss = { handwritingSearchOpen = false }
                    )
                }
                if (zoomBoxEnabled && mode == EditorMode.PEN && !fullScreenMode) {
                    Surface(
                        tonalElevation = 8.dp,
                        shadowElevation = 8.dp,
                        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "Zoom Box (${String.format(java.util.Locale.US, "%.1fx", zoom)})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = zoomBoxAutoAdvance,
                                    onClick = { zoomBoxAutoAdvance = !zoomBoxAutoAdvance },
                                    label = { Text("Auto-avanço", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.height(28.dp)
                                )
                                IconButton(
                                    onClick = { zoomBoxEnabled = false; zoom = 1f; pan = Offset.Zero },
                                    modifier = Modifier.size(28.dp)
                                ) { Icon(Icons.Default.Close, "Fechar Zoom Box", Modifier.size(16.dp)) }
                            }
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { pan = clampPan(Offset(pan.x + boxSize.width * 0.30f, pan.y), zoom) },
                                    modifier = Modifier.size(32.dp)
                                ) { Icon(Icons.Default.ChevronLeft, "Voltar esquerda", Modifier.size(18.dp)) }
                                FilledTonalIconButton(
                                    onClick = { pan = clampPan(Offset(pan.x - boxSize.width * 0.30f, pan.y), zoom) },
                                    modifier = Modifier.size(32.dp)
                                ) { Icon(Icons.Default.ChevronRight, "Avançar direita", Modifier.size(18.dp)) }
                                FilledTonalButton(
                                    onClick = {
                                        pan = clampPan(Offset(0f, pan.y - 72f * zoom), zoom)
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardReturn, null, Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Nova linha", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { zoom = (zoom - 0.4f).coerceAtLeast(1.2f); pan = clampPan(pan, zoom) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp)
                                ) { Text("−", style = MaterialTheme.typography.labelMedium) }
                                OutlinedButton(
                                    onClick = { zoom = (zoom + 0.4f).coerceAtMost(4.0f); pan = clampPan(pan, zoom) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp)
                                ) { Text("+", style = MaterialTheme.typography.labelMedium) }
                            }
                        }
                    }
                }
                if (eyedropperMode) {
                    var overlayRootPos by remember { mutableStateOf(Offset.Zero) }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { overlayRootPos = it.positionInRoot() }
                            .pointerInput(Unit) {
                                detectTapGestures { localPos ->
                                    val screenX = (overlayRootPos.x + localPos.x).roundToInt()
                                    val screenY = (overlayRootPos.y + localPos.y).roundToInt()
                                    val act = ctx as? android.app.Activity
                                    capturePixelColorFromWindow(act, screenX, screenY) { captured ->
                                        eyedropperMode = false
                                        if (captured != null) {
                                            val opaque = captured or (0xFF shl 24)
                                            toolConfigs[activePen] = curConfig.copy(color = opaque)
                                            recentColors.remove(opaque)
                                            recentColors.add(0, opaque)
                                            if (recentColors.size > 6) recentColors.removeAt(recentColors.lastIndex)
                                            persistPenState()
                                            val hex = String.format("#%06X", opaque and 0xFFFFFF)
                                            android.widget.Toast.makeText(ctx, "Cor capturada: $hex", android.widget.Toast.LENGTH_SHORT).show()
                                        } else {
                                            android.widget.Toast.makeText(ctx, "Não foi possível capturar a cor.", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shadowElevation = 8.dp,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Colorize, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("Toque em qualquer cor na página", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                IconButton(onClick = { eyedropperMode = false }, modifier = Modifier.size(22.dp)) {
                                    Icon(Icons.Default.Close, "Cancelar", Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
                if (layersDialog) {
                    val countsByLayer = remember(strokes.size, strokeMutationTick) {
                        strokes.groupingBy { it.layerId }.eachCount()
                    }
                    InkLayersDialog(
                        activeLayerId = activeLayerId,
                        hiddenLayers = hiddenLayers,
                        strokeCountsByLayer = countsByLayer,
                        onSelectActiveLayer = { lid ->
                            activeLayerId = lid
                            hiddenLayers = hiddenLayers - lid
                        },
                        onToggleLayerVisibility = { lid ->
                            hiddenLayers = if (lid in hiddenLayers) hiddenLayers - lid else hiddenLayers + lid
                        },
                        onClearLayer = { lid ->
                            val kept = strokes.filterNot { it.layerId == lid }
                            if (kept.size != strokes.size) {
                                pushBatchStrokeUndo()
                                strokes.clear(); strokes.addAll(kept)
                                strokeMutationTick++
                            }
                        },
                        onDismiss = { layersDialog = false }
                    )
                }
                if (addTabDialog) {
                    val candidates = remember(allNotes, n.id) {
                        allNotes.filter { it.id != n.id && it.deletedAt == null && it.docType == "NOTE" }.take(30)
                    }
                    AlertDialog(
                        onDismissRequest = { addTabDialog = false },
                        title = { Text("Abrir documento em aba") },
                        text = {
                            if (candidates.isEmpty()) {
                                Text("Nenhuma outra nota ou PDF disponível.")
                            } else {
                                androidx.compose.foundation.lazy.LazyColumn(
                                    modifier = Modifier.heightIn(max = 320.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(candidates.size) { i ->
                                        val cand = candidates[i]
                                        val isCandPdf = cand.attachments.contains("\"type\":\"pdf\"")
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    addTabDialog = false
                                                    persistViewState()
                                                    if (hasRealChanges()) {
                                                        val snap = current()
                                                        vm.save(snap.copy(updatedAt = System.currentTimeMillis()))
                                                    }
                                                    OpenDocumentTabsStore.registerOpen(cand.id, cand.title, isCandPdf)
                                                    onOpenNote(cand.id)
                                                }
                                                .padding(horizontal = 10.dp, vertical = 9.dp)
                                        ) {
                                            Icon(
                                                if (isCandPdf) Icons.Default.PictureAsPdf else Icons.Default.Description,
                                                null,
                                                Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                cand.title.ifBlank { if (isCandPdf) "PDF sem título" else "Nota sem título" },
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { addTabDialog = false }) { Text("Fechar") } }
                    )
                }
                VirtualRulerOverlay(
                    state = virtualRulerState,
                    onStateChange = { virtualRulerState = it },
                    onClose = { virtualRulerState = virtualRulerState.copy(visible = false) }
                )
                if (ttsVisible) {
                    val totalPdfPgs = remember(pdfPageEntries.size) { pdfPageEntries.size.coerceAtLeast(1) }
                    fun launchPdfPageTts(pageIdx: Int, scrollToPage: Boolean) {
                        val safeIdx = pageIdx.coerceIn(0, (totalPdfPgs - 1).coerceAtLeast(0))
                        ttsReadingPageIdx = safeIdx
                        if (scrollToPage) {
                            currentVisiblePdfPage = safeIdx
                            targetPdfSearchPage = safeIdx
                        }
                        scope.launch {
                            val pdfs = attachments.filterIsInstance<NoteAttachment.PdfItem>()
                            val extracted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                var off = 0
                                var found = ""
                                for (pdf in pdfs) {
                                    val specs = if (pdf.pages.isNotEmpty()) pdf.pages else (0 until getPdfPageCount(pdf.path)).map { PdfPageSpec(it, 0) }
                                    val local = safeIdx - off
                                    if (local in specs.indices) {
                                        val sp = specs[local]
                                        if (sp.srcPage >= 0) {
                                            found = runCatching {
                                                com.tom_roush.pdfbox.pdmodel.PDDocument.load(java.io.File(pdf.path)).use { doc ->
                                                    com.tom_roush.pdfbox.text.PDFTextStripper().apply {
                                                        startPage = sp.srcPage + 1
                                                        endPage = sp.srcPage + 1
                                                    }.getText(doc)
                                                }
                                            }.getOrDefault("")
                                        }
                                        break
                                    }
                                    off += specs.size
                                }
                                found
                            }
                            ttsLabel = "PDF • Pág. ${safeIdx + 1}/$totalPdfPgs"
                            ttsLastText = extracted
                            if (extracted.isBlank()) {
                                android.widget.Toast.makeText(ctx, "Página ${safeIdx + 1} sem texto selecionável.", android.widget.Toast.LENGTH_SHORT).show()
                                ttsController.stop()
                            } else {
                                ttsController.speak(extracted, ttsRate)
                            }
                        }
                    }
                    fun launchNoteParagraphTts(paraIdx: Int) {
                        val fullPlain = rich.annotatedString.text.ifBlank { htmlToPlain(rich.toHtml()) }
                        val paras = splitNoteParagraphs(fullPlain)
                        if (paras.isEmpty()) return
                        val safeIdx = paraIdx.coerceIn(0, paras.lastIndex)
                        ttsReadingParagraphIdx = safeIdx
                        val slice = paras.drop(safeIdx).joinToString(". ")
                        ttsLabel = "Trecho ${safeIdx + 1}/${paras.size}"
                        ttsLastText = slice
                        ttsController.speak(slice, ttsRate)
                    }

                    // Avanço automático para a próxima página do PDF quando termina a leitura da página atual
                    LaunchedEffect(ttsAutoAdvanceTick) {
                        if (ttsAutoAdvanceTick > 0 && ttsVisible && hasPdf) {
                            val nextIdx = ttsReadingPageIdx + 1
                            if (nextIdx < totalPdfPgs) {
                                launchPdfPageTts(nextIdx, scrollToPage = true)
                            }
                        }
                    }

                    val noteParasCount = remember(rich.annotatedString.text) {
                        if (hasPdf) 0 else splitNoteParagraphs(rich.annotatedString.text.ifBlank { htmlToPlain(rich.toHtml()) }).size
                    }
                    val visibleMismatchPrompt = if (hasPdf && currentVisiblePdfPage != ttsReadingPageIdx) {
                        "Ler a partir da Pág. ${currentVisiblePdfPage + 1}"
                    } else null

                    // Rolagem automática suave (Teleprompter) enquanto a leitura em voz alta está tocando
                    LaunchedEffect(ttsVisible, ttsSpeaking, ttsAutoScrollEnabled, ttsAutoScrollSpeed, pdfScrollHorizontal, twoPageSpread) {
                        if (ttsVisible && ttsSpeaking && ttsAutoScrollEnabled && !(hasPdf && (pdfScrollHorizontal || twoPageSpread))) {
                            val frameMs = 24L
                            while (ttsVisible && ttsSpeaking && ttsAutoScrollEnabled) {
                                if (listState.isScrollInProgress) {
                                    // Respeita o toque manual do usuário sem brigar com o dedo
                                    kotlinx.coroutines.delay(900L)
                                } else {
                                    val delta = computeAutoScrollDeltaPx(ttsAutoScrollSpeed, frameMs, density.density)
                                    runCatching { listState.scrollBy(delta) }
                                    kotlinx.coroutines.delay(frameMs)
                                }
                            }
                        }
                    }

                    TtsFloatingBar(
                        label = ttsLabel,
                        isSpeaking = ttsSpeaking,
                        rate = ttsRate,
                        canPrev = if (hasPdf) ttsReadingPageIdx > 0 else ttsReadingParagraphIdx > 0,
                        canNext = if (hasPdf) ttsReadingPageIdx < totalPdfPgs - 1 else ttsReadingParagraphIdx < (noteParasCount - 1),
                        visiblePagePrompt = visibleMismatchPrompt,
                        autoScrollEnabled = ttsAutoScrollEnabled,
                        autoScrollSpeed = ttsAutoScrollSpeed,
                        onToggleAutoScroll = { ttsAutoScrollEnabled = !ttsAutoScrollEnabled },
                        onAutoScrollSpeedChange = { ttsAutoScrollSpeed = it },
                        onPrev = {
                            if (hasPdf) launchPdfPageTts(ttsReadingPageIdx - 1, scrollToPage = true)
                            else launchNoteParagraphTts(ttsReadingParagraphIdx - 1)
                        },
                        onNext = {
                            if (hasPdf) launchPdfPageTts(ttsReadingPageIdx + 1, scrollToPage = true)
                            else launchNoteParagraphTts(ttsReadingParagraphIdx + 1)
                        },
                        onJumpToVisiblePage = {
                            if (hasPdf) launchPdfPageTts(currentVisiblePdfPage, scrollToPage = false)
                        },
                        onPickStartPage = if (hasPdf) { { ttsPickPageDialog = true } } else null,
                        onTogglePlay = {
                            if (ttsSpeaking) {
                                ttsController.stop()
                            } else if (hasPdf) {
                                // Se o usuário mudou de página enquanto estava parado, já lê a página atual na tela!
                                launchPdfPageTts(currentVisiblePdfPage, scrollToPage = false)
                            } else {
                                val fullPlain = rich.annotatedString.text.ifBlank { htmlToPlain(rich.toHtml()) }
                                val cursorPos = runCatching { rich.selection.start }.getOrDefault(0)
                                val (pIdx, slice) = extractTextFromCursorParagraph(fullPlain, cursorPos)
                                ttsReadingParagraphIdx = pIdx
                                ttsLastText = slice
                                if (slice.isNotBlank()) ttsController.speak(slice, ttsRate)
                            }
                        },
                        onCycleRate = {
                            val rates = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                            val nextIdx = (rates.indexOfFirst { kotlin.math.abs(it - ttsRate) < 0.05f } + 1) % rates.size
                            ttsRate = rates[nextIdx]
                            ttsController.setRate(ttsRate, if (ttsSpeaking) ttsLastText else null)
                        },
                        onClose = {
                            ttsController.stop()
                            ttsVisible = false
                        },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                    )
                    if (ttsPickPageDialog && hasPdf) {
                        var pageInput by remember(ttsPickPageDialog) { mutableStateOf("${currentVisiblePdfPage + 1}") }
                        AlertDialog(
                            onDismissRequest = { ttsPickPageDialog = false },
                            title = { Text("Começar leitura em qual página?") },
                            text = {
                                OutlinedTextField(
                                    value = pageInput,
                                    onValueChange = { pageInput = it.filter(Char::isDigit).take(4) },
                                    label = { Text("Página (1 a $totalPdfPgs)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            },
                            confirmButton = {
                                Button(onClick = {
                                    val chosen = ((pageInput.toIntOrNull() ?: 1) - 1).coerceIn(0, (totalPdfPgs - 1).coerceAtLeast(0))
                                    ttsPickPageDialog = false
                                    launchPdfPageTts(chosen, scrollToPage = true)
                                }) { Text("Ler daqui") }
                            },
                            dismissButton = {
                                TextButton(onClick = { ttsPickPageDialog = false }) { Text("Cancelar") }
                            }
                        )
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
                if (splitSecondNote != null && !presentationMode && !splitVerticalStack && !splitSwapped) {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures { change, dragAmount ->
                                    change.consume()
                                    val totalW = boxSize.width.coerceAtLeast(360).toFloat() * 1.6f
                                    splitRatio = (splitRatio + dragAmount / totalW).coerceIn(0.28f, 0.72f)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                        )
                    }
                    SplitSecondNotePane(
                        note = splitSecondNote!!,
                        colorFilter = pdfReadingColorFilter(pdfColorFilterMode),
                        onSwapSides = { splitSwapped = !splitSwapped },
                        onOpenFull = {
                            val targetId = splitSecondNoteId
                            splitSecondNoteId = null
                            if (targetId != null) onOpenNote(targetId)
                        },
                        onClose = { splitSecondNoteId = null },
                        modifier = Modifier.weight((1f - splitRatio).coerceIn(0.28f, 0.72f)).fillMaxHeight()
                    )
                }
                }
                if (splitSecondNote != null && !presentationMode && splitVerticalStack && !splitSwapped) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
                            .pointerInput(Unit) {
                                detectVerticalDragGestures { change, dragAmount ->
                                    change.consume()
                                    val totalH = boxSize.height.coerceAtLeast(400).toFloat() * 1.6f
                                    splitRatio = (splitRatio + dragAmount / totalH).coerceIn(0.28f, 0.72f)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .width(36.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                        )
                    }
                    SplitSecondNotePane(
                        note = splitSecondNote!!,
                        colorFilter = pdfReadingColorFilter(pdfColorFilterMode),
                        onSwapSides = { splitSwapped = !splitSwapped },
                        onOpenFull = {
                            val targetId = splitSecondNoteId
                            splitSecondNoteId = null
                            if (targetId != null) onOpenNote(targetId)
                        },
                        onClose = { splitSecondNoteId = null },
                        modifier = Modifier.weight((1f - splitRatio).coerceIn(0.28f, 0.72f)).fillMaxWidth()
                    )
                }
            }
        }
    }
    ocrDialogText?.let { initialOcr ->
        var editableOcr by remember(initialOcr) { mutableStateOf(initialOcr) }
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
                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("OCR", editableOcr))
                        android.widget.Toast.makeText(ctx, "Texto copiado!", android.widget.Toast.LENGTH_SHORT).show()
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
            ambientSound = ambientSoundType,
            ambientVolume = ambientVolume,
            onAmbientChange = { nextType, nextVol ->
                ambientSoundType = nextType
                ambientVolume = nextVol
                if (nextType == AmbientSoundType.OFF) ambientEngine.stop()
                else ambientEngine.start(nextType, nextVol)
            },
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
    if (elementsLibraryDialog) {
        SavedElementsDialog(
            context = ctx,
            onInsert = { el ->
                pushBatchStrokeUndo()
                val targetY = currentVisiblePdfPage.coerceAtLeast(0) * 1400f + 180f
                val placed = materializeElementStrokes(el.strokes, 90f, targetY)
                strokes.addAll(placed)
                android.widget.Toast.makeText(ctx, "Elemento \"${el.name}\" inserido!", android.widget.Toast.LENGTH_SHORT).show()
            },
            onDismiss = { elementsLibraryDialog = false }
        )
    }
    if (backlinksDialog) {
        val currentBacklinks = remember(n.id, n.title, allNotes) {
            findBacklinksForNote(n.id, n.title, allNotes)
        }
        BacklinksDialog(
            backlinks = currentBacklinks,
            onOpenNote = { targetId -> onOpenNote(targetId) },
            onDismiss = { backlinksDialog = false }
        )
    }
    if (studyProgressDialog) {
        StudyProgressDialog(
            context = ctx,
            onDismiss = { studyProgressDialog = false }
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
                runCatching {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, n.title + "\n\n" + htmlToPlain(rich.toHtml())), "Compartilhar"))
                }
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

internal fun resolveNotePageBg(colorCode: Int, defaultSurface: Color): Color = when {
    colorCode == 0 -> defaultSurface
    colorCode == 1 -> Color(0xFFFFFFFF)
    colorCode == 2 -> Color(0xFFFDF6E3)
    colorCode == 3 -> Color(0xFFF1F5F9)
    colorCode == 4 -> Color(0xFF1A1D24)
    (colorCode ushr 24) != 0 -> Color(colorCode)
    else -> defaultSurface
}

internal fun findLineStartOffset(text: String, targetLine: Int): Int {
    if (targetLine <= 0 || text.isEmpty()) return 0
    var line = 0
    for (i in text.indices) {
        if (text[i] == '\n') {
            line++
            if (line == targetLine) return (i + 1).coerceAtMost(text.length)
        }
    }
    return text.length
}
