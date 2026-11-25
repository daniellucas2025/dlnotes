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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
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
        if (layoutType == MindMapLayoutType.FISHBONE) {
            val root = nodes.firstOrNull { it.depth == 0 }
            if (root != null) {
                val minX = nodes.minOfOrNull { it.x } ?: 0f
                val spineY = root.y + root.height / 2f
                scope.drawLine(
                    color = Color(root.effectiveBranchColor),
                    start = Offset(minX - 24f, spineY),
                    end = Offset(root.x, spineY),
                    strokeWidth = edgeWidth * 1.4f,
                    cap = StrokeCap.Round,
                )
            }
        }

        nodes.forEach { p ->
            if (p.parentId == null) return@forEach
            val sx: Float
            val sy: Float
            val ex: Float
            val ey: Float

            when {
                p.side == 3 -> {
                    sx = p.parentX + 10f
                    sy = p.parentY + p.parentH
                    ex = p.x
                    ey = p.y + p.height / 2f
                }
                layoutType == MindMapLayoutType.VERTICAL_DOWN || layoutType == MindMapLayoutType.HIERARCHY_TREE || layoutType == MindMapLayoutType.ORG_CHART || layoutType == MindMapLayoutType.COMPARISON -> {
                    sx = p.parentX + p.parentW / 2f
                    sy = p.parentY + p.parentH
                    ex = p.x + p.width / 2f
                    ey = p.y
                }
                layoutType == MindMapLayoutType.FISHBONE -> {
                    if (p.depth == 1) {
                        sx = p.x + p.width + 60f
                        sy = p.parentY + p.parentH / 2f
                        ex = p.x + p.width / 2f
                        ey = if (p.side < 0) p.y + p.height else p.y
                    } else {
                        sx = p.parentX + p.parentW / 2f
                        sy = p.parentY + p.parentH / 2f
                        ex = p.x + p.width
                        ey = p.y + p.height / 2f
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
                }
            }

            // Culling de viewport
            val edgeBounds = Rect(min(sx, ex) - 30f, min(sy, ey) - 30f, max(sx, ex) + 30f, max(sy, ey) + 30f)
            if (!edgeBounds.overlaps(visibleRect)) return@forEach

            val col = Color(p.effectiveBranchColor)
            val width = if (edgeStyle == EdgeStyle.ORGANIC_TAPERED && p.depth == 1) edgeWidth * 1.45f else edgeWidth

            val path = Path()
            when {
                p.side == 3 -> {
                    path.moveTo(sx, sy)
                    path.lineTo(sx, ey)
                    path.lineTo(ex, ey)
                }
                layoutType == MindMapLayoutType.ORG_CHART || layoutType == MindMapLayoutType.HIERARCHY_TREE || edgeStyle == EdgeStyle.ORTHOGONAL -> {
                    if (layoutType == MindMapLayoutType.ORG_CHART || layoutType == MindMapLayoutType.HIERARCHY_TREE) {
                        val midY = (sy + ey) / 2f
                        path.moveTo(sx, sy)
                        path.lineTo(sx, midY)
                        path.lineTo(ex, midY)
                        path.lineTo(ex, ey)
                    } else {
                        val midX = (sx + ex) / 2f
                        path.moveTo(sx, sy)
                        path.lineTo(midX, sy)
                        path.lineTo(midX, ey)
                        path.lineTo(ex, ey)
                    }
                }
                edgeStyle == EdgeStyle.STRAIGHT || layoutType == MindMapLayoutType.FISHBONE -> {
                    path.moveTo(sx, sy)
                    path.lineTo(ex, ey)
                }
                else -> {
                    if (layoutType == MindMapLayoutType.VERTICAL_DOWN || layoutType == MindMapLayoutType.COMPARISON) {
                        val midY = (sy + ey) / 2f
                        path.moveTo(sx, sy)
                        path.cubicTo(sx, midY, ex, midY, ex, ey)
                    } else {
                        val midX = (sx + ex) / 2f
                        path.moveTo(sx, sy)
                        path.cubicTo(midX, sy, midX, ey, ex, ey)
                    }
                }
            }
            scope.drawPath(path, color = col, style = Stroke(width = width, cap = StrokeCap.Round))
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
