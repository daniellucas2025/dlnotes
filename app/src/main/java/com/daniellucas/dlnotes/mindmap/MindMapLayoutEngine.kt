package com.daniellucas.dlnotes.mindmap

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class PositionedMindNode(
    val node: MindMapNode,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val depth: Int,
    val parentId: String? = null,
    val parentX: Float = 0f,
    val parentY: Float = 0f,
    val parentW: Float = 0f,
    val parentH: Float = 0f,
    /** 1 = direita/baixo, -1 = esquerda/cima, 3/-3 = item de lista (conexão em cotovelo). */
    val side: Int = 1,
    val effectiveBranchColor: Int = DefaultBranchPalette[0],
)

data class MindMapLayoutResult(
    val nodes: List<PositionedMindNode>,
    val nodeById: Map<String, PositionedMindNode>,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
) {
    val contentWidth: Float get() = (maxX - minX).coerceAtLeast(320f)
    val contentHeight: Float get() = (maxY - minY).coerceAtLeast(240f)
}

/**
 * Métricas visuais (em dp/sp) compartilhadas entre o medidor de tópicos e o canvas.
 * Mantê-las num único lugar garante que a caixa do tópico sempre se ajuste ao texto renderizado.
 */
object MindMapNodeMetrics {
    const val PAD_H = 12f
    const val PAD_V = 8f
    const val GAP = 4f
    const val TASK_ICON = 16f
    const val PRIORITY_DOT = 8f
    const val ATTACH_ICON = 13f
    const val META_FONT_SP = 10f
    const val LINE_HEIGHT_MULT = 1.3f
    /** Largura máxima do texto antes de quebrar a linha automaticamente (dp). */
    const val AUTO_MAX_TEXT_W = 260f
    const val MIN_W = 64f
    const val MIN_H = 36f
    const val SLACK = 4f
    const val IMAGE_THUMB_H = 52f

    fun hasImageAttachment(node: MindMapNode): Boolean =
        node.attachments.any { it.kind == "IMAGE" }

    fun fontSp(node: MindMapNode, depth: Int): Float =
        if (depth == 0) max(node.style.fontSizeSp, 16f) else node.style.fontSizeSp

    fun isBold(node: MindMapNode, depth: Int): Boolean = depth == 0 || node.style.bold

    fun displayText(node: MindMapNode): String {
        val prefix = node.emojis.firstOrNull()?.let { "$it " } ?: ""
        return prefix + node.text.ifBlank { " " }
    }

    fun commentsLabel(node: MindMapNode): String? =
        if (node.comments.isNotEmpty()) "💬${node.comments.size}" else null

    fun hasAttachBadge(node: MindMapNode): Boolean =
        node.noteBody.isNotBlank() || node.attachments.isNotEmpty()

    fun hasPriorityDot(node: MindMapNode): Boolean = node.task?.priority in 1..3

    /** Largura (em dp) ocupada pelos ícones/badges da linha principal, incluindo os espaçamentos. */
    fun badgesWidthDp(node: MindMapNode, commentsLabelWidthDp: Float): Float {
        var w = 0f
        if (node.task != null) w += TASK_ICON + GAP
        if (hasPriorityDot(node)) w += PRIORITY_DOT + GAP
        if (commentsLabel(node) != null) w += commentsLabelWidthDp + GAP
        if (hasAttachBadge(node)) w += ATTACH_ICON + GAP
        return w
    }
}

/** Mede o tamanho de um tópico em unidades do mundo (pixels do canvas em zoom 100%). */
interface MindMapNodeMeasurer {
    /** Quantos pixels de mundo correspondem a 1dp. */
    val unit: Float
    fun measure(node: MindMapNode, depth: Int): Pair<Float, Float>
}

/** Medidor puro aproximado (usado em testes e exportações sem acesso ao sistema de texto do Android). */
object HeuristicNodeMeasurer : MindMapNodeMeasurer {
    override val unit: Float = 1f

    override fun measure(node: MindMapNode, depth: Int): Pair<Float, Float> {
        val m = MindMapNodeMetrics
        val font = m.fontSp(node, depth)
        val charW = font * 0.6f
        val lineH = font * m.LINE_HEIGHT_MULT
        val commentsW = m.commentsLabel(node)?.let { it.length * m.META_FONT_SP * 0.62f } ?: 0f
        val badges = m.badgesWidthDp(node, commentsW)
        val maxTextW = node.style.fixedWidthDp?.let { (it - m.PAD_H * 2f - badges - m.SLACK).coerceAtLeast(40f) }
            ?: m.AUTO_MAX_TEXT_W
        var widest = 0f
        var lineCount = 0
        m.displayText(node).lines().forEach { line ->
            val lw = max(1, line.length) * charW
            if (lw <= maxTextW) {
                widest = max(widest, lw)
                lineCount += 1
            } else {
                widest = maxTextW
                lineCount += ceil(lw / maxTextW).toInt()
            }
        }
        val textH = lineCount.coerceAtLeast(1) * lineH
        val metaH = if (node.tags.isNotEmpty()) m.META_FONT_SP * m.LINE_HEIGHT_MULT else 0f
        val imgH = if (m.hasImageAttachment(node)) m.IMAGE_THUMB_H + 4f else 0f
        val rowH = max(textH, if (node.task != null) m.TASK_ICON else 0f)
        val autoW = max(widest + badges + m.PAD_H * 2f + m.SLACK, if (m.hasImageAttachment(node)) 120f else 0f)
        val w = max(node.style.fixedWidthDp ?: 0f, autoW).coerceAtLeast(m.MIN_W)
        val h = (rowH + metaH + imgH + m.PAD_V * 2f + 2f).coerceAtLeast(m.MIN_H)
        return w to h
    }
}

/**
 * Motor de layout para todas as 11 estruturas do módulo de mapas mentais.
 * O cálculo é puro (sem estado de UI), podendo rodar em Dispatchers.Default para mapas grandes.
 * Todas as estruturas reservam espaço pelo tamanho real de cada sub-árvore, evitando sobreposição.
 */
object MindMapLayoutEngine {

    fun compute(
        doc: MindMapDocument,
        measurer: MindMapNodeMeasurer = HeuristicNodeMeasurer,
    ): MindMapLayoutResult {
        val u = measurer.unit
        val hGap = doc.theme.nodeSpacingH.coerceIn(28f, 160f) * u
        val vGap = doc.theme.nodeSpacingV.coerceIn(10f, 90f) * u
        val palette = doc.theme.paletteColors.ifEmpty { DefaultBranchPalette }
        val run = LayoutRun(measurer, palette, u)

        val raw = when (doc.layout) {
            MindMapLayoutType.CLASSIC -> run.classic(doc.root, hGap, vGap)
            MindMapLayoutType.HORIZONTAL_RIGHT -> run.horizontal(doc.root, hGap, vGap)
            MindMapLayoutType.LOGICAL -> run.horizontal(doc.root, hGap * 0.9f, vGap * 0.85f)
            MindMapLayoutType.VERTICAL_DOWN -> run.vertical(doc.root, hGap * 0.6f, vGap * 1.6f, orthogonal = false)
            MindMapLayoutType.HIERARCHY_TREE -> run.vertical(doc.root, hGap * 0.65f, vGap * 1.7f, orthogonal = true)
            MindMapLayoutType.ORG_CHART -> run.vertical(doc.root, hGap * 0.7f, vGap * 1.9f, orthogonal = true)
            MindMapLayoutType.FISHBONE -> run.fishbone(doc.root, hGap, vGap)
            MindMapLayoutType.TIMELINE -> run.timeline(doc.root, hGap, vGap)
            MindMapLayoutType.MATRIX -> run.matrix(doc.root, hGap, vGap)
            MindMapLayoutType.COMPARISON -> run.comparison(doc.root, hGap, vGap)
            MindMapLayoutType.TREE_DIAGRAM -> run.treeDiagram(doc.root, hGap, vGap)
        }

        if (raw.isEmpty()) {
            return MindMapLayoutResult(emptyList(), emptyMap(), 0f, 0f, 400f, 300f)
        }

        // Apenas o tópico central translada o mapa inteiro; ramos e subtópicos seguem 100% o motor
        // estruturado para garantir 0 cruzamentos de linhas e 0 sobreposições de tópicos.
        val rootOx = doc.root.manualOffsetX
        val rootOy = doc.root.manualOffsetY
        val withManual = if (rootOx == 0f && rootOy == 0f) {
            raw
        } else {
            raw.map { p -> p.copy(x = p.x + rootOx, y = p.y + rootOy) }
        }
        val byId = withManual.associateBy { it.node.id }
        val resolved = withManual.map { p ->
            val parent = p.parentId?.let { byId[it] }
            if (parent != null) {
                p.copy(
                    parentX = parent.x,
                    parentY = parent.y,
                    parentW = parent.width,
                    parentH = parent.height,
                )
            } else p
        }

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        resolved.forEach { p ->
            minX = min(minX, p.x)
            minY = min(minY, p.y)
            maxX = max(maxX, p.x + p.width)
            maxY = max(maxY, p.y + p.height)
        }
        val pad = 80f * u
        return MindMapLayoutResult(
            nodes = resolved,
            nodeById = resolved.associateBy { it.node.id },
            minX = minX - pad,
            minY = minY - pad,
            maxX = maxX + pad,
            maxY = maxY + pad,
        )
    }
}

private class LayoutRun(
    private val measurer: MindMapNodeMeasurer,
    private val palette: List<Int>,
    private val u: Float,
) {
    private val sizeCache = HashMap<String, Pair<Float, Float>>()
    private val subHCache = HashMap<String, Float>()
    private val subWCache = HashMap<String, Float>()

    private data class ListItem(
        val node: MindMapNode,
        val depth: Int,
        val parentId: String?,
        val level: Int,
        val color: Int,
    )

    fun size(n: MindMapNode, depth: Int): Pair<Float, Float> =
        sizeCache.getOrPut("${n.id}#$depth") { measurer.measure(n, depth) }

    private fun visible(n: MindMapNode): List<MindMapNode> = if (n.collapsed) emptyList() else n.children

    private fun branchColor(node: MindMapNode, depth: Int, topIdx: Int, inherited: Int): Int =
        node.style.branchColor ?: if (depth == 1) palette[topIdx % palette.size] else inherited

    private fun rootColor(root: MindMapNode): Int = root.style.fillColor ?: root.style.branchColor ?: palette[0]

    // ---------- Árvores horizontais (Clássico, Direita, Lógico) ----------

    private fun subtreeH(n: MindMapNode, depth: Int, vGap: Float): Float =
        subHCache.getOrPut(n.id) {
            val h = size(n, depth).second + vGap
            val vc = visible(n)
            if (vc.isEmpty()) h else max(h, vc.sumOf { subtreeH(it, depth + 1, vGap).toDouble() }.toFloat())
        }

    private fun placeHorizontal(
        out: MutableList<PositionedMindNode>,
        n: MindMapNode,
        anchorX: Float,
        topY: Float,
        depth: Int,
        parentId: String?,
        col: Int,
        dir: Int,
        hGap: Float,
        vGap: Float,
    ) {
        val (w, h) = size(n, depth)
        val sH = subtreeH(n, depth, vGap)
        val x = if (dir > 0) anchorX else anchorX - w
        val y = topY + sH / 2f - h / 2f
        out += PositionedMindNode(n, x, y, w, h, depth, parentId, side = dir, effectiveBranchColor = col)
        val vc = visible(n)
        if (vc.isEmpty()) return
        val childrenH = vc.sumOf { subtreeH(it, depth + 1, vGap).toDouble() }.toFloat()
        var cY = topY + (sH - childrenH) / 2f
        val nextX = if (dir > 0) x + w + hGap else x - hGap
        vc.forEachIndexed { idx, child ->
            val cCol = if (depth == 0) branchColor(child, 1, idx, col) else (child.style.branchColor ?: col)
            placeHorizontal(out, child, nextX, cY, depth + 1, n.id, cCol, dir, hGap, vGap)
            cY += subtreeH(child, depth + 1, vGap)
        }
    }

    fun classic(root: MindMapNode, hGap: Float, vGap: Float): List<PositionedMindNode> {
        val out = mutableListOf<PositionedMindNode>()
        val (rw, rh) = size(root, 0)
        val rootPos = PositionedMindNode(root, -rw / 2f, -rh / 2f, rw, rh, 0, null, effectiveBranchColor = rootColor(root))
        out += rootPos
        val children = visible(root)
        if (children.isEmpty()) return out

        val half = (children.size + 1) / 2
        val right = mutableListOf<Pair<Int, MindMapNode>>()
        val left = mutableListOf<Pair<Int, MindMapNode>>()
        children.forEachIndexed { i, c ->
            when {
                c.style.preferredSide > 0 -> right += i to c
                c.style.preferredSide < 0 -> left += i to c
                i < half -> right += i to c
                else -> left += i to c
            }
        }

        fun placeSide(items: List<Pair<Int, MindMapNode>>, dir: Int) {
            val totalH = items.sumOf { subtreeH(it.second, 1, vGap).toDouble() }.toFloat()
            var curY = -totalH / 2f
            val anchorX = if (dir > 0) rootPos.x + rw + hGap * 1.2f else rootPos.x - hGap * 1.2f
            items.forEach { (idx, child) ->
                val col = branchColor(child, 1, idx, palette[0])
                placeHorizontal(out, child, anchorX, curY, 1, root.id, col, dir, hGap, vGap)
                curY += subtreeH(child, 1, vGap)
            }
        }
        placeSide(right, 1)
        placeSide(left, -1)
        return out
    }

    fun horizontal(root: MindMapNode, hGap: Float, vGap: Float): List<PositionedMindNode> {
        val out = mutableListOf<PositionedMindNode>()
        val sH = subtreeH(root, 0, vGap)
        placeHorizontal(out, root, 0f, -sH / 2f, 0, null, rootColor(root), 1, hGap, vGap)
        return out
    }

    // ---------- Árvores verticais (Para baixo, Hierarquia, Organograma) ----------

    private fun subtreeW(n: MindMapNode, depth: Int, hGap: Float): Float =
        subWCache.getOrPut(n.id) {
            val w = size(n, depth).first + hGap
            val vc = visible(n)
            if (vc.isEmpty()) w else max(w, vc.sumOf { subtreeW(it, depth + 1, hGap).toDouble() }.toFloat())
        }

    fun vertical(root: MindMapNode, hGap: Float, vGap: Float, orthogonal: Boolean): List<PositionedMindNode> {
        val out = mutableListOf<PositionedMindNode>()
        fun place(n: MindMapNode, leftX: Float, y: Float, depth: Int, parentId: String?, col: Int) {
            val (w, h) = size(n, depth)
            val totalW = subtreeW(n, depth, hGap)
            val x = leftX + totalW / 2f - w / 2f
            out += PositionedMindNode(n, x, y, w, h, depth, parentId, side = if (orthogonal) 2 else 1, effectiveBranchColor = col)
            val vc = visible(n)
            if (vc.isEmpty()) return
            val childrenW = vc.sumOf { subtreeW(it, depth + 1, hGap).toDouble() }.toFloat()
            var curX = leftX + (totalW - childrenW) / 2f
            vc.forEachIndexed { idx, child ->
                val cCol = if (depth == 0) branchColor(child, 1, idx, col) else (child.style.branchColor ?: col)
                place(child, curX, y + h + vGap, depth + 1, n.id, cCol)
                curX += subtreeW(child, depth + 1, hGap)
            }
        }
        place(root, -subtreeW(root, 0, hGap) / 2f, 0f, 0, null, rootColor(root))
        return out
    }

    // ---------- Blocos em lista (usados por Espinha de peixe, Linha do tempo, Matriz, Comparação e Árvore) ----------

    private fun collectList(header: MindMapNode, headerDepth: Int, parentId: String?, headerColor: Int): List<ListItem> {
        val items = mutableListOf<ListItem>()
        fun walk(n: MindMapNode, d: Int, pid: String?, level: Int, col: Int) {
            items += ListItem(n, d, pid, level, col)
            visible(n).forEachIndexed { i, c ->
                val cc = c.style.branchColor ?: if (d == 0) palette[i % palette.size] else col
                walk(c, d + 1, n.id, level + 1, cc)
            }
        }
        walk(header, headerDepth, parentId, 0, headerColor)
        return items
    }

    private fun listBlockSize(items: List<ListItem>, indent: Float, gap: Float): Pair<Float, Float> {
        var w = 0f
        var h = 0f
        items.forEachIndexed { i, it ->
            val (iw, ih) = size(it.node, it.depth)
            w = max(w, it.level * indent + iw)
            h += ih + if (i > 0) gap else 0f
        }
        return w to h
    }

    /**
     * Posiciona um bloco em lista. Com [dirY] >= 0 o cabeçalho fica no topo e os itens descem;
     * com [dirY] < 0 o cabeçalho fica embaixo (perto do eixo) e os itens ficam acima em ordem de leitura.
     */
    private fun placeList(
        out: MutableList<PositionedMindNode>,
        items: List<ListItem>,
        leftX: Float,
        anchorY: Float,
        dirY: Int,
        indent: Float,
        gap: Float,
        headerSide: Int,
    ) {
        if (items.isEmpty()) return
        fun emit(it: ListItem, y: Float, isHeader: Boolean) {
            val (w, h) = size(it.node, it.depth)
            out += PositionedMindNode(
                node = it.node,
                x = leftX + it.level * indent,
                y = y,
                width = w,
                height = h,
                depth = it.depth,
                parentId = it.parentId,
                side = if (isHeader) headerSide else 3,
                effectiveBranchColor = it.color,
            )
        }
        if (dirY >= 0) {
            var y = anchorY
            items.forEachIndexed { i, it ->
                emit(it, y, i == 0)
                y += size(it.node, it.depth).second + gap
            }
        } else {
            val total = listBlockSize(items, indent, gap).second
            var y = anchorY - total
            items.drop(1).forEach { it ->
                emit(it, y, false)
                y += size(it.node, it.depth).second + gap
            }
            val header = items.first()
            emit(header, anchorY - size(header.node, header.depth).second, true)
        }
    }

    fun fishbone(root: MindMapNode, hGap: Float, vGap: Float): List<PositionedMindNode> {
        val out = mutableListOf<PositionedMindNode>()
        val (rw, rh) = size(root, 0)
        out += PositionedMindNode(root, 0f, -rh / 2f, rw, rh, 0, null, side = 1, effectiveBranchColor = rootColor(root))

        val indent = 22f * u
        val gap = vGap * 0.6f
        val axisGap = max(rh / 2f, 18f * u) + vGap
        var curRight = -hGap * 1.6f
        visible(root).chunked(2).forEachIndexed { slot, pair ->
            val blocks = pair.mapIndexed { j, bone ->
                val idx = slot * 2 + j
                val col = branchColor(bone, 1, idx, palette[0])
                val items = collectList(bone, 1, root.id, col)
                Triple(idx, items, listBlockSize(items, indent, gap))
            }
            val slotW = blocks.maxOf { it.third.first }
            val leftX = curRight - slotW
            blocks.forEach { (idx, items, _) ->
                val dirY = if (idx % 2 == 0) -1 else 1
                placeList(out, items, leftX, if (dirY < 0) -axisGap else axisGap, dirY, indent, gap, headerSide = dirY)
            }
            curRight = leftX - hGap * 1.4f
        }
        return out
    }

    fun timeline(root: MindMapNode, hGap: Float, vGap: Float): List<PositionedMindNode> {
        val out = mutableListOf<PositionedMindNode>()
        val (rw, rh) = size(root, 0)
        out += PositionedMindNode(root, 0f, -rh / 2f, rw, rh, 0, null, effectiveBranchColor = rootColor(root))

        val indent = 20f * u
        val gap = vGap * 0.6f
        val axisGap = 20f * u + vGap * 0.6f
        var curX = rw + hGap
        val nextFree = floatArrayOf(curX, curX)
        visible(root).forEachIndexed { idx, milestone ->
            val dirY = if (idx % 2 == 0) -1 else 1
            val s = if (dirY < 0) 0 else 1
            val col = branchColor(milestone, 1, idx, palette[0])
            val items = collectList(milestone, 1, root.id, col)
            val block = listBlockSize(items, indent, gap)
            val x = max(curX, nextFree[s])
            placeList(out, items, x, if (dirY < 0) -axisGap else axisGap, dirY, indent, gap, headerSide = dirY)
            nextFree[s] = x + block.first + hGap
            curX = x + size(milestone, 1).first * 0.5f + hGap * 0.5f
        }
        return out
    }

    fun matrix(root: MindMapNode, hGap: Float, vGap: Float): List<PositionedMindNode> {
        val out = mutableListOf<PositionedMindNode>()
        val (rw, rh) = size(root, 0)
        val children = visible(root)
        val indent = 18f * u
        val gap = vGap * 0.6f
        val n = children.size
        val cols = when {
            n <= 1 -> 1
            n <= 4 -> 2
            else -> ceil(sqrt(n.toDouble())).toInt()
        }
        val blocks = children.mapIndexed { idx, cell ->
            val col = branchColor(cell, 1, idx, palette[0])
            val items = collectList(cell, 1, root.id, col)
            items to listBlockSize(items, indent, gap)
        }
        val rows = if (n == 0) 0 else ceil(n / cols.toDouble()).toInt()
        val colW = FloatArray(cols)
        val rowH = FloatArray(rows.coerceAtLeast(1))
        blocks.forEachIndexed { i, (_, b) ->
            colW[i % cols] = max(colW[i % cols], b.first)
            rowH[i / cols] = max(rowH[i / cols], b.second)
        }
        val gridW = colW.sum() + hGap * (cols - 1).coerceAtLeast(0)
        val rootCenterX = if (cols == 2) colW[0] + hGap / 2f else gridW / 2f
        out += PositionedMindNode(root, rootCenterX - rw / 2f, -rh - vGap * 2f, rw, rh, 0, null, effectiveBranchColor = rootColor(root))

        var y0 = 0f
        for (r in 0 until rows) {
            var x0 = 0f
            for (c in 0 until cols) {
                val i = r * cols + c
                if (i >= n) break
                val sideHint = if (cols == 2) (if (c == 0) -1 else 1) else 1
                placeList(out, blocks[i].first, x0, y0, 1, indent, gap, headerSide = sideHint)
                x0 += colW[c] + hGap
            }
            y0 += rowH[r] + vGap * 1.5f
        }
        return out
    }

    fun comparison(root: MindMapNode, hGap: Float, vGap: Float): List<PositionedMindNode> {
        val out = mutableListOf<PositionedMindNode>()
        val (rw, rh) = size(root, 0)
        val children = visible(root)
        val indent = 18f * u
        val gap = vGap * 0.6f
        val blocks = children.mapIndexed { idx, sideNode ->
            val col = branchColor(sideNode, 1, idx, palette[0])
            val items = collectList(sideNode, 1, root.id, col)
            items to listBlockSize(items, indent, gap)
        }
        val totalW = blocks.sumOf { it.second.first.toDouble() }.toFloat() + hGap * (blocks.size - 1).coerceAtLeast(0)
        out += PositionedMindNode(root, totalW / 2f - rw / 2f, 0f, rw, rh, 0, null, effectiveBranchColor = rootColor(root))
        var x0 = 0f
        val startY = rh + vGap * 1.8f
        blocks.forEach { (items, b) ->
            placeList(out, items, x0, startY, 1, indent, gap, headerSide = 1)
            x0 += b.first + hGap
        }
        return out
    }

    fun treeDiagram(root: MindMapNode, hGap: Float, vGap: Float): List<PositionedMindNode> {
        val out = mutableListOf<PositionedMindNode>()
        val items = collectList(root, 0, null, rootColor(root))
        placeList(out, items, 0f, 0f, 1, 28f * u + hGap * 0.35f, vGap * 0.6f, headerSide = 1)
        return out
    }
}
