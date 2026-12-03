package com.daniellucas.dlnotes.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Style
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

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
    onExportAll: () -> Unit,
    onExportRange: (IntRange) -> Unit,
    onDismiss: () -> Unit,
) {
    var fromInput by remember { mutableStateOf(currentPage.toString()) }
    var toInput by remember { mutableStateOf(currentPage.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar como PDF", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = onExportAll, modifier = Modifier.fillMaxWidth()) {
                    Text("Documento completo ($totalPages pág.)")
                }
                FilledTonalButton(
                    onClick = { onExportRange((currentPage - 1)..(currentPage - 1)) },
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
                onExportRange((a - 1)..(b - 1))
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
) {
    var queue by remember(cards) { mutableStateOf(cards) }
    var revealed by remember(cards) { mutableStateOf(false) }
    var masteredCount by remember(cards) { mutableIntStateOf(0) }
    var requeuedIds by remember(cards) { mutableStateOf(emptySet<Int>()) }
    var firstTryMastered by remember(cards) { mutableIntStateOf(0) }
    val totalInitial = cards.size.coerceAtLeast(1)
    val cur = queue.firstOrNull()

    fun restart(shuffled: Boolean = false) {
        queue = if (shuffled) cards.shuffled() else cards
        revealed = false
        masteredCount = 0
        requeuedIds = emptySet()
        firstTryMastered = 0
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Style, null, tint = MaterialTheme.colorScheme.primary)
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                if (cards.size > 1 && cur != null) {
                    IconButton(onClick = { queue = queue.shuffled(); revealed = false }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Shuffle, "Embaralhar cartões", Modifier.size(18.dp))
                    }
                }
            }
        },
        text = {
            if (cards.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Nenhum cartão encontrado ainda.",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Adicione caixas de texto, fitas de estudo, tabelas, marcadores nomeados, grifos ou tópicos no Mapa Mental para revisar aqui como Flashcards.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (cur == null) {
                val pct = ((firstTryMastered * 100f) / totalInitial).toInt().coerceIn(0, 100)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text("Revisão concluída!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Você dominou todos os ${cards.size} cartões desta sessão.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${cards.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("Cartões", style = MaterialTheme.typography.labelSmall)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$pct%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text("De 1ª tentativa", style = MaterialTheme.typography.labelSmall)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${requeuedIds.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("Reforçados", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    OutlinedButton(onClick = { restart(shuffled = true) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Revisar novamente (embaralhado)")
                    }
                }
            } else {
                val progress = (masteredCount.toFloat() / totalInitial.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Dominados: $masteredCount / ${cards.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Restam ${queue.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                    }

                    ElevatedCard(
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 320.dp)
                            .animateContentSize()
                            .clickable { revealed = !revealed }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        cur.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                    )
                                }
                                if (cur.pageIndex >= 0) {
                                    Text(
                                        "Página ${cur.pageIndex + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Text(
                                cur.prompt,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )

                            if (revealed) {
                                HorizontalDivider()
                                Text(
                                    "Resposta",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(cur.answer, style = MaterialTheme.typography.bodyMedium)
                            } else {
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Visibility,
                                        null,
                                        Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Toque no cartão para revelar a resposta",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (revealed) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cardHash = cur.hashCode()
                                    requeuedIds = requeuedIds + cardHash
                                    queue = queue.drop(1) + cur
                                    revealed = false
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Rever")
                            }
                            Button(
                                onClick = {
                                    val cardHash = cur.hashCode()
                                    if (cardHash !in requeuedIds) firstTryMastered++
                                    masteredCount++
                                    queue = queue.drop(1)
                                    revealed = false
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Check, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Lembrei")
                            }
                        }
                    } else {
                        Button(
                            onClick = { revealed = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Visibility, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Revelar resposta")
                        }
                    }

                    if (cur.pageIndex >= 0) {
                        TextButton(
                            onClick = { onJumpToPage(cur.pageIndex) },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Ir para página ${cur.pageIndex + 1}")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (cur == null) {
                Button(onClick = onDismiss) { Text("Concluir") }
            }
        },
        dismissButton = {
            if (cur != null) {
                TextButton(onClick = onDismiss) { Text("Sair") }
            }
        }
    )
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

