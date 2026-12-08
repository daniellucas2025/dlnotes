package com.daniellucas.dlnotes.mindmap

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/** Funções de renderização de alto desempenho em Canvas Compose para conexões, limites, resumos, formas e traços S Pen. */
object MindMapRenderer {

    fun drawBoundaries(
        scope: DrawScope,
        boundaries: List<NodeBoundary>,
        nodeById: Map<String, PositionedMindNode>,
    ) {
        boundaries.forEach { b ->
            val targets = b.nodeIds.mapNotNull { nodeById[it] }
            if (targets.isEmpty()) return@forEach
            val pad = 16f
            val left = targets.minOf { it.x } - pad
            val top = targets.minOf { it.y } - pad
            val right = targets.maxOf { it.x + it.width } + pad
            val bottom = targets.maxOf { it.y + it.height } + pad
            val col = Color(b.color)
            scope.drawRoundRect(
                color = col.copy(alpha = b.fillAlpha.coerceIn(0.05f, 0.35f)),
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                cornerRadius = CornerRadius(20f, 20f),
            )
            scope.drawRoundRect(
                color = col.copy(alpha = 0.75f),
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                cornerRadius = CornerRadius(20f, 20f),
                style = Stroke(
                    width = 2.2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                )
            )
        }
    }

    fun drawSummaries(
        scope: DrawScope,
        summaries: List<BranchSummary>,
        nodeById: Map<String, PositionedMindNode>,
    ) {
        summaries.forEach { s ->
            val targets = s.childIds.mapNotNull { nodeById[it] }
            if (targets.isEmpty()) return@forEach
            val right = targets.maxOf { it.x + it.width } + 14f
            val top = targets.minOf { it.y }
            val bottom = targets.maxOf { it.y + it.height }
            val midY = (top + bottom) / 2f
            val col = Color(s.color)
            val path = Path().apply {
                moveTo(right, top)
                lineTo(right + 14f, top + 6f)
                lineTo(right + 14f, bottom - 6f)
                lineTo(right, bottom)
                moveTo(right + 14f, midY)
                lineTo(right + 32f, midY)
            }
            scope.drawPath(path, color = col, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
            scope.drawRoundRect(
                color = col.copy(alpha = 0.16f),
                topLeft = Offset(right + 32f, midY - 16f),
                size = Size(max(86f, s.label.length * 8.5f + 20f), 32f),
                cornerRadius = CornerRadius(12f, 12f),
            )
            scope.drawRoundRect(
                color = col,
                topLeft = Offset(right + 32f, midY - 16f),
                size = Size(max(86f, s.label.length * 8.5f + 20f), 32f),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 1.6f),
            )
        }
    }

    fun drawTreeEdges(
        scope: DrawScope,
        layoutType: MindMapLayoutType,
        edgeStyle: EdgeStyle,
        edgeWidth: Float,
        nodes: List<PositionedMindNode>,
        visibleRect: Rect,
    ) {
        val rootNode = nodes.firstOrNull { it.depth == 0 }

        // Eixos estruturais limpos (evitam linhas cruzando tópicos na Espinha de Peixe, Linha do Tempo e Matriz)
        when (layoutType) {
            MindMapLayoutType.FISHBONE -> {
                if (rootNode != null) {
                    val minX = nodes.minOfOrNull { it.x } ?: 0f
                    val spineY = rootNode.y + rootNode.height / 2f
                    val spineCol = Color(rootNode.effectiveBranchColor)
                    scope.drawLine(
                        color = spineCol,
                        start = Offset(minX - 24f, spineY),
                        end = Offset(rootNode.x, spineY),
                        strokeWidth = edgeWidth * 1.45f,
                        cap = StrokeCap.Round,
                    )
                }
            }
            MindMapLayoutType.TIMELINE -> {
                if (rootNode != null) {
                    val milestones = nodes.filter { it.depth == 1 }
                    if (milestones.isNotEmpty()) {
                        val spineY = rootNode.y + rootNode.height / 2f
                        val startX = rootNode.x + rootNode.width
                        val endX = milestones.maxOf { it.x + it.width / 2f } + 18f
                        val spineCol = Color(rootNode.effectiveBranchColor)
                        scope.drawLine(
                            color = spineCol.copy(alpha = 0.78f),
                            start = Offset(startX, spineY),
                            end = Offset(endX, spineY),
                            strokeWidth = edgeWidth * 1.35f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
            MindMapLayoutType.MATRIX -> {
                if (rootNode != null) {
                    val cells = nodes.filter { it.depth == 1 }
                    val hasTwoCols = cells.any { it.side < 0 } && cells.any { it.side > 0 }
                    if (hasTwoCols && cells.isNotEmpty()) {
                        val trunkX = rootNode.x + rootNode.width / 2f
                        val startY = rootNode.y + rootNode.height
                        val endY = cells.maxOf { it.y + it.height / 2f }
                        scope.drawLine(
                            color = Color(rootNode.effectiveBranchColor).copy(alpha = 0.65f),
                            start = Offset(trunkX, startY),
                            end = Offset(trunkX, endY),
                            strokeWidth = edgeWidth * 1.15f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
            else -> Unit
        }

        val matrixHasTwoCols = layoutType == MindMapLayoutType.MATRIX &&
            nodes.any { it.depth == 1 && it.side < 0 } &&
            nodes.any { it.depth == 1 && it.side > 0 }

        nodes.forEach { p ->
            if (p.parentId == null) return@forEach
            val col = Color(p.effectiveBranchColor)

            // 1. Itens em lista vertical (subtópicos de Linha do Tempo, Espinha, Matriz, Comparação, Lista em Árvore)
            if (p.side == 3) {
                val childMidY = p.y + p.height / 2f
                val parentMidY = p.parentY + p.parentH / 2f
                val isAbove = childMidY < parentMidY
                val sx = p.parentX + 12f
                val sy = if (isAbove) p.parentY else p.parentY + p.parentH
                val ex = p.x
                val ey = childMidY
                val edgeBounds = Rect(min(sx, ex) - 24f, min(sy, ey) - 24f, max(sx, ex) + 24f, max(sy, ey) + 24f)
                if (!edgeBounds.overlaps(visibleRect)) return@forEach
                drawListConnector(scope, sx, sy, ex, ey, edgeStyle, col, edgeWidth)
                return@forEach
            }

            // 2. Marcos da Linha do Tempo conectados diretamente ao eixo horizontal (0 cruzamentos)
            if (layoutType == MindMapLayoutType.TIMELINE && p.depth == 1 && rootNode != null) {
                val spineY = rootNode.y + rootNode.height / 2f
                val anchorX = p.x + p.width / 2f
                val targetY = if (p.side < 0) p.y + p.height else p.y
                val edgeBounds = Rect(anchorX - 24f, min(spineY, targetY) - 24f, anchorX + 24f, max(spineY, targetY) + 24f)
                if (!edgeBounds.overlaps(visibleRect)) return@forEach
                drawStyledConnector(
                    scope = scope,
                    sx = anchorX,
                    sy = spineY,
                    ex = anchorX,
                    ey = targetY,
                    verticalFlow = true,
                    edgeStyle = edgeStyle,
                    col = col,
                    width = edgeWidth,
                    isPrimaryBranch = true,
                )
                scope.drawCircle(color = col, radius = max(5.5f, edgeWidth * 2.1f), center = Offset(anchorX, spineY))
                return@forEach
            }

            // 3. Quadrantes da Matriz 2x2 conectados pelo corredor central (0 cruzamentos)
            if (layoutType == MindMapLayoutType.MATRIX && p.depth == 1 && matrixHasTwoCols && rootNode != null) {
                val trunkX = rootNode.x + rootNode.width / 2f
                val ey = p.y + p.height / 2f
                val ex = if (p.side < 0) p.x + p.width else p.x
                val edgeBounds = Rect(min(trunkX, ex) - 24f, ey - 24f, max(trunkX, ex) + 24f, ey + 24f)
                if (!edgeBounds.overlaps(visibleRect)) return@forEach
                drawStyledConnector(
                    scope = scope,
                    sx = trunkX,
                    sy = ey,
                    ex = ex,
                    ey = ey,
                    verticalFlow = false,
                    edgeStyle = edgeStyle,
                    col = col,
                    width = edgeWidth,
                    isPrimaryBranch = true,
                )
                scope.drawCircle(color = col, radius = max(4f, edgeWidth * 1.4f), center = Offset(trunkX, ey))
                return@forEach
            }

            val sx: Float
            val sy: Float
            val ex: Float
            val ey: Float
            val verticalFlow: Boolean

            when {
                layoutType == MindMapLayoutType.VERTICAL_DOWN ||
                    layoutType == MindMapLayoutType.HIERARCHY_TREE ||
                    layoutType == MindMapLayoutType.ORG_CHART ||
                    layoutType == MindMapLayoutType.COMPARISON ||
                    layoutType == MindMapLayoutType.MATRIX -> {
                    sx = p.parentX + p.parentW / 2f
                    sy = p.parentY + p.parentH
                    ex = p.x + p.width / 2f
                    ey = p.y
                    verticalFlow = true
                }
                layoutType == MindMapLayoutType.FISHBONE -> {
                    if (p.depth == 1) {
                        val gapToRoot = ((rootNode?.x ?: (p.parentX)) - (p.x + p.width)).coerceAtLeast(16f)
                        sx = min((rootNode?.x ?: p.parentX) - 14f, p.x + p.width + min(38f, gapToRoot * 0.42f))
                        sy = p.parentY + p.parentH / 2f
                        ex = p.x + p.width / 2f
                        ey = if (p.side < 0) p.y + p.height else p.y
                        verticalFlow = true
                    } else {
                        sx = p.parentX + p.parentW / 2f
                        sy = p.parentY + p.parentH / 2f
                        ex = p.x + p.width
                        ey = p.y + p.height / 2f
                        verticalFlow = false
                    }
                }
                else -> {
                    val parentCenterX = p.parentX + p.parentW / 2f
                    val childCenterX = p.x + p.width / 2f
                    if (childCenterX >= parentCenterX) {
                        sx = p.parentX + p.parentW
                        ex = p.x
                    } else {
                        sx = p.parentX
                        ex = p.x + p.width
                    }
                    sy = p.parentY + p.parentH / 2f
                    ey = p.y + p.height / 2f
                    verticalFlow = false
                }
            }

            // Culling de viewport
            val edgeBounds = Rect(min(sx, ex) - 30f, min(sy, ey) - 30f, max(sx, ex) + 30f, max(sy, ey) + 30f)
            if (!edgeBounds.overlaps(visibleRect)) return@forEach

            drawStyledConnector(
                scope = scope,
                sx = sx,
                sy = sy,
                ex = ex,
                ey = ey,
                verticalFlow = verticalFlow,
                edgeStyle = edgeStyle,
                col = col,
                width = edgeWidth,
                isPrimaryBranch = p.depth == 1,
            )
        }
    }

    private fun drawListConnector(
        scope: DrawScope,
        sx: Float,
        sy: Float,
        ex: Float,
        ey: Float,
        edgeStyle: EdgeStyle,
        col: Color,
        width: Float,
    ) {
        val path = Path()
        val dx = ex - sx
        val dy = ey - sy
        val radius = min(10f, min(abs(dx), abs(dy)) * 0.5f)
        when (edgeStyle) {
            EdgeStyle.STRAIGHT -> {
                path.moveTo(sx, sy)
                path.lineTo(sx, ey)
                path.lineTo(ex, ey)
            }
            EdgeStyle.ORTHOGONAL -> {
                path.moveTo(sx, sy)
                path.lineTo(sx, ey)
                path.lineTo(ex, ey)
            }
            EdgeStyle.ROUNDED_ORTHOGONAL -> {
                path.moveTo(sx, sy)
                if (radius > 1f) {
                    path.lineTo(sx, ey - sign(dy) * radius)
                    path.quadraticTo(sx, ey, sx + sign(dx) * radius, ey)
                } else {
                    path.lineTo(sx, ey)
                }
                path.lineTo(ex, ey)
            }
            EdgeStyle.CURVED_BEZIER, EdgeStyle.ORGANIC_TAPERED -> {
                path.moveTo(sx, sy)
                path.quadraticTo(sx, ey, ex, ey)
            }
        }
        scope.drawPath(path, color = col, style = Stroke(width = width, cap = StrokeCap.Round))
    }

    private fun drawStyledConnector(
        scope: DrawScope,
        sx: Float,
        sy: Float,
        ex: Float,
        ey: Float,
        verticalFlow: Boolean,
        edgeStyle: EdgeStyle,
        col: Color,
        width: Float,
        isPrimaryBranch: Boolean,
    ) {
        when (edgeStyle) {
            EdgeStyle.STRAIGHT -> {
                scope.drawLine(
                    color = col,
                    start = Offset(sx, sy),
                    end = Offset(ex, ey),
                    strokeWidth = width,
                    cap = StrokeCap.Round,
                )
            }
            EdgeStyle.ORTHOGONAL -> {
                val path = Path().apply {
                    moveTo(sx, sy)
                    if (verticalFlow) {
                        val midY = (sy + ey) / 2f
                        lineTo(sx, midY)
                        lineTo(ex, midY)
                        lineTo(ex, ey)
                    } else {
                        val midX = (sx + ex) / 2f
                        lineTo(midX, sy)
                        lineTo(midX, ey)
                        lineTo(ex, ey)
                    }
                }
                scope.drawPath(path, color = col, style = Stroke(width = width, cap = StrokeCap.Round))
            }
            EdgeStyle.ROUNDED_ORTHOGONAL -> {
                val dx = ex - sx
                val dy = ey - sy
                val r = min(14f, min(abs(dx) * 0.45f, abs(dy) * 0.45f))
                val path = Path().apply {
                    moveTo(sx, sy)
                    if (r < 1.5f) {
                        lineTo(ex, ey)
                    } else if (verticalFlow) {
                        val midY = (sy + ey) / 2f
                        val syDir = sign(dy)
                        val sxDir = sign(dx)
                        lineTo(sx, midY - syDir * r)
                        quadraticTo(sx, midY, sx + sxDir * r, midY)
                        lineTo(ex - sxDir * r, midY)
                        quadraticTo(ex, midY, ex, midY + syDir * r)
                        lineTo(ex, ey)
                    } else {
                        val midX = (sx + ex) / 2f
                        val sxDir = sign(dx)
                        val syDir = sign(dy)
                        lineTo(midX - sxDir * r, sy)
                        quadraticTo(midX, sy, midX, sy + syDir * r)
                        lineTo(midX, ey - syDir * r)
                        quadraticTo(midX, ey, midX + sxDir * r, ey)
                        lineTo(ex, ey)
                    }
                }
                scope.drawPath(path, color = col, style = Stroke(width = width, cap = StrokeCap.Round))
            }
            EdgeStyle.ORGANIC_TAPERED -> {
                val startHalf = width * if (isPrimaryBranch) 1.55f else 0.95f
                val endHalf = (width * 0.42f).coerceAtLeast(0.9f)
                val dist = hypot(ex - sx, ey - sy)
                if (dist < 4f) {
                    scope.drawLine(col, Offset(sx, sy), Offset(ex, ey), strokeWidth = width, cap = StrokeCap.Round)
                    return
                }
                val path = Path()
                if (verticalFlow) {
                    val midY = (sy + ey) / 2f
                    path.moveTo(sx - startHalf, sy)
                    path.cubicTo(sx - startHalf * 0.65f, midY, ex - endHalf, midY, ex - endHalf, ey)
                    path.lineTo(ex + endHalf, ey)
                    path.cubicTo(ex + endHalf, midY, sx + startHalf * 0.65f, midY, sx + startHalf, sy)
                    path.close()
                } else {
                    val midX = (sx + ex) / 2f
                    path.moveTo(sx, sy - startHalf)
                    path.cubicTo(midX, sy - startHalf * 0.65f, midX, ey - endHalf, ex, ey - endHalf)
                    path.lineTo(ex, ey + endHalf)
                    path.cubicTo(midX, ey + endHalf, midX, sy + startHalf * 0.65f, sx, sy + startHalf)
                    path.close()
                }
                scope.drawPath(path, color = col, style = Fill)
            }
            EdgeStyle.CURVED_BEZIER -> {
                val path = Path().apply {
                    moveTo(sx, sy)
                    if (verticalFlow) {
                        val midY = (sy + ey) / 2f
                        cubicTo(sx, midY, ex, midY, ex, ey)
                    } else {
                        val midX = (sx + ex) / 2f
                        cubicTo(midX, sy, midX, ey, ex, ey)
                    }
                }
                scope.drawPath(path, color = col, style = Stroke(width = width, cap = StrokeCap.Round))
            }
        }
    }

    fun drawCrossConnections(
        scope: DrawScope,
        connections: List<CrossConnection>,
        nodeById: Map<String, PositionedMindNode>,
    ) {
        connections.forEach { c ->
            val from = nodeById[c.fromNodeId] ?: return@forEach
            val to = nodeById[c.toNodeId] ?: return@forEach
            val sx = from.x + from.width / 2f
            val sy = from.y + from.height / 2f
            val ex = to.x + to.width / 2f
            val ey = to.y + to.height / 2f
            val cx = (sx + ex) / 2f + c.controlOffsetX
            val cy = (sy + ey) / 2f + c.controlOffsetY

            val path = Path().apply {
                moveTo(sx, sy)
                quadraticTo(cx, cy, ex, ey)
            }
            val col = Color(c.color)
            scope.drawPath(
                path = path,
                color = col,
                style = Stroke(
                    width = 2.4f,
                    cap = StrokeCap.Round,
                    pathEffect = if (c.dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) else null,
                )
            )
            // Ponta da seta
            val angle = atan2((ey - cy).toDouble(), (ex - cx).toDouble()).toFloat()
            val arrowLen = 12f
            val a1 = angle + 2.6f
            val a2 = angle - 2.6f
            val arrow = Path().apply {
                moveTo(ex, ey)
                lineTo(ex + cos(a1) * arrowLen, ey + sin(a1) * arrowLen)
                moveTo(ex, ey)
                lineTo(ex + cos(a2) * arrowLen, ey + sin(a2) * arrowLen)
            }
            scope.drawPath(arrow, color = col, style = Stroke(width = 2.4f, cap = StrokeCap.Round))
        }
    }

    fun drawNodeShapeBackground(
        scope: DrawScope,
        pos: PositionedMindNode,
        fill: Color,
        border: Color,
        borderWidth: Float,
        isSelected: Boolean,
        isDropTarget: Boolean,
        isSearchMatch: Boolean,
    ) {
        val x = pos.x
        val y = pos.y
        val w = pos.width
        val h = pos.height

        val highlightBorder = when {
            isDropTarget -> Color(0xFF10B981)
            isSelected -> Color(0xFF2563EB)
            isSearchMatch -> Color(0xFFF59E0B)
            else -> border
        }
        val effStroke = if (isSelected || isDropTarget || isSearchMatch) max(borderWidth, 3.2f) else borderWidth

        when (pos.node.style.shape) {
            NodeShape.RECTANGLE -> {
                scope.drawRect(fill, Offset(x, y), Size(w, h))
                scope.drawRect(highlightBorder, Offset(x, y), Size(w, h), style = Stroke(effStroke))
            }
            NodeShape.PILL -> {
                val r = h / 2f
                scope.drawRoundRect(fill, Offset(x, y), Size(w, h), CornerRadius(r, r))
                scope.drawRoundRect(highlightBorder, Offset(x, y), Size(w, h), CornerRadius(r, r), style = Stroke(effStroke))
            }
            NodeShape.UNDERLINE -> {
                scope.drawRect(fill.copy(alpha = 0.08f), Offset(x, y), Size(w, h))
                scope.drawLine(highlightBorder, Offset(x, y + h), Offset(x + w, y + h), strokeWidth = effStroke + 1f)
            }
            NodeShape.ELLIPSE -> {
                scope.drawOval(fill, Offset(x, y), Size(w, h))
                scope.drawOval(highlightBorder, Offset(x, y), Size(w, h), style = Stroke(effStroke))
            }
            NodeShape.DIAMOND -> {
                val path = Path().apply {
                    moveTo(x + w / 2f, y)
                    lineTo(x + w, y + h / 2f)
                    lineTo(x + w / 2f, y + h)
                    lineTo(x, y + h / 2f)
                    close()
                }
                scope.drawPath(path, fill, style = Fill)
                scope.drawPath(path, highlightBorder, style = Stroke(effStroke))
            }
            NodeShape.HEXAGON -> {
                val dx = min(18f, w * 0.14f)
                val path = Path().apply {
                    moveTo(x + dx, y)
                    lineTo(x + w - dx, y)
                    lineTo(x + w, y + h / 2f)
                    lineTo(x + w - dx, y + h)
                    lineTo(x + dx, y + h)
                    lineTo(x, y + h / 2f)
                    close()
                }
                scope.drawPath(path, fill, style = Fill)
                scope.drawPath(path, highlightBorder, style = Stroke(effStroke))
            }
            NodeShape.ROUNDED_RECT -> {
                scope.drawRoundRect(fill, Offset(x, y), Size(w, h), CornerRadius(14f, 14f))
                scope.drawRoundRect(highlightBorder, Offset(x, y), Size(w, h), CornerRadius(14f, 14f), style = Stroke(effStroke))
            }
        }
    }

    fun drawInkStrokes(scope: DrawScope, strokes: List<MindMapInkStroke>) {
        strokes.forEach { st ->
            if (st.points.size < 2) return@forEach
            val path = Path().apply {
                moveTo(st.points.first().x, st.points.first().y)
                st.points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            scope.drawPath(
                path = path,
                color = Color(st.color).copy(alpha = st.alpha),
                style = Stroke(width = st.width, cap = StrokeCap.Round),
            )
        }
    }
}
