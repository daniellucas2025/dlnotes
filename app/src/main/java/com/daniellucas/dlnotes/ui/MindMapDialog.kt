package com.daniellucas.dlnotes.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.daniellucas.dlnotes.data.MindMapMode
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class MindNode(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val color: Int = 0xFF2563EB.toInt(),
    val children: List<MindNode> = emptyList(),
)

private val MindBranchPalette = listOf(
    0xFF2563EB.toInt(), // Azul
    0xFF7C3AED.toInt(), // Roxo
    0xFF059669.toInt(), // Esmeralda
    0xFFD97706.toInt(), // Âmbar
    0xFFDC2626.toInt(), // Vermelho
    0xFF0891B2.toInt(), // Ciano
    0xFFDB2777.toInt(), // Rosa
)

private data class PositionedNode(
    val node: MindNode,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val depth: Int,
    val parentPos: PositionedNode? = null,
)

private fun parseMarkdownToMindMap(md: String): MindNode {
    val lines = md.lines().mapNotNull { raw ->
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return@mapNotNull null
        val level: Int
        val clean: String
        when {
            trimmed.startsWith("#") -> {
                val hashes = trimmed.takeWhile { it == '#' }.length
                level = (hashes - 1).coerceAtLeast(0)
                clean = trimmed.drop(hashes).trim()
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                val leadingSpaces = raw.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 2 else 1 }
                level = 1 + (leadingSpaces / 2)
                clean = trimmed.drop(2).trim()
            }
            else -> {
                val leadingSpaces = raw.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 2 else 1 }
                level = if (leadingSpaces == 0) 0 else 1 + (leadingSpaces / 2)
                clean = trimmed
            }
        }
        if (clean.isEmpty()) null else level to clean
    }
    if (lines.isEmpty()) return MindNode(text = "Tema Central", color = MindBranchPalette[0])

    data class MutableNode(val text: String, val level: Int, var color: Int, val children: MutableList<MutableNode> = mutableListOf())
    val root = if (lines.first().first == 0) {
        MutableNode(lines.first().second, 0, MindBranchPalette[0])
    } else {
        MutableNode("Tema Central", 0, MindBranchPalette[0])
    }
    val startIdx = if (lines.first().first == 0) 1 else 0
    val stack = mutableListOf(root)
    var topBranchIdx = 0
    for (i in startIdx until lines.size) {
        val (lvl, txt) = lines[i]
        val effLvl = lvl.coerceAtLeast(1)
        while (stack.size > 1 && stack.last().level >= effLvl) {
            stack.removeAt(stack.lastIndex)
        }
        val parent = stack.last()
        val col = if (parent === root) {
            MindBranchPalette[(++topBranchIdx) % MindBranchPalette.size]
        } else parent.color
        val child = MutableNode(txt, effLvl, col)
        parent.children += child
        stack += child
    }
    fun toImmutable(m: MutableNode): MindNode = MindNode(text = m.text, color = m.color, children = m.children.map(::toImmutable))
    return toImmutable(root)
}

private fun mindMapToMarkdown(root: MindNode): String {
    val sb = StringBuilder()
    fun walk(n: MindNode, depth: Int) {
        when (depth) {
            0 -> sb.appendLine("# ${n.text}")
            1 -> sb.appendLine("## ${n.text}")
            else -> sb.appendLine("${"  ".repeat((depth - 2).coerceAtLeast(0))}- ${n.text}")
        }
        n.children.forEach { walk(it, depth + 1) }
    }
    walk(root, 0)
    return sb.toString().trimEnd()
}

private fun layoutMindTree(root: MindNode): Pair<List<PositionedNode>, Pair<Float, Float>> {
    val nodeHeight = 46f
    val vGap = 18f
    val hGap = 62f

    fun measureNodeWidth(text: String, depth: Int): Float {
        val charW = if (depth == 0) 11.5f else 9.8f
        return (text.length * charW + 44f).coerceIn(110f, 260f)
    }

    fun subtreeHeight(n: MindNode): Float {
        if (n.children.isEmpty()) return nodeHeight + vGap
        return n.children.sumOf { subtreeHeight(it).toDouble() }.toFloat()
    }

    val out = mutableListOf<PositionedNode>()
    var maxX = 0f
    var maxY = 0f

    fun place(n: MindNode, x: Float, topY: Float, depth: Int, parent: PositionedNode?): PositionedNode {
        val w = measureNodeWidth(n.text, depth)
        val totalH = subtreeHeight(n)
        val centerY = topY + totalH / 2f
        val pos = PositionedNode(n, x, centerY - nodeHeight / 2f, w, nodeHeight, depth, parent)
        out += pos
        maxX = max(maxX, x + w + 40f)
        maxY = max(maxY, topY + totalH + 30f)
        var curY = topY
        n.children.forEach { child ->
            val ch = subtreeHeight(child)
            place(child, x + w + hGap, curY, depth + 1, pos)
            curY += ch
        }
        return pos
    }

    place(root, 32f, 28f, 0, null)
    return out to (maxX.coerceAtLeast(420f) to maxY.coerceAtLeast(300f))
}

private fun renderMindMapBitmap(ctx: Context, root: MindNode): String {
    val (nodes, bounds) = layoutMindTree(root)
    val scale = 2.2f
    val bmpW = (bounds.first * scale).roundToInt().coerceIn(800, 3200)
    val bmpH = (bounds.second * scale).roundToInt().coerceIn(500, 3200)
    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    c.drawColor(android.graphics.Color.WHITE)
    c.scale(scale, scale)

    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 15f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    // Conexões suaves estilo XMind
    nodes.forEach { p ->
        val parent = p.parentPos ?: return@forEach
        linePaint.color = p.node.color
        val sx = parent.x + parent.w
        val sy = parent.y + parent.h / 2f
        val ex = p.x
        val ey = p.y + p.h / 2f
        val midX = (sx + ex) / 2f
        val path = AndroidPath().apply {
            moveTo(sx, sy)
            cubicTo(midX, sy, midX, ey, ex, ey)
        }
        c.drawPath(path, linePaint)
    }

    // Nós
    nodes.forEach { p ->
        val rect = RectF(p.x, p.y, p.x + p.w, p.y + p.h)
        if (p.depth == 0) {
            fillPaint.color = p.node.color
            c.drawRoundRect(rect, 16f, 16f, fillPaint)
            textPaint.color = android.graphics.Color.WHITE
        } else {
            fillPaint.color = android.graphics.Color.argb(
                28,
                android.graphics.Color.red(p.node.color),
                android.graphics.Color.green(p.node.color),
                android.graphics.Color.blue(p.node.color)
            )
            strokePaint.color = p.node.color
            c.drawRoundRect(rect, 14f, 14f, fillPaint)
            c.drawRoundRect(rect, 14f, 14f, strokePaint)
            textPaint.color = android.graphics.Color.parseColor("#0F172A")
        }
        val label = if (p.node.text.length > 26) p.node.text.take(25) + "…" else p.node.text
        val baseline = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        c.drawText(label, rect.centerX(), baseline, textPaint)
    }

    val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
    val outFile = File(dir, "mindmap_${System.currentTimeMillis()}.png")
    FileOutputStream(outFile).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 95, fos) }
    return outFile.absolutePath
}

private fun updateNodeById(node: MindNode, targetId: String, transform: (MindNode) -> MindNode): MindNode {
    if (node.id == targetId) return transform(node)
    return node.copy(children = node.children.map { updateNodeById(it, targetId, transform) })
}

private fun addSiblingToId(node: MindNode, targetId: String, newSibling: MindNode): MindNode {
    val idx = node.children.indexOfFirst { it.id == targetId }
    if (idx >= 0) {
        val next = node.children.toMutableList()
        next.add(idx + 1, newSibling)
        return node.copy(children = next)
    }
    return node.copy(children = node.children.map { addSiblingToId(it, targetId, newSibling) })
}

private fun removeNodeById(node: MindNode, targetId: String): MindNode {
    return node.copy(children = node.children.filterNot { it.id == targetId }.map { removeNodeById(it, targetId) })
}

@Composable
fun MindMapDialog(
    initialMode: MindMapMode,
    onInsert: (imagePath: String, markdownText: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    var mode by remember { mutableStateOf(initialMode) }
    var markdownText by remember {
        mutableStateOf(
            """
            # Tema Central
            ## Conceito Principal
            - Ideia 1
            - Ideia 2
              - Detalhe
            ## Aplicações
            - Exemplo prático
            - Resumo
            """.trimIndent()
        )
    }
    var xmindRoot by remember { mutableStateOf(parseMarkdownToMindMap(markdownText)) }
    val activeRoot = remember(mode, markdownText, xmindRoot) {
        if (mode == MindMapMode.MARKDOWN) parseMarkdownToMindMap(markdownText) else xmindRoot
    }
    var selectedNodeId by remember { mutableStateOf(activeRoot.id) }
    var editNodeDialog by remember { mutableStateOf<MindNode?>(null) }
    var alsoInsertMarkdown by remember { mutableStateOf(false) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val (positioned, bounds) = remember(activeRoot) { layoutMindTree(activeRoot) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Cabeçalho com alternância Markdown <-> XMind
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AccountTree, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Mapa Mental", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Fechar") }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MindMapMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = {
                                if (mode != m) {
                                    if (m == MindMapMode.XMIND) {
                                        xmindRoot = parseMarkdownToMindMap(markdownText)
                                        selectedNodeId = xmindRoot.id
                                    } else {
                                        markdownText = mindMapToMarkdown(xmindRoot)
                                    }
                                    mode = m
                                }
                            },
                            label = { Text(m.label) }
                        )
                    }
                }

                if (mode == MindMapMode.MARKDOWN) {
                    OutlinedTextField(
                        value = markdownText,
                        onValueChange = { markdownText = it },
                        label = { Text("Markdown / Hierarquia (# título, ## ramo, - subtópico)") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 180.dp),
                        maxLines = 8
                    )
                } else {
                    // Barra de edição direta estilo XMind
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val nextColor = MindBranchPalette[(xmindRoot.children.size + 1) % MindBranchPalette.size]
                                val child = MindNode(text = "Novo tópico", color = nextColor)
                                xmindRoot = updateNodeById(xmindRoot, selectedNodeId) { n ->
                                    val c = if (n.id == xmindRoot.id) nextColor else n.color
                                    n.copy(children = n.children + child.copy(color = c))
                                }
                                selectedNodeId = child.id
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Filho")
                        }
                        FilledTonalButton(
                            onClick = {
                                if (selectedNodeId != xmindRoot.id) {
                                    val sib = MindNode(text = "Irmão", color = MindBranchPalette.random())
                                    xmindRoot = addSiblingToId(xmindRoot, selectedNodeId, sib)
                                    selectedNodeId = sib.id
                                }
                            },
                            enabled = selectedNodeId != xmindRoot.id,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.SubdirectoryArrowRight, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Irmão")
                        }
                        FilledTonalButton(
                            onClick = {
                                val found = positioned.firstOrNull { it.node.id == selectedNodeId }?.node ?: xmindRoot
                                editNodeDialog = found
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Edit, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Editar")
                        }
                        FilledTonalButton(
                            onClick = {
                                xmindRoot = updateNodeById(xmindRoot, selectedNodeId) { n ->
                                    val nextIdx = (MindBranchPalette.indexOf(n.color) + 1) % MindBranchPalette.size
                                    n.copy(color = MindBranchPalette[nextIdx])
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Palette, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cor")
                        }
                        if (selectedNodeId != xmindRoot.id) {
                            FilledTonalButton(
                                onClick = {
                                    xmindRoot = removeNodeById(xmindRoot, selectedNodeId)
                                    selectedNodeId = xmindRoot.id
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Delete, null, Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Prévia / Canvas interativo do Mapa Mental
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                panOffset += dragAmount
                            }
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        positioned.forEach { p ->
                            val parent = p.parentPos ?: return@forEach
                            val sx = parent.x + parent.w + panOffset.x
                            val sy = parent.y + parent.h / 2f + panOffset.y
                            val ex = p.x + panOffset.x
                            val ey = p.y + p.h / 2f + panOffset.y
                            val midX = (sx + ex) / 2f
                            val path = Path().apply {
                                moveTo(sx, sy)
                                cubicTo(midX, sy, midX, ey, ex, ey)
                            }
                            drawPath(path, Color(p.node.color), style = Stroke(width = 4f, cap = StrokeCap.Round))
                        }
                    }
                    positioned.forEach { p ->
                        val isSel = p.node.id == selectedNodeId
                        val nodeColor = Color(p.node.color)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (p.depth == 0) nodeColor else nodeColor.copy(alpha = 0.16f),
                            border = androidx.compose.foundation.BorderStroke(
                                if (isSel) 2.5.dp else 1.5.dp,
                                if (isSel) MaterialTheme.colorScheme.primary else nodeColor
                            ),
                            modifier = Modifier
                                .offset { IntOffset((p.x + panOffset.x).roundToInt(), (p.y + panOffset.y).roundToInt()) }
                                .width(with(androidx.compose.ui.platform.LocalDensity.current) { p.w.toDp() })
                                .height(with(androidx.compose.ui.platform.LocalDensity.current) { p.h.toDp() })
                                .pointerInput(p.node.id) {
                                    detectTapGestures(
                                        onTap = { selectedNodeId = p.node.id },
                                        onDoubleTap = {
                                            if (mode == MindMapMode.XMIND) {
                                                selectedNodeId = p.node.id
                                                editNodeDialog = p.node
                                            }
                                        }
                                    )
                                }
                        ) {
                            Box(Modifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    p.node.text,
                                    color = if (p.depth == 0) Color.White else MaterialTheme.colorScheme.onSurface,
                                    style = if (p.depth == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                                    fontWeight = if (p.depth <= 1) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = alsoInsertMarkdown, onCheckedChange = { alsoInsertMarkdown = it })
                    Text("Também inserir resumo Markdown no texto", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).clickable { alsoInsertMarkdown = !alsoInsertMarkdown })
                    Button(
                        onClick = {
                            val imgPath = renderMindMapBitmap(ctx, activeRoot)
                            val md = if (alsoInsertMarkdown) mindMapToMarkdown(activeRoot) else null
                            onInsert(imgPath, md)
                        }
                    ) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Inserir na nota")
                    }
                }
            }
        }
    }

    val editing = editNodeDialog
    if (editing != null) {
        var txt by remember(editing.id) { mutableStateOf(editing.text) }
        AlertDialog(
            onDismissRequest = { editNodeDialog = null },
            title = { Text("Editar tópico") },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    label = { Text("Texto do nó") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = txt.trim().ifEmpty { "Tópico" }
                    xmindRoot = updateNodeById(xmindRoot, editing.id) { it.copy(text = clean) }
                    editNodeDialog = null
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { editNodeDialog = null }) { Text("Cancelar") }
            }
        )
    }
}
