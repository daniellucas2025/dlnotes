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


@Composable
internal fun ManageAttachmentsDialog(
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
                            is NoteAttachment.TableItem -> Icons.Default.TableChart to "Tabela (${a.rows.size} linhas)"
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

internal val TextColors = listOf(Color.Unspecified, Color(0xFF111827), Color(0xFF1D4ED8), Color(0xFFDC2626), Color(0xFF15803D), Color(0xFF7E22CE))
internal val HighlightColors = listOf(Color.Unspecified, Color(0x80FFEB3B), Color(0x80A7F3D0), Color(0x80BFDBFE), Color(0x80FBCFE8))

/** Barra de formatação completa para texto digitado (encaixável em baixo/topo/lados ao segurar e arrastar). */
@Composable
internal fun FormatToolbar(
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
    onDictateVoice: () -> Unit = {},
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
            "symbols" -> Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    "§", "º", "ª", "Art. ", "Inc. ", "→", "⇒", "•", "✓", "✗", "★", "⚠️",
                    "±", "≠", "≤", "≥", "×", "÷", "√", "π", "Δ", "∞", "²", "³", "%"
                ).forEach { sym ->
                    FilledTonalButton(
                        onClick = { rich.addTextAfterSelection(sym) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) { Text(sym, style = MaterialTheme.typography.labelLarge) }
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
        IconButton(
            onClick = { rich.addTextAfterSelection("☐ ") },
            modifier = Modifier.size(32.dp)
        ) { Icon(Icons.Default.CheckBox, "Inserir item de checklist", Modifier.size(18.dp)) }
        IconButton(
            onClick = { rich.addTextAfterSelection("    ") },
            modifier = Modifier.size(32.dp)
        ) { Icon(Icons.AutoMirrored.Filled.FormatIndentIncrease, "Aumentar recuo", Modifier.size(18.dp)) }
        ToggleIcon(Icons.Default.Functions, "Símbolos jurídicos e matemáticos (§, ±, √)", palette == "symbols") {
            palette = if (palette == "symbols") null else "symbols"
        }
        IconButton(onClick = onDictateVoice, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Mic, "Ditado por voz (Fala → Texto)", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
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
internal fun ColorRow(colors: List<Color>, selected: Color, onPick: (Int) -> Unit) {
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
internal fun ToggleIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, on: Boolean, onClick: () -> Unit) {
    IconToggleButton(checked = on, onCheckedChange = { onClick() }) { Icon(icon, desc) }
}

/** Fundo de papel adaptável ao Modo Claro e Escuro + suporte a modelo customizado por Imagem (PNG/JPG), PDF ou Planners nativos em PDF. */
@Composable

internal fun ShareNoteDialog(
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
internal fun StickyTextBoxCard(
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
internal fun TextBoxEditDialog(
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
