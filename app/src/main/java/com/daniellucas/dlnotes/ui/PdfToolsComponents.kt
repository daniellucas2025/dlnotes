package com.daniellucas.dlnotes.ui

import android.speech.tts.TextToSpeech
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoverTip(
    label: String,
    content: @Composable () -> Unit,
) {
    if (label.isBlank()) {
        content()
        return
    }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TipIconButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = modifier, content = content)
    }
}

private data class OrganizerPageEntry(
    val uid: String = UUID.randomUUID().toString(),
    val spec: PdfPageSpec,
)

@Composable
fun PageOrganizerDialog(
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
            val count = withContext(Dispatchers.IO) { getPdfPageCount(pdf.path) }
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
                                            bmp = withContext(Dispatchers.IO) {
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
                                        pages.add(i + 1, entry.copy(uid = UUID.randomUUID().toString()))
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
fun JumpToPageDialog(
    currentPage: Int,
    totalPages: Int,
    onJump: (Int) -> Unit,
    onOpenSidebar: () -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf(currentPage.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ir para página", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Digite um número entre 1 e $totalPages:", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = input,
                    onValueChange = { v -> input = v.filter { it.isDigit() }.take(5) },
                    label = { Text("Página") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val p = input.toIntOrNull()?.coerceIn(1, totalPages) ?: currentPage
                onJump(p - 1)
            }) { Text("Ir") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onOpenSidebar) { Text("Miniaturas") }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
}

@Composable
fun PdfExportRangeDialog(
    currentPage: Int,
    totalPages: Int,
    onExportAll: (includeAnnotations: Boolean) -> Unit,
    onExportRange: (IntRange, includeAnnotations: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var fromInput by remember { mutableStateOf(currentPage.toString()) }
    var toInput by remember { mutableStateOf(currentPage.toString()) }
    var includeAnnotations by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar / Compartilhar PDF", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Anotações e grifos:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = includeAnnotations,
                        onClick = { includeAnnotations = true },
                        label = { Text("Com anotações") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !includeAnnotations,
                        onClick = { includeAnnotations = false },
                        label = { Text("Sem anotações") },
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider()
                FilledTonalButton(onClick = { onExportAll(includeAnnotations) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Documento completo ($totalPages pág.)")
                }
                FilledTonalButton(
                    onClick = { onExportRange((currentPage - 1)..(currentPage - 1), includeAnnotations) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Somente página atual (Pág. $currentPage)")
                }
                HorizontalDivider()
                Text("Ou escolha um intervalo (1 a $totalPages):", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fromInput,
                        onValueChange = { v -> fromInput = v.filter { it.isDigit() }.take(5) },
                        label = { Text("De") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = toInput,
                        onValueChange = { v -> toInput = v.filter { it.isDigit() }.take(5) },
                        label = { Text("Até") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val a = (fromInput.toIntOrNull() ?: currentPage).coerceIn(1, totalPages)
                val b = (toInput.toIntOrNull() ?: a).coerceIn(a, totalPages)
                onExportRange((a - 1)..(b - 1), includeAnnotations)
            }) { Text("Exportar intervalo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

data class FlashcardItem(
    val pageIndex: Int,
    val prompt: String,
    val answer: String,
    val category: String = "Nota",
    val cardId: String = "",
    val sourceNoteId: String? = null,
    val sourceLabel: String = "",
)

fun buildMindMapFlashcards(root: com.daniellucas.dlnotes.mindmap.MindMapNode): List<FlashcardItem> {
    val result = mutableListOf<FlashcardItem>()
    fun walk(node: com.daniellucas.dlnotes.mindmap.MindMapNode, path: List<String>) {
        val label = node.text.trim().ifBlank { "Tópico" }
        val childTexts = node.children.map { it.text.trim() }.filter { it.isNotBlank() }
        val noteBody = node.noteBody.trim()
        if (childTexts.isNotEmpty() || noteBody.isNotBlank()) {
            val contextPrefix = if (path.isNotEmpty()) "${path.joinToString(" › ")}\n" else ""
            val answerText = buildString {
                if (childTexts.isNotEmpty()) {
                    append(childTexts.joinToString("\n") { "• $it" })
                }
                if (noteBody.isNotBlank()) {
                    if (isNotEmpty()) append("\n\n")
                    append(noteBody)
                }
            }
            result.add(
                FlashcardItem(
                    pageIndex = -1,
                    prompt = "$contextPrefix$label",
                    answer = answerText,
                    category = "Mapa Mental",
                )
            )
        }
        node.children.forEach { child -> walk(child, path + label) }
    }
    walk(root, emptyList())
    return result
}

@Composable
fun FlashcardsReviewDialog(
    cards: List<FlashcardItem>,
    onJumpToPage: (Int) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Revisão Ativa (Flashcards)",
    onRateCard: (FlashcardItem, Int) -> Unit = { _, _ -> },
    onOpenSource: ((String, Int) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current

    var customCards by remember(cards) { mutableStateOf<List<FlashcardItem>>(emptyList()) }
    val allCards = remember(cards, customCards) { cards + customCards }
    val categories = remember(allCards) {
        val cats = allCards.map { it.category }.distinct()
        if (cats.size > 1) listOf("Todos") + cats else emptyList()
    }
    var selectedCategory by remember(cards) { mutableStateOf("Todos") }
    val activeDeck = remember(allCards, selectedCategory) {
        if (selectedCategory == "Todos") allCards else allCards.filter { it.category == selectedCategory }
    }

    var queue by remember(activeDeck) { mutableStateOf(activeDeck) }
    var revealed by remember(activeDeck) { mutableStateOf(false) }
    var invertSides by remember { mutableStateOf(false) }
    var masteredCount by remember(activeDeck) { mutableIntStateOf(0) }
    var easyCount by remember(activeDeck) { mutableIntStateOf(0) }
    var requeuedCards by remember(activeDeck) { mutableStateOf<List<FlashcardItem>>(emptyList()) }
    var firstTryMastered by remember(activeDeck) { mutableIntStateOf(0) }
    var totalRatings by remember(activeDeck) { mutableIntStateOf(0) }
    var sessionRecorded by remember(activeDeck) { mutableStateOf(false) }
    var showAddCardComposer by remember { mutableStateOf(false) }
    var newFront by remember { mutableStateOf("") }
    var newBack by remember { mutableStateOf("") }

    // TTS integrado para ouvir pergunta ou resposta em voz alta
    var ttsReady by remember { mutableStateOf(false) }
    var ttsSpeaking by remember { mutableStateOf(false) }
    val tts = remember(ctx) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                runCatching { engine?.language = Locale("pt", "BR") }
                ttsReady = true
            }
        }
        engine
    }
    DisposableEffect(tts) {
        onDispose {
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    val totalInitial = activeDeck.size.coerceAtLeast(1)
    val cur = queue.firstOrNull()

    // Registra a sessão no painel de Progresso de Estudo ao concluir
    LaunchedEffect(cur, activeDeck.size) {
        if (cur == null && activeDeck.isNotEmpty() && !sessionRecorded) {
            sessionRecorded = true
            runCatching { StudyStatsStore.recordReviewSession(ctx, activeDeck.size) }
        }
    }

    fun stopSpeech() {
        runCatching { tts.stop() }
        ttsSpeaking = false
    }

    fun speakText(text: String) {
        if (!ttsReady || text.isBlank()) return
        if (ttsSpeaking) {
            stopSpeech()
        } else {
            runCatching {
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dlnotes_fc_${System.currentTimeMillis()}")
                ttsSpeaking = true
            }
        }
    }

    fun restartWith(deck: List<FlashcardItem>, shuffled: Boolean = false) {
        stopSpeech()
        queue = if (shuffled) deck.shuffled() else deck
        revealed = false
        masteredCount = 0
        easyCount = 0
        requeuedCards = emptyList()
        firstTryMastered = 0
        totalRatings = 0
        sessionRecorded = false
    }

    fun rateCard(level: Int) {
        // level: 0 = Errei (volta em 2), 1 = Difícil (volta em 4), 2 = Bom (domina), 3 = Fácil (domina + destaque)
        val current = cur ?: return
        stopSpeech()
        onRateCard(current, level)
        totalRatings++
        val rest = queue.drop(1)
        when (level) {
            0 -> {
                if (current !in requeuedCards) requeuedCards = requeuedCards + current
                val insertAt = minOf(2, rest.size)
                queue = rest.toMutableList().apply { add(insertAt, current) }
            }
            1 -> {
                if (current !in requeuedCards) requeuedCards = requeuedCards + current
                val insertAt = minOf(4, rest.size)
                queue = rest.toMutableList().apply { add(insertAt, current) }
            }
            2 -> {
                if (current !in requeuedCards) firstTryMastered++
                masteredCount++
                queue = rest
            }
            else -> {
                if (current !in requeuedCards) firstTryMastered++
                masteredCount++
                easyCount++
                queue = rest
            }
        }
        revealed = false
    }

    val flipRotation by animateFloatAsState(
        targetValue = if (revealed) 180f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "flashcard_flip",
    )

    Dialog(
        onDismissRequest = {
            stopSpeech()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .heightIn(max = 680.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Cabeçalho + ações rápidas
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.Style, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { showAddCardComposer = !showAddCardComposer },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Default.Add, "Adicionar cartão manual", Modifier.size(20.dp))
                    }
                    if (activeDeck.size > 1 && cur != null) {
                        IconButton(
                            onClick = { stopSpeech(); queue = queue.shuffled(); revealed = false },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Default.Shuffle, "Embaralhar cartões", Modifier.size(19.dp))
                        }
                    }
                    IconButton(
                        onClick = { invertSides = !invertSides; revealed = false; stopSpeech() },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            "Inverter Frente e Verso",
                            Modifier.size(20.dp),
                            tint = if (invertSides) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                        )
                    }
                    IconButton(
                        onClick = { stopSpeech(); onDismiss() },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Default.Close, "Fechar", Modifier.size(20.dp))
                    }
                }

                // Criador rápido de cartão manual
                if (showAddCardComposer) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Novo cartão rápido", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = newFront,
                                onValueChange = { newFront = it },
                                label = { Text("Pergunta / Frente") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = newBack,
                                onValueChange = { newBack = it },
                                label = { Text("Resposta / Verso") },
                                minLines = 2,
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { showAddCardComposer = false }) { Text("Cancelar") }
                                Spacer(Modifier.width(6.dp))
                                Button(
                                    enabled = newFront.isNotBlank() && newBack.isNotBlank(),
                                    onClick = {
                                        val added = FlashcardItem(
                                            pageIndex = -1,
                                            prompt = newFront.trim(),
                                            answer = newBack.trim(),
                                            category = "Personalizado",
                                        )
                                        customCards = customCards + added
                                        queue = queue + added
                                        newFront = ""
                                        newBack = ""
                                        showAddCardComposer = false
                                    },
                                ) { Text("Adicionar") }
                            }
                        }
                    }
                }

                // Filtros por categoria (quando houver mais de 1 categoria)
                if (categories.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        categories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = {
                                    stopSpeech()
                                    selectedCategory = cat
                                },
                                label = { Text(cat, style = MaterialTheme.typography.labelSmall) },
                                shape = CircleShape,
                            )
                        }
                    }
                }

                // Corpo principal
                if (activeDeck.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Default.Style, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Nenhum cartão encontrado ainda.",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Adicione caixas de texto, fitas de estudo, tabelas, marcadores nomeados, grifos ou tópicos no Mapa Mental — ou crie um cartão manual clicando no botão + acima.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(onClick = { showAddCardComposer = true }) {
                            Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Criar primeiro cartão")
                        }
                    }
                } else if (cur == null) {
                    // Tela de conclusão rica
                    val pct = ((firstTryMastered * 100f) / totalInitial).toInt().coerceIn(0, 100)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Default.EmojiEvents,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp),
                        )
                        Text("Revisão concluída!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Você dominou todos os ${activeDeck.size} cartões desta sessão (${totalRatings} respostas registradas).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${activeDeck.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("Cartões", style = MaterialTheme.typography.labelSmall)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("$pct%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Text("De 1ª", style = MaterialTheme.typography.labelSmall)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("$easyCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF059669))
                                    Text("Fáceis", style = MaterialTheme.typography.labelSmall)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${requeuedCards.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                                    Text("Reforçados", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        if (requeuedCards.isNotEmpty()) {
                            Button(
                                onClick = { restartWith(requeuedCards, shuffled = true) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Refazer só os difíceis / errados (${requeuedCards.size})")
                            }
                        }
                        OutlinedButton(
                            onClick = { restartWith(activeDeck, shuffled = true) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Revisar tudo novamente (embaralhado)")
                        }
                        TextButton(onClick = { stopSpeech(); onDismiss() }) {
                            Text("Concluir")
                        }
                    }
                } else {
                    val rawFront = if (invertSides) cur.answer else cur.prompt
                    val rawBack = if (invertSides) cur.prompt else cur.answer
                    val hasCloze = !invertSides && FlashcardDeckStorage.hasCloze(cur.prompt)
                    val frontText = if (hasCloze) FlashcardDeckStorage.renderClozeFront(cur.prompt) else rawFront
                    val backText = if (hasCloze) FlashcardDeckStorage.renderClozeBack(cur.prompt, cur.answer) else rawBack
                    val frontLabel = when {
                        invertSides -> "VERSO → LEMBRAR PERGUNTA"
                        hasCloze -> "COMPLETE A LACUNA"
                        else -> "PERGUNTA"
                    }
                    val backLabel = if (invertSides) "PERGUNTA ORIGINAL" else "RESPOSTA"
                    val progress = (masteredCount.toFloat() / totalInitial.toFloat()).coerceIn(0f, 1f)

                    // Progresso
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Dominados: $masteredCount / ${activeDeck.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                buildString {
                                    append("Restam ${queue.size}")
                                    if (invertSides) append(" • Invertido")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(7.dp),
                            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }

                    // Cartão com animação 3D de virada
                    val showingBackFace = flipRotation > 90f
                    ElevatedCard(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = if (showingBackFace)
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.26f)
                            else
                                MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 210.dp, max = 330.dp)
                            .graphicsLayer {
                                rotationY = flipRotation
                                cameraDistance = 14f * density.density
                            }
                            .clickable {
                                stopSpeech()
                                revealed = !revealed
                            },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    if (showingBackFace) rotationY = 180f
                                }
                                .verticalScroll(rememberScrollState())
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (showingBackFace) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Text(
                                            if (showingBackFace) backLabel else frontLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (showingBackFace) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                    ) {
                                        Text(
                                            cur.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { speakText(if (showingBackFace) backText else frontText) },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        if (ttsSpeaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                        "Ouvir cartão",
                                        Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            if (!showingBackFace) {
                                Text(
                                    frontText,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Visibility,
                                        null,
                                        Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "Toque no cartão para virar e conferir a resposta",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Text(
                                    frontText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                                HorizontalDivider()
                                Text(
                                    backText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }

                    // Controles de avaliação em 4 níveis (SM-2)
                    if (revealed) {
                        Text(
                            "Como foi lembrar deste cartão?",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(
                                onClick = { rateCard(0) },
                                border = BorderStroke(1.2.dp, Color(0xFFDC2626)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626)),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Errei", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Text("Logo", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            OutlinedButton(
                                onClick = { rateCard(1) },
                                border = BorderStroke(1.2.dp, Color(0xFFD97706)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD97706)),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Difícil", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Text("Reforçar", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Button(
                                onClick = { rateCard(2) },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Bom", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Text("Dominei", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Button(
                                onClick = { rateCard(3) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Fácil", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Text("Rápido", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = { stopSpeech(); revealed = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.Visibility, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Virar cartão e ver resposta")
                        }
                    }

                    if (cur.pageIndex >= 0 || (!cur.sourceNoteId.isNullOrBlank() && onOpenSource != null)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!cur.sourceNoteId.isNullOrBlank() && onOpenSource != null) {
                                TextButton(onClick = {
                                    stopSpeech()
                                    onOpenSource(cur.sourceNoteId, cur.pageIndex)
                                }) {
                                    Text(
                                        if (cur.sourceLabel.isNotBlank()) "Ver origem: ${cur.sourceLabel}"
                                        else "Ver origem"
                                    )
                                }
                            } else if (cur.pageIndex >= 0) {
                                TextButton(onClick = { stopSpeech(); onJumpToPage(cur.pageIndex) }) {
                                    Text("Ir para página ${cur.pageIndex + 1}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HandwritingOcrDialog(
    recognizedText: String?,
    scanning: Boolean,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val matchingLines = remember(recognizedText, query) {
        val text = recognizedText.orEmpty()
        if (query.isBlank()) text.lines().filter { it.isNotBlank() }
        else text.lines().filter { it.contains(query, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buscar na escrita à mão (OCR)", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (scanning) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text("Reconhecendo texto manuscrito offline...", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Pesquisar palavra manuscrita") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (matchingLines.isEmpty()) {
                        Text("Nenhum texto manuscrito encontrado.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyVerticalGrid(columns = GridCells.Fixed(1), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(matchingLines) { _, line ->
                                Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.small) {
                                    Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )
}

