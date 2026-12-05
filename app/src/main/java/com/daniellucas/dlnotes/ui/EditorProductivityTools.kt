package com.daniellucas.dlnotes.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daniellucas.dlnotes.data.Note
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

// ============================================================================
// 1. RÉGUA VIRTUAL INTERATIVA (0°–90°, arraste, giro com 2 dedos e snap)
// ============================================================================

data class VirtualRulerState(
    val visible: Boolean = false,
    val centerX: Float = 450f,
    val centerY: Float = 520f,
    val angleDeg: Float = 0f,
    val halfThicknessPx: Float = 44f
)

/**
 * Projeta um ponto (x, y) desenhado com caneta sobre a borda mais próxima da régua virtual
 * se estiver dentro de [snapThresholdPx] da borda superior ou inferior.
 * Função pura (testável em unit tests).
 */
fun snapPointToRulerEdge(
    x: Float,
    y: Float,
    centerX: Float,
    centerY: Float,
    angleDeg: Float,
    halfThicknessPx: Float = 44f,
    snapThresholdPx: Float = 36f
): Pair<Float, Float> {
    val rad = Math.toRadians(angleDeg.toDouble())
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()

    // Vetor relativo ao centro da régua em coordenadas locais (u ao longo, v perpendicular)
    val dx = x - centerX
    val dy = y - centerY
    val u = dx * cosA + dy * sinA
    val v = -dx * sinA + dy * cosA

    val distTop = abs(v + halfThicknessPx)
    val distBottom = abs(v - halfThicknessPx)
    val snappedV = when {
        distTop <= snapThresholdPx && distTop <= distBottom -> -halfThicknessPx
        distBottom <= snapThresholdPx -> halfThicknessPx
        else -> return x to y
    }

    val newX = centerX + u * cosA - snappedV * sinA
    val newY = centerY + u * sinA + snappedV * cosA
    return newX to newY
}

@Composable
fun VirtualRulerOverlay(
    state: VirtualRulerState,
    onStateChange: (VirtualRulerState) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.visible) return
    val currentState by rememberUpdatedState(state)
    val displayAngle = remember(state.angleDeg) {
        val norm = ((state.angleDeg % 180f) + 180f) % 180f
        if (norm > 90f) 180f - norm else norm
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Régua interativa translúcida: aceita arraste (1 dedo) e rotação (2 dedos) sobre a própria régua
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, _, rotation ->
                        val st = currentState
                        // Só captura o gesto se o toque estiver perto do corpo da régua
                        val rad = Math.toRadians(st.angleDeg.toDouble())
                        val dx = centroid.x - st.centerX
                        val dy = centroid.y - st.centerY
                        val perpDist = abs(-dx * sin(rad) + dy * cos(rad)).toFloat()
                        if (perpDist <= st.halfThicknessPx + 42f) {
                            onStateChange(
                                st.copy(
                                    centerX = (st.centerX + pan.x).coerceIn(60f, size.width - 60f),
                                    centerY = (st.centerY + pan.y).coerceIn(60f, size.height - 60f),
                                    angleDeg = (st.angleDeg + rotation) % 360f
                                )
                            )
                        }
                    }
                }
        ) {
            val rulerLen = max(size.width, size.height) * 1.4f
            val halfH = state.halfThicknessPx
            rotate(degrees = state.angleDeg, pivot = Offset(state.centerX, state.centerY)) {
                val left = state.centerX - rulerLen / 2f
                val top = state.centerY - halfH
                // Corpo translúcido da régua
                drawRect(
                    color = Color(0xFF1E3A8A).copy(alpha = 0.16f),
                    topLeft = Offset(left, top),
                    size = androidx.compose.ui.geometry.Size(rulerLen, halfH * 2f)
                )
                // Bordas destacadas (guia de encaixe da caneta)
                drawLine(
                    color = Color(0xFF2563EB).copy(alpha = 0.85f),
                    start = Offset(left, top),
                    end = Offset(left + rulerLen, top),
                    strokeWidth = 3f
                )
                drawLine(
                    color = Color(0xFF2563EB).copy(alpha = 0.85f),
                    start = Offset(left, top + halfH * 2f),
                    end = Offset(left + rulerLen, top + halfH * 2f),
                    strokeWidth = 3f
                )
                // Marcações em mm / cm ao longo das duas bordas
                val stepPx = 18f
                val totalTicks = (rulerLen / stepPx).toInt()
                for (i in 0..totalTicks) {
                    val tx = left + i * stepPx
                    val isMajor = i % 5 == 0
                    val tickLen = if (isMajor) 20f else 10f
                    val tickColor = Color(0xFF1E3A8A).copy(alpha = if (isMajor) 0.78f else 0.42f)
                    drawLine(
                        color = tickColor,
                        start = Offset(tx, top),
                        end = Offset(tx, top + tickLen),
                        strokeWidth = if (isMajor) 2.2f else 1.2f
                    )
                    drawLine(
                        color = tickColor,
                        start = Offset(tx, top + halfH * 2f),
                        end = Offset(tx, top + halfH * 2f - tickLen),
                        strokeWidth = if (isMajor) 2.2f else 1.2f
                    )
                }
            }
        }

        // Mini painel flutuante de controle rápido de ângulo no topo direito
        Surface(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 12.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 6.dp,
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Default.Straighten,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    "${displayAngle.roundToInt()}°",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                listOf(0f to "0°", 45f to "45°", 90f to "90°").forEach { (deg, lbl) ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (abs(displayAngle - deg) < 2f) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { onStateChange(state.copy(angleDeg = deg)) }
                    ) {
                        Text(
                            lbl,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, "Fechar régua", modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

// ============================================================================
// 2. BIBLIOTECA DE ELEMENTOS / BLOCOS REUTILIZÁVEIS (Seleção do Laço)
// ============================================================================

/**
 * Normaliza uma lista de traços deslocando sua caixa delimitadora para a origem (0, 0).
 * Retorna (traços normalizados, largura, altura). Função pura testável.
 */
fun normalizeStrokesForElement(strokes: List<InkStroke>): Triple<List<InkStroke>, Float, Float> {
    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (s in strokes) {
        for (pt in s.points) {
            if (pt.x < minX) minX = pt.x
            if (pt.y < minY) minY = pt.y
            if (pt.x > maxX) maxX = pt.x
            if (pt.y > maxY) maxY = pt.y
        }
    }
    if (minX == Float.MAX_VALUE) return Triple(emptyList(), 0f, 0f)
    val normalized = strokes.map { s ->
        s.copy(points = s.points.map { pt -> pt.copy(x = pt.x - minX, y = pt.y - minY) })
    }
    return Triple(normalized, (maxX - minX).coerceAtLeast(1f), (maxY - minY).coerceAtLeast(1f))
}

/**
 * Materializa traços normalizados na posição (offsetX, offsetY) de destino.
 */
fun materializeElementStrokes(
    base: List<InkStroke>,
    offsetX: Float,
    offsetY: Float
): List<InkStroke> = base.map { s ->
    s.copy(points = s.points.map { pt -> pt.copy(x = pt.x + offsetX, y = pt.y + offsetY) })
}

@Composable
fun SavedElementsDialog(
    context: Context,
    onInsert: (SavedElement) -> Unit,
    onDismiss: () -> Unit
) {
    var items by remember { mutableStateOf(loadSavedElements(context)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.CollectionsBookmark, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Biblioteca de Elementos", fontWeight = FontWeight.Bold) },
        text = {
            if (items.isEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Sua biblioteca ainda está vazia.",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Use a ferramenta Laço para circular qualquer desenho, fórmula, diagrama ou cabeçalho e toque em \"Salvar\" para reutilizar em qualquer nota em 1 toque.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items, key = { it.id }) { el ->
                        val (_, elW, elH) = remember(el.id) { normalizeStrokesForElement(el.strokes) }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onInsert(el)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Mini prévia vetorial do elemento
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                        .padding(4.dp)
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val scale = min(
                                            size.width / elW.coerceAtLeast(1f),
                                            size.height / elH.coerceAtLeast(1f)
                                        )
                                        val dx = (size.width - elW * scale) / 2f
                                        val dy = (size.height - elH * scale) / 2f
                                        el.strokes.forEach { st ->
                                            if (st.points.size >= 2) {
                                                val p = Path()
                                                p.moveTo(dx + st.points[0].x * scale, dy + st.points[0].y * scale)
                                                for (i in 1 until st.points.size) {
                                                    p.lineTo(dx + st.points[i].x * scale, dy + st.points[i].y * scale)
                                                }
                                                drawPath(
                                                    path = p,
                                                    color = Color(st.color).copy(alpha = st.alpha.coerceIn(0.25f, 1f)),
                                                    style = DrawStroke(
                                                        width = (st.width * scale).coerceIn(1.2f, 5f),
                                                        cap = StrokeCap.Round
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        el.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${el.strokes.size} traços • Toque para inserir",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        deleteSavedElement(context, el.id)
                                        items = loadSavedElements(context)
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Excluir elemento",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }
    )
}

// ============================================================================
// 3. BACKLINKS ("Notas que apontam para esta")
// ============================================================================

/**
 * Encontra todas as outras notas (não excluídas) que referenciam [targetNoteId] ou [[targetTitle]].
 * Função pura testável em unit tests.
 */
fun findBacklinksForNote(
    targetNoteId: String,
    targetTitle: String,
    allNotes: List<Note>
): List<Note> {
    if (targetNoteId.isBlank()) return emptyList()
    val idPatterns = listOf(
        "dlnotes://note/$targetNoteId",
        "\"targetNoteId\":\"$targetNoteId\"",
        "\"targetNoteId\": \"$targetNoteId\"",
        "\"noteId\":\"$targetNoteId\"",
        "\"noteId\": \"$targetNoteId\"",
        targetNoteId
    )
    val wikiRef = targetTitle.trim().takeIf { it.length >= 2 }?.let { "[[${it.lowercase()}]]" }

    return allNotes.filter { candidate ->
        if (candidate.id == targetNoteId || candidate.deletedAt != null) return@filter false
        val hayAtt = candidate.attachments
        val hayContent = candidate.content
        val matchesId = idPatterns.any { pat -> hayAtt.contains(pat) || hayContent.contains(pat) }
        val matchesWiki = wikiRef != null && hayContent.lowercase().contains(wikiRef)
        matchesId || matchesWiki
    }.sortedByDescending { it.updatedAt }
}

@Composable
fun BacklinksDialog(
    backlinks: List<Note>,
    onOpenNote: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Link, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Backlinks (${backlinks.size})", fontWeight = FontWeight.Bold) },
        text = {
            if (backlinks.isEmpty()) {
                Text(
                    "Nenhuma outra nota aponta para esta ainda.\n\nQuando você inserir um Link Interno para esta nota (ou escrever [[Título da nota]]) em outro caderno, ele aparecerá automaticamente aqui.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(backlinks, key = { it.id }) { ref ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    onOpenNote(ref.id)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Default.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        ref.title.ifBlank { "Sem título" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val snippet = ref.content
                                        .replace(Regex("\\s+"), " ")
                                        .trim()
                                        .take(80)
                                    if (snippet.isNotBlank()) {
                                        Text(
                                            snippet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }
    )
}

// ============================================================================
// 4. ABAS DE NOTAS NO EDITOR (Multi-abas)
// ============================================================================

@Composable
fun EditorNoteTabsBar(
    openTabIds: List<String>,
    currentNoteId: String,
    allNotes: List<Note>,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onAddTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (openTabIds.size <= 1) return
    val notesById = remember(allNotes) { allNotes.associateBy { it.id } }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            openTabIds.forEach { tabId ->
                val active = tabId == currentNoteId
                val title = notesById[tabId]?.title?.ifBlank { "Sem título" } ?: "Nota #$tabId"
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surface,
                    border = if (active) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    else androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.clickable { if (!active) onSelectTab(tabId) }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 130.dp)
                        )
                        if (openTabIds.size > 1) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Fechar aba",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .clickable { onCloseTab(tabId) }
                                    .padding(1.dp)
                            )
                        }
                    }
                }
            }
            if (openTabIds.size < 5) {
                IconButton(
                    onClick = onAddTab,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "Abrir nota em nova aba",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
