package com.daniellucas.dlnotes.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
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

data class FlashcardItem(val pageIndex: Int, val prompt: String, val answer: String)

@Composable
fun FlashcardsReviewDialog(
    cards: List<FlashcardItem>,
    onJumpToPage: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var idx by remember { mutableIntStateOf(0) }
    var revealed by remember { mutableStateOf(false) }
    val cur = cards.getOrNull(idx)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (cards.isEmpty()) "Revisão Ativa" else "Flashcard ${idx + 1} de ${cards.size}",
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            if (cur == null) {
                Text("Adicione caixas de texto ou fitas de estudo nas páginas para revisar aqui como flashcards.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Página ${cur.pageIndex + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(cur.prompt, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            if (revealed) {
                                HorizontalDivider()
                                Text(cur.answer, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        OutlinedButton(onClick = { revealed = !revealed }) {
                            Text(if (revealed) "Ocultar resposta" else "Revelar resposta")
                        }
                        TextButton(onClick = { onJumpToPage(cur.pageIndex) }) {
                            Text("Ver página")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (cur != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (idx > 0) {
                        TextButton(onClick = { idx--; revealed = false }) { Text("Anterior") }
                    }
                    Button(onClick = {
                        if (idx < cards.lastIndex) {
                            idx++
                            revealed = false
                        } else {
                            onDismiss()
                        }
                    }) {
                        Text(if (idx < cards.lastIndex) "Próximo" else "Concluir")
                    }
                }
            } else {
                Button(onClick = onDismiss) { Text("Fechar") }
            }
        },
        dismissButton = { if (cur != null) TextButton(onClick = onDismiss) { Text("Sair") } }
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

