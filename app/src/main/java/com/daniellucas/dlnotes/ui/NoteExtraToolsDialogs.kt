package com.daniellucas.dlnotes.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.daniellucas.dlnotes.data.Note
import com.daniellucas.dlnotes.data.NoteVersionSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date

@Composable
fun SaveAsMyTemplateDialog(
    defaultName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(defaultName) { mutableStateOf(defaultName.ifBlank { "Meu Modelo" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Salvar como \"Meu Modelo\"", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Salve o layout, cabeçalho, tabelas e estrutura desta nota para reutilizar em 1 toque em \"Meus Modelos Salvos\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do modelo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.trim().isNotBlank(),
                onClick = { onSave(name.trim()) }
            ) { Text("Salvar modelo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun NoteVersionHistoryDialog(
    snapshots: List<NoteVersionSnapshot>,
    onRestore: (NoteVersionSnapshot) -> Unit,
    onDismiss: () -> Unit,
) {
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.History, null, tint = MaterialTheme.colorScheme.primary)
                Text("Histórico de Versões", fontWeight = FontWeight.SemiBold)
            }
        },
        text = {
            if (snapshots.isEmpty()) {
                Text(
                    "Nenhum ponto de restauração salvo ainda. Conforme você edita e salva esta nota, o DL Notes guarda automaticamente as últimas 15 versões aqui.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Toque em \"Restaurar\" para voltar esta nota a um ponto anterior (a versão atual é salva antes por segurança).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    snapshots.forEachIndexed { idx, snap ->
                        val strokeCount = remember(snap.id) { deserializeStrokes(snap.strokes).size }
                        val attCount = remember(snap.id) { deserializeAttachments(snap.attachments).size }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        fmt.format(Date(snap.savedAt)) + if (idx == 0) " • Mais recente" else "",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        snap.title.ifBlank { "Sem título" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val preview = snap.plain.replace("\n", " ").trim().take(60)
                                    if (preview.isNotBlank()) {
                                        Text(
                                            preview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        "$strokeCount traço(s) • $attCount anexo(s)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { onRestore(snap) }) {
                                    Text("Restaurar")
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

@Composable
fun PdfRegionCropDialog(
    pdfPath: String,
    srcPageIndex: Int,
    rotationDeg: Int,
    currentNoteId: String,
    allNotes: List<Note>,
    onSendToCurrentNote: (String) -> Unit,
    onSendToExistingNote: (String, String) -> Unit,
    onCreateNewNote: (String, String) -> Unit,
    onSendToMindMap: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pageBitmap by remember(pdfPath, srcPageIndex, rotationDeg) { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(true) }
    var cropStart by remember { mutableStateOf(Offset(0.15f, 0.2f)) }
    var cropEnd by remember { mutableStateOf(Offset(0.85f, 0.65f)) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var croppedPath by remember { mutableStateOf<String?>(null) }
    var croppedPreview by remember { mutableStateOf<Bitmap?>(null) }
    var cropTitle by remember { mutableStateOf("Recorte Pág. ${srcPageIndex + 1}") }

    LaunchedEffect(pdfPath, srcPageIndex, rotationDeg) {
        loading = true
        pageBitmap = withContext(Dispatchers.IO) {
            renderPdfPageThumbnail(pdfPath, srcPageIndex, widthPx = 1400, rotationDeg = rotationDeg)
        }
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .widthIn(max = 560.dp)
        ) {
            if (croppedPath == null) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Crop, null, tint = MaterialTheme.colorScheme.primary)
                            Text("Recortar Região do PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, "Fechar")
                        }
                    }
                    Text(
                        "Arraste o dedo sobre a página para marcar exatamente o gráfico, questão ou esquema que deseja recortar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (loading) {
                        Box(Modifier.fillMaxWidth().height(280.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (pageBitmap == null) {
                        Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                            Text("Não foi possível carregar esta página do PDF.")
                        }
                    } else {
                        val bmp = pageBitmap!!
                        val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 2f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .aspectRatio(ratio)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.08f))
                                .onSizeChanged { boxSize = it }
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { pos ->
                                            if (boxSize.width > 0 && boxSize.height > 0) {
                                                val nx = (pos.x / boxSize.width).coerceIn(0f, 1f)
                                                val ny = (pos.y / boxSize.height).coerceIn(0f, 1f)
                                                cropStart = Offset(nx, ny)
                                                cropEnd = Offset((nx + 0.05f).coerceAtMost(1f), (ny + 0.05f).coerceAtMost(1f))
                                            }
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            if (boxSize.width > 0 && boxSize.height > 0) {
                                                val nx = (change.position.x / boxSize.width).coerceIn(0f, 1f)
                                                val ny = (change.position.y / boxSize.height).coerceIn(0f, 1f)
                                                cropEnd = Offset(nx, ny)
                                            }
                                        }
                                    )
                                }
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Página do PDF",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val left = minOf(cropStart.x, cropEnd.x) * size.width
                                val top = minOf(cropStart.y, cropEnd.y) * size.height
                                val right = maxOf(cropStart.x, cropEnd.x) * size.width
                                val bottom = maxOf(cropStart.y, cropEnd.y) * size.height
                                val mask = Color.Black.copy(alpha = 0.42f)
                                drawRect(mask, Offset.Zero, Size(size.width, top))
                                drawRect(mask, Offset(0f, bottom), Size(size.width, size.height - bottom))
                                drawRect(mask, Offset(0f, top), Size(left, bottom - top))
                                drawRect(mask, Offset(right, top), Size(size.width - right, bottom - top))
                                drawRect(
                                    color = Color(0xFF2563EB),
                                    topLeft = Offset(left, top),
                                    size = Size((right - left).coerceAtLeast(1f), (bottom - top).coerceAtLeast(1f)),
                                    style = Stroke(width = 3.dp.toPx())
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss) { Text("Cancelar") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            enabled = pageBitmap != null,
                            onClick = {
                                val bmp = pageBitmap ?: return@Button
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val x1 = (minOf(cropStart.x, cropEnd.x) * bmp.width).toInt().coerceIn(0, bmp.width - 2)
                                            val y1 = (minOf(cropStart.y, cropEnd.y) * bmp.height).toInt().coerceIn(0, bmp.height - 2)
                                            val x2 = (maxOf(cropStart.x, cropEnd.x) * bmp.width).toInt().coerceIn(x1 + 2, bmp.width)
                                            val y2 = (maxOf(cropStart.y, cropEnd.y) * bmp.height).toInt().coerceIn(y1 + 2, bmp.height)
                                            val sub = Bitmap.createBitmap(bmp, x1, y1, (x2 - x1).coerceAtLeast(2), (y2 - y1).coerceAtLeast(2))
                                            val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
                                            val outFile = File(dir, "pdf_crop_${System.currentTimeMillis()}.png")
                                            FileOutputStream(outFile).use { fos ->
                                                sub.compress(Bitmap.CompressFormat.PNG, 95, fos)
                                            }
                                            outFile.absolutePath to sub
                                        }.getOrNull()
                                    }
                                    if (saved != null) {
                                        croppedPath = saved.first
                                        croppedPreview = saved.second
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.Crop, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Recortar região")
                        }
                    }
                }
            } else {
                val path = croppedPath!!
                val regularNotes = remember(allNotes, currentNoteId) {
                    allNotes.filter { it.deletedAt == null && it.docType != "MINDMAP" && it.id != currentNoteId }
                }
                val mindMaps = remember(allNotes) {
                    allNotes.filter { it.deletedAt == null && it.docType == "MINDMAP" }
                }
                Column(
                    modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Enviar Recorte Para...", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    croppedPreview?.let { prev ->
                        Image(
                            bitmap = prev.asImageBitmap(),
                            contentDescription = "Prévia do recorte",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 150.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                    OutlinedTextField(
                        value = cropTitle,
                        onValueChange = { cropTitle = it },
                        label = { Text("Título do recorte / tópico") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ListItem(
                        headlineContent = { Text("Inserir nesta mesma nota") },
                        leadingContent = { Icon(Icons.Default.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onSendToCurrentNote(path) }
                    )
                    ListItem(
                        headlineContent = { Text("Criar nova nota com este recorte") },
                        leadingContent = { Icon(Icons.Default.NoteAdd, null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onCreateNewNote(cropTitle, path) }
                    )
                    if (mindMaps.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Enviar para um Mapa Mental", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        mindMaps.take(8).forEach { mm ->
                            ListItem(
                                headlineContent = { Text(mm.title.ifBlank { "Mapa Mental" }) },
                                supportingContent = { Text("Adiciona como novo tópico com imagem") },
                                leadingContent = { Icon(Icons.Default.AccountTree, null) },
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                    onSendToMindMap(mm.id, cropTitle, path)
                                }
                            )
                        }
                    }
                    if (regularNotes.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Enviar para outra Nota", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        regularNotes.take(8).forEach { target ->
                            ListItem(
                                headlineContent = { Text(target.title.ifBlank { "Sem título" }) },
                                leadingContent = { Icon(Icons.Default.Description, null) },
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                    onSendToExistingNote(target.id, path)
                                }
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { croppedPath = null; croppedPreview = null }) { Text("Refazer recorte") }
                        TextButton(onClick = onDismiss) { Text("Cancelar") }
                    }
                }
            }
        }
    }
}
