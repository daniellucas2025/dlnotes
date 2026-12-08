package com.daniellucas.dlnotes.mindmap

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.daniellucas.dlnotes.data.Note

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindMapNodeInspectorSheet(
    node: MindMapNode,
    isRoot: Boolean,
    allNotes: List<Note>,
    onUpdateNode: (MindMapNode) -> Unit,
    onApplyStyleScope: (scope: Int, (NodeStyle) -> NodeStyle) -> Unit, // 0=nó, 1=ramo, 2=mapa
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onOpenLinkedNote: (String) -> Unit,
    onCreateLinkedNote: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        MindMapNodePropertiesContent(
            node = node,
            isRoot = isRoot,
            allNotes = allNotes,
            onUpdateNode = onUpdateNode,
            onApplyStyleScope = onApplyStyleScope,
            onPickImage = onPickImage,
            onPickPdf = onPickPdf,
            onOpenLinkedNote = onOpenLinkedNote,
            onCreateLinkedNote = onCreateLinkedNote,
            onClose = null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            bodyMaxHeightDp = 420,
        )
    }
}

@Composable
fun MindMapNodePropertiesSidebar(
    node: MindMapNode,
    isRoot: Boolean,
    allNotes: List<Note>,
    onUpdateNode: (MindMapNode) -> Unit,
    onApplyStyleScope: (scope: Int, (NodeStyle) -> NodeStyle) -> Unit,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onOpenLinkedNote: (String) -> Unit,
    onCreateLinkedNote: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = modifier
            .widthIn(min = 270.dp, max = 320.dp)
            .fillMaxHeight()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)),
    ) {
        MindMapNodePropertiesContent(
            node = node,
            isRoot = isRoot,
            allNotes = allNotes,
            onUpdateNode = onUpdateNode,
            onApplyStyleScope = onApplyStyleScope,
            onPickImage = onPickImage,
            onPickPdf = onPickPdf,
            onOpenLinkedNote = onOpenLinkedNote,
            onCreateLinkedNote = onCreateLinkedNote,
            onClose = onClose,
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            bodyMaxHeightDp = null,
        )
    }
}

@Composable
private fun MindMapNodePropertiesContent(
    node: MindMapNode,
    isRoot: Boolean,
    allNotes: List<Note>,
    onUpdateNode: (MindMapNode) -> Unit,
    onApplyStyleScope: (scope: Int, (NodeStyle) -> NodeStyle) -> Unit,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onOpenLinkedNote: (String) -> Unit,
    onCreateLinkedNote: () -> Unit = {},
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    bodyMaxHeightDp: Int? = null,
) {
    var tab by remember { mutableIntStateOf(0) }
    var text by remember(node.id) { mutableStateOf(node.text) }
    var noteBody by remember(node.id) { mutableStateOf(node.noteBody) }
    LaunchedEffect(node.id, node.text) {
        if (node.text != text) text = node.text
    }
    LaunchedEffect(node.id, node.noteBody) {
        if (node.noteBody != noteBody) noteBody = node.noteBody
    }
    var newTag by remember { mutableStateOf("") }
    var newComment by remember { mutableStateOf("") }
    var webUrl by remember { mutableStateOf("") }
    var styleScope by remember { mutableIntStateOf(0) }
    var noteLinkPickerOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isRoot) "Tópico Central" else "Propriedades",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, "Fechar propriedades", Modifier.size(18.dp))
                }
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Texto", "Estilo", "Tarefa", "Anexos").forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = tab == idx,
                    onClick = { tab = idx },
                    shape = SegmentedButtonDefaults.itemShape(idx, 4),
                ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (bodyMaxHeightDp != null) Modifier.heightIn(max = bodyMaxHeightDp.dp)
                    else Modifier.weight(1f)
                )
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
                when (tab) {
                    0 -> {
                        OutlinedTextField(
                            value = text,
                            onValueChange = {
                                text = it
                                onUpdateNode(node.copy(text = it))
                            },
                            label = { Text("Texto do tópico") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = noteBody,
                            onValueChange = {
                                noteBody = it
                                onUpdateNode(node.copy(noteBody = it))
                            },
                            label = { Text("Nota complementar") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("Emojis rápidos", style = MaterialTheme.typography.labelLarge)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            listOf("⭐", "🔥", "✅", "⚠️", "💡", "📌", "🎯", "📚", "🧠", "🚀").forEach { em ->
                                val active = em in node.emojis
                                FilterChip(
                                    selected = active,
                                    onClick = {
                                        val next = if (active) node.emojis - em else listOf(em) + node.emojis
                                        onUpdateNode(node.copy(emojis = next))
                                    },
                                    label = { Text(em) },
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = newTag,
                                onValueChange = { newTag = it },
                                label = { Text("Etiqueta") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(onClick = {
                                val clean = newTag.trim().removePrefix("#")
                                if (clean.isNotBlank()) {
                                    onUpdateNode(node.copy(tags = (node.tags + clean).distinct()))
                                    newTag = ""
                                }
                            }) { Text("Adicionar") }
                        }
                        if (node.tags.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                node.tags.forEach { t ->
                                    InputChip(
                                        selected = false,
                                        onClick = { onUpdateNode(node.copy(tags = node.tags - t)) },
                                        label = { Text("#$t") },
                                        trailingIcon = { Icon(Icons.Default.Close, null, Modifier.size(14.dp)) },
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = newComment,
                                onValueChange = { newComment = it },
                                label = { Text("Adicionar comentário") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = {
                                if (newComment.isNotBlank()) {
                                    onUpdateNode(node.copy(comments = node.comments + newComment.trim()))
                                    newComment = ""
                                }
                            }) { Icon(Icons.AutoMirrored.Filled.Send, "Comentar") }
                        }
                        node.comments.forEachIndexed { idx, c ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(c, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    IconButton(onClick = {
                                        onUpdateNode(node.copy(comments = node.comments.filterIndexed { i, _ -> i != idx }))
                                    }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.Close, null, Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        Text("Aplicar em", style = MaterialTheme.typography.labelLarge)
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            listOf("Tópico", "Mapa").forEachIndexed { idx, l ->
                                SegmentedButton(
                                    selected = styleScope == idx,
                                    onClick = { styleScope = idx },
                                    shape = SegmentedButtonDefaults.itemShape(idx, 2),
                                ) { Text(l, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                        Text("Formato", style = MaterialTheme.typography.labelLarge)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            NodeShape.entries.forEach { sh ->
                                FilterChip(
                                    selected = node.style.shape == sh,
                                    onClick = { onApplyStyleScope(styleScope) { it.copy(shape = sh) } },
                                    label = { Text(sh.label) },
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Largura: ${node.style.fixedWidthDp?.let { "${it.toInt()}dp" } ?: "Auto"}",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (node.style.fixedWidthDp != null || node.style.fixedHeightDp != null) {
                                TextButton(
                                    onClick = { onApplyStyleScope(styleScope) { it.copy(fixedWidthDp = null, fixedHeightDp = null) } },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                ) { Text("Auto") }
                            }
                        }
                        Slider(
                            value = node.style.fixedWidthDp ?: 220f,
                            onValueChange = { v -> onApplyStyleScope(styleScope) { it.copy(fixedWidthDp = v) } },
                            valueRange = 96f..560f,
                        )
                        if (node.manualOffsetX != 0f || node.manualOffsetY != 0f) {
                            OutlinedButton(
                                onClick = { onUpdateNode(node.copy(manualOffsetX = 0f, manualOffsetY = 0f)) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.CenterFocusStrong, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Realinhar na estrutura")
                            }
                        }
                        Text("Cor de preenchimento / ramo", style = MaterialTheme.typography.labelLarge)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            (DefaultBranchPalette + listOf(0xFFFFFFFF.toInt(), 0xFF1E293B.toInt())).forEach { col ->
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(col))
                                        .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                        .clickable {
                                            onApplyStyleScope(styleScope) {
                                                it.copy(fillColor = col, branchColor = col)
                                            }
                                        }
                                )
                            }
                        }
                        Text("Tipografia", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FilterChip(
                                selected = node.style.bold,
                                onClick = { onApplyStyleScope(styleScope) { it.copy(bold = !it.bold) } },
                                label = { Icon(Icons.Default.FormatBold, "Negrito", Modifier.size(18.dp)) },
                                modifier = Modifier.weight(1f),
                            )
                            FilterChip(
                                selected = node.style.italic,
                                onClick = { onApplyStyleScope(styleScope) { it.copy(italic = !it.italic) } },
                                label = { Icon(Icons.Default.FormatItalic, "Itálico", Modifier.size(18.dp)) },
                                modifier = Modifier.weight(1f),
                            )
                            FilterChip(
                                selected = node.style.underline,
                                onClick = { onApplyStyleScope(styleScope) { it.copy(underline = !it.underline) } },
                                label = { Icon(Icons.Default.FormatUnderlined, "Sublinhado", Modifier.size(18.dp)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text("Alinhamento", style = MaterialTheme.typography.labelLarge)
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            NodeAlignment.entries.forEachIndexed { idx, al ->
                                val icon = when (al) {
                                    NodeAlignment.START -> Icons.AutoMirrored.Filled.FormatAlignLeft
                                    NodeAlignment.CENTER -> Icons.Default.FormatAlignCenter
                                    NodeAlignment.END -> Icons.AutoMirrored.Filled.FormatAlignRight
                                }
                                SegmentedButton(
                                    selected = node.style.alignment == al,
                                    onClick = { onApplyStyleScope(styleScope) { it.copy(alignment = al) } },
                                    shape = SegmentedButtonDefaults.itemShape(idx, NodeAlignment.entries.size),
                                    icon = {},
                                ) { Icon(icon, al.label, Modifier.size(18.dp)) }
                            }
                        }
                        Text("Tamanho da fonte (${node.style.fontSizeSp.toInt()}sp)", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = node.style.fontSizeSp,
                            onValueChange = { v -> onApplyStyleScope(styleScope) { it.copy(fontSizeSp = v) } },
                            valueRange = 11f..24f,
                        )
                        Text("Transparência (${(node.style.alpha * 100).toInt()}%)", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = node.style.alpha,
                            onValueChange = { v -> onApplyStyleScope(styleScope) { it.copy(alpha = v) } },
                            valueRange = 0.35f..1f,
                        )
                    }

                    2 -> {
                        val t = node.task
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Marcar como tarefa", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Switch(
                                    checked = t != null,
                                    onCheckedChange = { enabled ->
                                        onUpdateNode(node.copy(task = if (enabled) NodeTaskInfo() else null))
                                    },
                                )
                            }
                        }
                        if (t != null) {
                            Text("Status", style = MaterialTheme.typography.labelLarge)
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                listOf(false to "Pendente", true to "Concluída").forEachIndexed { idx, (doneVal, lbl) ->
                                    SegmentedButton(
                                        selected = t.completed == doneVal,
                                        onClick = {
                                            onUpdateNode(
                                                node.copy(
                                                    task = t.copy(
                                                        completed = doneVal,
                                                        progress = if (doneVal) 100 else 0,
                                                        completedAtMs = if (doneVal) System.currentTimeMillis() else null,
                                                    )
                                                )
                                            )
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(idx, 2),
                                    ) { Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                }
                            }

                            Text("Prioridade", style = MaterialTheme.typography.labelLarge)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                listOf(
                                    Triple(0, "Nenhuma", null),
                                    Triple(1, "Alta", Color(0xFFEF4444)),
                                    Triple(2, "Média", Color(0xFFF59E0B)),
                                    Triple(3, "Baixa", Color(0xFF3B82F6)),
                                ).forEach { (p, lbl, dotColor) ->
                                    FilterChip(
                                        selected = t.priority == p,
                                        onClick = { onUpdateNode(node.copy(task = t.copy(priority = p))) },
                                        leadingIcon = dotColor?.let { c ->
                                            { Box(Modifier.size(8.dp).clip(CircleShape).background(c)) }
                                        },
                                        label = { Text(lbl) },
                                    )
                                }
                            }

                            val dayMs = 86_400_000L
                            val now = System.currentTimeMillis()
                            Text(
                                text = "Prazo: " + (t.dueDateMs?.let {
                                    java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it))
                                } ?: "Sem prazo"),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                listOf(
                                    null to "Sem prazo",
                                    now to "Hoje",
                                    (now + dayMs) to "Amanhã",
                                    (now + 7 * dayMs) to "+7 dias",
                                ).forEach { (targetMs, lbl) ->
                                    FilterChip(
                                        selected = (targetMs == null && t.dueDateMs == null) ||
                                            (targetMs != null && t.dueDateMs != null && kotlin.math.abs(t.dueDateMs - targetMs) < dayMs / 2),
                                        onClick = { onUpdateNode(node.copy(task = t.copy(dueDateMs = targetMs))) },
                                        label = { Text(lbl) },
                                    )
                                }
                            }

                            val subTasks = MindMapTreeOps.collectAllNodes(node).drop(1).filter { it.task != null }
                            if (subTasks.isNotEmpty()) {
                                val doneCount = subTasks.count { it.task?.completed == true }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Subtarefas: $doneCount/${subTasks.size} concluídas",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (doneCount < subTasks.size) {
                                            TextButton(onClick = {
                                                val updatedChildren = node.children.map { child ->
                                                    MindMapTreeOps.updateAll(child) { n ->
                                                        if (n.task != null) n.copy(task = n.task.copy(completed = true, progress = 100, completedAtMs = System.currentTimeMillis()))
                                                        else n
                                                    }
                                                }
                                                onUpdateNode(node.copy(children = updatedChildren))
                                            }) { Text("Concluir todas") }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onPickImage, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Image, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Imagem")
                            }
                            OutlinedButton(onClick = onPickPdf, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.PictureAsPdf, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("PDF / Arq.")
                            }
                        }
                        OutlinedButton(onClick = { noteLinkPickerOpen = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Link, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Vincular nota existente")
                        }
                        FilledTonalButton(onClick = onCreateLinkedNote, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.AutoMirrored.Filled.NoteAdd, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Criar nota para este tópico")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = webUrl,
                                onValueChange = { webUrl = it },
                                label = { Text("Link web (https://...)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(onClick = {
                                if (webUrl.isNotBlank()) {
                                    val ref = NodeAttachmentRef(kind = "WEB_LINK", label = webUrl.trim(), uriOrPath = webUrl.trim())
                                    onUpdateNode(node.copy(attachments = node.attachments + ref))
                                    webUrl = ""
                                }
                            }) { Text("Add") }
                        }
                        node.attachments.forEach { att ->
                            ListItem(
                                headlineContent = { Text(att.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(att.kind) },
                                leadingContent = {
                                    Icon(
                                        when (att.kind) {
                                            "IMAGE" -> Icons.Default.Image
                                            "PDF" -> Icons.Default.PictureAsPdf
                                            "NOTE_LINK" -> Icons.Default.Description
                                            else -> Icons.Default.Link
                                        },
                                        null
                                    )
                                },
                                trailingContent = {
                                    Row {
                                        if (att.linkedNoteId != null) {
                                            IconButton(onClick = {
                                                val linked = allNotes.firstOrNull { it.id == att.linkedNoteId }
                                                if (linked != null) {
                                                    val bodyText = com.daniellucas.dlnotes.ui.htmlToPlain(linked.content).ifBlank { linked.plain }.take(600)
                                                    onUpdateNode(
                                                        node.copy(
                                                            text = linked.title.ifBlank { node.text },
                                                            noteBody = bodyText,
                                                        )
                                                    )
                                                }
                                            }) {
                                                Icon(Icons.Default.Sync, "Sincronizar da nota")
                                            }
                                            IconButton(onClick = { onOpenLinkedNote(att.linkedNoteId) }) {
                                                Icon(Icons.AutoMirrored.Filled.OpenInNew, "Abrir nota")
                                            }
                                        }
                                        IconButton(onClick = {
                                            onUpdateNode(node.copy(attachments = node.attachments.filterNot { it.id == att.id }))
                                        }) {
                                            Icon(Icons.Default.Delete, "Remover")
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

    if (noteLinkPickerOpen) {
        AlertDialog(
            onDismissRequest = { noteLinkPickerOpen = false },
            title = { Text("Vincular nota existente") },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(allNotes.filter { it.deletedAt == null }) { target ->
                        ListItem(
                            headlineContent = { Text(target.title.ifBlank { "Sem título" }) },
                            supportingContent = { Text(if (target.docType == "MINDMAP") "Mapa mental" else "Nota") },
                            modifier = Modifier.clickable {
                                val ref = NodeAttachmentRef(
                                    kind = "NOTE_LINK",
                                    label = target.title.ifBlank { "Nota vinculada" },
                                    uriOrPath = "dlnotes://note/${target.id}",
                                    linkedNoteId = target.id,
                                )
                                onUpdateNode(node.copy(attachments = node.attachments + ref))
                                noteLinkPickerOpen = false
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton({ noteLinkPickerOpen = false }) { Text("Fechar") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindMapLayoutAndThemeSheet(
    doc: MindMapDocument,
    appIsDark: Boolean,
    onPickLayout: (MindMapLayoutType) -> Unit,
    onPickTheme: (MindMapThemePreset) -> Unit,
    onPickEdgeStyle: (EdgeStyle) -> Unit,
    onChangeSpacing: (Float, Float) -> Unit = { _, _ -> },
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Estrutura, Linha e Tema", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("1. Estrutura do mapa", style = MaterialTheme.typography.labelLarge)
            PrimaryMindMapLayouts.chunked(2).forEach { rowLayouts ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowLayouts.forEach { layout ->
                        val selected = doc.layout == layout ||
                            (layout == MindMapLayoutType.HORIZONTAL_RIGHT && doc.layout == MindMapLayoutType.LOGICAL) ||
                            (layout == MindMapLayoutType.ORG_CHART && (doc.layout == MindMapLayoutType.VERTICAL_DOWN || doc.layout == MindMapLayoutType.HIERARCHY_TREE))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                            else BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPickLayout(layout) },
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                                        .padding(6.dp)
                                ) {
                                    MindMapLayoutMiniPreview(
                                        layout = layout,
                                        accent = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        layout.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (selected) {
                                        Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Text(
                                    layout.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                    if (rowLayouts.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            HorizontalDivider()
            Text("2. Tipo de linha / ramo", style = MaterialTheme.typography.labelLarge)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                EdgeStyle.entries.forEach { es ->
                    val selected = doc.theme.defaultEdgeStyle == es
                    FilterChip(
                        selected = selected,
                        onClick = { onPickEdgeStyle(es) },
                        leadingIcon = {
                            MindMapEdgeStyleMiniPreview(
                                edgeStyle = es,
                                accent = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(width = 24.dp, height = 16.dp),
                            )
                        },
                        label = { Text(es.label) },
                    )
                }
            }

            HorizontalDivider()
            Text("3. Tema de cores", style = MaterialTheme.typography.labelLarge)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                MindMapThemePreset.entries.filter { it != MindMapThemePreset.CUSTOM }.forEach { preset ->
                    val swatchColor = Color(MindMapStyleManager.configForPreset(preset, appIsDark).paletteColors.firstOrNull() ?: DefaultBranchPalette[0])
                    FilterChip(
                        selected = doc.theme.preset == preset,
                        onClick = { onPickTheme(preset) },
                        leadingIcon = {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                            )
                        },
                        label = { Text(preset.label) },
                    )
                }
            }

            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Espaçamento entre tópicos", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = { onChangeSpacing(64f, 22f) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) { Text("Padrão") }
            }
            Text("Horizontal: ${doc.theme.nodeSpacingH.toInt()}dp", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = doc.theme.nodeSpacingH.coerceIn(28f, 160f),
                onValueChange = { h -> onChangeSpacing(h, doc.theme.nodeSpacingV) },
                valueRange = 28f..160f,
            )
            Text("Vertical: ${doc.theme.nodeSpacingV.toInt()}dp", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = doc.theme.nodeSpacingV.coerceIn(10f, 90f),
                onValueChange = { v -> onChangeSpacing(doc.theme.nodeSpacingH, v) },
                valueRange = 10f..90f,
            )
        }
    }
}

@Composable
fun MindMapCreationDialog(
    onCreate: (launchSpec: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedCategory by remember { mutableStateOf(MindMapTemplateCategory.ALL) }
    var selectedTemplate by remember { mutableStateOf(MindMapTemplates.all.first()) }
    var blankLayout by remember { mutableStateOf(MindMapLayoutType.CLASSIC) }
    var selectedEdgeStyle by remember { mutableStateOf<EdgeStyle?>(null) } // null = padrão do modelo
    var selectedTheme by remember { mutableStateOf(MindMapThemePreset.SYSTEM_AUTO) }

    val filteredTemplates = remember(selectedCategory) {
        if (selectedCategory == MindMapTemplateCategory.ALL) MindMapTemplates.all
        else MindMapTemplates.all.filter { it.id == "blank" || it.category == selectedCategory }
    }

    val effectiveEdge = selectedEdgeStyle ?: selectedTemplate.defaultEdgeStyle
    val blankStructureOptions = remember {
        listOf(
            MindMapLayoutType.CLASSIC,
            MindMapLayoutType.HORIZONTAL_RIGHT,
            MindMapLayoutType.ORG_CHART,
            MindMapLayoutType.TIMELINE,
        )
    }
    val quickThemes = remember {
        listOf(
            MindMapThemePreset.SYSTEM_AUTO to Color(0xFF2563EB),
            MindMapThemePreset.ONE_UI_BLUE to Color(0xFF3B82F6),
            MindMapThemePreset.LIGHT_CLEAN to Color(0xFF475569),
            MindMapThemePreset.FOREST_GREEN to Color(0xFF059669),
            MindMapThemePreset.SUNSET_AMBER to Color(0xFFD97706),
            MindMapThemePreset.DARK_SLATE to Color(0xFF0F172A),
            MindMapThemePreset.ROYAL_PURPLE to Color(0xFF7C3AED),
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 580.dp)
                .fillMaxHeight(0.88f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Cabeçalho
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Novo Mapa Mental",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Escolha um modelo visual, o tipo de linha e o tema",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Fechar")
                    }
                }

                // Filtros por categoria
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    MindMapTemplateCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label) },
                        )
                    }
                }

                // Galeria visual em 2 colunas
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    filteredTemplates.chunked(2).forEach { rowTemplates ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowTemplates.forEach { tpl ->
                                val isSelected = selectedTemplate.id == tpl.id
                                val previewLayout = if (tpl.id == "blank") blankLayout else tpl.layout
                                val cardAccent = Color(tpl.accentHex)
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                    border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    else BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            selectedTemplate = tpl
                                        },
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(60.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                                                .padding(6.dp),
                                        ) {
                                            MindMapLayoutMiniPreview(
                                                layout = previewLayout,
                                                accent = if (isSelected) MaterialTheme.colorScheme.primary else cardAccent,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                tpl.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    Icons.Default.CheckCircle,
                                                    null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            tpl.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (rowTemplates.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }

                    // Se "Em Branco" estiver selecionado, permite escolher a estrutura inicial
                    if (selectedTemplate.id == "blank") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    "Estrutura inicial do mapa em branco",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                ) {
                                    blankStructureOptions.forEach { l ->
                                        FilterChip(
                                            selected = blankLayout == l,
                                            onClick = { blankLayout = l },
                                            label = { Text(l.label) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Seletor visual de estilo de linha / ramo
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tipo de linha / ramo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        EdgeStyle.entries.forEach { es ->
                            val isSelected = effectiveEdge == es
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedEdgeStyle = es },
                                leadingIcon = {
                                    MindMapEdgeStyleMiniPreview(
                                        edgeStyle = es,
                                        accent = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(width = 22.dp, height = 14.dp),
                                    )
                                },
                                label = { Text(es.label) },
                            )
                        }
                    }
                }

                // Seletor rápido de tema
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tema de cores", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        quickThemes.forEach { (preset, dotCol) ->
                            FilterChip(
                                selected = selectedTheme == preset,
                                onClick = { selectedTheme = preset },
                                leadingIcon = {
                                    Box(
                                        Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(dotCol)
                                    )
                                },
                                label = { Text(preset.label) },
                            )
                        }
                    }
                }

                // Botões de ação
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancelar") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val spec = MindMapTemplates.encodeLaunchSpec(
                                templateId = selectedTemplate.id,
                                themePreset = selectedTheme,
                                edgeStyle = selectedEdgeStyle,
                                layoutOverride = if (selectedTemplate.id == "blank") blankLayout else null,
                            )
                            onCreate(spec)
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Criar Mapa")
                    }
                }
            }
        }
    }
}

@Composable
fun MindMapEdgeStyleMiniPreview(
    edgeStyle: EdgeStyle,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sx = w * 0.08f
        val sy = h * 0.78f
        val ex = w * 0.92f
        val ey = h * 0.22f
        val midX = (sx + ex) / 2f
        val sw = 2.2f

        when (edgeStyle) {
            EdgeStyle.STRAIGHT -> {
                drawLine(accent, Offset(sx, sy), Offset(ex, ey), strokeWidth = sw, cap = StrokeCap.Round)
            }
            EdgeStyle.ORTHOGONAL -> {
                val p = Path().apply {
                    moveTo(sx, sy)
                    lineTo(midX, sy)
                    lineTo(midX, ey)
                    lineTo(ex, ey)
                }
                drawPath(p, accent, style = Stroke(sw, cap = StrokeCap.Round))
            }
            EdgeStyle.ROUNDED_ORTHOGONAL -> {
                val r = (h * 0.22f).coerceAtMost(4f)
                val p = Path().apply {
                    moveTo(sx, sy)
                    lineTo(midX - r, sy)
                    quadraticTo(midX, sy, midX, sy - r)
                    lineTo(midX, ey + r)
                    quadraticTo(midX, ey, midX + r, ey)
                    lineTo(ex, ey)
                }
                drawPath(p, accent, style = Stroke(sw, cap = StrokeCap.Round))
            }
            EdgeStyle.ORGANIC_TAPERED -> {
                val p = Path().apply {
                    moveTo(sx, sy - 2.4f)
                    cubicTo(midX, sy - 1.6f, midX, ey - 0.7f, ex, ey - 0.7f)
                    lineTo(ex, ey + 0.7f)
                    cubicTo(midX, ey + 0.7f, midX, sy + 1.6f, sx, sy + 2.4f)
                    close()
                }
                drawPath(p, accent, style = Fill)
            }
            EdgeStyle.CURVED_BEZIER -> {
                val p = Path().apply {
                    moveTo(sx, sy)
                    cubicTo(midX, sy, midX, ey, ex, ey)
                }
                drawPath(p, accent, style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
fun MindMapLayoutMiniPreview(
    layout: MindMapLayoutType,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val lineCol = accent.copy(alpha = 0.55f)
        val nodeCol = accent.copy(alpha = 0.25f)
        val rootCol = accent.copy(alpha = 0.90f)
        val strokeW = 2.2f

        fun box(cx: Float, cy: Float, bw: Float, bh: Float, col: Color = nodeCol) {
            drawRoundRect(
                color = col,
                topLeft = Offset(cx - bw / 2f, cy - bh / 2f),
                size = Size(bw, bh),
                cornerRadius = CornerRadius(4f, 4f)
            )
        }

        when (layout) {
            MindMapLayoutType.CLASSIC -> {
                val ys = listOf(h * 0.22f, h * 0.78f)
                ys.forEach { y ->
                    drawLine(lineCol, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.18f, y), strokeW)
                    drawLine(lineCol, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.82f, y), strokeW)
                    box(w * 0.16f, y, w * 0.24f, h * 0.24f)
                    box(w * 0.84f, y, w * 0.24f, h * 0.24f)
                }
                box(w * 0.5f, h * 0.5f, w * 0.26f, h * 0.34f, rootCol)
            }
            MindMapLayoutType.HORIZONTAL_RIGHT, MindMapLayoutType.LOGICAL -> {
                val ys = listOf(h * 0.18f, h * 0.50f, h * 0.82f)
                ys.forEach { y ->
                    drawLine(lineCol, Offset(w * 0.20f, h * 0.5f), Offset(w * 0.56f, y), strokeW)
                    drawLine(lineCol, Offset(w * 0.66f, y), Offset(w * 0.86f, y), strokeW)
                    box(w * 0.58f, y, w * 0.20f, h * 0.20f)
                    box(w * 0.88f, y, w * 0.16f, h * 0.18f)
                }
                box(w * 0.16f, h * 0.5f, w * 0.24f, h * 0.34f, rootCol)
            }
            MindMapLayoutType.ORG_CHART, MindMapLayoutType.VERTICAL_DOWN, MindMapLayoutType.HIERARCHY_TREE -> {
                val xs = listOf(w * 0.18f, w * 0.50f, w * 0.82f)
                drawLine(lineCol, Offset(w * 0.5f, h * 0.30f), Offset(w * 0.5f, h * 0.52f), strokeW)
                drawLine(lineCol, Offset(w * 0.18f, h * 0.52f), Offset(w * 0.82f, h * 0.52f), strokeW)
                xs.forEach { x ->
                    drawLine(lineCol, Offset(x, h * 0.52f), Offset(x, h * 0.72f), strokeW)
                    box(x, h * 0.80f, w * 0.22f, h * 0.26f)
                }
                box(w * 0.5f, h * 0.20f, w * 0.30f, h * 0.28f, rootCol)
            }
            MindMapLayoutType.TIMELINE -> {
                drawLine(lineCol, Offset(w * 0.08f, h * 0.5f), Offset(w * 0.92f, h * 0.5f), strokeW * 1.2f)
                listOf(w * 0.20f, w * 0.50f, w * 0.80f).forEachIndexed { idx, x ->
                    val y = if (idx % 2 == 0) h * 0.22f else h * 0.78f
                    drawLine(lineCol, Offset(x, h * 0.5f), Offset(x, y), strokeW)
                    drawCircle(rootCol, radius = 4f, center = Offset(x, h * 0.5f))
                    box(x, y, w * 0.22f, h * 0.24f)
                }
            }
            MindMapLayoutType.FISHBONE -> {
                drawLine(lineCol, Offset(w * 0.08f, h * 0.5f), Offset(w * 0.78f, h * 0.5f), strokeW * 1.2f)
                listOf(w * 0.26f, w * 0.52f).forEach { x ->
                    drawLine(lineCol, Offset(x + 8f, h * 0.5f), Offset(x - 6f, h * 0.20f), strokeW)
                    drawLine(lineCol, Offset(x + 8f, h * 0.5f), Offset(x - 6f, h * 0.80f), strokeW)
                    box(x - 6f, h * 0.18f, w * 0.20f, h * 0.18f)
                    box(x - 6f, h * 0.82f, w * 0.20f, h * 0.18f)
                }
                box(w * 0.84f, h * 0.5f, w * 0.22f, h * 0.36f, rootCol)
            }
            MindMapLayoutType.COMPARISON -> {
                drawLine(lineCol, Offset(w * 0.5f, h * 0.30f), Offset(w * 0.5f, h * 0.90f), strokeW)
                box(w * 0.5f, h * 0.16f, w * 0.32f, h * 0.24f, rootCol)
                listOf(h * 0.50f, h * 0.80f).forEach { y ->
                    box(w * 0.24f, y, w * 0.34f, h * 0.20f)
                    box(w * 0.76f, y, w * 0.34f, h * 0.20f)
                }
            }
            MindMapLayoutType.MATRIX -> {
                listOf(w * 0.28f, w * 0.72f).forEach { x ->
                    listOf(h * 0.28f, h * 0.74f).forEach { y ->
                        box(x, y, w * 0.36f, h * 0.34f, if (x < w * 0.5f && y < h * 0.5f) rootCol else nodeCol)
                    }
                }
            }
            MindMapLayoutType.TREE_DIAGRAM -> {
                box(w * 0.24f, h * 0.18f, w * 0.34f, h * 0.22f, rootCol)
                drawLine(lineCol, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.16f, h * 0.84f), strokeW)
                listOf(h * 0.50f, h * 0.80f).forEach { y ->
                    drawLine(lineCol, Offset(w * 0.16f, y), Offset(w * 0.32f, y), strokeW)
                    box(w * 0.56f, y, w * 0.44f, h * 0.20f)
                }
            }
        }
    }
}
