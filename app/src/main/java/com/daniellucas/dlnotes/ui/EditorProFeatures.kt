package com.daniellucas.dlnotes.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.daniellucas.dlnotes.data.Note
import kotlin.math.roundToInt

/**
 * Agrupa estados de UI/diálogos/ferramentas Pro do Editor em um único holder @Stable,
 * evitando excesso de parâmetros capturados nas lambdas Compose (previne VerifyError no R8/ART).
 */
@Stable
class EditorProUiState {
    var zoomBoxEnabled by mutableStateOf(false)
    var zoomBoxAutoAdvance by mutableStateOf(true)
    var activeLayerId by mutableIntStateOf(0)
    var hiddenLayers by mutableStateOf<Set<Int>>(emptySet())
    var layersDialog by mutableStateOf(false)
    var eyedropperMode by mutableStateOf(false)
    var addTabDialog by mutableStateOf(false)
    var pdfTextSelection by mutableStateOf<PdfTextSelection?>(null)
    var pdfSelectionMoreMenu by mutableStateOf(false)
    var pdfEmptyAreaMenu by mutableStateOf<Triple<Int, Offset, Offset>?>(null)
    var pdfSelectionPageSizes by mutableStateOf<Map<Int, IntSize>>(emptyMap())
    var stabilizerEnabled by mutableStateOf(false)
    var flashcardsDialog by mutableStateOf(false)
    var saveAsTemplateDialog by mutableStateOf(false)
    var versionHistoryDialog by mutableStateOf(false)
    var pdfRegionCropDialog by mutableStateOf(false)
    var reviewReminderDialog by mutableStateOf(false)
    var textOutlineDialog by mutableStateOf(false)
    var pageBgColorDialog by mutableStateOf(false)
    var insertPdfVirtualPageDialog by mutableStateOf(false)
    var elementsLibraryDialog by mutableStateOf(false)
    var backlinksDialog by mutableStateOf(false)
    var studyProgressDialog by mutableStateOf(false)
    var coverDialog by mutableStateOf(false)
    var shareDialog by mutableStateOf(false)
    var stickerDialog by mutableStateOf(false)
    var internalLinkDialog by mutableStateOf(false)
    var mindMapDialog by mutableStateOf(false)
    var jumpToPageDialog by mutableStateOf(false)
    var pdfExportRangeDialog by mutableStateOf(false)
    var toolbarMinimized by mutableStateOf(false)
    var exportMenu by mutableStateOf(false)
    var insertMenu by mutableStateOf(false)
    var moreMenu by mutableStateOf(false)
    var fullScreenMode by mutableStateOf(false)
}

/** Aba de documento aberto no editor para troca rápida estilo navegador (C5 / S12). */
data class OpenDocTab(
    val id: String,
    val title: String,
    val isPdf: Boolean,
)

object OpenDocumentTabsStore {
    private const val MAX_TABS = 6
    val tabs = mutableStateListOf<OpenDocTab>()

    fun registerOpen(id: String, title: String, isPdf: Boolean) {
        if (id.isBlank()) return
        val cleanTitle = title.ifBlank { if (isPdf) "PDF sem título" else "Nota sem título" }
        val idx = tabs.indexOfFirst { it.id == id }
        if (idx >= 0) {
            if (tabs[idx].title != cleanTitle || tabs[idx].isPdf != isPdf) {
                tabs[idx] = OpenDocTab(id, cleanTitle, isPdf)
            }
        } else {
            if (tabs.size >= MAX_TABS) tabs.removeAt(0)
            tabs.add(OpenDocTab(id, cleanTitle, isPdf))
        }
    }

    fun closeTab(id: String): String? {
        val idx = tabs.indexOfFirst { it.id == id }
        if (idx < 0) return tabs.lastOrNull()?.id
        tabs.removeAt(idx)
        return tabs.getOrNull((idx - 1).coerceAtLeast(0))?.id
    }
}

@Composable
fun OpenDocumentTabStrip(
    activeNoteId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onAddTabClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openTabs = OpenDocumentTabsStore.tabs
    if (openTabs.size < 2) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            openTabs.forEach { tab ->
                val selected = tab.id == activeNoteId
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (selected) 1.dp else 0.6.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { if (!selected) onSelectTab(tab.id) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(start = 8.dp, end = 4.dp)
                    ) {
                        Icon(
                            if (tab.isPdf) Icons.Default.PictureAsPdf else Icons.Default.Description,
                            null,
                            Modifier.size(13.dp),
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            tab.title,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 128.dp)
                        )
                        Box(
                            Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .clickable { onCloseTab(tab.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Close,
                                "Fechar aba",
                                Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            HoverTip("Abrir outro documento em aba") {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .clickable { onAddTabClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, "Nova aba", Modifier.size(15.dp))
                }
            }
        }
    }
}

/** Definição das 3 camadas de tinta por página (C4 — ideal para ocultar/mostrar respostas de questões). */
data class InkLayerMeta(val id: Int, val name: String, val subtitle: String)

val DefaultInkLayers = listOf(
    InkLayerMeta(0, "Principal", "Grifos e anotações fixas"),
    InkLayerMeta(1, "Respostas / Revisão", "Oculte para refazer questões"),
    InkLayerMeta(2, "Extra", "Rascunhos e camada livre"),
)

@Composable
fun InkLayersDialog(
    activeLayerId: Int,
    hiddenLayers: Set<Int>,
    strokeCountsByLayer: Map<Int, Int>,
    onSelectActiveLayer: (Int) -> Unit,
    onToggleLayerVisibility: (Int) -> Unit,
    onClearLayer: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Camadas de Anotação", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Separe seus grifos fixos das resoluções de exercícios para ocultar ou exibir com 1 toque.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DefaultInkLayers.forEach { layer ->
                    val isActive = layer.id == activeLayerId
                    val isHidden = layer.id in hiddenLayers
                    val count = strokeCountsByLayer[layer.id] ?: 0
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            if (isActive) 1.5.dp else 0.8.dp,
                            if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectActiveLayer(layer.id) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = isActive,
                                onClick = { onSelectActiveLayer(layer.id) },
                                modifier = Modifier.size(22.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${layer.name} ($count)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    layer.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onToggleLayerVisibility(layer.id) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    if (isHidden) "Mostrar camada" else "Ocultar camada",
                                    Modifier.size(18.dp),
                                    tint = if (isHidden) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            if (count > 0) {
                                IconButton(
                                    onClick = { onClearLayer(layer.id) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        "Limpar camada",
                                        Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Concluir") } }
    )
}

/** Captura a cor RGB exata de um pixel da janela atual via PixelCopy (Conta-gotas S6). */
fun capturePixelColorFromWindow(
    activity: Activity?,
    screenX: Int,
    screenY: Int,
    onCaptured: (Int?) -> Unit,
) {
    val win = activity?.window
    if (win == null) {
        onCaptured(null)
        return
    }
    val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    val safeX = screenX.coerceAtLeast(0)
    val safeY = screenY.coerceAtLeast(0)
    val rect = AndroidRect(safeX, safeY, safeX + 1, safeY + 1)
    runCatching {
        PixelCopy.request(
            win,
            rect,
            bmp,
            { result ->
                val color = if (result == PixelCopy.SUCCESS) bmp.getPixel(0, 0) else null
                bmp.recycle()
                onCaptured(color)
            },
            Handler(Looper.getMainLooper())
        )
    }.onFailure {
        bmp.recycle()
        onCaptured(null)
    }
}

@Composable
fun ZoomBoxControlOverlay(
    zoom: Float,
    autoAdvance: Boolean,
    onToggleAutoAdvance: () -> Unit,
    onPanLeft: () -> Unit,
    onPanRight: () -> Unit,
    onNewLine: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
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
                    selected = autoAdvance,
                    onClick = onToggleAutoAdvance,
                    label = { Text("Auto-avanço", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.height(28.dp)
                )
                IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, "Fechar Zoom Box", Modifier.size(16.dp))
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalIconButton(onClick = onPanLeft, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ChevronLeft, "Voltar esquerda", Modifier.size(18.dp))
                }
                FilledTonalIconButton(onClick = onPanRight, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ChevronRight, "Avançar direita", Modifier.size(18.dp))
                }
                FilledTonalButton(
                    onClick = onNewLine,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardReturn, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Nova linha", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = onZoomOut,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) { Text("−", style = MaterialTheme.typography.labelMedium) }
                OutlinedButton(
                    onClick = onZoomIn,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) { Text("+", style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

@Composable
fun EyedropperCaptureOverlay(
    activity: Activity?,
    onColorCaptured: (Int?) -> Unit,
    onCancel: () -> Unit,
) {
    var overlayRootPos by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayRootPos = it.positionInRoot() }
            .pointerInput(Unit) {
                detectTapGestures { localPos ->
                    val screenX = (overlayRootPos.x + localPos.x).roundToInt()
                    val screenY = (overlayRootPos.y + localPos.y).roundToInt()
                    capturePixelColorFromWindow(activity, screenX, screenY, onColorCaptured)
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
                IconButton(onClick = onCancel, modifier = Modifier.size(22.dp)) {
                    Icon(Icons.Default.Close, "Cancelar", Modifier.size(15.dp))
                }
            }
        }
    }
}

@Composable
fun AddDocumentTabDialog(
    currentNoteId: String,
    allNotes: List<Note>,
    onSelectNote: (Note, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val candidates = remember(allNotes, currentNoteId) {
        allNotes.filter { it.id != currentNoteId && it.deletedAt == null && it.docType == "NOTE" }.take(30)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Abrir documento em aba") },
        text = {
            if (candidates.isEmpty()) {
                Text("Nenhuma outra nota ou PDF disponível.")
            } else {
                LazyColumn(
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
                                .clickable { onSelectNote(cand, isCandPdf) }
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
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )
}
