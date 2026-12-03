package com.daniellucas.dlnotes.mindmap

import android.view.MotionEvent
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daniellucas.dlnotes.ui.SPenController
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class MindMapToolMode {
    SELECT_AND_NAVIGATE,
    INK_PEN,
    INK_HIGHLIGHTER,
    INK_ERASER,
}

enum class MindMapDockEdge {
    BOTTOM,
    TOP,
    LEFT,
    RIGHT,
}

internal enum class DropActionKind {
    CHILD,
    SIBLING_BEFORE,
    SIBLING_AFTER,
}

/**
 * Canvas interativo principal para visualização e manipulação do mapa mental:
 * - Pan e zoom fluidos a 60/120fps (sem reiniciar gesture detectors durante o gesto).
 * - Seleção simples/múltipla, edição por duplo toque, arraste suave para reposicionar, tornar filho ou tornar irmão.
 * - Camada dedicada de escrita exclusiva com S Pen integrada ao [SPenController] com unbuffered dispatch.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MindMapCanvas(
    doc: MindMapDocument,
    layout: MindMapLayoutResult,
    selectedIds: Set<String>,
    searchMatchIds: Set<String>,
    activeMatchId: String?,
    toolMode: MindMapToolMode,
    toolbarDock: MindMapDockEdge = MindMapDockEdge.BOTTOM,
    inkColor: Int,
    inkWidth: Float,
    penOnly: Boolean,
    showMiniMap: Boolean,
    scale: Float,
    pan: Offset,
    onScalePanChange: (Float, Offset) -> Unit,
    onViewportSize: (IntSize) -> Unit,
    onSelectNode: (String, Boolean) -> Unit,
    onClearSelection: () -> Unit,
    onEditNodeText: (String) -> Unit,
    onToggleCollapse: (String) -> Unit,
    onToggleTask: (String) -> Unit,
    onMoveNodeOffset: (String, Float, Float) -> Unit,
    onReparentNode: (String, String) -> Unit,
    onMoveAsSibling: (String, String, Boolean) -> Unit,
    onResizeNode: (String, Float, Float) -> Unit = { _, _, _ -> },
    onMoveFloatingBox: (String, Float, Float) -> Unit,
    onEditFloatingBox: (FloatingTextBox) -> Unit,
    onAddInkStroke: (MindMapInkStroke) -> Unit,
    onEraseInkAt: (Offset) -> Unit,
    onStylusWriteStart: () -> Unit = {},
    onDeleteSummary: (String) -> Unit = {},
    onEditCrossConnection: (CrossConnection) -> Unit = {},
    onPreviewImage: (String) -> Unit = {},
    onDoubleTapBackground: () -> Unit = {},
    onInspectNodeMeta: (String) -> Unit = {},
    onQuickAddChild: (String) -> Unit = {},
    onQuickAddSibling: (String) -> Unit = {},
    onQuickDelete: (String) -> Unit = {},
    onQuickProperties: (String) -> Unit = {},
    onQuickColor: (String, Int) -> Unit = { _, _ -> },
    onQuickEmoji: (String, String) -> Unit = { _, _ -> },
    onQuickFocus: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val curScale by rememberUpdatedState(scale)
    val curPan by rememberUpdatedState(pan)
    val curToolMode by rememberUpdatedState(toolMode)
    val curInkColor by rememberUpdatedState(inkColor)
    val curInkWidth by rememberUpdatedState(inkWidth)
    val curPenOnly by rememberUpdatedState(penOnly)
    val curLayout by rememberUpdatedState(layout)
    val curDoc by rememberUpdatedState(doc)
    val curSelectedIds by rememberUpdatedState(selectedIds)
    val curOnScalePanChange by rememberUpdatedState(onScalePanChange)
    val curOnSelectNode by rememberUpdatedState(onSelectNode)
    val curOnClearSelection by rememberUpdatedState(onClearSelection)
    val curOnEditNodeText by rememberUpdatedState(onEditNodeText)
    val curOnToggleCollapse by rememberUpdatedState(onToggleCollapse)
    val curOnToggleTask by rememberUpdatedState(onToggleTask)
    val curOnMoveNodeOffset by rememberUpdatedState(onMoveNodeOffset)
    val curOnReparentNode by rememberUpdatedState(onReparentNode)
    val curOnMoveAsSibling by rememberUpdatedState(onMoveAsSibling)
    val curOnResizeNode by rememberUpdatedState(onResizeNode)
    val curOnMoveFloatingBox by rememberUpdatedState(onMoveFloatingBox)
    val curOnEditFloatingBox by rememberUpdatedState(onEditFloatingBox)
    val curOnAddInkStroke by rememberUpdatedState(onAddInkStroke)
    val curOnEraseInkAt by rememberUpdatedState(onEraseInkAt)
    val curOnStylusWriteStart by rememberUpdatedState(onStylusWriteStart)
    val curOnDoubleTapBackground by rememberUpdatedState(onDoubleTapBackground)

    val activeInkPoints = remember { mutableStateListOf<MindMapInkPoint>() }
    var activeInkTick by remember { mutableIntStateOf(0) }
    var activeInkIsHighlighter by remember { mutableStateOf(false) }
    var stylusActive by remember { mutableStateOf(false) }

    var draggingNodeId by remember { mutableStateOf<String?>(null) }
    var dragDeltaWorld by remember { mutableStateOf(Offset.Zero) }
    var dropTargetId by remember { mutableStateOf<String?>(null) }
    var dropActionKind by remember { mutableStateOf(DropActionKind.CHILD) }

    var miniMapOffset by remember { mutableStateOf(Offset.Zero) }
    var miniMapDragging by remember { mutableStateOf(false) }
    var miniMapBounds by remember { mutableStateOf(Rect.Zero) }

    var resizingNodeId by remember { mutableStateOf<String?>(null) }
    var resizeDeltaW by remember { mutableFloatStateOf(0f) }
    var resizeDeltaH by remember { mutableFloatStateOf(0f) }
    var longPressedNodeId by remember { mutableStateOf<String?>(null) }

    val canvasBg = Color(doc.theme.canvasBgColor)

    fun screenToWorld(pt: Offset): Offset {
        val cx = viewportSize.width / 2f
        val cy = viewportSize.height / 2f
        val s = curScale.coerceAtLeast(0.1f)
        return Offset(
            (pt.x - cx - curPan.x) / s,
            (pt.y - cy - curPan.y) / s,
        )
    }

    val visibleWorldRect = remember(viewportSize, scale, pan) {
        if (viewportSize.width == 0 || viewportSize.height == 0) {
            Rect(-2000f, -2000f, 2000f, 2000f)
        } else {
            val tl = screenToWorld(Offset.Zero)
            val br = screenToWorld(Offset(viewportSize.width.toFloat(), viewportSize.height.toFloat()))
            Rect(tl.x - 180f, tl.y - 180f, br.x + 180f, br.y + 180f)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasBg)
            .onSizeChanged {
                viewportSize = it
                onViewportSize(it)
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val firstIsStylus = firstDown.type == PointerType.Stylus || firstDown.type == PointerType.Eraser
                    if (firstIsStylus || stylusActive || miniMapDragging || miniMapBounds.contains(firstDown.position)) {
                        return@awaitEachGesture
                    }

                    var pastTouchSlop = false
                    var panAccum = Offset.Zero
                    var zoomAccum = 1f
                    val touchSlop = viewConfiguration.touchSlop

                    val downWorld = screenToWorld(firstDown.position)
                    val downHitsNode = curLayout.nodes.any { n ->
                        downWorld.x in n.x..(n.x + n.width) && downWorld.y in n.y..(n.y + n.height)
                    }

                    do {
                        val event = awaitPointerEvent()
                        val hasStylus = event.changes.any { it.type == PointerType.Stylus || it.type == PointerType.Eraser }
                        if (hasStylus || stylusActive || miniMapDragging || draggingNodeId != null || resizingNodeId != null) break
                        if (event.changes.any { it.isConsumed }) break

                        val pressed = event.changes.filter { it.pressed }
                        val inkMode = curToolMode != MindMapToolMode.SELECT_AND_NAVIGATE
                        // No modo de escrita ou quando o dedo começou em cima de um tópico, só permite pan/zoom com 2+ dedos
                        if ((inkMode || downHitsNode) && pressed.size < 2) continue

                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        if (!pastTouchSlop) {
                            zoomAccum *= zoomChange
                            panAccum += panChange
                            val centroidSize = event.changes.size.coerceAtLeast(1)
                            if (panAccum.getDistance() > touchSlop || abs(1f - zoomAccum) * centroidSize > 0.05f) {
                                pastTouchSlop = true
                            }
                        }
                        if (pastTouchSlop && (zoomChange != 1f || panChange != Offset.Zero)) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (centroid != Offset.Unspecified) {
                                val s0 = curScale
                                val p0 = curPan
                                val nextScale = (s0 * zoomChange).coerceIn(0.25f, 3.0f)
                                val cx = viewportSize.width / 2f
                                val cy = viewportSize.height / 2f
                                val factor = nextScale / s0
                                val newPanX = (p0.x + cx - centroid.x) * factor + centroid.x - cx + panChange.x
                                val newPanY = (p0.y + cy - centroid.y) * factor + centroid.y - cy + panChange.y
                                curOnScalePanChange(nextScale, Offset(newPanX, newPanY))
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        longPressedNodeId = null
                        if (curToolMode == MindMapToolMode.SELECT_AND_NAVIGATE) {
                            curOnClearSelection()
                        }
                    },
                    onDoubleTap = {
                        longPressedNodeId = null
                        if (curToolMode == MindMapToolMode.SELECT_AND_NAVIGATE) {
                            curOnDoubleTapBackground()
                        }
                    },
                )
            }
    ) {
        val cx = viewportSize.width / 2f
        val cy = viewportSize.height / 2f
        val draggingSubtreeIds = remember(draggingNodeId, doc.root) {
            draggingNodeId?.let { id ->
                MindMapTreeOps.findNode(doc.root, id)?.let { MindMapTreeOps.collectSubtreeIds(it) }
            }.orEmpty()
        }

        // 1. Camada vetorial
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = cx + pan.x
                    translationY = cy + pan.y
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
        ) {
            val tick = activeInkTick
            @Suppress("UNUSED_VARIABLE")
            val ignored = tick

            val effectiveNodes = if (draggingSubtreeIds.isNotEmpty() && dragDeltaWorld != Offset.Zero) {
                layout.nodes.map { p ->
                    if (p.node.id in draggingSubtreeIds) {
                        p.copy(
                            x = p.x + dragDeltaWorld.x,
                            y = p.y + dragDeltaWorld.y,
                            parentX = if (p.parentId in draggingSubtreeIds) p.parentX + dragDeltaWorld.x else p.parentX,
                            parentY = if (p.parentId in draggingSubtreeIds) p.parentY + dragDeltaWorld.y else p.parentY,
                        )
                    } else p
                }
            } else {
                layout.nodes
            }
            val effectiveById = if (draggingSubtreeIds.isNotEmpty()) effectiveNodes.associateBy { it.node.id } else layout.nodeById

            MindMapRenderer.drawBoundaries(this, doc.boundaries, effectiveById)
            MindMapRenderer.drawTreeEdges(
                scope = this,
                layoutType = doc.layout,
                edgeStyle = doc.theme.defaultEdgeStyle,
                edgeWidth = doc.theme.defaultEdgeWidth,
                nodes = effectiveNodes,
                visibleRect = visibleWorldRect,
            )
            MindMapRenderer.drawCrossConnections(this, doc.crossConnections, effectiveById)
            MindMapRenderer.drawSummaries(this, doc.summaries, effectiveById)

            effectiveNodes.forEach { p ->
                val rw = if (p.node.id == resizingNodeId) (p.width + resizeDeltaW).coerceIn(96f, 600f) else p.width
                val rh = if (p.node.id == resizingNodeId) (p.height + resizeDeltaH).coerceIn(42f, 680f) else p.height
                val effP = if (rw != p.width || rh != p.height) {
                    p.copy(width = rw, height = rh)
                } else p

                val nodeRect = Rect(effP.x, effP.y, effP.x + effP.width, effP.y + effP.height)
                if (!nodeRect.overlaps(visibleWorldRect)) return@forEach

                val fill = Color(
                    effP.node.style.fillColor ?: if (effP.depth == 0) effP.effectiveBranchColor
                    else if (doc.theme.isDark) 0xFF1E293B.toInt() else 0xFFFFFFFF.toInt()
                ).copy(alpha = effP.node.style.alpha)
                val border = Color(effP.node.style.borderColor ?: effP.effectiveBranchColor)
                MindMapRenderer.drawNodeShapeBackground(
                    scope = this,
                    pos = effP,
                    fill = fill,
                    border = border,
                    borderWidth = effP.node.style.borderWidthDp,
                    isSelected = effP.node.id in selectedIds,
                    isDropTarget = effP.node.id == dropTargetId && dropActionKind == DropActionKind.CHILD,
                    isSearchMatch = effP.node.id in searchMatchIds || effP.node.id == activeMatchId,
                )

                if (draggingNodeId != null && draggingNodeId != doc.root.id && effP.node.id !in draggingSubtreeIds && effP.node.id != dropTargetId) {
                    drawRoundRect(
                        color = Color(0xFF3B82F6).copy(alpha = 0.38f),
                        topLeft = Offset(effP.x - 3f, effP.y - 3f),
                        size = Size(effP.width + 6f, effP.height + 6f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                        style = Stroke(width = 2f),
                    )
                }

                if (effP.node.id == dropTargetId && dropActionKind != DropActionKind.CHILD) {
                    val lineY = if (dropActionKind == DropActionKind.SIBLING_BEFORE) effP.y - 6f else effP.y + effP.height + 6f
                    drawLine(
                        color = Color(0xFF10B981),
                        start = Offset(effP.x, lineY),
                        end = Offset(effP.x + effP.width, lineY),
                        strokeWidth = 4f,
                    )
                }
            }

            MindMapRenderer.drawInkStrokes(this, doc.inkStrokes)
            if (activeInkPoints.size >= 2) {
                MindMapRenderer.drawInkStrokes(
                    this,
                    listOf(
                        MindMapInkStroke(
                            points = activeInkPoints.toList(),
                            color = curInkColor,
                            width = if (activeInkIsHighlighter) curInkWidth * 3.2f else curInkWidth,
                            alpha = if (activeInkIsHighlighter) 0.35f else 1f,
                        )
                    )
                )
            }
        }

        // 2. Camada interativa de conteúdo dos tópicos
        layout.nodes.forEach { p ->
            val dx = if (p.node.id in draggingSubtreeIds) dragDeltaWorld.x else 0f
            val dy = if (p.node.id in draggingSubtreeIds) dragDeltaWorld.y else 0f
            val effX = p.x + dx
            val effY = p.y + dy
            val effW = if (p.node.id == resizingNodeId) (p.width + resizeDeltaW).coerceIn(96f, 600f) else p.width
            val effH = if (p.node.id == resizingNodeId) (p.height + resizeDeltaH).coerceIn(42f, 680f) else p.height
            val nodeRect = Rect(effX, effY, effX + effW, effY + effH)
            if (!nodeRect.overlaps(visibleWorldRect)) return@forEach

            val baseScreenX = (p.x * scale + cx + pan.x).roundToInt()
            val baseScreenY = (p.y * scale + cy + pan.y).roundToInt()
            val wDp = with(density) { (effW * scale).toDp() }
            val hDp = with(density) { (effH * scale).toDp() }

            val effFill = Color(
                p.node.style.fillColor ?: if (p.depth == 0) p.effectiveBranchColor
                else if (doc.theme.isDark) 0xFF1E293B.toInt() else 0xFFFFFFFF.toInt()
            )
            val surfaceForContrast = if (p.node.style.shape == NodeShape.UNDERLINE) canvasBg else effFill
            val textColor = Color(
                p.node.style.textColor ?: if (surfaceForContrast.luminance() > 0.55f) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt()
            )
            val align = when (p.node.style.alignment) {
                NodeAlignment.START -> TextAlign.Start
                NodeAlignment.CENTER -> TextAlign.Center
                NodeAlignment.END -> TextAlign.End
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(baseScreenX, baseScreenY) }
                    .size(wDp, hDp)
                    .pointerInput(p.node.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                longPressedNodeId = null
                                draggingNodeId = p.node.id
                                dragDeltaWorld = Offset.Zero
                                dropTargetId = null
                                dropActionKind = DropActionKind.CHILD
                                curOnSelectNode(p.node.id, false)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val s = curScale.coerceAtLeast(0.1f)
                                val nextDelta = Offset(
                                    dragDeltaWorld.x + dragAmount.x / s,
                                    dragDeltaWorld.y + dragAmount.y / s,
                                )
                                dragDeltaWorld = nextDelta
                                val livePos = curLayout.nodeById[p.node.id] ?: p
                                if (p.node.id != curDoc.root.id) {
                                    val blockedIds = MindMapTreeOps.findNode(curDoc.root, p.node.id)
                                        ?.let { MindMapTreeOps.collectSubtreeIds(it) }
                                        ?: setOf(p.node.id)
                                    val center = Offset(livePos.x + nextDelta.x + livePos.width / 2f, livePos.y + nextDelta.y + livePos.height / 2f)
                                    val hovered = curLayout.nodes.firstOrNull { cand ->
                                        cand.node.id !in blockedIds &&
                                            center.x in (cand.x - 16f)..(cand.x + cand.width + 16f) &&
                                            center.y in (cand.y - 22f)..(cand.y + cand.height + 22f)
                                    }
                                    dropTargetId = hovered?.node?.id
                                    dropActionKind = if (hovered != null && hovered.node.id != curDoc.root.id) {
                                        val relY = (center.y - hovered.y) / hovered.height.coerceAtLeast(1f)
                                        when {
                                            relY < 0.25f -> DropActionKind.SIBLING_BEFORE
                                            relY > 0.75f -> DropActionKind.SIBLING_AFTER
                                            else -> DropActionKind.CHILD
                                        }
                                    } else {
                                        DropActionKind.CHILD
                                    }
                                }
                            },
                            onDragEnd = {
                                val target = dropTargetId
                                val kind = dropActionKind
                                val finalDelta = dragDeltaWorld
                                val distPx = kotlin.math.hypot(finalDelta.x * curScale, finalDelta.y * curScale)
                                draggingNodeId = null
                                dragDeltaWorld = Offset.Zero
                                dropTargetId = null
                                dropActionKind = DropActionKind.CHILD
                                if (distPx < 10f && target == null) {
                                    longPressedNodeId = p.node.id
                                } else if (target != null && p.node.id != curDoc.root.id) {
                                    when (kind) {
                                        DropActionKind.CHILD -> curOnReparentNode(p.node.id, target)
                                        DropActionKind.SIBLING_BEFORE -> curOnMoveAsSibling(p.node.id, target, false)
                                        DropActionKind.SIBLING_AFTER -> curOnMoveAsSibling(p.node.id, target, true)
                                    }
                                } else if (finalDelta != Offset.Zero) {
                                    curOnMoveNodeOffset(p.node.id, finalDelta.x, finalDelta.y)
                                }
                            },
                            onDragCancel = {
                                draggingNodeId = null
                                dragDeltaWorld = Offset.Zero
                                dropTargetId = null
                                dropActionKind = DropActionKind.CHILD
                            }
                        )
                    }
                    .pointerInput(p.node.id) {
                        detectTapGestures(
                            onTap = {
                                longPressedNodeId = null
                                curOnSelectNode(p.node.id, false)
                            },
                            onDoubleTap = {
                                longPressedNodeId = null
                                curOnEditNodeText(p.node.id)
                            },
                        )
                    }
                    .graphicsLayer {
                        translationX = dx * scale
                        translationY = dy * scale
                    }
                    .padding(
                        horizontal = ((MindMapNodeMetrics.PAD_H + when (p.node.style.shape) {
                            NodeShape.PILL, NodeShape.HEXAGON -> 10f
                            NodeShape.DIAMOND -> 20f
                            else -> 0f
                        }) * scale).dp,
                        vertical = (MindMapNodeMetrics.PAD_V * scale).dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = when (p.node.style.alignment) {
                        NodeAlignment.START -> Alignment.Start
                        NodeAlignment.CENTER -> Alignment.CenterHorizontally
                        NodeAlignment.END -> Alignment.End
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy((MindMapNodeMetrics.GAP * scale).dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (p.node.task != null) {
                            Icon(
                                imageVector = if (p.node.task.completed) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                contentDescription = "Tarefa",
                                tint = if (p.node.task.completed) Color(0xFF10B981) else textColor.copy(alpha = 0.8f),
                                modifier = Modifier
                                    .size((MindMapNodeMetrics.TASK_ICON * scale).coerceAtLeast(8f).dp)
                                    .clickable { curOnToggleTask(p.node.id) },
                            )
                        }
                        if (MindMapNodeMetrics.hasPriorityDot(p.node)) {
                            val pCol = when (p.node.task?.priority) {
                                1 -> Color(0xFFEF4444)
                                2 -> Color(0xFFF59E0B)
                                else -> Color(0xFF3B82F6)
                            }
                            Box(
                                modifier = Modifier
                                    .size((MindMapNodeMetrics.PRIORITY_DOT * scale).coerceAtLeast(4f).dp)
                                    .clip(CircleShape)
                                    .background(pCol)
                            )
                        }
                        val fontSp = MindMapNodeMetrics.fontSp(p.node, p.depth)
                        Text(
                            text = MindMapNodeMetrics.displayText(p.node),
                            color = textColor,
                            fontSize = (fontSp * scale).coerceAtLeast(6f).sp,
                            lineHeight = (fontSp * MindMapNodeMetrics.LINE_HEIGHT_MULT * scale).coerceAtLeast(8f).sp,
                            fontWeight = if (MindMapNodeMetrics.isBold(p.node, p.depth)) FontWeight.Bold else FontWeight.Medium,
                            fontStyle = if (p.node.style.italic) FontStyle.Italic else FontStyle.Normal,
                            textDecoration = if (p.node.style.underline) TextDecoration.Underline else TextDecoration.None,
                            textAlign = align,
                            modifier = Modifier.weight(1f),
                        )
                        MindMapNodeMetrics.commentsLabel(p.node)?.let { cLabel ->
                            Text(
                                text = cLabel,
                                color = textColor.copy(alpha = 0.85f),
                                fontSize = (MindMapNodeMetrics.META_FONT_SP * scale).coerceAtLeast(6f).sp,
                                modifier = Modifier.clickable { onInspectNodeMeta(p.node.id) },
                            )
                        }
                        if (MindMapNodeMetrics.hasAttachBadge(p.node)) {
                            Icon(
                                imageVector = Icons.Default.AttachFile,
                                contentDescription = "Notas/Anexos",
                                tint = textColor.copy(alpha = 0.75f),
                                modifier = Modifier
                                    .size((MindMapNodeMetrics.ATTACH_ICON * scale).coerceAtLeast(7f).dp)
                                    .clickable { onInspectNodeMeta(p.node.id) },
                            )
                        }
                    }
                    if (p.node.tags.isNotEmpty()) {
                        Text(
                            text = p.node.tags.joinToString(" ") { "#$it" },
                            color = textColor.copy(alpha = 0.78f),
                            fontSize = (MindMapNodeMetrics.META_FONT_SP * scale).coerceAtLeast(6f).sp,
                            lineHeight = (MindMapNodeMetrics.META_FONT_SP * MindMapNodeMetrics.LINE_HEIGHT_MULT * scale).coerceAtLeast(7f).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val firstImgPath = p.node.attachments.firstOrNull { it.kind == "IMAGE" }?.uriOrPath
                    if (firstImgPath != null) {
                        val thumbBmp by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = firstImgPath) {
                            value = withContext(Dispatchers.IO) {
                                MindMapImportExport.loadBitmapFromPath(firstImgPath, 240)
                            }
                        }
                        if (thumbBmp != null) {
                            Image(
                                bitmap = thumbBmp!!.asImageBitmap(),
                                contentDescription = "Miniatura",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .padding(top = (4f * scale).dp)
                                    .fillMaxWidth()
                                    .height((MindMapNodeMetrics.IMAGE_THUMB_H * scale).coerceAtLeast(24f).dp)
                                    .clip(RoundedCornerShape((8f * scale).dp))
                                    .clickable { onPreviewImage(firstImgPath) },
                            )
                        }
                    }
                    val tableRows = remember(p.node.noteBody) {
                        com.daniellucas.dlnotes.ui.parseMarkdownTable(p.node.noteBody)
                    }
                    if (tableRows != null && tableRows.isNotEmpty()) {
                        val tCols = tableRows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                        val tBorder = textColor.copy(alpha = 0.28f)
                        val tHeaderBg = textColor.copy(alpha = 0.14f)
                        val tCellFontSp = (9.5f * scale).coerceIn(6f, 16f).sp
                        Column(
                            modifier = Modifier
                                .padding(top = (5f * scale).dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape((6f * scale).coerceAtLeast(3f).dp))
                                .border((0.8f * scale).coerceAtLeast(0.5f).dp, tBorder, RoundedCornerShape((6f * scale).coerceAtLeast(3f).dp))
                                .clickable { onInspectNodeMeta(p.node.id) }
                        ) {
                            tableRows.forEachIndexed { rIdx, row ->
                                val normRow = if (row.size < tCols) row + List(tCols - row.size) { "" } else row.take(tCols)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (rIdx == 0) tHeaderBg else Color.Transparent)
                                ) {
                                    normRow.forEach { cell ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .border(0.5.dp, tBorder)
                                                .padding(horizontal = (4f * scale).coerceAtLeast(2f).dp, vertical = (3f * scale).coerceAtLeast(1.5f).dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            Text(
                                                text = cell.ifBlank { " " },
                                                color = textColor,
                                                fontSize = tCellFontSp,
                                                lineHeight = (11.5f * scale).coerceIn(7.5f, 19f).sp,
                                                fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (p.node.id in selectedIds && selectedIds.size == 1) {
                val handleX = ((effX + effW - 8f) * scale + cx + pan.x).roundToInt()
                val handleY = ((effY + effH - 8f) * scale + cy + pan.y).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(handleX, handleY) }
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .border(1.5.dp, Color.White, CircleShape)
                        .pointerInput(p.node.id) {
                            detectDragGestures(
                                onDragStart = {
                                    resizingNodeId = p.node.id
                                    resizeDeltaW = 0f
                                    resizeDeltaH = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val s = curScale.coerceAtLeast(0.1f)
                                    resizeDeltaW += dragAmount.x / s
                                    resizeDeltaH += dragAmount.y / s
                                },
                                onDragEnd = {
                                    val livePos = curLayout.nodeById[p.node.id] ?: p
                                    val minWPx = with(density) { MindMapNodeMetrics.MIN_W.dp.toPx() }
                                    val minHPx = with(density) { MindMapNodeMetrics.MIN_H.dp.toPx() }
                                    val maxPx = with(density) { 600.dp.toPx() }
                                    val nextW = (livePos.width + resizeDeltaW).coerceIn(minWPx, maxPx)
                                    val nextH = (livePos.height + resizeDeltaH).coerceIn(minHPx, maxPx)
                                    resizingNodeId = null
                                    resizeDeltaW = 0f
                                    resizeDeltaH = 0f
                                    curOnResizeNode(
                                        p.node.id,
                                        with(density) { nextW.toDp().value },
                                        with(density) { nextH.toDp().value },
                                    )
                                },
                                onDragCancel = {
                                    resizingNodeId = null
                                    resizeDeltaW = 0f
                                    resizeDeltaH = 0f
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInFull,
                        contentDescription = "Redimensionar tópico",
                        tint = Color.White,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }

            if (p.node.id == longPressedNodeId &&
                toolMode == MindMapToolMode.SELECT_AND_NAVIGATE &&
                draggingNodeId == null && resizingNodeId == null
            ) {
                val cardH = with(density) { 104.dp.toPx() }
                val cardW = with(density) { 236.dp.toPx() }
                val nodeScreenW = effW * scale
                val pillX = (baseScreenX + (nodeScreenW / 2f) - cardW / 2f).roundToInt()
                    .coerceIn(8, (viewportSize.width - cardW.roundToInt() - 8).coerceAtLeast(8))
                val pillY = if (baseScreenY > cardH + 16f) {
                    (baseScreenY - cardH - 10f).roundToInt()
                } else {
                    (baseScreenY + effH * scale + 12f).roundToInt()
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 10.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .offset { IntOffset(pillX, pillY) }
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(onClick = { longPressedNodeId = null; onQuickAddChild(p.node.id) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.SubdirectoryArrowRight, "Novo filho", Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                            if (p.depth > 0) {
                                IconButton(onClick = { longPressedNodeId = null; onQuickAddSibling(p.node.id) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.AddCircleOutline, "Novo irmão", Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            IconButton(onClick = { longPressedNodeId = null; curOnEditNodeText(p.node.id) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Edit, "Editar texto", Modifier.size(18.dp))
                            }
                            if (p.depth > 0) {
                                IconButton(onClick = { longPressedNodeId = null; onQuickFocus(p.node.id) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.FilterCenterFocus, "Focar ramo", Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = { longPressedNodeId = null; onQuickProperties(p.node.id) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Tune, "Propriedades", Modifier.size(18.dp))
                            }
                            if (p.depth > 0) {
                                IconButton(onClick = { longPressedNodeId = null; onQuickDelete(p.node.id) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.DeleteOutline, "Excluir", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            DefaultBranchPalette.take(5).forEach { col ->
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(col))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                        .clickable {
                                            longPressedNodeId = null
                                            onQuickColor(p.node.id, col)
                                        }
                                )
                            }
                            listOf("⭐", "🔥", "✅", "💡").forEach { em ->
                                Text(
                                    text = em,
                                    fontSize = 15.sp,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            longPressedNodeId = null
                                            onQuickEmoji(p.node.id, em)
                                        }
                                        .padding(horizontal = 3.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (p.node.children.isNotEmpty()) {
                val badgeX = ((effX + effW - 6f) * scale + cx + pan.x).roundToInt()
                val badgeY = ((effY + effH / 2f - 10f) * scale + cy + pan.y).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(badgeX, badgeY) }
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(p.effectiveBranchColor))
                        .border(1.5.dp, Color.White, CircleShape)
                        .clickable { curOnToggleCollapse(p.node.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (p.node.collapsed) "${p.node.children.size}" else "−",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 3. Caixas de texto flutuantes
        doc.floatingBoxes.forEach { box ->
            val bx = (box.x * scale + cx + pan.x).roundToInt()
            val by = (box.y * scale + cy + pan.y).roundToInt()
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(box.bgColor),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .offset { IntOffset(bx, by) }
                    .widthIn(min = 110.dp, max = 220.dp)
                    .pointerInput(box.id) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val s = curScale.coerceAtLeast(0.1f)
                            curOnMoveFloatingBox(box.id, dragAmount.x / s, dragAmount.y / s)
                        }
                    }
                    .clickable { curOnEditFloatingBox(box) }
            ) {
                Text(
                    text = box.text,
                    color = Color(box.textColor),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        // 3b. Rótulos dos resumos de ramo (chave })
        doc.summaries.forEach { s ->
            val targets = s.childIds.mapNotNull { layout.nodeById[it] }
            if (targets.isEmpty()) return@forEach
            val right = targets.maxOf { it.x + it.width } + 14f
            val top = targets.minOf { it.y }
            val bottom = targets.maxOf { it.y + it.height }
            val midY = (top + bottom) / 2f
            val boxW = max(86f, s.label.length * 8.5f + 20f)
            val sx = ((right + 32f) * scale + cx + pan.x).roundToInt()
            val sy = ((midY - 16f) * scale + cy + pan.y).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(sx, sy) }
                    .size(
                        with(density) { (boxW * scale).toDp() },
                        with(density) { (32f * scale).toDp() },
                    )
                    .clickable { onDeleteSummary(s.id) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = s.label,
                    color = Color(s.color),
                    fontSize = (12f * scale).coerceAtLeast(7f).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 3c. Rótulos interativos das relações cruzadas (toque para editar/excluir)
        doc.crossConnections.forEach { c ->
            val from = layout.nodeById[c.fromNodeId] ?: return@forEach
            val to = layout.nodeById[c.toNodeId] ?: return@forEach
            val sx = from.x + from.width / 2f
            val sy = from.y + from.height / 2f
            val ex = to.x + to.width / 2f
            val ey = to.y + to.height / 2f
            val ctrlX = (sx + ex) / 2f + c.controlOffsetX
            val ctrlY = (sy + ey) / 2f + c.controlOffsetY
            val midX = 0.25f * sx + 0.5f * ctrlX + 0.25f * ex
            val midY = 0.25f * sy + 0.5f * ctrlY + 0.25f * ey
            val px = (midX * scale + cx + pan.x).roundToInt()
            val py = (midY * scale + cy + pan.y).roundToInt()
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(c.color).copy(alpha = 0.90f),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .offset { IntOffset(px - 36, py - 12) }
                    .clickable { onEditCrossConnection(c) },
            ) {
                Text(
                    text = c.label.ifBlank { "Relação" },
                    color = Color.White,
                    fontSize = (10f * scale).coerceIn(8f, 14f).sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }

        // 4. Camada superior dedicada para S Pen / Escrita Manual
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInteropFilter { ev ->
                    var stylusIdx = -1
                    for (i in 0 until ev.pointerCount) {
                        val t = ev.getToolType(i)
                        if (t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER) {
                            stylusIdx = i
                            break
                        }
                    }
                    val isStylus = stylusIdx >= 0
                    val inkModeActive = curToolMode != MindMapToolMode.SELECT_AND_NAVIGATE
                    val stylusEraser = isStylus && (SPenController.isStylusButtonDown(ev) || SPenController.isButtonHeld.value)
                    // Modo S Pen: rejeita o dedo e reconhece apenas a S Pen (stylus/borracha)
                    val shouldCapture = isStylus && (inkModeActive || stylusEraser)
                    if (!shouldCapture) {
                        if (!isStylus) stylusActive = false
                        return@pointerInteropFilter false
                    }
                    if (!isStylus && ev.pointerCount > 1) {
                        activeInkPoints.clear()
                        activeInkTick++
                        return@pointerInteropFilter false
                    }

                    val ptrIdx = if (stylusIdx >= 0) stylusIdx else 0
                    val mappedAction = when (ev.actionMasked) {
                        MotionEvent.ACTION_POINTER_DOWN -> if (ev.actionIndex == ptrIdx) MotionEvent.ACTION_DOWN else -1
                        MotionEvent.ACTION_POINTER_UP -> if (ev.actionIndex == ptrIdx) MotionEvent.ACTION_UP else -1
                        else -> ev.actionMasked
                    }
                    if (mappedAction == -1) return@pointerInteropFilter true
                    if (mappedAction == MotionEvent.ACTION_HOVER_ENTER ||
                        mappedAction == MotionEvent.ACTION_HOVER_MOVE ||
                        mappedAction == MotionEvent.ACTION_HOVER_EXIT
                    ) {
                        return@pointerInteropFilter false
                    }

                    val worldPt = screenToWorld(Offset(ev.getX(ptrIdx), ev.getY(ptrIdx)))
                    val isEraser = curToolMode == MindMapToolMode.INK_ERASER ||
                        stylusEraser ||
                        ev.getToolType(ptrIdx) == MotionEvent.TOOL_TYPE_ERASER

                    when (mappedAction) {
                        MotionEvent.ACTION_DOWN -> {
                            if (isStylus) {
                                stylusActive = true
                                runCatching { view.requestUnbufferedDispatch(ev) }
                                curOnStylusWriteStart()
                            }
                            if (isEraser) {
                                curOnEraseInkAt(worldPt)
                            } else {
                                activeInkIsHighlighter = curToolMode == MindMapToolMode.INK_HIGHLIGHTER
                                activeInkPoints.clear()
                                activeInkPoints.add(MindMapInkPoint(worldPt.x, worldPt.y, ev.getPressure(ptrIdx).coerceIn(0.2f, 1.2f)))
                                activeInkTick++
                            }
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (isEraser) {
                                curOnEraseInkAt(worldPt)
                            } else if (activeInkPoints.isNotEmpty()) {
                                val last = activeInkPoints.last()
                                if (abs(worldPt.x - last.x) > 1.2f || abs(worldPt.y - last.y) > 1.2f) {
                                    activeInkPoints.add(MindMapInkPoint(worldPt.x, worldPt.y, ev.getPressure(ptrIdx).coerceIn(0.2f, 1.2f)))
                                    activeInkTick++
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            if (!isEraser && activeInkPoints.size >= 2) {
                                val isHi = activeInkIsHighlighter
                                curOnAddInkStroke(
                                    MindMapInkStroke(
                                        points = activeInkPoints.toList(),
                                        color = curInkColor,
                                        width = if (isHi) curInkWidth * 3.2f else curInkWidth,
                                        penTypeName = if (isHi) "HIGHLIGHTER" else "BALLPOINT",
                                        alpha = if (isHi) 0.35f else 1f,
                                    )
                                )
                            }
                            activeInkPoints.clear()
                            activeInkTick++
                            stylusActive = false
                            true
                        }
                        else -> false
                    }
                }
        )

        // 5. Mini-mapa de navegação (móvel ao segurar e sem sobrepor a barra de ferramentas)
        if (showMiniMap && layout.nodes.isNotEmpty()) {
            val safeBottom = if (toolbarDock == MindMapDockEdge.BOTTOM) 84.dp else 12.dp
            val safeTop = if (toolbarDock == MindMapDockEdge.TOP) 84.dp else 12.dp
            val safeStart = if (toolbarDock == MindMapDockEdge.LEFT) 76.dp else 12.dp
            val safeEnd = if (toolbarDock == MindMapDockEdge.RIGHT) 76.dp else 12.dp
            val miniW = with(density) { 132.dp.toPx() }
            val miniH = with(density) { 88.dp.toPx() }
            val minOffX = with(density) { (safeStart - 12.dp).toPx() }
            val maxOffX = (viewportSize.width - miniW - with(density) { (safeStart + safeEnd).toPx() }).coerceAtLeast(minOffX)
            val minOffY = -(viewportSize.height - miniH - with(density) { (safeTop + safeBottom).toPx() }).coerceAtLeast(0f)
            val maxOffY = 0f

            val clampedOff = Offset(
                miniMapOffset.x.coerceIn(minOffX, maxOffX),
                miniMapOffset.y.coerceIn(minOffY, maxOffY),
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                tonalElevation = 4.dp,
                shadowElevation = if (miniMapDragging) 8.dp else 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = safeStart, bottom = safeBottom)
                    .offset { IntOffset(clampedOff.x.roundToInt(), clampedOff.y.roundToInt()) }
                    .size(132.dp, 88.dp)
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInParent()
                        miniMapBounds = Rect(pos.x, pos.y, pos.x + coords.size.width, pos.y + coords.size.height)
                    }
                    .border(
                        width = if (miniMapDragging) 2.dp else 1.dp,
                        color = if (miniMapDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .pointerInput(viewportSize, toolbarDock) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                miniMapDragging = true
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                miniMapOffset = Offset(
                                    (miniMapOffset.x + dragAmount.x).coerceIn(minOffX, maxOffX),
                                    (miniMapOffset.y + dragAmount.y).coerceIn(minOffY, maxOffY),
                                )
                            },
                            onDragEnd = { miniMapDragging = false },
                            onDragCancel = { miniMapDragging = false },
                        )
                    }
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                        .pointerInput(layout) {
                            detectTapGestures { tap ->
                                val mapW = curLayout.contentWidth.coerceAtLeast(1f)
                                val mapH = curLayout.contentHeight.coerceAtLeast(1f)
                                val s = min(size.width.toFloat() / mapW, size.height.toFloat() / mapH)
                                if (s > 0f) {
                                    val worldX = curLayout.minX + tap.x / s
                                    val worldY = curLayout.minY + tap.y / s
                                    curOnScalePanChange(curScale, Offset(-worldX * curScale, -worldY * curScale))
                                }
                            }
                        }
                ) {
                    val mapW = layout.contentWidth.coerceAtLeast(1f)
                    val mapH = layout.contentHeight.coerceAtLeast(1f)
                    val s = min(size.width / mapW, size.height / mapH)
                    layout.nodes.forEach { p ->
                        val rx = (p.x - layout.minX) * s
                        val ry = (p.y - layout.minY) * s
                        val rw = max(3f, p.width * s)
                        val rh = max(2f, p.height * s)
                        drawRect(
                            color = Color(p.effectiveBranchColor),
                            topLeft = Offset(rx, ry),
                            size = Size(rw, rh),
                        )
                    }
                    if (viewportSize.width > 0 && viewportSize.height > 0) {
                        val tl = screenToWorld(Offset.Zero)
                        val br = screenToWorld(Offset(viewportSize.width.toFloat(), viewportSize.height.toFloat()))
                        drawRect(
                            color = Color(0xFF2563EB),
                            topLeft = Offset((tl.x - layout.minX) * s, (tl.y - layout.minY) * s),
                            size = Size((br.x - tl.x) * s, (br.y - tl.y) * s),
                            style = Stroke(1.5f),
                        )
                    }
                }
            }
        }

        if (draggingNodeId != null && draggingNodeId != doc.root.id) {
            val targetNode = dropTargetId?.let { MindMapTreeOps.findNode(doc.root, it) }
            val bannerText = when {
                targetNode == null -> "Arraste sobre outro tópico (ou Tópico Central) para vincular"
                dropActionKind == DropActionKind.SIBLING_BEFORE -> "Soltar acima de \"${targetNode.text.ifBlank { "Tópico" }}\" (irmão)"
                dropActionKind == DropActionKind.SIBLING_AFTER -> "Soltar abaixo de \"${targetNode.text.ifBlank { "Tópico" }}\" (irmão)"
                targetNode.id == doc.root.id -> "Soltar no Tópico Central (virar tópico principal)"
                else -> "Soltar como filho de \"${targetNode.text.ifBlank { "Tópico" }}\""
            }
            Surface(
                shape = CircleShape,
                color = if (targetNode != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
            ) {
                Text(
                    text = bannerText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (targetNode != null) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}
