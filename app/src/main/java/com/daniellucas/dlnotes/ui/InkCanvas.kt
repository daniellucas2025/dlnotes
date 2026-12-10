package com.daniellucas.dlnotes.ui

import android.view.MotionEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

enum class PenType(val label: String, val alpha: Float, val cap: StrokeCap, val pressureGain: Float) {
    FOUNTAIN("Tinteiro", 1f, StrokeCap.Round, 0.85f),
    CALLIGRAPHY("Caligrafia", 1f, StrokeCap.Square, 0.95f),
    BALLPOINT("Esferográfica", 1f, StrokeCap.Round, 0.25f),
    PENCIL("Lápis", 0.72f, StrokeCap.Round, 0.65f),
    BRUSH("Pincel", 0.88f, StrokeCap.Round, 1.15f),
    HIGHLIGHTER("Marca-texto", 0.32f, StrokeCap.Square, 0.05f),
    TAPE("Fita de estudo", 0.96f, StrokeCap.Butt, 0f),
    LASER("Laser", 0.92f, StrokeCap.Round, 0f),
    ERASER("Borracha", 1f, StrokeCap.Round, 0f),
    LASSO("Laço", 1f, StrokeCap.Round, 0f),
}

val WritingPenCycle = listOf(
    PenType.FOUNTAIN,
    PenType.CALLIGRAPHY,
    PenType.BALLPOINT,
    PenType.PENCIL,
    PenType.BRUSH,
    PenType.HIGHLIGHTER,
    PenType.LASER,
)

/** Controlador global da S Pen: rejeição de toque/palma quando a S Pen está ativa e ações do botão lateral (segurar = borracha, clique rápido = alternar pincel). */
object SPenController {
    @Volatile var lastStylusEventTimeMs: Long = 0L
    @Volatile var isStylusHoveringOrDown: Boolean = false
    @Volatile var activePopupBounds: Rect? = null
    val isButtonHeld = mutableStateOf(false)
    val dismissPopupsTrigger = mutableIntStateOf(0)
    val buttonEvents = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)

    fun dismissPopups() {
        activePopupBounds = null
        dismissPopupsTrigger.intValue++
    }

    private var wasButtonPressed = false
    private var buttonDownAtMs = 0L
    private var holdTriggered = false
    private var touchedWhileButtonDown = false
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate)
    private var holdJob: kotlinx.coroutines.Job? = null
    private var hoverExitEndJob: kotlinx.coroutines.Job? = null

    fun isStylusActiveNow(): Boolean {
        return isStylusHoveringOrDown || (System.currentTimeMillis() - lastStylusEventTimeMs) < 1200L
    }

    fun isStylusButtonDown(ev: MotionEvent): Boolean {
        val btnMask = MotionEvent.BUTTON_STYLUS_PRIMARY or
            MotionEvent.BUTTON_STYLUS_SECONDARY or
            MotionEvent.BUTTON_SECONDARY
        if ((ev.buttonState and btnMask) != 0) return true
        for (i in 0 until ev.pointerCount) {
            if (ev.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER) return true
        }
        return false
    }

    fun onStylusMotion(ev: MotionEvent, isTouching: Boolean) {
        val now = System.currentTimeMillis()
        lastStylusEventTimeMs = now
        val masked = ev.actionMasked
        isStylusHoveringOrDown = masked != MotionEvent.ACTION_HOVER_EXIT &&
            masked != MotionEvent.ACTION_UP &&
            masked != MotionEvent.ACTION_CANCEL

        // Ao encostar a ponta na tela vindo do hover, o Android dispara ACTION_HOVER_EXIT antes do ACTION_DOWN.
        // Não cancelamos o estado do botão imediatamente no HOVER_EXIT para não perder o modo borracha;
        // se nenhum DOWN/HOVER_MOVE chegar em 160ms (ex: usuário afastou a caneta da tela), encerramos com segurança.
        if (masked == MotionEvent.ACTION_HOVER_EXIT) {
            if (isButtonHeld.value || wasButtonPressed) {
                hoverExitEndJob?.cancel()
                hoverExitEndJob = scope.launch {
                    kotlinx.coroutines.delay(160L)
                    onButtonState(pressed = false, isTouching = false)
                }
            }
            return
        }

        hoverExitEndJob?.cancel()
        var stylusBtn = isStylusButtonDown(ev) || masked == MotionEvent.ACTION_BUTTON_PRESS
        if (masked == MotionEvent.ACTION_BUTTON_RELEASE) stylusBtn = false
        onButtonState(stylusBtn, isTouching)
    }

    fun onButtonState(pressed: Boolean, isTouching: Boolean) {
        val now = System.currentTimeMillis()
        if (pressed && !wasButtonPressed) {
            wasButtonPressed = true
            buttonDownAtMs = now
            holdTriggered = false
            touchedWhileButtonDown = isTouching
            holdJob?.cancel()
            if (isTouching) {
                holdTriggered = true
                isButtonHeld.value = true
                buttonEvents.tryEmit("ERASER_HOLD_START")
            } else {
                holdJob = scope.launch {
                    kotlinx.coroutines.delay(230L)
                    if (wasButtonPressed && !holdTriggered) {
                        holdTriggered = true
                        isButtonHeld.value = true
                        buttonEvents.tryEmit("ERASER_HOLD_START")
                    }
                }
            }
        } else if (pressed && wasButtonPressed) {
            if (isTouching && !holdTriggered) {
                touchedWhileButtonDown = true
                holdTriggered = true
                holdJob?.cancel()
                isButtonHeld.value = true
                buttonEvents.tryEmit("ERASER_HOLD_START")
            }
        } else if (!pressed && wasButtonPressed) {
            wasButtonPressed = false
            holdJob?.cancel()
            val elapsed = now - buttonDownAtMs
            val wasHold = holdTriggered
            isButtonHeld.value = false
            holdTriggered = false
            if (!wasHold && !touchedWhileButtonDown && elapsed in 10L..250L) {
                // Clique rápido no botão da S Pen: alterna entre os pincéis
                buttonEvents.tryEmit("CYCLE_PEN")
            } else if (wasHold) {
                // Ao segurar o botão da S Pen: troca para borracha
                buttonEvents.tryEmit("ERASER_HOLD_END")
            }
        }
    }
}

data class PenPreset(val pen: PenType, val color: Int, val width: Float)

enum class DrawShape(val label: String) {
    FREE("Livre"),
    LINE("Linha"),
    RECT("Retângulo"),
    OVAL("Círculo"),
    ARROW("Seta"),
}

enum class StrokeLineStyle(val label: String) {
    SOLID("Contínuo"),
    UNDERLINE("Sublinhado"),
    WAVY("Ondulado"),
    DASHED("Tracejado"),
    DOTTED("Pontilhado"),
}

internal fun buildWavySampleOffsets(pts: List<InkPoint>, amplitude: Float, wavelength: Float): List<Offset> {
    if (pts.size < 2) return pts.map { Offset(it.x, it.y) }
    val safeWave = wavelength.coerceAtLeast(6f)
    val step = (safeWave / 8f).coerceAtLeast(1.2f)
    val out = ArrayList<Offset>(pts.size * 4)
    var distAccum = 0f
    var prevX = pts[0].x
    var prevY = pts[0].y
    out.add(Offset(prevX, prevY))
    for (i in 1 until pts.size) {
        val ax = pts[i - 1].x; val ay = pts[i - 1].y
        val bx = pts[i].x; val by = pts[i].y
        val dx = bx - ax; val dy = by - ay
        val segLen = hypot(dx, dy)
        if (segLen < 0.05f) continue
        val nx = -dy / segLen
        val ny = dx / segLen
        val steps = (segLen / step).toInt().coerceIn(1, 200)
        for (st in 1..steps) {
            val t = st.toFloat() / steps.toFloat()
            val px = ax + dx * t
            val py = ay + dy * t
            distAccum += segLen / steps.toFloat()
            val waveOffset = sin((distAccum / safeWave) * (2.0 * PI)).toFloat() * amplitude
            out.add(Offset(px + nx * waveOffset, py + ny * waveOffset))
        }
        prevX = bx; prevY = by
    }
    return out
}

internal fun buildWavyComposePath(pts: List<InkPoint>, amplitude: Float, wavelength: Float): Path {
    val samples = buildWavySampleOffsets(pts, amplitude, wavelength)
    return Path().apply {
        if (samples.isEmpty()) return@apply
        moveTo(samples[0].x, samples[0].y)
        for (i in 1 until samples.size) {
            lineTo(samples[i].x, samples[i].y)
        }
    }
}

val PenPalette = listOf(
    0xFF111827.toInt(), // Preto
    0xFF6B7280.toInt(), // Cinza
    0xFF1D4ED8.toInt(), // Azul
    0xFF0EA5E9.toInt(), // Azul claro
    0xFF15803D.toInt(), // Verde
    0xFFFACC15.toInt(), // Amarelo
    0xFFF97316.toInt(), // Laranja
    0xFFDC2626.toInt(), // Vermelho
    0xFFEC4899.toInt(), // Rosa
    0xFF7E22CE.toInt(), // Roxo
    0xFF78350F.toInt(), // Marrom
    0xFFFFFFFF.toInt(), // Branco
)

val PenWidths = listOf(3f, 6f, 11f, 18f, 28f)

/** Configuração independente por ferramenta (cor, espessura, transparência, endireitar linhas). */
data class PenToolConfig(
    val color: Int,
    val width: Float,
    val alpha: Float,
    val straightLines: Boolean = false,
    val fitToText: Boolean = false,
    val fitSize: Int = 1, // 0 = fino (16f), 1 = médio (24f), 2 = largo (34f)
)

fun defaultConfigFor(pen: PenType): PenToolConfig = when (pen) {
    PenType.FOUNTAIN -> PenToolConfig(0xFF2563EB.toInt(), 8f, 1f)
    PenType.CALLIGRAPHY -> PenToolConfig(0xFF38BDF8.toInt(), 10f, 1f)
    PenType.BALLPOINT -> PenToolConfig(0xFFF59E0B.toInt(), 6f, 1f)
    PenType.PENCIL -> PenToolConfig(0xFFEF4444.toInt(), 8f, 0.85f)
    PenType.BRUSH -> PenToolConfig(0xFF34D399.toInt(), 18f, 0.9f)
    PenType.HIGHLIGHTER -> PenToolConfig(0xFFFACC15.toInt(), 26f, 0.45f, straightLines = true, fitToText = false, fitSize = 1)
    PenType.TAPE -> PenToolConfig(0xFFEC4899.toInt(), 26f, 0.96f, straightLines = true, fitToText = true, fitSize = 1)
    PenType.LASER -> PenToolConfig(0xFFEF4444.toInt(), 10f, 1f)
    else -> PenToolConfig(0xFF2563EB.toInt(), 6f, 1f)
}

data class LoadedPenState(
    val activePen: PenType,
    val configs: Map<PenType, PenToolConfig>,
    val shortcuts: List<Int>,
    val recents: List<Int>,
    val favorites: List<PenPreset>,
)

fun serializePenState(
    activePen: PenType,
    configs: Map<PenType, PenToolConfig>,
    shortcuts: List<Int>,
    recents: List<Int>,
    favorites: List<PenPreset>,
): String {
    val root = JSONObject().put("activePen", activePen.name)
    val cfgObj = JSONObject()
    configs.forEach { (p, c) ->
        cfgObj.put(p.name, JSONObject()
            .put("color", c.color)
            .put("width", c.width.toDouble())
            .put("alpha", c.alpha.toDouble())
            .put("straightLines", c.straightLines)
            .put("fitToText", c.fitToText)
            .put("fitSize", c.fitSize))
    }
    root.put("configs", cfgObj)
    root.put("shortcuts", JSONArray().apply { shortcuts.forEach { put(it) } })
    root.put("recents", JSONArray().apply { recents.forEach { put(it) } })
    root.put("favorites", JSONArray().apply {
        favorites.forEach { f -> put(JSONObject().put("pen", f.pen.name).put("color", f.color).put("width", f.width.toDouble())) }
    })
    return root.toString()
}

fun deserializePenState(json: String): LoadedPenState? {
    if (json.isBlank()) return null
    return runCatching {
        val root = JSONObject(json)
        val activePen = runCatching { PenType.valueOf(root.optString("activePen")) }.getOrDefault(PenType.BALLPOINT)
        val configs = mutableMapOf<PenType, PenToolConfig>()
        PenType.entries.forEach { configs[it] = defaultConfigFor(it) }
        val cfgObj = root.optJSONObject("configs")
        if (cfgObj != null) {
            PenType.entries.forEach { p ->
                val c = cfgObj.optJSONObject(p.name)
                if (c != null) {
                    val d = defaultConfigFor(p)
                    configs[p] = PenToolConfig(
                        color = c.optInt("color", d.color),
                        width = c.optDouble("width", d.width.toDouble()).toFloat().coerceIn(2f, 50f),
                        alpha = c.optDouble("alpha", d.alpha.toDouble()).toFloat().coerceIn(0.05f, 1f),
                        straightLines = c.optBoolean("straightLines", d.straightLines),
                        fitToText = c.optBoolean("fitToText", d.fitToText),
                        fitSize = c.optInt("fitSize", d.fitSize).coerceIn(0, 2),
                    )
                }
            }
        }
        val shortcuts = buildList {
            val sa = root.optJSONArray("shortcuts")
            if (sa != null) for (i in 0 until sa.length()) add(sa.getInt(i))
        }
        val recents = buildList {
            val ra = root.optJSONArray("recents")
            if (ra != null) for (i in 0 until ra.length()) add(ra.getInt(i))
        }
        val favorites = buildList {
            val fa = root.optJSONArray("favorites")
            if (fa != null) for (i in 0 until fa.length()) {
                val fo = fa.optJSONObject(i) ?: continue
                val fp = runCatching { PenType.valueOf(fo.optString("pen")) }.getOrNull() ?: continue
                add(PenPreset(fp, fo.optInt("color"), fo.optDouble("width", 6.0).toFloat()))
            }
        }
        LoadedPenState(activePen, configs, shortcuts, recents, favorites)
    }.getOrNull()
}

val ColorPages: List<List<Int>> = listOf(
    listOf(0xFFEF4444.toInt(), 0xFFF59E0B.toInt(), 0xFFFACC15.toInt(), 0xFF14B8A6.toInt(), 0xFF38BDF8.toInt(), 0xFF2563EB.toInt(), 0xFF9333EA.toInt(), 0xFF1F2937.toInt()),
    listOf(0xFFFB7185.toInt(), 0xFFEA580C.toInt(), 0xFF0F3D5E.toInt(), 0xFF3B8278.toInt(), 0xFF5B86B8.toInt(), 0xFF5B50A6.toInt(), 0xFFA16207.toInt(), 0xFFD6BE9F.toInt()),
    listOf(0xFFFCA5A5.toInt(), 0xFFFDE047.toInt(), 0xFF86EFAC.toInt(), 0xFF67E8F9.toInt(), 0xFF93C5FD.toInt(), 0xFFD8B4FE.toInt(), 0xFF9CA3AF.toInt(), 0xFFFFFFFF.toInt()),
)

const val CANONICAL_INK_WIDTH = 1000f

data class InkPoint(val x: Float, val y: Float, val p: Float)
data class InkStroke(
    val pen: PenType,
    val color: Int,
    val width: Float,
    val points: List<InkPoint>,
    val alpha: Float = 1f,
    val filled: Boolean = false,
    val recordedAtMs: Long = -1L,
    val lineStyle: StrokeLineStyle = StrokeLineStyle.SOLID,
    val revealed: Boolean = false,
    val refWidth: Float = 0f,
    val layerId: Int = 0,
)

fun strokeScaleForCanvas(s: InkStroke, pageContentWidthPx: Float): Float =
    if (s.refWidth > 0f && pageContentWidthPx > 0f) pageContentWidthPx / s.refWidth else 1f

fun strokeOffsetXForCanvas(s: InkStroke, pageHorizontalInsetPx: Float): Float =
    if (s.refWidth > 0f) pageHorizontalInsetPx else 0f

fun strokePointToDoc(pt: InkPoint, s: InkStroke, pageContentWidthPx: Float, pageHorizontalInsetPx: Float): Offset {
    val sc = strokeScaleForCanvas(s, pageContentWidthPx)
    val ox = strokeOffsetXForCanvas(s, pageHorizontalInsetPx)
    return Offset(pt.x * sc + ox, pt.y * sc)
}

fun docPointsToCanonicalStroke(
    pen: PenType,
    color: Int,
    widthPx: Float,
    docPoints: List<InkPoint>,
    alpha: Float,
    filled: Boolean,
    recordedAtMs: Long,
    lineStyle: StrokeLineStyle,
    pageContentWidthPx: Float,
    pageHorizontalInsetPx: Float,
    layerId: Int = 0,
): InkStroke {
    if (pageContentWidthPx <= 0f) {
        return InkStroke(pen, color, widthPx, docPoints, alpha, filled, recordedAtMs, lineStyle, refWidth = 0f, layerId = layerId)
    }
    val invScale = CANONICAL_INK_WIDTH / pageContentWidthPx
    val canonPts = docPoints.map { pt ->
        InkPoint((pt.x - pageHorizontalInsetPx) * invScale, pt.y * invScale, pt.p)
    }
    return InkStroke(
        pen = pen,
        color = color,
        width = (widthPx * invScale).coerceAtLeast(0.5f),
        points = canonPts,
        alpha = alpha,
        filled = filled,
        recordedAtMs = recordedAtMs,
        lineStyle = lineStyle,
        refWidth = CANONICAL_INK_WIDTH,
        layerId = layerId,
    )
}

fun serializeStrokes(strokes: List<InkStroke>): String {
    if (strokes.isEmpty()) return ""
    val arr = JSONArray()
    for (s in strokes) {
        val pts = JSONArray()
        for (pt in s.points) pts.put(JSONArray().put(pt.x.toDouble()).put(pt.y.toDouble()).put(pt.p.toDouble()))
        val obj = JSONObject()
            .put("pen", s.pen.name)
            .put("color", s.color)
            .put("width", s.width.toDouble())
            .put("alpha", s.alpha.toDouble())
            .put("filled", s.filled)
            .put("recMs", s.recordedAtMs)
            .put("lineStyle", s.lineStyle.name)
            .put("rev", s.revealed)
            .put("pts", pts)
        if (s.refWidth > 0f) obj.put("rw", s.refWidth.toDouble())
        if (s.layerId != 0) obj.put("ly", s.layerId)
        arr.put(obj)
    }
    return arr.toString()
}

fun deserializeStrokes(json: String): List<InkStroke> {
    if (json.isBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pen = runCatching { PenType.valueOf(o.getString("pen")) }.getOrDefault(PenType.BALLPOINT)
                val ptsArr = o.getJSONArray("pts")
                val pts = buildList {
                    for (j in 0 until ptsArr.length()) {
                        val p = ptsArr.getJSONArray(j)
                        add(InkPoint(p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.optDouble(2, 0.5).toFloat()))
                    }
                }
                if (pts.isNotEmpty()) {
                    val ls = runCatching { StrokeLineStyle.valueOf(o.optString("lineStyle", "SOLID")) }.getOrDefault(StrokeLineStyle.SOLID)
                    add(
                        InkStroke(
                            pen = pen,
                            color = o.getInt("color"),
                            width = o.getDouble("width").toFloat(),
                            points = pts,
                            alpha = o.optDouble("alpha", 1.0).toFloat(),
                            filled = o.optBoolean("filled", false),
                            recordedAtMs = o.optLong("recMs", -1L),
                            lineStyle = ls,
                            revealed = o.optBoolean("rev", false),
                            refWidth = o.optDouble("rw", 0.0).toFloat(),
                            layerId = o.optInt("ly", 0),
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())
}

private fun buildShapePoints(shape: DrawShape, x0: Float, y0: Float, x1: Float, y1: Float): List<InkPoint> = when (shape) {
    DrawShape.FREE -> emptyList()
    DrawShape.LINE -> listOf(InkPoint(x0, y0, 0.5f), InkPoint(x1, y1, 0.5f))
    DrawShape.RECT -> listOf(
        InkPoint(x0, y0, 0.5f), InkPoint(x1, y0, 0.5f),
        InkPoint(x1, y1, 0.5f), InkPoint(x0, y1, 0.5f), InkPoint(x0, y0, 0.5f)
    )
    DrawShape.OVAL -> {
        val cx = (x0 + x1) / 2f
        val cy = (y0 + y1) / 2f
        val rx = abs(x1 - x0) / 2f
        val ry = abs(y1 - y0) / 2f
        (0..36).map { step ->
            val ang = (step / 36.0) * 2.0 * PI
            InkPoint(cx + (rx * cos(ang)).toFloat(), cy + (ry * sin(ang)).toFloat(), 0.5f)
        }
    }
    DrawShape.ARROW -> {
        val ang = atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())
        val len = hypot(x1 - x0, y1 - y0).coerceAtLeast(1f)
        val head = (len * 0.22f).coerceIn(14f, 38f)
        val a1 = ang - Math.toRadians(28.0)
        val a2 = ang + Math.toRadians(28.0)
        listOf(
            InkPoint(x0, y0, 0.5f),
            InkPoint(x1, y1, 0.5f),
            InkPoint(x1 - (head * cos(a1)).toFloat(), y1 - (head * sin(a1)).toFloat(), 0.5f),
            InkPoint(x1, y1, 0.5f),
            InkPoint(x1 - (head * cos(a2)).toFloat(), y1 - (head * sin(a2)).toFloat(), 0.5f),
        )
    }
}

private fun recognizeSnapShape(pts: List<InkPoint>): List<InkPoint>? {
    if (pts.size < 6) return null
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    var pathLen = 0f
    for (i in pts.indices) {
        val p = pts[i]
        if (p.x < minX) minX = p.x
        if (p.y < minY) minY = p.y
        if (p.x > maxX) maxX = p.x
        if (p.y > maxY) maxY = p.y
        if (i > 0) pathLen += hypot(p.x - pts[i - 1].x, p.y - pts[i - 1].y)
    }
    val w = maxX - minX
    val h = maxY - minY
    val maxDim = maxOf(w, h)
    if (maxDim < 28f) return null
    val first = pts.first()
    val last = pts.last()
    val chord = hypot(last.x - first.x, last.y - first.y)

    // 1. Forma fechada: Círculo / Elipse ou Retângulo / Quadrado
    if (chord < maxDim * 0.45f && pathLen > maxDim * 1.9f && minOf(w, h) > 18f) {
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        val rx = (w / 2f).coerceAtLeast(1f)
        val ry = (h / 2f).coerceAtLeast(1f)
        val maxR = maxOf(rx, ry)
        var ellipseErr = 0f
        var rectErr = 0f
        for (p in pts) {
            val nr = hypot((p.x - cx) / rx, (p.y - cy) / ry)
            ellipseErr += abs(nr - 1f)
            val dx = minOf(abs(p.x - minX), abs(maxX - p.x))
            val dy = minOf(abs(p.y - minY), abs(maxY - p.y))
            rectErr += minOf(dx, dy) / maxR
        }
        ellipseErr /= pts.size
        rectErr /= pts.size
        return when {
            ellipseErr < rectErr * 1.12f && ellipseErr < 0.28f -> {
                val aspect = minOf(w, h) / maxDim
                if (aspect >= 0.80f) {
                    val r = (w + h) / 4f
                    buildShapePoints(DrawShape.OVAL, cx - r, cy - r, cx + r, cy + r)
                } else {
                    buildShapePoints(DrawShape.OVAL, minX, minY, maxX, maxY)
                }
            }
            rectErr < 0.26f -> {
                val aspect = minOf(w, h) / maxDim
                if (aspect >= 0.85f) {
                    val half = (w + h) / 4f
                    buildShapePoints(DrawShape.RECT, cx - half, cy - half, cx + half, cy + half)
                } else {
                    buildShapePoints(DrawShape.RECT, minX, minY, maxX, maxY)
                }
            }
            else -> null
        }
    }

    // 2. Linha reta
    if (chord >= 28f && pathLen <= chord * 1.15f) {
        var x1 = last.x
        var y1 = last.y
        if (abs(y1 - first.y) < chord * 0.10f) y1 = first.y
        else if (abs(x1 - first.x) < chord * 0.10f) x1 = first.x
        return buildShapePoints(DrawShape.LINE, first.x, first.y, x1, y1)
    }

    // 3. Seta (haste reta + ponta em V no final)
    var tipIdx = 0
    var tipDist = 0f
    for (i in pts.indices) {
        val d = hypot(pts[i].x - first.x, pts[i].y - first.y)
        if (d > tipDist) { tipDist = d; tipIdx = i }
    }
    if (tipDist >= 36f && tipIdx >= (pts.size * 0.50f).toInt() && tipIdx < pts.lastIndex - 2) {
        var shaftLen = 0f
        for (i in 1..tipIdx) shaftLen += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        val tailLen = pathLen - shaftLen
        val tip = pts[tipIdx]
        val endToTip = hypot(last.x - tip.x, last.y - tip.y)
        if (shaftLen <= tipDist * 1.18f && tailLen >= 14f && endToTip <= tipDist * 0.45f) {
            var tx = tip.x
            var ty = tip.y
            if (abs(ty - first.y) < tipDist * 0.08f) ty = first.y
            else if (abs(tx - first.x) < tipDist * 0.08f) tx = first.x
            return buildShapePoints(DrawShape.ARROW, first.x, first.y, tx, ty)
        }
    }

    return null
}

private fun isStrikeThroughEraseGesture(
    pts: List<InkPoint>,
    existing: List<InkStroke>,
    pageContentWidthPx: Float = 0f,
    pageHorizontalInsetPx: Float = 0f,
): Boolean {
    if (pts.size < 3 || existing.isEmpty()) return false
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    var pathLen = 0f
    for (i in pts.indices) {
        val b = pts[i]
        if (b.x < minX) minX = b.x; if (b.y < minY) minY = b.y
        if (b.x > maxX) maxX = b.x; if (b.y > maxY) maxY = b.y
        if (i > 0) pathLen += hypot(b.x - pts[i - 1].x, b.y - pts[i - 1].y)
    }
    val dx = maxX - minX
    val dy = maxY - minY
    if (dx < 36f || dy > 28f || pathLen > dx * 1.28f) return false
    val hitRect = Rect(minX - 6f, minY - 12f, maxX + 6f, maxY + 12f)
    return existing.any { s ->
        s.points.any { p -> hitRect.contains(strokePointToDoc(p, s, pageContentWidthPx, pageHorizontalInsetPx)) }
    }
}

private fun strokesBounds(
    strokes: List<InkStroke>,
    indices: Set<Int>,
    pageContentWidthPx: Float = 0f,
    pageHorizontalInsetPx: Float = 0f,
): Rect? {
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    var any = false
    for (idx in indices) {
        val s = strokes.getOrNull(idx) ?: continue
        val sc = strokeScaleForCanvas(s, pageContentWidthPx)
        val ox = strokeOffsetXForCanvas(s, pageHorizontalInsetPx)
        for (p in s.points) {
            val dx = p.x * sc + ox
            val dy = p.y * sc
            any = true
            if (dx < minX) minX = dx
            if (dy < minY) minY = dy
            if (dx > maxX) maxX = dx
            if (dy > maxY) maxY = dy
        }
    }
    return if (!any) null else Rect(minX - 10f, minY - 10f, maxX + 10f, maxY + 10f)
}

private fun pointInPolygon(x: Float, y: Float, poly: List<InkPoint>): Boolean {
    var inside = false
    var j = poly.lastIndex
    for (i in poly.indices) {
        val xi = poly[i].x; val yi = poly[i].y
        val xj = poly[j].x; val yj = poly[j].y
        val intersect = ((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / ((yj - yi).takeIf { it != 0f } ?: 0.0001f) + xi)
        if (intersect) inside = !inside
        j = i
    }
    return inside
}

/** Camada de desenho com suporte à S Pen (pressão, botão lateral como borracha, formas, laço, rejeição de palma). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun InkCanvas(
    strokes: List<InkStroke>,
    enabled: Boolean,
    penOnly: Boolean,
    pen: PenType,
    shape: DrawShape = DrawShape.FREE,
    shapeFill: Boolean = false,
    lineStyle: StrokeLineStyle = StrokeLineStyle.SOLID,
    straightHighlighter: Boolean = false,
    color: Int,
    width: Float,
    alpha: Float = 1f,
    eraserRadius: Float = 26f,
    lassoRectMode: Boolean = false,
    lassoIncludePartial: Boolean = true,
    scrollOffsetY: Float = 0f,
    zoom: Float = 1f,
    pan: Offset = Offset.Zero,
    selectedIndices: Set<Int> = emptySet(),
    onSelectStrokes: (Set<Int>) -> Unit = {},
    onSelectionBoundsChange: (Rect?) -> Unit = {},
    onMoveSelected: (Float, Float) -> Unit = { _, _ -> },
    recordedAudioElapsedMs: () -> Long = { -1L },
    scribbleToErase: Boolean = false,
    stabilizerEnabled: Boolean = false,
    onEraseInBounds: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onToggleTapeAt: (Float, Float) -> Boolean = { _, _ -> false },
    onTapAudioStroke: ((Long) -> Unit)? = null,
    rulerState: VirtualRulerState? = null,
    pageHorizontalInsetPx: Float = 0f,
    onPageContentWidthChange: (Float) -> Unit = {},
    activeLayerId: Int = 0,
    hiddenLayers: Set<Int> = emptySet(),
    onStrokeFinishedAtDocX: ((Float) -> Unit)? = null,
    onAddStroke: (InkStroke) -> Unit,
    onEraseAt: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = remember { ArrayList<InkPoint>(256) }
    var activeTick by remember { mutableIntStateOf(0) }
    val view = androidx.compose.ui.platform.LocalView.current
    var canvasWidthPx by remember { mutableFloatStateOf(0f) }
    val pageContentWidthPx = if (canvasWidthPx > 0f) (canvasWidthPx - 2f * pageHorizontalInsetPx).coerceAtLeast(100f) else 0f
    val curPageContentWidthPx by rememberUpdatedState(pageContentWidthPx)
    val curPageInsetPx by rememberUpdatedState(pageHorizontalInsetPx)
    var activePen by remember { mutableStateOf(pen) }
    var shapeStart by remember { mutableStateOf<Offset?>(null) }
    var shapeEnd by remember { mutableStateOf<Offset?>(null) }
    var lassoRectStart by remember { mutableStateOf<Offset?>(null) }
    var lassoRectEnd by remember { mutableStateOf<Offset?>(null) }
    var eraserCursorPos by remember { mutableStateOf<Offset?>(null) }
    var draggingSelection by remember { mutableStateOf(false) }
    var lastDrag by remember { mutableStateOf(Offset.Zero) }
    val curScrollY by rememberUpdatedState(scrollOffsetY)
    val haptic = LocalHapticFeedback.current
    var isFreeDrawing by remember { mutableStateOf(false) }
    var snappedCurrent by remember { mutableStateOf(false) }
    var holdAnchor by remember { mutableStateOf(Offset.Zero) }
    var lastMoveAt by remember { mutableLongStateOf(0L) }
    var fingerTapeDown by remember { mutableStateOf<Offset?>(null) }
    var fingerTapeAt by remember { mutableLongStateOf(0L) }

    // Hold-to-Snap: segurar a ponta da S Pen parada por ~0,5s no final do traço converte em forma perfeita
    LaunchedEffect(isFreeDrawing) {
        while (isFreeDrawing && !snappedCurrent) {
            kotlinx.coroutines.delay(65L)
            if (System.currentTimeMillis() - lastMoveAt >= 500L && active.size >= 6) {
                val snapped = recognizeSnapShape(active)
                if (snapped != null) {
                    active.clear()
                    active.addAll(snapped)
                    activeTick++
                    snappedCurrent = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
        }
    }

    // Traços temporários da Caneta Laser (desaparecem automaticamente após ~2s, inclusive formas)
    data class LaserTrail(val stroke: InkStroke, val createdAt: Long)
    val laserTrails = remember { mutableStateListOf<LaserTrail>() }
    var laserTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(laserTrails.size) {
        while (laserTrails.isNotEmpty()) {
            val now = System.currentTimeMillis()
            laserTrails.removeAll { now - it.createdAt > 2000L }
            laserTick = now
            kotlinx.coroutines.delay(45L)
        }
    }

    val selectionBounds = remember(selectedIndices, strokes.size, pageContentWidthPx, pageHorizontalInsetPx) {
        if (selectedIndices.isEmpty()) null else strokesBounds(strokes, selectedIndices, pageContentWidthPx, pageHorizontalInsetPx)
    }
    LaunchedEffect(selectionBounds, scrollOffsetY) {
        onSelectionBoundsChange(selectionBounds?.translate(0f, -scrollOffsetY))
    }

    val sizedModifier = modifier.onSizeChanged { sz ->
        if (sz.width > 0) {
            val w = sz.width.toFloat()
            if (canvasWidthPx != w) {
                canvasWidthPx = w
                onPageContentWidthChange((w - 2f * pageHorizontalInsetPx).coerceAtLeast(100f))
            }
        }
    }
    val hasAnyTape = strokes.any { it.pen == PenType.TAPE }
    val baseModifier = if (!enabled && !hasAnyTape) sizedModifier else sizedModifier.pointerInteropFilter { ev ->
        var stylusIdx = -1
        for (i in 0 until ev.pointerCount) {
            val t = ev.getToolType(i)
            if (t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER) {
                stylusIdx = i
                break
            }
        }
        val isStylus = stylusIdx >= 0
        if (!enabled || (penOnly && !isStylus)) {
            // Toque com o DEDO ou S Pen (mesmo em modo leitura/pan) sobre uma Fita de Estudo: oculta/revela
            val idx0 = if (stylusIdx >= 0) stylusIdx else 0
            val fz = zoom.coerceAtLeast(0.1f)
            val fx = (ev.getX(idx0) - pan.x) / fz
            val fy = (ev.getY(idx0) - pan.y) / fz + curScrollY
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val hit = strokes.any { s -> isPointNearTapeStroke(s, fx, fy, pageContentWidthPx = curPageContentWidthPx, pageHorizontalInsetPx = curPageInsetPx) }
                    if (!hit) return@pointerInteropFilter false
                    fingerTapeDown = Offset(fx, fy); fingerTapeAt = System.currentTimeMillis()
                    return@pointerInteropFilter true
                }
                MotionEvent.ACTION_UP -> {
                    val d = fingerTapeDown
                    fingerTapeDown = null
                    if (d != null && hypot(fx - d.x, fy - d.y) < 28f && System.currentTimeMillis() - fingerTapeAt < 650L) {
                        onToggleTapeAt(d.x, d.y)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    return@pointerInteropFilter true
                }
                MotionEvent.ACTION_MOVE -> {
                    val d = fingerTapeDown ?: return@pointerInteropFilter false
                    if (ev.pointerCount > 1 || hypot(fx - d.x, fy - d.y) > 28f) { fingerTapeDown = null; return@pointerInteropFilter false }
                    return@pointerInteropFilter true
                }
                else -> { fingerTapeDown = null; return@pointerInteropFilter false }
            }
        }
        val ptrIdx = if (stylusIdx >= 0) stylusIdx else 0
        val invZ = zoom.coerceAtLeast(0.1f)
        val px = (ev.getX(ptrIdx) - pan.x) / invZ
        val py = (ev.getY(ptrIdx) - pan.y) / invZ
        val rawPress = ev.getPressure(ptrIdx).coerceIn(0.1f, 1.5f)
        val tiltRad = if (isStylus) ev.getAxisValue(MotionEvent.AXIS_TILT, ptrIdx).coerceIn(0f, 1.57f) else 0f
        val pPress = if (pen == PenType.PENCIL && tiltRad > 0.35f) {
            (rawPress + ((tiltRad - 0.35f) / 0.65f).coerceIn(0f, 1.25f)).coerceIn(0.1f, 2.35f)
        } else rawPress
        val mappedAction = when (ev.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> if (ev.actionIndex == ptrIdx) MotionEvent.ACTION_DOWN else -1
            MotionEvent.ACTION_POINTER_UP -> if (ev.actionIndex == ptrIdx) MotionEvent.ACTION_UP else -1
            else -> ev.actionMasked
        }
        if (mappedAction == -1) return@pointerInteropFilter true

        if (mappedAction == MotionEvent.ACTION_CANCEL || (ev.flags and MotionEvent.FLAG_CANCELED) != 0) {
            active.clear(); activeTick++; shapeStart = null; shapeEnd = null; lassoRectStart = null; lassoRectEnd = null; eraserCursorPos = null; draggingSelection = false
            isFreeDrawing = false; snappedCurrent = false
            return@pointerInteropFilter true
        }

        val stylusEraser = SPenController.isStylusButtonDown(ev) || SPenController.isButtonHeld.value
        val effectivePen = if (stylusEraser) PenType.ERASER else pen
        val effectiveShape = if (straightHighlighter && shape == DrawShape.FREE && effectivePen != PenType.ERASER && effectivePen != PenType.LASSO) DrawShape.LINE else shape
        val sy = curScrollY
        val docY = py + sy

        when (mappedAction) {
            MotionEvent.ACTION_DOWN -> {
                if (isStylus) runCatching { view.requestUnbufferedDispatch(ev) }
                // Fecha qualquer janela de cores/ferramentas aberta ao começar a escrever ou tocar na folha
                SPenController.dismissPopups()
                activePen = effectivePen
                if (effectivePen == PenType.LASSO && selectionBounds != null && selectionBounds.contains(Offset(px, docY))) {
                    draggingSelection = true
                    lastDrag = Offset(px, docY)
                } else if (effectivePen == PenType.LASSO && lassoRectMode) {
                    draggingSelection = false
                    onSelectStrokes(emptySet())
                    lassoRectStart = Offset(px, docY)
                    lassoRectEnd = Offset(px, docY)
                } else if (effectivePen == PenType.LASSO) {
                    draggingSelection = false
                    onSelectStrokes(emptySet())
                    active.clear()
                    active.add(InkPoint(px, docY, 0.5f))
                } else if (effectivePen == PenType.ERASER) {
                    eraserCursorPos = Offset(px, docY)
                    onEraseAt(px, docY)
                } else if (effectiveShape != DrawShape.FREE) {
                    shapeStart = Offset(px, docY)
                    shapeEnd = Offset(px, docY)
                } else {
                    active.clear()
                    active.add(InkPoint(px, docY, pPress))
                    snappedCurrent = false
                    holdAnchor = Offset(px, docY)
                    lastMoveAt = System.currentTimeMillis()
                    isFreeDrawing = true
                }
                true
            }
            MotionEvent.ACTION_MOVE -> {
                // Se o usuário segurar o botão da S Pen durante o traço, muda para borracha imediatamente
                if (stylusEraser && activePen != PenType.ERASER) {
                    active.clear()
                    shapeStart = null; shapeEnd = null
                    lassoRectStart = null; lassoRectEnd = null
                    isFreeDrawing = false; snappedCurrent = false
                    activePen = PenType.ERASER
                } else if (!stylusEraser && activePen == PenType.ERASER && pen != PenType.ERASER) {
                    // Soltou o botão da S Pen sem tirar a ponta da tela: volta para o modo de escrita
                    eraserCursorPos = null
                    activePen = pen
                    if (effectiveShape != DrawShape.FREE) {
                        shapeStart = Offset(px, docY)
                        shapeEnd = Offset(px, docY)
                    } else if (activePen != PenType.LASSO) {
                        active.clear()
                        active.add(InkPoint(px, docY, pPress))
                        holdAnchor = Offset(px, docY)
                        lastMoveAt = System.currentTimeMillis()
                        isFreeDrawing = true
                    }
                }
                if (activePen == PenType.LASSO && draggingSelection) {
                    val dx = px - lastDrag.x
                    val dy = docY - lastDrag.y
                    if (dx != 0f || dy != 0f) {
                        onMoveSelected(dx, dy)
                        lastDrag = Offset(px, docY)
                    }
                } else if (activePen == PenType.LASSO && lassoRectMode) {
                    lassoRectEnd = Offset(px, docY)
                } else if (activePen == PenType.LASSO) {
                    active.add(InkPoint(px, docY, 0.5f))
                } else if (activePen == PenType.ERASER) {
                    eraserCursorPos = Offset(px, docY)
                    for (h in 0 until ev.historySize) {
                        val hx = (ev.getHistoricalX(ptrIdx, h) - pan.x) / invZ
                        val hy = (ev.getHistoricalY(ptrIdx, h) - pan.y) / invZ + sy
                        onEraseAt(hx, hy)
                    }
                    onEraseAt(px, docY)
                } else if (effectiveShape != DrawShape.FREE) {
                    val s0 = shapeStart
                    val endY = if (straightHighlighter && s0 != null && abs(docY - s0.y) < 28f) s0.y else docY
                    shapeEnd = Offset(px, endY)
                } else if (!snappedCurrent) {
                    var lastP = active.lastOrNull()
                    val rSt = rulerState
                    fun maybeSnap(ix: Float, iy: Float): Pair<Float, Float> {
                        if (rSt == null || !rSt.visible) return ix to iy
                        val rcx = (rSt.centerX - pan.x) / invZ
                        val rcy = (rSt.centerY - pan.y) / invZ + sy
                        return snapPointToRulerEdge(
                            ix, iy, rcx, rcy, rSt.angleDeg,
                            halfThicknessPx = rSt.halfThicknessPx / invZ,
                            snapThresholdPx = 36f / invZ
                        )
                    }
                    for (h in 0 until ev.historySize) {
                        val rawHx = (ev.getHistoricalX(ptrIdx, h) - pan.x) / invZ
                        val rawHy = (ev.getHistoricalY(ptrIdx, h) - pan.y) / invZ + sy
                        val (hx, hy) = maybeSnap(rawHx, rawHy)
                        if (lastP == null || hypot(hx - lastP.x, hy - lastP.y) >= 1.2f) {
                            val hp = ev.getHistoricalPressure(ptrIdx, h).coerceIn(0.1f, 1.5f)
                            val smoothP = if (lastP != null) lastP.p * 0.45f + hp * 0.55f else hp
                            val pt = InkPoint(hx, hy, smoothP)
                            active.add(pt)
                            lastP = pt
                        }
                    }
                    val (sx, syDoc) = maybeSnap(px, docY)
                    if (lastP == null || hypot(sx - lastP.x, syDoc - lastP.y) >= 1.2f) {
                        val smoothP = if (lastP != null) lastP.p * 0.45f + pPress * 0.55f else pPress
                        active.add(InkPoint(sx, syDoc, smoothP))
                    }
                    if (hypot(px - holdAnchor.x, docY - holdAnchor.y) > 10f) {
                        holdAnchor = Offset(px, docY)
                        lastMoveAt = System.currentTimeMillis()
                    }
                }
                activeTick++
                true
            }
            MotionEvent.ACTION_UP -> {
                eraserCursorPos = null
                val wasSnapped = snappedCurrent
                isFreeDrawing = false
                snappedCurrent = false
                if (activePen == PenType.LASSO && draggingSelection) {
                    draggingSelection = false
                } else if (activePen == PenType.LASSO && lassoRectMode) {
                    val r0 = lassoRectStart; val r1 = lassoRectEnd
                    if (r0 != null && r1 != null) {
                        val selRect = Rect(minOf(r0.x, r1.x), minOf(r0.y, r1.y), maxOf(r0.x, r1.x), maxOf(r0.y, r1.y))
                        val pw = curPageContentWidthPx; val ins = curPageInsetPx
                        val picked = strokes.indices.filter { idx ->
                            val s = strokes[idx]
                            if (s.layerId in hiddenLayers) return@filter false
                            val pts = s.points
                            if (lassoIncludePartial) pts.any { pt -> selRect.contains(strokePointToDoc(pt, s, pw, ins)) }
                            else pts.isNotEmpty() && pts.all { pt -> selRect.contains(strokePointToDoc(pt, s, pw, ins)) }
                        }.toSet()
                        onSelectStrokes(picked)
                    }
                    lassoRectStart = null; lassoRectEnd = null
                } else if (activePen == PenType.LASSO && active.size >= 3) {
                    val poly = active.toList()
                    val pw = curPageContentWidthPx; val ins = curPageInsetPx
                    val picked = strokes.indices.filter { idx ->
                        val s = strokes[idx]
                        if (s.layerId in hiddenLayers) return@filter false
                        val pts = s.points
                        if (lassoIncludePartial) pts.any { pt ->
                            val dp = strokePointToDoc(pt, s, pw, ins)
                            pointInPolygon(dp.x, dp.y, poly)
                        } else pts.isNotEmpty() && pts.all { pt ->
                            val dp = strokePointToDoc(pt, s, pw, ins)
                            pointInPolygon(dp.x, dp.y, poly)
                        }
                    }.toSet()
                    onSelectStrokes(picked)
                    active.clear()
                } else if (activePen == PenType.LASSO) {
                    active.clear()
                } else if (activePen == PenType.LASER) {
                    if (effectiveShape != DrawShape.FREE) {
                        val s0 = shapeStart; val s1 = shapeEnd
                        if (s0 != null && s1 != null && hypot(s1.x - s0.x, s1.y - s0.y) > 4f) {
                            val pts = buildShapePoints(effectiveShape, s0.x, s0.y, s1.x, s1.y)
                            laserTrails += LaserTrail(InkStroke(PenType.LASER, color, width.coerceAtLeast(6f), pts, 1f), System.currentTimeMillis())
                        }
                        shapeStart = null; shapeEnd = null
                    } else if (active.isNotEmpty()) {
                        laserTrails += LaserTrail(InkStroke(PenType.LASER, color, width.coerceAtLeast(6f), active.toList(), 1f), System.currentTimeMillis())
                        active.clear()
                    }
                } else if (activePen != PenType.ERASER && effectiveShape != DrawShape.FREE) {
                    val s0 = shapeStart; val s1 = shapeEnd
                    if (s0 != null && s1 != null && hypot(s1.x - s0.x, s1.y - s0.y) > 8f) {
                        val pts = buildShapePoints(effectiveShape, s0.x, s0.y, s1.x, s1.y)
                        val shouldFill = (effectiveShape == DrawShape.RECT || effectiveShape == DrawShape.OVAL) &&
                            (shapeFill || activePen == PenType.HIGHLIGHTER)
                        onAddStroke(
                            docPointsToCanonicalStroke(
                                activePen, color, width, pts, alpha,
                                filled = shouldFill, recordedAtMs = recordedAudioElapsedMs(), lineStyle = lineStyle,
                                pageContentWidthPx = curPageContentWidthPx, pageHorizontalInsetPx = curPageInsetPx,
                                layerId = activeLayerId
                            )
                        )
                        onStrokeFinishedAtDocX?.invoke(s1.x)
                    } else if (s0 != null && onToggleTapeAt(s0.x, s0.y)) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    shapeStart = null; shapeEnd = null
                } else if (activePen != PenType.ERASER && active.isNotEmpty()) {
                    val isTap = active.size <= 3 && hypot(active.last().x - active.first().x, active.last().y - active.first().y) < 14f
                    if (isTap && onToggleTapeAt(active.first().x, active.first().y)) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        active.clear()
                    } else if (isTap && onTapAudioStroke != null && active.isNotEmpty()) {
                        val tx = active.first().x; val ty = active.first().y
                        val pw = curPageContentWidthPx; val ins = curPageInsetPx
                        val audioHit = strokes.lastOrNull { s ->
                            s.recordedAtMs >= 0L && s.points.any { p ->
                                val dp = strokePointToDoc(p, s, pw, ins)
                                hypot(dp.x - tx, dp.y - ty) <= 24f
                            }
                        }
                        if (audioHit != null) {
                            onTapAudioStroke(audioHit.recordedAtMs)
                            active.clear()
                        } else {
                            onAddStroke(
                                docPointsToCanonicalStroke(
                                    activePen, color, width, active.toList(), alpha,
                                    filled = false, recordedAtMs = recordedAudioElapsedMs(), lineStyle = lineStyle,
                                    pageContentWidthPx = curPageContentWidthPx, pageHorizontalInsetPx = curPageInsetPx,
                                    layerId = activeLayerId
                                )
                            )
                            onStrokeFinishedAtDocX?.invoke(active.last().x)
                        }
                    } else if (scribbleToErase && !wasSnapped && effectiveShape == DrawShape.FREE && activePen != PenType.TAPE && isStrikeThroughEraseGesture(active, strokes, curPageContentWidthPx, curPageInsetPx)) {
                        var mnX = Float.MAX_VALUE; var mnY = Float.MAX_VALUE
                        var mxX = -Float.MAX_VALUE; var mxY = -Float.MAX_VALUE
                        for (pt in active) {
                            if (pt.x < mnX) mnX = pt.x; if (pt.y < mnY) mnY = pt.y
                            if (pt.x > mxX) mxX = pt.x; if (pt.y > mxY) mxY = pt.y
                        }
                        onEraseInBounds(mnX - 6f, mnY - 12f, mxX + 6f, mxY + 12f)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    } else {
                        val isClosedShape = wasSnapped && active.size >= 5 &&
                            hypot(active.first().x - active.last().x, active.first().y - active.last().y) < 4f
                        val shouldFill = isClosedShape && (shapeFill || activePen == PenType.HIGHLIGHTER)
                        val finalPts = if (stabilizerEnabled && !wasSnapped && active.size >= 4) {
                            buildList {
                                add(active.first())
                                for (i in 1 until active.lastIndex) {
                                    val prev = active[i - 1]; val cur = active[i]; val next = active[i + 1]
                                    add(InkPoint((prev.x + cur.x * 2f + next.x) * 0.25f, (prev.y + cur.y * 2f + next.y) * 0.25f, cur.p))
                                }
                                add(active.last())
                            }
                        } else active.toList()
                        onAddStroke(
                            docPointsToCanonicalStroke(
                                activePen, color, width, finalPts, alpha,
                                filled = shouldFill, recordedAtMs = recordedAudioElapsedMs(), lineStyle = lineStyle,
                                pageContentWidthPx = curPageContentWidthPx, pageHorizontalInsetPx = curPageInsetPx,
                                layerId = activeLayerId
                            )
                        )
                        finalPts.maxOfOrNull { it.x }?.let { mx -> onStrokeFinishedAtDocX?.invoke(mx) }
                    }
                    active.clear()
                }
                activeTick++
                true
            }
            else -> false
        }
    }

    // Cache incremental de Path e limites verticais por traço (culling de viewport e O(1) ao adicionar novo traço)
    data class CachedStroke(val stroke: InkStroke, val path: Path?, val minX: Float, val maxX: Float, val minY: Float, val maxY: Float)
    val strokeCacheMap = remember { java.util.IdentityHashMap<InkStroke, CachedStroke>() }
    val cachedStrokes = remember(strokes.toList()) {
        val list = ArrayList<CachedStroke>(strokes.size)
        for (s in strokes) {
            val existing = strokeCacheMap[s]
            if (existing != null) {
                list.add(existing)
            } else {
                var minX = Float.MAX_VALUE
                var maxX = -Float.MAX_VALUE
                var minY = Float.MAX_VALUE
                var maxY = -Float.MAX_VALUE
                val pts = s.points
                for (p in pts) {
                    if (p.x < minX) minX = p.x
                    if (p.x > maxX) maxX = p.x
                    if (p.y < minY) minY = p.y
                    if (p.y > maxY) maxY = p.y
                }
                val pad = s.width + 12f
                val path = if (pts.size >= 2 && s.lineStyle == StrokeLineStyle.WAVY) {
                    val effW = if (s.pen == PenType.HIGHLIGHTER) (s.width * 0.28f).coerceIn(2.0f, 7.0f) else s.width.coerceAtLeast(2.0f)
                    buildWavyComposePath(pts, amplitude = (effW * 0.72f).coerceIn(2.0f, 6.5f), wavelength = (effW * 4.0f).coerceIn(10f, 28f))
                } else if (pts.size >= 2 && (s.pen.pressureGain <= 0.15f || pts.size <= 5 || s.lineStyle == StrokeLineStyle.UNDERLINE)) {
                    Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 1 until pts.size) {
                            val prev = pts[i - 1]; val cur = pts[i]
                            if (pts.size <= 5) lineTo(cur.x, cur.y)
                            else quadraticTo(prev.x, prev.y, (prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
                        }
                        if (pts.size > 5) lineTo(pts.last().x, pts.last().y)
                    }
                } else null
                val created = CachedStroke(s, path, minX - pad, maxX + pad, minY - pad, maxY + pad)
                strokeCacheMap[s] = created
                list.add(created)
            }
        }
        if (strokeCacheMap.size > strokes.size + 64) {
            val activeSet = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<InkStroke, Boolean>())
            activeSet.addAll(strokes)
            strokeCacheMap.keys.retainAll(activeSet)
        }
        list
    }

    fun androidx.compose.ui.graphics.drawscope.DrawScope.drawInkStroke(s: InkStroke, cachedPath: Path? = null) {
        val isAccentUnderline = s.lineStyle == StrokeLineStyle.UNDERLINE || s.lineStyle == StrokeLineStyle.WAVY
        val effAlpha = when {
            s.pen == PenType.TAPE && s.revealed -> 0.14f
            s.pen == PenType.HIGHLIGHTER && isAccentUnderline -> (s.alpha * 0.88f).coerceIn(0.25f, 0.96f)
            else -> (s.pen.alpha * s.alpha).coerceIn(0.05f, 1f)
        }
        val effWidth = if (s.pen == PenType.HIGHLIGHTER && isAccentUnderline) {
            (s.width * 0.28f).coerceIn(2.0f, 7.0f)
        } else s.width
        val c = Color(s.color).copy(alpha = effAlpha)
        val pts = s.points
        // Destaque visual discreto para Audio Bookmarks (traços sincronizados com gravação de áudio)
        if (s.recordedAtMs >= 0L && pts.isNotEmpty()) {
            val anchor = Offset(pts[0].x, pts[0].y)
            drawCircle(Color(0xFF0EA5E9).copy(alpha = 0.24f), radius = 9f, center = anchor)
            drawCircle(Color(0xFF0284C7).copy(alpha = 0.85f), radius = 3.2f, center = anchor)
        }
        if (pts.size == 1) {
            drawCircle(c, radius = (effWidth * 0.5f).coerceAtLeast(1.5f), center = Offset(pts[0].x, pts[0].y))
            return
        }
        val pathEffect = when (s.lineStyle) {
            StrokeLineStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(effWidth * 2.8f, effWidth * 1.8f), 0f)
            StrokeLineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(2f, (effWidth * 2.1f).coerceAtLeast(8f)), 0f)
            StrokeLineStyle.SOLID, StrokeLineStyle.UNDERLINE, StrokeLineStyle.WAVY -> null
        }
        val strokeStyle = Stroke(
            width = effWidth,
            cap = if (s.lineStyle == StrokeLineStyle.DOTTED || isAccentUnderline) StrokeCap.Round else s.pen.cap,
            join = StrokeJoin.Round,
            pathEffect = pathEffect
        )
        if (cachedPath != null) {
            if (s.filled) {
                drawPath(cachedPath, c.copy(alpha = (c.alpha * 0.28f).coerceIn(0.08f, 0.34f)))
            }
            drawPath(cachedPath, c, style = strokeStyle)
            if (s.pen == PenType.TAPE && s.revealed) {
                val guide = Stroke(
                    width = 2.2f,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                )
                drawPath(cachedPath, Color(s.color).copy(alpha = 0.55f), style = guide)
            }
            return
        }
        if (s.lineStyle == StrokeLineStyle.WAVY) {
            val wavy = buildWavyComposePath(
                pts,
                amplitude = (effWidth * 0.72f).coerceIn(2.0f, 6.5f),
                wavelength = (effWidth * 4.0f).coerceIn(10f, 28f)
            )
            drawPath(wavy, c, style = strokeStyle)
            return
        }
        if (s.pen.pressureGain <= 0.15f || pts.size <= 5 || s.lineStyle != StrokeLineStyle.SOLID) {
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) {
                    val prev = pts[i - 1]; val cur = pts[i]
                    if (pts.size <= 5) lineTo(cur.x, cur.y)
                    else quadraticTo(prev.x, prev.y, (prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
                }
                if (pts.size > 5) lineTo(pts.last().x, pts.last().y)
            }
            if (s.filled && pts.size >= 4) {
                drawPath(path, c.copy(alpha = (c.alpha * 0.28f).coerceIn(0.08f, 0.34f)))
            }
            drawPath(path, c, style = strokeStyle)
        } else {
            for (i in 1 until pts.size) {
                val a = pts[i - 1]; val b = pts[i]
                val avgP = (a.p + b.p) * 0.5f
                val isTiltShade = s.pen == PenType.PENCIL && avgP > 1.35f
                val p = avgP.coerceIn(0.2f, if (isTiltShade) 2.35f else 1.4f)
                val angleFactor = if (s.pen == PenType.CALLIGRAPHY) {
                    val dx = abs(b.x - a.x); val dy = abs(b.y - a.y)
                    0.45f + 0.85f * (dy / (dx + dy + 0.01f))
                } else 1f
                val tiltMul = if (isTiltShade) 1.55f else 1f
                val w = s.width * angleFactor * tiltMul * ((1f - s.pen.pressureGain) + s.pen.pressureGain * p * 1.4f)
                val segCol = if (isTiltShade) c.copy(alpha = (c.alpha * 0.58f).coerceAtLeast(0.18f)) else c
                drawLine(segCol, Offset(a.x, a.y), Offset(b.x, b.y), strokeWidth = w.coerceAtLeast(1.5f), cap = s.pen.cap)
            }
        }
    }

    Box(modifier = baseModifier) {
        // Camada 1: traços já finalizados (só redesenha ao adicionar/apagar traços ou rolar a página)
        Canvas(Modifier.matchParentSize()) {
            val invZ = zoom.coerceAtLeast(0.1f)
            val viewLeft = -(pan.x / invZ) - 40f
            val viewRight = (size.width - pan.x) / invZ + 40f
            val viewTop = scrollOffsetY - (pan.y / invZ) - 40f
            val viewBottom = scrollOffsetY + (size.height - pan.y) / invZ + 40f
            withTransform({
                translate(left = pan.x, top = pan.y)
                scale(scaleX = zoom, scaleY = zoom, pivot = Offset.Zero)
                translate(left = 0f, top = -scrollOffsetY)
            }) {
                for (cs in cachedStrokes) {
                    if (cs.stroke.layerId in hiddenLayers) continue
                    val sc = strokeScaleForCanvas(cs.stroke, pageContentWidthPx)
                    val ox = strokeOffsetXForCanvas(cs.stroke, pageHorizontalInsetPx)
                    val dMinX = cs.minX * sc + ox
                    val dMaxX = cs.maxX * sc + ox
                    val dMinY = cs.minY * sc
                    val dMaxY = cs.maxY * sc
                    if (dMaxY >= viewTop && dMinY <= viewBottom && dMaxX >= viewLeft && dMinX <= viewRight) {
                        if (cs.stroke.refWidth > 0f && pageContentWidthPx > 0f) {
                            withTransform({
                                translate(left = ox, top = 0f)
                                scale(scaleX = sc, scaleY = sc, pivot = Offset.Zero)
                            }) {
                                drawInkStroke(cs.stroke, cs.path)
                            }
                        } else {
                            drawInkStroke(cs.stroke, cs.path)
                        }
                    }
                }
                if (selectionBounds != null) {
                    drawRect(
                        color = Color(0xFF2563EB),
                        topLeft = selectionBounds.topLeft,
                        size = Size(selectionBounds.width, selectionBounds.height),
                        style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f)))
                    )
                }
            }
        }
        // Camada 2: traço ativo em tempo real (zero custo dos traços antigos durante a escrita)
        Canvas(Modifier.matchParentSize()) {
            @Suppress("UNUSED_VARIABLE")
            val tick = activeTick
            withTransform({
                translate(left = pan.x, top = pan.y)
                scale(scaleX = zoom, scaleY = zoom, pivot = Offset.Zero)
                translate(left = 0f, top = -scrollOffsetY)
            }) {
                val now = if (laserTick == 0L) System.currentTimeMillis() else laserTick
                for (lt in laserTrails) {
                    val elapsed = now - lt.createdAt
                    val fade = if (elapsed < 1100L) 1f else (1f - (elapsed - 1100f) / 900f).coerceIn(0f, 1f)
                    if (fade > 0f) {
                        drawInkStroke(lt.stroke.copy(width = lt.stroke.width * 2.1f, alpha = fade * 0.28f))
                        drawInkStroke(lt.stroke.copy(alpha = fade))
                    }
                }
                if (lassoRectMode && lassoRectStart != null && lassoRectEnd != null && activePen == PenType.LASSO) {
                    val r0 = lassoRectStart!!; val r1 = lassoRectEnd!!
                    drawRect(
                        color = Color(0xFF2563EB),
                        topLeft = Offset(minOf(r0.x, r1.x), minOf(r0.y, r1.y)),
                        size = Size(abs(r1.x - r0.x), abs(r1.y - r0.y)),
                        style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
                    )
                } else if (active.isNotEmpty() && activePen == PenType.LASSO) {
                    val path = Path().apply {
                        moveTo(active[0].x, active[0].y)
                        for (i in 1 until active.size) lineTo(active[i].x, active[i].y)
                    }
                    drawPath(
                        path, Color(0xFF2563EB),
                        style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
                    )
                } else if (active.isNotEmpty() && activePen != PenType.ERASER) {
                    drawInkStroke(InkStroke(activePen, color, width, active, alpha, lineStyle = lineStyle))
                }
                val s0 = shapeStart; val s1 = shapeEnd
                val drawSh = if (straightHighlighter && shape == DrawShape.FREE && activePen != PenType.ERASER && activePen != PenType.LASSO) DrawShape.LINE else shape
                if (s0 != null && s1 != null && drawSh != DrawShape.FREE && activePen != PenType.ERASER && activePen != PenType.LASSO) {
                    drawInkStroke(InkStroke(activePen, color, width, buildShapePoints(drawSh, s0.x, s0.y, s1.x, s1.y), alpha, lineStyle = lineStyle))
                }
                eraserCursorPos?.let { ep ->
                    drawCircle(
                        color = Color(0xFF94A3B8).copy(alpha = 0.22f),
                        radius = eraserRadius,
                        center = ep
                    )
                    drawCircle(
                        color = Color(0xFF64748B).copy(alpha = 0.85f),
                        radius = eraserRadius,
                        center = ep,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
        }
    }
}

/**
 * Apaga traços na posição (x, y):
 * - areaMode = false (Borracha de traço): apaga pixel a pixel (subdividindo segmentos) conforme o tamanho da borracha.
 * - areaMode = true (Borracha de área): remove o traço/objeto inteiro que encostar na área da borracha.
 * - highlighterOnly = true: apaga somente traços de Marca-texto (PenType.HIGHLIGHTER).
 */
internal fun straightenSelectedStrokes(strokes: List<InkStroke>, selectedIndices: Set<Int>): List<InkStroke> {
    if (selectedIndices.isEmpty()) return strokes
    val pts = mutableListOf<InkPoint>()
    for (idx in selectedIndices) {
        strokes.getOrNull(idx)?.points?.let { pts.addAll(it) }
    }
    if (pts.size < 2) return strokes
    val cx = pts.map { it.x.toDouble() }.average()
    val cy = pts.map { it.y.toDouble() }.average()
    var sxx = 0.0
    var sxy = 0.0
    for (p in pts) {
        val dx = p.x - cx
        val dy = p.y - cy
        sxx += dx * dx
        sxy += dx * dy
    }
    if (sxx < 1.0) return strokes
    val rawAngle = kotlin.math.atan2(sxy, sxx)
    val maxRad = Math.toRadians(25.0)
    val angle = (-rawAngle).coerceIn(-maxRad, maxRad)
    if (kotlin.math.abs(angle) < 0.005) return strokes
    val cosA = kotlin.math.cos(angle)
    val sinA = kotlin.math.sin(angle)
    return strokes.mapIndexed { idx, s ->
        if (idx !in selectedIndices) s
        else s.copy(
            points = s.points.map { p ->
                val dx = p.x - cx
                val dy = p.y - cy
                p.copy(
                    x = (cx + dx * cosA - dy * sinA).toFloat(),
                    y = (cy + dx * sinA + dy * cosA).toFloat(),
                )
            }
        )
    }
}

internal fun isPointNearTapeStroke(
    s: InkStroke,
    x: Float,
    y: Float,
    extraMargin: Float = 20f,
    pageContentWidthPx: Float = 0f,
    pageHorizontalInsetPx: Float = 0f,
): Boolean {
    if (s.pen != PenType.TAPE || s.points.isEmpty()) return false
    val sc = strokeScaleForCanvas(s, pageContentWidthPx)
    val ox = strokeOffsetXForCanvas(s, pageHorizontalInsetPx)
    val lx = (x - ox) / sc
    val ly = y / sc
    val threshold = s.width * 0.65f + (extraMargin / sc)
    if (s.points.size == 1) {
        return hypot(s.points[0].x - lx, s.points[0].y - ly) <= threshold
    }
    for (i in 1 until s.points.size) {
        val a = s.points[i - 1]
        val b = s.points[i]
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        val t = if (len2 <= 0.0001f) 0f else (((lx - a.x) * dx + (ly - a.y) * dy) / len2).coerceIn(0f, 1f)
        val px = a.x + t * dx
        val py = a.y + t * dy
        if (hypot(lx - px, ly - py) <= threshold) return true
    }
    return false
}

fun eraseHitTest(
    strokes: List<InkStroke>,
    x: Float,
    y: Float,
    radius: Float = 26f,
    areaMode: Boolean = false,
    highlighterOnly: Boolean = false,
    pageContentWidthPx: Float = 0f,
    pageHorizontalInsetPx: Float = 0f,
    hiddenLayers: Set<Int> = emptySet(),
): List<InkStroke> {
    if (areaMode) {
        return strokes.filterNot { s ->
            if (s.layerId in hiddenLayers) return@filterNot false
            if (highlighterOnly && s.pen != PenType.HIGHLIGHTER) return@filterNot false
            val sc = strokeScaleForCanvas(s, pageContentWidthPx)
            val ox = strokeOffsetXForCanvas(s, pageHorizontalInsetPx)
            val lx = (x - ox) / sc
            val ly = y / sc
            val hitR = (radius / sc) + s.width * 0.5f
            val pts = s.points
            if (pts.any { hypot(it.x - lx, it.y - ly) <= hitR }) return@filterNot true
            for (i in 1 until pts.size) {
                val ax = pts[i - 1].x; val ay = pts[i - 1].y
                val bx = pts[i].x; val by = pts[i].y
                val dx = bx - ax; val dy = by - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 > 0.001f) (((lx - ax) * dx + (ly - ay) * dy) / len2).coerceIn(0f, 1f) else 0f
                val px = ax + t * dx; val py = ay + t * dy
                if (hypot(px - lx, py - ly) <= hitR) return@filterNot true
            }
            false
        }
    }
    val out = ArrayList<InkStroke>(strokes.size + 4)
    for (s in strokes) {
        if (s.layerId in hiddenLayers) {
            out.add(s)
            continue
        }
        if (highlighterOnly && s.pen != PenType.HIGHLIGHTER) {
            out.add(s)
            continue
        }
        val sc = strokeScaleForCanvas(s, pageContentWidthPx)
        val ox = strokeOffsetXForCanvas(s, pageHorizontalInsetPx)
        val lx = (x - ox) / sc
        val ly = y / sc
        val stepPx = 4f / sc
        val hitR = (radius / sc) + s.width * 0.25f
        val pts = s.points
        if (pts.isEmpty()) continue
        var anySegmentClose = false
        for (i in pts.indices) {
            if (hypot(pts[i].x - lx, pts[i].y - ly) <= hitR) { anySegmentClose = true; break }
            if (i > 0) {
                val ax = pts[i - 1].x; val ay = pts[i - 1].y
                val bx = pts[i].x; val by = pts[i].y
                val dx = bx - ax; val dy = by - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 > 0.001f) (((lx - ax) * dx + (ly - ay) * dy) / len2).coerceIn(0f, 1f) else 0f
                if (hypot(ax + t * dx - lx, ay + t * dy - ly) <= hitR) { anySegmentClose = true; break }
            }
        }
        if (!anySegmentClose) {
            out.add(s)
            continue
        }
        var chunk = ArrayList<InkPoint>()
        for (i in pts.indices) {
            if (i == 0) {
                val p = pts[0]
                if (hypot(p.x - lx, p.y - ly) > hitR) chunk.add(p)
                continue
            }
            val a = pts[i - 1]; val b = pts[i]
            val segLen = hypot(b.x - a.x, b.y - a.y)
            val steps = (segLen / stepPx).toInt().coerceIn(1, 48)
            for (st in 1..steps) {
                val t = st.toFloat() / steps.toFloat()
                val px = a.x + (b.x - a.x) * t
                val py = a.y + (b.y - a.y) * t
                val pp = a.p + (b.p - a.p) * t
                if (hypot(px - lx, py - ly) <= hitR) {
                    if (chunk.isNotEmpty()) {
                        out.add(s.copy(points = chunk))
                        chunk = ArrayList()
                    }
                } else {
                    chunk.add(InkPoint(px, py, pp))
                }
            }
        }
        if (chunk.isNotEmpty()) {
            out.add(s.copy(points = chunk))
        }
    }
    return out
}

/** Barra de caneta e Stylus encaixável em baixo, topo, esquerda ou direita. */
@Composable
fun PenToolbar(
    pen: PenType,
    shape: DrawShape,
    shapeFill: Boolean = false,
    lineStyle: StrokeLineStyle = StrokeLineStyle.SOLID,
    straightHighlighter: Boolean,
    color: Int,
    width: Float,
    alpha: Float,
    penOnly: Boolean,
    eraserRadius: Float = 26f,
    eraserAreaMode: Boolean = false,
    eraseHighlighterOnly: Boolean = false,
    onEraserRadius: (Float) -> Unit = {},
    onEraserAreaMode: (Boolean) -> Unit = {},
    onEraseHighlighterOnly: (Boolean) -> Unit = {},
    lassoRectMode: Boolean = false,
    lassoIncludePartial: Boolean = true,
    onLassoRectMode: (Boolean) -> Unit = {},
    onLassoIncludePartial: (Boolean) -> Unit = {},
    toolConfigs: Map<PenType, PenToolConfig> = emptyMap(),
    dock: String = "BOTTOM",
    onDockChange: (String) -> Unit = {},
    onFloatDrag: (Offset) -> Unit = {},
    onDragEndAtRoot: (Offset) -> Unit = {},
    fitToText: Boolean = false,
    fitSize: Int = 1,
    readOnlyPanMode: Boolean = false,
    handPanMode: Boolean = false,
    colorShortcuts: List<Int> = emptyList(),
    recentColors: List<Int> = emptyList(),
    favorites: List<PenPreset> = emptyList(),
    hasSelection: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onPen: (PenType) -> Unit,
    onShape: (DrawShape) -> Unit,
    onShapeFill: (Boolean) -> Unit = {},
    onLineStyle: (StrokeLineStyle) -> Unit = {},
    onStraightHighlighter: (Boolean) -> Unit,
    onFitToText: (Boolean) -> Unit = {},
    onFitSize: (Int) -> Unit = {},
    onToggleReadOnlyPan: () -> Unit = {},
    onToggleHandPan: () -> Unit = {},
    onColor: (Int) -> Unit,
    onSaveColorShortcut: (Int) -> Unit = {},
    onWidth: (Float) -> Unit,
    onAlpha: (Float) -> Unit,
    onPenOnly: (Boolean) -> Unit,
    onApplyFavorite: (PenPreset) -> Unit = {},
    onSaveFavorite: () -> Unit = {},
    onRemoveFavorite: (PenPreset) -> Unit = {},
    onSwitchToText: () -> Unit = {},
    onDeleteSelection: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClear: () -> Unit,
    hasStudyTapes: Boolean = false,
    allTapesRevealed: Boolean = false,
    onToggleRevealTapes: () -> Unit = {},
    onStartEyedropper: () -> Unit = {},
    minimized: Boolean = false,
    onToggleMinimize: () -> Unit = {},
    stabilizerEnabled: Boolean = false,
    onToggleStabilizer: () -> Unit = {},
    zoomBoxEnabled: Boolean = false,
    onToggleZoomBox: () -> Unit = {},
) {
    var showToolPopup by remember { mutableStateOf(false) }
    var showCustomizeOrderDialog by remember { mutableStateOf(false) }
    val ctxToolbar = androidx.compose.ui.platform.LocalContext.current
    var favoritesPinned by remember {
        mutableStateOf(
            ctxToolbar.getSharedPreferences("dlnotes_toolbar_prefs", android.content.Context.MODE_PRIVATE)
                .getBoolean("pen_favorites_pinned", false)
        )
    }
    var showFavoritesTray by remember { mutableStateOf(favoritesPinned) }
    fun toggleFavoritesPinned() {
        val next = !favoritesPinned
        favoritesPinned = next
        showFavoritesTray = next
        ctxToolbar.getSharedPreferences("dlnotes_toolbar_prefs", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("pen_favorites_pinned", next).apply()
    }
    val defaultOrder = remember {
        listOf(
            "hand_pan", "pen", "highlighter", "eraser", "lasso",
            "undo", "redo", "tape", "favorites", "laser",
            "zoom_lock", "stabilizer", "reveal_tapes"
        )
    }
    var toolbarOrder by remember {
        mutableStateOf(
            run {
                val saved = ctxToolbar.getSharedPreferences("dlnotes_toolbar_prefs", android.content.Context.MODE_PRIVATE)
                    .getString("pen_toolbar_order_v2", null)
                    ?.split(",")
                    ?.filter { it in defaultOrder }
                    ?: emptyList()
                (saved + defaultOrder.filterNot { it in saved })
            }
        )
    }
    fun persistToolbarOrder(newOrder: List<String>) {
        toolbarOrder = newOrder
        ctxToolbar.getSharedPreferences("dlnotes_toolbar_prefs", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("pen_toolbar_order_v2", newOrder.joinToString(","))
            .apply()
    }
    var hiddenTools by remember {
        mutableStateOf(
            ctxToolbar.getSharedPreferences("dlnotes_toolbar_prefs", android.content.Context.MODE_PRIVATE)
                .getString("pen_toolbar_hidden_v2", "")
                ?.split(",")
                ?.filter { it.isNotBlank() && it in defaultOrder }
                ?.toSet()
                ?: emptySet()
        )
    }
    fun persistHiddenTools(newHidden: Set<String>) {
        hiddenTools = newHidden
        ctxToolbar.getSharedPreferences("dlnotes_toolbar_prefs", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("pen_toolbar_hidden_v2", newHidden.joinToString(","))
            .apply()
    }
    var colorPage by remember { mutableIntStateOf(1) } // 0 = atalhos/recentes, 1..3 = paletas
    var showFullColorPicker by remember { mutableStateOf(false) }
    var lastDrawingPen by remember { mutableStateOf(PenType.BALLPOINT) }
    val flexiblePens = listOf(PenType.FOUNTAIN, PenType.CALLIGRAPHY, PenType.BALLPOINT, PenType.PENCIL, PenType.BRUSH)
    LaunchedEffect(pen) {
        if (pen in flexiblePens) lastDrawingPen = pen
    }
    // Fecha automaticamente qualquer janela aberta ao tocar fora ou começar a escrever na página
    val dismissSignal = SPenController.dismissPopupsTrigger.intValue
    LaunchedEffect(dismissSignal) {
        if (dismissSignal > 0) showToolPopup = false
    }
    DisposableEffect(showToolPopup) {
        onDispose {
            if (!showToolPopup) SPenController.activePopupBounds = null
        }
    }
    LaunchedEffect(showToolPopup) {
        if (!showToolPopup) SPenController.activePopupBounds = null
    }

    val isMainPen = pen in flexiblePens
    val customizablePens = flexiblePens + listOf(PenType.HIGHLIGHTER, PenType.TAPE, PenType.LASER)
    val isVertical = dock == "LEFT" || dock == "RIGHT"
    val haptic = LocalHapticFeedback.current
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    var isDraggingBar by remember { mutableStateOf(false) }
    var barRootPos by remember { mutableStateOf(Offset.Zero) }
    var pointerRoot by remember { mutableStateOf(Offset.Zero) }

    fun colorOf(p: PenType): Int = toolConfigs[p]?.color ?: defaultConfigFor(p).color

    @Composable
    fun ToolPopupSection(modifier: Modifier = Modifier) {
        if (showToolPopup && pen == PenType.LASSO) {
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                tonalElevation = 6.dp,
                shadowElevation = 12.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = modifier
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .onGloballyPositioned { SPenController.activePopupBounds = it.boundsInRoot() }
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = !lassoRectMode,
                            onClick = { onLassoRectMode(false) },
                            label = { Text("Laço") },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = lassoRectMode,
                            onClick = { onLassoRectMode(true) },
                            label = { Text("Retângulo") },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton({ showToolPopup = false }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, "Fechar", Modifier.size(18.dp))
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .clickable { onLassoIncludePartial(!lassoIncludePartial) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = lassoIncludePartial,
                            onCheckedChange = onLassoIncludePartial
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Incluir objetos parcialmente selecionados",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
        if (showToolPopup && pen == PenType.ERASER) {
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                tonalElevation = 6.dp,
                shadowElevation = 12.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = modifier
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .onGloballyPositioned { SPenController.activePopupBounds = it.boundsInRoot() }
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Alternar entre Borracha de traço e Borracha de área
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = !eraserAreaMode,
                            onClick = { onEraserAreaMode(false) },
                            label = { Text("Borracha de traço") },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = eraserAreaMode,
                            onClick = { onEraserAreaMode(true) },
                            label = { Text("Borracha de área") },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton({ showToolPopup = false }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, "Fechar", Modifier.size(18.dp))
                        }
                    }

                    // Tamanho da borracha com indicador visual e botões - / +
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onEraserRadius((eraserRadius - 4f).coerceAtLeast(8f)) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Remove, "Diminuir borracha", Modifier.size(18.dp))
                        }
                        Slider(
                            value = eraserRadius,
                            onValueChange = onEraserRadius,
                            valueRange = 8f..72f,
                            modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                        )
                        Box(
                            Modifier.size(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val previewDp = (eraserRadius * 0.42f).coerceIn(6f, 28f).dp
                            Box(
                                Modifier
                                    .size(previewDp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                                    .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            )
                        }
                        IconButton(
                            onClick = { onEraserRadius((eraserRadius + 4f).coerceAtMost(72f)) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Add, "Aumentar borracha", Modifier.size(18.dp))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    // Apagar somente marca-texto
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Apagar somente marca-texto", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = eraseHighlighterOnly,
                            onCheckedChange = onEraseHighlighterOnly
                        )
                    }

                    // Botão Apagar tudo
                    FilledTonalButton(
                        onClick = { onClear(); showToolPopup = false },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(42.dp)
                    ) {
                        Icon(Icons.Default.DeleteSweep, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (eraseHighlighterOnly) "Apagar todos os marca-textos" else "Apagar tudo")
                    }
                }
            }
        }
        if (showToolPopup && pen in customizablePens) {
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
                tonalElevation = 6.dp,
                shadowElevation = 14.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = modifier
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), androidx.compose.foundation.shape.RoundedCornerShape(26.dp))
                    .onGloballyPositioned { SPenController.activePopupBounds = it.boundsInRoot() }
            ) {
                Column(
                    Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Seletor minimalista de pontas (quando na caneta principal) ou título limpo
                    if (isMainPen) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            flexiblePens.forEach { p ->
                                val sel = pen == p
                                val tipColor = if (sel) color else colorOf(p)
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                        .background(if (sel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else Color.Transparent)
                                        .clickable { onPen(p) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    PenIllustration(p, Color(tipColor))
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        p.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(pen.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            IconButton({ showToolPopup = false }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Close, "Fechar", Modifier.size(16.dp))
                            }
                        }
                    }

                    // 2. Paleta de cores limpa e alinhada + botão arco-íris
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val pageColors = if (colorPage == 0) {
                                (colorShortcuts + recentColors).distinct().ifEmpty { ColorPages[0] }.take(7)
                            } else {
                                ColorPages.getOrElse(colorPage - 1) { ColorPages[0] }
                            }
                            pageColors.forEach { c ->
                                val sel = color == c
                                Box(
                                    Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(c))
                                        .border(
                                            width = if (sel) 2.5.dp else 1.dp,
                                            color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                            shape = CircleShape
                                        )
                                        .clickable { onColor(c) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (sel) {
                                        val checkTint = if (c == 0xFFFFFFFF.toInt() || c == 0xFFFACC15.toInt() || c == 0xFFFDE047.toInt()) Color.Black else Color.White
                                        Icon(Icons.Default.Check, null, tint = checkTint, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                            // Botão seletor de espectro completo
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.sweepGradient(
                                            listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                                        )
                                    )
                                    .border(1.5.dp, Color.White, CircleShape)
                                    .clickable { showFullColorPicker = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.size(11.dp).clip(CircleShape).background(Color(color)).border(1.dp, Color.White, CircleShape))
                            }
                            // Botão Conta-gotas (capturar cor exata da página/PDF — S6)
                            HoverTip("Conta-gotas (capturar cor da página)") {
                                Box(
                                    Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), CircleShape)
                                        .clickable {
                                            showToolPopup = false
                                            onStartEyedropper()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Colorize, "Conta-gotas", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        // Indicadores discretos de página da paleta
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            (1..ColorPages.size).forEach { pIdx ->
                                Box(
                                    Modifier
                                        .padding(horizontal = 4.dp)
                                        .size(if (colorPage == pIdx) 8.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(if (colorPage == pIdx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                                        .clickable { colorPage = pIdx }
                                )
                            }
                        }
                    }

                    // 3. Controle minimalista de Espessura e Opacidade
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Espessura", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(68.dp))
                        Slider(
                            value = width,
                            onValueChange = onWidth,
                            valueRange = 2f..50f,
                            modifier = Modifier.weight(1f).height(28.dp)
                        )
                        Text("${width.toInt()} pt", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(38.dp))
                    }

                    if (pen != PenType.LASER) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Opacidade", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(68.dp))
                            Slider(
                                value = alpha,
                                onValueChange = onAlpha,
                                valueRange = 0.1f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color(color),
                                    activeTrackColor = Color(color).copy(alpha = 0.75f),
                                ),
                                modifier = Modifier.weight(1f).height(28.dp)
                            )
                            Text("${(alpha * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(38.dp))
                        }
                    }

                    // 4. Linha compacta de Formas e Alinhamento
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DrawShape.entries.forEach { sh ->
                            FilterChip(
                                selected = shape == sh,
                                onClick = { onShape(sh) },
                                label = { Text(sh.label, style = MaterialTheme.typography.labelSmall) },
                                shape = CircleShape
                            )
                        }
                        FilterChip(
                            selected = straightHighlighter,
                            onClick = { onStraightHighlighter(!straightHighlighter) },
                            label = { Text("Endireitar", style = MaterialTheme.typography.labelSmall) },
                            shape = CircleShape
                        )
                        FilterChip(
                            selected = fitToText,
                            onClick = { onFitToText(!fitToText) },
                            label = { Text("Ajustar ao texto", style = MaterialTheme.typography.labelSmall) },
                            shape = CircleShape
                        )
                        if (fitToText) {
                            listOf("Fino", "Médio", "Largo").forEachIndexed { idx, szLbl ->
                                FilterChip(
                                    selected = fitSize == idx,
                                    onClick = { onFitSize(idx) },
                                    label = { Text(szLbl, style = MaterialTheme.typography.labelSmall) },
                                    shape = CircleShape
                                )
                            }
                        }
                        FilterChip(
                            selected = shapeFill,
                            onClick = { onShapeFill(!shapeFill) },
                            label = { Text("Preencher", style = MaterialTheme.typography.labelSmall) },
                            shape = CircleShape
                        )
                    }
                    // 5. Estilo de traço (Contínuo / Tracejado / Pontilhado)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StrokeLineStyle.entries.forEach { ls ->
                            FilterChip(
                                selected = lineStyle == ls,
                                onClick = { onLineStyle(ls) },
                                label = { Text(ls.label, style = MaterialTheme.typography.labelSmall) },
                                shape = CircleShape
                            )
                        }
                    }
                }
            }
        }
    }

    val barDragModifier = Modifier
        .onGloballyPositioned { barRootPos = it.positionInRoot() }
        .pointerInput(dock) {
            detectDragGesturesAfterLongPress(
                onDragStart = { localOffset ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    isDraggingBar = true
                    dragDelta = Offset.Zero
                    pointerRoot = barRootPos + localOffset
                },
                onDrag = { change, amount ->
                    change.consume()
                    dragDelta += amount
                    pointerRoot += amount
                    if (dock == "FLOAT") onFloatDrag(amount)
                },
                onDragEnd = {
                    isDraggingBar = false
                    if (hypot(dragDelta.x, dragDelta.y) > 40f) {
                        onDragEndAtRoot(pointerRoot)
                    }
                    dragDelta = Offset.Zero
                },
                onDragCancel = {
                    isDraggingBar = false
                    dragDelta = Offset.Zero
                }
            )
        }

    @Composable
    fun FixedSwitchToTextButton() {
        IconButton(
            onClick = { showToolPopup = false; onSwitchToText() },
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Icon(Icons.Default.Keyboard, "Alternar para modo teclado", Modifier.size(18.dp))
        }
    }

    @Composable
    fun FavoritesTray(modifier: Modifier = Modifier) {
        if (!showFavoritesTray && !favoritesPinned) return
        val curPreset = PenPreset(pen, color, width)
        val canSaveCurrent = pen !in listOf(PenType.ERASER, PenType.LASSO, PenType.LASER)
        val alreadySaved = canSaveCurrent && curPreset in favorites
        Surface(
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                favorites.forEach { fav ->
                    val isCur = pen == fav.pen && color == fav.color && abs(width - fav.width) < 0.5f
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCur) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (isCur) 1.8.dp else 1.dp,
                            color = if (isCur) MaterialTheme.colorScheme.primary else Color(fav.color).copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClick = {
                                    showToolPopup = false
                                    onApplyFavorite(fav)
                                    if (!favoritesPinned) showFavoritesTray = false
                                },
                                onLongClick = { onRemoveFavorite(fav) }
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            PenIllustration(fav.pen, Color(fav.color))
                            Text(
                                "${fav.width.toInt()}px",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isCur) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (canSaveCurrent) {
                    FilledTonalButton(
                        onClick = { if (alreadySaved) onRemoveFavorite(curPreset) else onSaveFavorite() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Icon(
                            if (alreadySaved) Icons.Default.Star else Icons.Default.Add,
                            null,
                            Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (alreadySaved) "Salvo" else "Salvar atual", style = MaterialTheme.typography.labelSmall)
                    }
                }
                IconButton(
                    onClick = { toggleFavoritesPinned() },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Default.PushPin,
                        if (favoritesPinned) "Desafixar favoritos" else "Fixar barra de favoritos",
                        Modifier.size(16.dp),
                        tint = if (favoritesPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    @Composable
    fun ToolbarItems(slotWidth: androidx.compose.ui.unit.Dp? = null) {
        val penHoverTips = remember(lastDrawingPen, handPanMode, favoritesPinned, showFavoritesTray, penOnly) {
            mapOf(
                "hand_pan" to if (handPanMode) "Desativar modo Mão" else "Modo Mão (rolar sem riscar)",
                "pen" to "Caneta (${lastDrawingPen.label})",
                "highlighter" to "Marca-texto",
                "eraser" to "Borracha",
                "lasso" to "Laço de seleção",
                "undo" to "Desfazer",
                "redo" to "Refazer",
                "tape" to "Fita de estudo",
                "tape_reveal" to "Mostrar / Ocultar fitas de estudo",
                "laser" to "Ponteiro Laser",
                "ruler" to "Régua virtual",
                "favorites" to "Favoritos de canetas",
                "clear" to "Limpar traços da folha",
                "stylus_only" to if (penOnly) "Apenas Caneta Stylus (ativo)" else "Permitir dedo e caneta",
                "stabilizer" to "Estabilizador de traço",
                "quick_colors" to "Cores rápidas",
                "minimize" to "Minimizar barra",
            )
        }
        @Composable
        fun Slot(tip: String = "", content: @Composable () -> Unit) {
            val wrapped: @Composable () -> Unit = {
                if (tip.isNotBlank()) HoverTip(tip) { content() } else content()
            }
            if (slotWidth != null) {
                Box(Modifier.width(slotWidth), contentAlignment = Alignment.Center) { wrapped() }
            } else {
                wrapped()
            }
        }
        toolbarOrder.forEach { itemId ->
            if (itemId in hiddenTools) return@forEach
            val tipLabel = if (itemId == "hand_pan") "" else penHoverTips[itemId].orEmpty()
            HoverTip(tipLabel) {
            when (itemId) {
                "hand_pan" -> Slot {
                    TipIconButton(
                        if (handPanMode) "Desativar modo Mão (voltar a escrever/grifar)" else "Modo Mão (rolar com 1 dedo sem riscar)",
                        onToggleHandPan,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Default.PanTool,
                            "Modo Mão (rolar com 1 dedo)",
                            tint = if (handPanMode) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                "pen" -> Slot {
                    val activeMainPenColor = if (isMainPen) color else colorOf(lastDrawingPen)
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .background(if (isMainPen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable {
                                if (isMainPen) showToolPopup = !showToolPopup
                                else { showToolPopup = false; onPen(lastDrawingPen) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        PenIllustration(lastDrawingPen, Color(activeMainPenColor))
                    }
                }
                "highlighter" -> Slot {
                    val hiColor = if (pen == PenType.HIGHLIGHTER) color else colorOf(PenType.HIGHLIGHTER)
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .background(if (pen == PenType.HIGHLIGHTER) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable {
                                if (pen == PenType.HIGHLIGHTER) showToolPopup = !showToolPopup
                                else { showToolPopup = false; onPen(PenType.HIGHLIGHTER) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        PenIllustration(PenType.HIGHLIGHTER, Color(hiColor))
                    }
                }
                "tape" -> Slot {
                    val tapeColor = if (pen == PenType.TAPE) color else colorOf(PenType.TAPE)
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .background(if (pen == PenType.TAPE) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable {
                                if (pen == PenType.TAPE) showToolPopup = !showToolPopup
                                else { showToolPopup = false; onPen(PenType.TAPE) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Style, "Fita de estudo", Modifier.size(19.dp), tint = Color(tapeColor))
                    }
                }
                "eraser" -> Slot {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .background(if (pen == PenType.ERASER) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable {
                                if (pen == PenType.ERASER) showToolPopup = !showToolPopup
                                else { showToolPopup = false; onPen(PenType.ERASER) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        PenIllustration(PenType.ERASER, Color(0xFFF472B6))
                    }
                }
                "lasso" -> Slot {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .background(if (pen == PenType.LASSO) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable {
                                if (pen == PenType.LASSO) showToolPopup = !showToolPopup
                                else { showToolPopup = false; onPen(PenType.LASSO) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        PenIllustration(PenType.LASSO, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                "undo" -> Slot {
                    IconButton(onUndo, enabled = canUndo, modifier = Modifier.size(34.dp)) { Icon(Icons.AutoMirrored.Filled.Undo, "Desfazer traço", Modifier.size(18.dp)) }
                }
                "redo" -> Slot {
                    IconButton(onRedo, enabled = canRedo, modifier = Modifier.size(34.dp)) { Icon(Icons.AutoMirrored.Filled.Redo, "Refazer traço", Modifier.size(18.dp)) }
                }
                "favorites" -> Slot {
                    TipIconButton("Canetas e marca-textos favoritos", {
                        showToolPopup = false
                        showFavoritesTray = !showFavoritesTray
                    }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Default.Star,
                            "Favoritos",
                            Modifier.size(19.dp),
                            tint = if (showFavoritesTray || favoritesPinned) MaterialTheme.colorScheme.primary else Color(0xFFF59E0B)
                        )
                    }
                }
                "laser" -> Slot {
                    val laserColor = if (pen == PenType.LASER) color else colorOf(PenType.LASER)
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .background(if (pen == PenType.LASER) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable {
                                if (pen == PenType.LASER) showToolPopup = !showToolPopup
                                else { showToolPopup = false; onPen(PenType.LASER) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        PenIllustration(PenType.LASER, Color(laserColor))
                    }
                }
                "zoom_lock" -> Slot {
                    TipIconButton("Bloquear/Desbloquear zoom (mover com 2 dedos)", onToggleReadOnlyPan, modifier = Modifier.size(34.dp)) {
                        Icon(
                            if (readOnlyPanMode) Icons.Default.Lock else Icons.Default.LockOpen,
                            "Bloquear/Desbloquear zoom (mover com 2 dedos)",
                            tint = if (readOnlyPanMode) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                "stabilizer" -> Slot {
                    TipIconButton(if (stabilizerEnabled) "Desativar estabilizador de traço" else "Estabilizador de traço", onToggleStabilizer, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Default.Gesture,
                            "Estabilizador de traço",
                            tint = if (stabilizerEnabled) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                "reveal_tapes" -> {
                    if (hasStudyTapes) {
                        Slot {
                            TipIconButton(if (allTapesRevealed) "Ocultar fitas de estudo" else "Revelar fitas de estudo", onToggleRevealTapes, modifier = Modifier.size(34.dp)) {
                                Icon(
                                    if (allTapesRevealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    if (allTapesRevealed) "Ocultar fitas de estudo" else "Revelar fitas de estudo",
                                    tint = if (allTapesRevealed) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        Slot {
            TipIconButton("Personalizar ordem da barra móvel", { showCustomizeOrderDialog = true }, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Default.Tune,
                    "Personalizar ordem da barra móvel",
                    Modifier.size(17.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    @Composable
    fun SelectionBar() {
        if (hasSelection) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Traços selecionados — arraste para mover", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                FilledTonalButton(onDeleteSelection, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                    Icon(Icons.Default.Delete, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Excluir")
                }
            }
        }
    }

    val isTabletBar = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    if (minimized) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            modifier = Modifier
                .navigationBarsPadding()
                .padding(8.dp)
                .clip(CircleShape)
                .clickable { onToggleMinimize() }
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PenIllustration(pen, Color(color))
                Icon(Icons.Default.KeyboardArrowUp, "Expandir barra", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    } else if (dock == "FLOAT") {
        Column(Modifier.widthIn(max = if (isTabletBar) 560.dp else 348.dp)) {
            Surface(
                shape = CircleShape,
                tonalElevation = if (isDraggingBar) 12.dp else 8.dp,
                shadowElevation = if (isDraggingBar) 14.dp else 8.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                modifier = barDragModifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), CircleShape)
            ) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides androidx.compose.ui.unit.Dp.Unspecified) {
                    Row(
                        Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FixedSwitchToTextButton()
                        VerticalDivider(
                            modifier = Modifier.height(20.dp).padding(horizontal = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        )
                        Row(
                            Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(if (isTabletBar) 6.dp else 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ToolbarItems()
                        }
                    }
                }
            }
            ToolPopupSection(Modifier.widthIn(max = 310.dp))
            FavoritesTray(Modifier.widthIn(max = if (isTabletBar) 520.dp else 340.dp))
        }
    } else if (isVertical) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.navigationBarsPadding().padding(vertical = 6.dp)
        ) {
            if (dock == "RIGHT") {
                Column(horizontalAlignment = Alignment.End) {
                    ToolPopupSection(Modifier.widthIn(max = 290.dp))
                    FavoritesTray(Modifier.widthIn(max = 280.dp))
                }
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                tonalElevation = if (isDraggingBar) 12.dp else 6.dp,
                shadowElevation = if (isDraggingBar) 12.dp else 6.dp,
                modifier = barDragModifier
            ) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides androidx.compose.ui.unit.Dp.Unspecified) {
                    Column(
                        Modifier.width(46.dp).heightIn(max = 460.dp).padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        FixedSwitchToTextButton()
                        HorizontalDivider(
                            modifier = Modifier.width(24.dp).padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        )
                        Column(
                            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (isTabletBar) 10.dp else 4.dp)
                        ) {
                            ToolbarItems()
                        }
                    }
                }
            }
            if (dock == "LEFT") {
                Column(horizontalAlignment = Alignment.Start) {
                    ToolPopupSection(Modifier.widthIn(max = 290.dp))
                    FavoritesTray(Modifier.widthIn(max = 280.dp))
                }
            }
        }
    } else {
        var barHeightPx by remember { mutableIntStateOf(160) }
        Box(Modifier.fillMaxWidth().let { if (dock == "BOTTOM") it.navigationBarsPadding() else it }) {
            Column(Modifier.fillMaxWidth()) {
                if (dock == "BOTTOM") FavoritesTray(Modifier.fillMaxWidth())
                Surface(
                    tonalElevation = if (isDraggingBar) 10.dp else 4.dp,
                    shadowElevation = if (isDraggingBar) 8.dp else 0.dp,
                    modifier = barDragModifier.onSizeChanged { barHeightPx = it.height }
                ) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        SelectionBar()
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides androidx.compose.ui.unit.Dp.Unspecified) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FixedSwitchToTextButton()
                                VerticalDivider(
                                    modifier = Modifier.height(22.dp).padding(horizontal = 4.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                )
                                BoxWithConstraints(Modifier.weight(1f)) {
                                    val phoneSlotW = if (!isTabletBar) (maxWidth / 8f).coerceAtLeast(36.dp) else null
                                    Row(
                                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = if (phoneSlotW != null) Arrangement.spacedBy(0.dp) else Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ToolbarItems(slotWidth = phoneSlotW)
                                    }
                                }
                            }
                        }
                    }
                }
                if (dock == "TOP") FavoritesTray(Modifier.fillMaxWidth())
            }
            if (showToolPopup) {
                androidx.compose.ui.window.Popup(
                    alignment = if (dock == "BOTTOM") Alignment.BottomCenter else Alignment.TopCenter,
                    offset = androidx.compose.ui.unit.IntOffset(
                        0,
                        if (dock == "BOTTOM") -(barHeightPx + 8) else (barHeightPx + 8)
                    ),
                    properties = androidx.compose.ui.window.PopupProperties(focusable = false)
                ) {
                    ToolPopupSection(Modifier.widthIn(max = 460.dp).fillMaxWidth())
                }
            }
        }
    }

    if (showFullColorPicker) {
        FullColorPickerDialog(
            initialColor = color,
            recentColors = recentColors,
            onConfirm = { picked ->
                onColor(picked)
                onSaveColorShortcut(picked)
                showFullColorPicker = false
            },
            onDismiss = { showFullColorPicker = false }
        )
    }
    if (showCustomizeOrderDialog) {
        val labelMap = remember {
            mapOf(
                "hand_pan" to "Modo Mão (rolar com 1 dedo)",
                "pen" to "Caneta / Pincel",
                "highlighter" to "Marca-texto",
                "eraser" to "Borracha",
                "lasso" to "Laço / Seleção",
                "undo" to "Desfazer",
                "redo" to "Refazer",
                "tape" to "Fita de estudo",
                "favorites" to "Cores / Presets favoritos",
                "laser" to "Caneta Laser",
                "zoom_lock" to "Cadeado de zoom",
                "stabilizer" to "Estabilizador de traço",
                "reveal_tapes" to "Revelar / Ocultar fitas"
            )
        }
        AlertDialog(
            onDismissRequest = { showCustomizeOrderDialog = false },
            title = { Text("Personalizar barra móvel") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(toolbarOrder.size) { idx ->
                        val id = toolbarOrder[idx]
                        val isHidden = id in hiddenTools
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                labelMap[id] ?: id,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isHidden) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            if (id != "dock") {
                                IconButton(
                                    onClick = {
                                        val next = if (isHidden) hiddenTools - id else hiddenTools + id
                                        persistHiddenTools(next)
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        if (isHidden) "Mostrar na barra" else "Ocultar da barra",
                                        Modifier.size(17.dp),
                                        tint = if (isHidden) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    if (idx > 0) {
                                        val m = toolbarOrder.toMutableList()
                                        val tmp = m[idx - 1]; m[idx - 1] = m[idx]; m[idx] = tmp
                                        persistToolbarOrder(m)
                                    }
                                },
                                enabled = idx > 0,
                                modifier = Modifier.size(30.dp)
                            ) { Icon(Icons.Default.KeyboardArrowUp, "Subir", Modifier.size(18.dp)) }
                            IconButton(
                                onClick = {
                                    if (idx < toolbarOrder.lastIndex) {
                                        val m = toolbarOrder.toMutableList()
                                        val tmp = m[idx + 1]; m[idx + 1] = m[idx]; m[idx] = tmp
                                        persistToolbarOrder(m)
                                    }
                                },
                                enabled = idx < toolbarOrder.lastIndex,
                                modifier = Modifier.size(30.dp)
                            ) { Icon(Icons.Default.KeyboardArrowDown, "Descer", Modifier.size(18.dp)) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomizeOrderDialog = false }) { Text("Concluir") }
            },
            dismissButton = {
                TextButton(onClick = { persistToolbarOrder(defaultOrder); persistHiddenTools(emptySet()) }) { Text("Restaurar padrão") }
            }
        )
    }
}

/** Ilustração vetorial de cada caneta/pincel/borracha/laço (alto contraste no tema claro e escuro, proporcional em dp). */
@Composable
fun PenIllustration(pen: PenType, color: Color) {
    val slateBody = Color(0xFF64748B)
    val silver = Color(0xFFCBD5E1)
    val rim = Color(0xFF94A3B8).copy(alpha = 0.75f)
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(23.dp, 28.dp)) {
        val w = size.width; val h = size.height; val cx = w / 2f
        val bw = w * 0.48f
        when (pen) {
            PenType.FOUNTAIN -> {
                val nib = Path().apply { moveTo(cx, h * 0.06f); lineTo(cx + bw * 0.5f, h * 0.42f); lineTo(cx - bw * 0.5f, h * 0.42f); close() }
                drawPath(nib, silver)
                drawLine(Color(0xFF475569), Offset(cx, h * 0.06f), Offset(cx, h * 0.34f), 1.4.dp.toPx())
                drawRect(color, Offset(cx - bw * 0.5f, h * 0.42f), Size(bw, h * 0.58f))
                drawRect(rim, Offset(cx - bw * 0.5f, h * 0.42f), Size(bw, h * 0.58f), style = Stroke(1.dp.toPx()))
            }
            PenType.CALLIGRAPHY -> {
                val tip = Path().apply { moveTo(cx - bw * 0.25f, h * 0.06f); lineTo(cx + bw * 0.4f, h * 0.12f); lineTo(cx + bw * 0.5f, h * 0.40f); lineTo(cx - bw * 0.5f, h * 0.40f); close() }
                drawPath(tip, silver)
                drawLine(Color(0xFF475569), Offset(cx, h * 0.10f), Offset(cx, h * 0.34f), 1.4.dp.toPx())
                drawRect(slateBody, Offset(cx - bw * 0.5f, h * 0.40f), Size(bw, h * 0.60f))
                drawRect(color, Offset(cx - bw * 0.5f, h * 0.52f), Size(bw, h * 0.16f))
                drawRect(rim, Offset(cx - bw * 0.5f, h * 0.40f), Size(bw, h * 0.60f), style = Stroke(1.dp.toPx()))
            }
            PenType.BALLPOINT -> {
                val tip = Path().apply { moveTo(cx, h * 0.06f); lineTo(cx + bw * 0.46f, h * 0.38f); lineTo(cx - bw * 0.46f, h * 0.38f); close() }
                drawPath(tip, slateBody)
                drawCircle(color, 2.2.dp.toPx(), Offset(cx, h * 0.08f))
                drawRect(silver, Offset(cx - bw * 0.46f, h * 0.38f), Size(bw * 0.92f, h * 0.62f))
                drawRect(color, Offset(cx - bw * 0.46f, h * 0.56f), Size(bw * 0.92f, h * 0.16f))
                drawRect(rim, Offset(cx - bw * 0.46f, h * 0.38f), Size(bw * 0.92f, h * 0.62f), style = Stroke(1.dp.toPx()))
            }
            PenType.PENCIL -> {
                val wood = Path().apply { moveTo(cx, h * 0.06f); lineTo(cx + bw * 0.48f, h * 0.40f); lineTo(cx - bw * 0.48f, h * 0.40f); close() }
                drawPath(wood, Color(0xFFFDE68A))
                val lead = Path().apply { moveTo(cx, h * 0.06f); lineTo(cx + bw * 0.22f, h * 0.21f); lineTo(cx - bw * 0.22f, h * 0.21f); close() }
                drawPath(lead, color)
                drawRect(color, Offset(cx - bw * 0.48f, h * 0.40f), Size(bw * 0.96f, h * 0.60f))
                drawRect(rim, Offset(cx - bw * 0.48f, h * 0.40f), Size(bw * 0.96f, h * 0.60f), style = Stroke(1.dp.toPx()))
            }
            PenType.BRUSH -> {
                val bristles = Path().apply {
                    moveTo(cx, h * 0.04f); quadraticTo(cx + bw * 0.65f, h * 0.26f, cx + bw * 0.42f, h * 0.44f)
                    lineTo(cx - bw * 0.42f, h * 0.44f); quadraticTo(cx - bw * 0.65f, h * 0.26f, cx, h * 0.04f); close()
                }
                drawPath(bristles, color)
                drawRect(silver, Offset(cx - bw * 0.44f, h * 0.44f), Size(bw * 0.88f, h * 0.11f))
                drawRect(color.copy(alpha = 0.85f), Offset(cx - bw * 0.42f, h * 0.55f), Size(bw * 0.84f, h * 0.45f))
                drawRect(rim, Offset(cx - bw * 0.42f, h * 0.55f), Size(bw * 0.84f, h * 0.45f), style = Stroke(1.dp.toPx()))
            }
            PenType.HIGHLIGHTER -> {
                val hw = w * 0.56f
                val tip = Path().apply { moveTo(cx - hw * 0.3f, h * 0.14f); lineTo(cx + hw * 0.35f, h * 0.06f); lineTo(cx + hw * 0.42f, h * 0.34f); lineTo(cx - hw * 0.42f, h * 0.34f); close() }
                drawPath(tip, color.copy(alpha = 0.9f))
                drawRect(color.copy(alpha = 0.72f), Offset(cx - hw * 0.5f, h * 0.34f), Size(hw, h * 0.66f))
                drawRect(slateBody, Offset(cx - hw * 0.5f, h * 0.48f), Size(hw, h * 0.14f))
                drawRect(rim, Offset(cx - hw * 0.5f, h * 0.34f), Size(hw, h * 0.66f), style = Stroke(1.dp.toPx()))
            }
            PenType.TAPE -> {
                drawRoundRect(color, Offset(w * 0.10f, h * 0.28f), Size(w * 0.80f, h * 0.44f), androidx.compose.ui.geometry.CornerRadius(4f, 4f))
            }
            PenType.LASER -> {
                drawCircle(color.copy(alpha = 0.35f), 5.5.dp.toPx(), Offset(cx, h * 0.16f))
                drawCircle(color, 2.8.dp.toPx(), Offset(cx, h * 0.16f))
                drawRect(slateBody, Offset(cx - bw * 0.38f, h * 0.32f), Size(bw * 0.76f, h * 0.68f))
                drawRect(color, Offset(cx - bw * 0.38f, h * 0.44f), Size(bw * 0.76f, h * 0.12f))
                drawRect(rim, Offset(cx - bw * 0.38f, h * 0.32f), Size(bw * 0.76f, h * 0.68f), style = Stroke(1.dp.toPx()))
            }
            PenType.ERASER -> {
                // Borracha maior e inclinada
                val ew = w * 0.56f; val eh = h * 0.72f
                withTransform({ rotate(-32f, Offset(cx, h * 0.50f)) }) {
                    val cr = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    drawRoundRect(Color(0xFFF3F4F6), Offset(cx - ew / 2f, h * 0.50f - eh / 2f), Size(ew, eh), cr)
                    drawRoundRect(Color(0xFFF472B6), Offset(cx - ew / 2f, h * 0.50f - eh / 2f), Size(ew, eh * 0.42f), cr)
                    drawRoundRect(rim, Offset(cx - ew / 2f, h * 0.50f - eh / 2f), Size(ew, eh), cr, style = Stroke(1.4.dp.toPx()))
                }
            }
            PenType.LASSO -> {
                // Laço maior e bem visível
                val lw = w * 0.82f; val lh = h * 0.66f
                drawOval(
                    color = outline,
                    topLeft = Offset(cx - lw / 2f, h * 0.17f),
                    size = Size(lw, lh),
                    style = Stroke(width = 2.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.5.dp.toPx(), 3.2.dp.toPx())))
                )
                drawCircle(outline, 2.8.dp.toPx(), Offset(cx + lw * 0.34f, h * 0.17f + lh * 0.85f))
            }
        }
    }
}

/** Seletor completo de cores (Amostras | Espectro + Hex/RGB + Recentes). */
@Composable
fun FullColorPickerDialog(
    initialColor: Int,
    recentColors: List<Int>,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) } // 0 = Amostras, 1 = Espectro
    val hsv = remember { FloatArray(3) }
    LaunchedEffect(initialColor) { android.graphics.Color.colorToHSV(initialColor, hsv) }
    var picked by remember(initialColor) { mutableIntStateOf(initialColor) }
    var hue by remember { mutableFloatStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor, it) }[0]) }
    var sat by remember { mutableFloatStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor, it) }[1]) }
    var value by remember { mutableFloatStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor, it) }[2]) }

    fun updateFromHsv(h: Float, s: Float, v: Float) {
        hue = h; sat = s; value = v
        picked = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
    }

    val r = android.graphics.Color.red(picked)
    val g = android.graphics.Color.green(picked)
    val b = android.graphics.Color.blue(picked)
    val hex = String.format("#%02X%02X%02X", r, g, b)

    val swatchGrid = remember {
        val cols = 12
        val rows = 8
        buildList {
            for (row in 0 until rows) {
                for (col in 0 until cols) {
                    if (col == 0) {
                        val gray = (255 * (rows - 1 - row) / (rows - 1)).coerceIn(0, 255)
                        add(android.graphics.Color.rgb(gray, gray, gray))
                    } else {
                        val h = ((col - 1).toFloat() / (cols - 1)) * 360f
                        val s = if (row < 3) 0.25f + row * 0.25f else 1f
                        val v = if (row < 3) 1f else 1f - ((row - 3).toFloat() / (rows - 3)) * 0.65f
                        add(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
                    }
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        title = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(0 to "Amostras", 1 to "Espectro").forEach { (idx, label) ->
                    val sel = tab == idx
                    Surface(
                        shape = CircleShape,
                        color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier.weight(1f).clip(CircleShape).clickable { tab = idx }
                    ) {
                        Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (tab == 0) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            .padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        for (row in 0 until 8) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                for (col in 0 until 12) {
                                    val c = swatchGrid[row * 12 + col]
                                    val isSel = c == picked
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                                            .background(Color(c))
                                            .then(if (isSel) Modifier.border(2.dp, Color.White, androidx.compose.foundation.shape.RoundedCornerShape(4.dp)) else Modifier)
                                            .clickable {
                                                picked = c
                                                val tmp = FloatArray(3)
                                                android.graphics.Color.colorToHSV(c, tmp)
                                                hue = tmp[0]; sat = tmp[1]; value = tmp[2]
                                            }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Matiz", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(72.dp))
                            Slider(hue, { updateFromHsv(it, sat, value) }, valueRange = 0f..360f, modifier = Modifier.weight(1f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Saturação", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(72.dp))
                            Slider(sat, { updateFromHsv(hue, it, value) }, valueRange = 0f..1f, modifier = Modifier.weight(1f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Brilho", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(72.dp))
                            Slider(value, { updateFromHsv(hue, sat, it) }, valueRange = 0f..1f, modifier = Modifier.weight(1f))
                        }
                    }
                }

                // Barra inferior minimalista de prévia + recentes
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(picked))
                            .border(1.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape)
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ) {
                        Text(
                            hex,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        recentColors.take(4).forEach { rc ->
                            Box(
                                Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(rc))
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), CircleShape)
                                    .clickable { picked = rc }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { Button({ onConfirm(picked) }, shape = CircleShape) { Text("Aplicar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } }
    )
}
