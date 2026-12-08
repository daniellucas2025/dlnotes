package com.daniellucas.dlnotes.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.graphics.graphicsLayer

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daniellucas.dlnotes.data.Folder
import com.daniellucas.dlnotes.data.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs

// 1. Filtro de cor / Modo Leitura Confortável no PDF
fun pdfReadingColorFilter(mode: Int): ColorFilter? = when (mode) {
    1 -> ColorFilter.colorMatrix( // Sépia confortável
        ColorMatrix(floatArrayOf(
            0.92f, 0.05f, 0.0f, 0f, 10f,
            0.03f, 0.86f, 0.0f, 0f, 6f,
            0.0f, 0.02f, 0.72f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        ))
    )
    2 -> ColorFilter.colorMatrix( // Alto contraste
        ColorMatrix(floatArrayOf(
            1.35f, 0f, 0f, 0f, -38f,
            0f, 1.35f, 0f, 0f, -38f,
            0f, 0f, 1.35f, 0f, -38f,
            0f, 0f, 0f, 1f, 0f
        ))
    )
    3 -> ColorFilter.colorMatrix( // Noturno suave (inversão confortável)
        ColorMatrix(floatArrayOf(
            -0.88f, 0f, 0f, 0f, 232f,
            0f, -0.88f, 0f, 0f, 232f,
            0f, 0f, -0.85f, 0f, 228f,
            0f, 0f, 0f, 1f, 0f
        ))
    )
    else -> null
}

fun pdfColorFilterLabel(mode: Int): String = when (mode) {
    1 -> "Sépia"
    2 -> "Alto contraste"
    3 -> "Noturno suave"
    else -> "Normal"
}

// 2. Grade de alinhamento magnético / Snap ao arrastar objetos
data class MagneticSnapResult(
    val xNorm: Float,
    val yNorm: Float,
    val guideX: Float?,
    val guideY: Float?,
)

fun computeMagneticSnap(
    rawX: Float,
    rawY: Float,
    otherAnchors: List<Pair<Float, Float>>,
    threshold: Float = 0.022f,
): MagneticSnapResult {
    val snapTargetsX = listOf(0.06f, 0.50f, 0.90f) + otherAnchors.map { it.first }
    val snapTargetsY = listOf(0.08f, 0.50f, 0.90f) + otherAnchors.map { it.second }
    var bestX = rawX
    var guideX: Float? = null
    var minDx = threshold
    for (tx in snapTargetsX) {
        val d = abs(rawX - tx)
        if (d < minDx) {
            minDx = d
            bestX = tx
            guideX = tx
        }
    }
    var bestY = rawY
    var guideY: Float? = null
    var minDy = threshold
    for (ty in snapTargetsY) {
        val d = abs(rawY - ty)
        if (d < minDy) {
            minDy = d
            bestY = ty
            guideY = ty
        }
    }
    return MagneticSnapResult(bestX, bestY, guideX, guideY)
}

@Composable
fun AlignmentGuideLinesOverlay(guideX: Float?, guideY: Float?, modifier: Modifier = Modifier) {
    if (guideX == null && guideY == null) return
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        guideX?.let { gx ->
            val px = gx * size.width
            drawLine(accent, Offset(px, 0f), Offset(px, size.height), strokeWidth = 2f, pathEffect = dash)
        }
        guideY?.let { gy ->
            val py = gy * size.height
            drawLine(accent, Offset(0f, py), Offset(size.width, py), strokeWidth = 2f, pathEffect = dash)
        }
    }
}

// 3. Adesivos / Figuras prontas (Stickers) nativos
data class StudyStickerSpec(
    val kind: String,
    val label: String,
    val icon: ImageVector,
    val defaultColor: Int,
    val packId: String = "stickers_essenciais",
    val packTitle: String = "Marcadores & Destaques",
)

val StudyStickers = listOf(
    // 1. Pack Marcadores & Destaques
    StudyStickerSpec("IMPORTANTE", "Importante", Icons.Default.PriorityHigh, 0xFFDC2626.toInt(), "stickers_essenciais", "Marcadores & Destaques"),
    StudyStickerSpec("PROVA", "Cai na Prova", Icons.Default.School, 0xFF7C3AED.toInt(), "stickers_essenciais", "Marcadores & Destaques"),
    StudyStickerSpec("ATENCAO", "Atenção", Icons.Default.Warning, 0xFFD97706.toInt(), "stickers_essenciais", "Marcadores & Destaques"),
    StudyStickerSpec("ESTRELA", "Destaque", Icons.Default.Star, 0xFFEAB308.toInt(), "stickers_essenciais", "Marcadores & Destaques"),
    StudyStickerSpec("DICA", "Dica / Bizu", Icons.Default.Lightbulb, 0xFF0284C7.toInt(), "stickers_essenciais", "Marcadores & Destaques"),
    StudyStickerSpec("DUVIDA", "Dúvida", Icons.AutoMirrored.Filled.Help, 0xFFDB2777.toInt(), "stickers_essenciais", "Marcadores & Destaques"),

    // 2. Pack Setas & Conectores Visuais
    StudyStickerSpec("SETA_DIR", "Seta →", Icons.AutoMirrored.Filled.ArrowForward, 0xFF2563EB.toInt(), "stickers_setas", "Setas & Conectores"),
    StudyStickerSpec("SETA_BAIXO", "Seta ↓", Icons.Default.ArrowDownward, 0xFF2563EB.toInt(), "stickers_setas", "Setas & Conectores"),
    StudyStickerSpec("SETA_DUPLA", "Conexão ↔", Icons.AutoMirrored.Filled.CompareArrows, 0xFF0284C7.toInt(), "stickers_setas", "Setas & Conectores"),
    StudyStickerSpec("FLUXO", "Fluxo / Ideia", Icons.Default.AccountTree, 0xFF0D9488.toInt(), "stickers_setas", "Setas & Conectores"),
    StudyStickerSpec("ALVO", "Foco / Meta", Icons.Default.TrackChanges, 0xFFE11D48.toInt(), "stickers_setas", "Setas & Conectores"),
    StudyStickerSpec("LINK_CONCEITO", "Conectar", Icons.Default.Hub, 0xFF4F46E5.toInt(), "stickers_setas", "Setas & Conectores"),

    // 3. Pack Post-its & Lembretes Neon
    StudyStickerSpec("POSTIT_AMARELO", "Post-it Amarelo", Icons.AutoMirrored.Filled.StickyNote2, 0xFFEAB308.toInt(), "stickers_postits", "Post-its & Lembretes Neon"),
    StudyStickerSpec("POSTIT_ROSA", "Post-it Rosa Neon", Icons.AutoMirrored.Filled.StickyNote2, 0xFFEC4899.toInt(), "stickers_postits", "Post-its & Lembretes Neon"),
    StudyStickerSpec("POSTIT_VERDE", "Post-it Verde Neon", Icons.AutoMirrored.Filled.StickyNote2, 0xFF10B981.toInt(), "stickers_postits", "Post-its & Lembretes Neon"),
    StudyStickerSpec("POSTIT_AZUL", "Post-it Azul Neon", Icons.AutoMirrored.Filled.StickyNote2, 0xFF06B6D4.toInt(), "stickers_postits", "Post-its & Lembretes Neon"),
    StudyStickerSpec("LEMBRETE_URGENTE", "Lembrete Urgente!", Icons.Default.NotificationImportant, 0xFFF97316.toInt(), "stickers_postits", "Post-its & Lembretes Neon"),
    StudyStickerSpec("PRAZO_LIMITE", "Prazo / Deadline", Icons.Default.Alarm, 0xFFEF4444.toInt(), "stickers_postits", "Post-its & Lembretes Neon"),

    // 4. Pack Tags, Washi Tapes & Carimbos
    StudyStickerSpec("CHECK", "Carimbo: Revisado", Icons.Default.CheckCircle, 0xFF16A34A.toInt(), "stickers_rotulos", "Tags, Washi & Carimbos"),
    StudyStickerSpec("APROVADO", "Carimbo: Dominado", Icons.Default.Verified, 0xFF059669.toInt(), "stickers_rotulos", "Tags, Washi & Carimbos"),
    StudyStickerSpec("RESUMO", "Tag: Resumo", Icons.Default.BookmarkAdded, 0xFF0D9488.toInt(), "stickers_rotulos", "Tags, Washi & Carimbos"),
    StudyStickerSpec("WASHI_JURIS", "Tag: Jurisprudência", Icons.Default.Gavel, 0xFF7C3AED.toInt(), "stickers_rotulos", "Tags, Washi & Carimbos"),
    StudyStickerSpec("WASHI_LEI", "Tag: Letra de Lei", Icons.Default.Balance, 0xFF2563EB.toInt(), "stickers_rotulos", "Tags, Washi & Carimbos"),
    StudyStickerSpec("PENDENTE", "Carimbo: Pendente", Icons.Default.HourglassBottom, 0xFFD97706.toInt(), "stickers_rotulos", "Tags, Washi & Carimbos"),

    // 5. Pack Ilustrações Médicas & Exatas
    StudyStickerSpec("MED_ANATOMIA", "Anatomia / Clínica", Icons.Default.MedicalServices, 0xFFE11D48.toInt(), "stickers_vestibulares", "Médicas & Exatas"),
    StudyStickerSpec("BIO_DNA", "Biologia & Genética", Icons.Default.Biotech, 0xFF16A34A.toInt(), "stickers_vestibulares", "Médicas & Exatas"),
    StudyStickerSpec("QUIM_LAB", "Química & Reação", Icons.Default.Science, 0xFF9333EA.toInt(), "stickers_vestibulares", "Médicas & Exatas"),
    StudyStickerSpec("MAT_FORMULA", "Fórmula / Cálculo", Icons.Default.Functions, 0xFF0284C7.toInt(), "stickers_vestibulares", "Médicas & Exatas"),
    StudyStickerSpec("FIS_TEOREMA", "Física & Vetores", Icons.Default.Bolt, 0xFFD97706.toInt(), "stickers_vestibulares", "Médicas & Exatas"),
    StudyStickerSpec("NEURO_MAP", "Neuro / Mnemônico", Icons.Default.Psychology, 0xFFDB2777.toInt(), "stickers_vestibulares", "Médicas & Exatas"),

    // 6. Pack Formas, Chaves & Tabelas Rápidas
    StudyStickerSpec("CHAVE_ABRE", "Chaves { }", Icons.Default.Code, 0xFF0284C7.toInt(), "stickers_diagramas", "Formas, Chaves & Tabelas"),
    StudyStickerSpec("COLCHETE", "Colchetes [ ]", Icons.Default.DataArray, 0xFF4F46E5.toInt(), "stickers_diagramas", "Formas, Chaves & Tabelas"),
    StudyStickerSpec("SETA_CURVA", "Seta Curva ↪", Icons.Default.TurnRight, 0xFF0D9488.toInt(), "stickers_diagramas", "Formas, Chaves & Tabelas"),
    StudyStickerSpec("FLUXO_DECISAO", "Decisão ◇", Icons.Default.ChangeHistory, 0xFFD97706.toInt(), "stickers_diagramas", "Formas, Chaves & Tabelas"),
    StudyStickerSpec("TABELA_2X2", "Tabela 2×2", Icons.Default.GridView, 0xFF2563EB.toInt(), "stickers_diagramas", "Formas, Chaves & Tabelas"),
    StudyStickerSpec("TABELA_3X3", "Tabela 3×3", Icons.Default.TableChart, 0xFF7C3AED.toInt(), "stickers_diagramas", "Formas, Chaves & Tabelas"),
    StudyStickerSpec("QUADRO_COMP", "Quadro Comparativo", Icons.Default.ViewColumn, 0xFF059669.toInt(), "stickers_diagramas", "Formas, Chaves & Tabelas"),
)

@Composable
fun DraggableStickerCard(
    item: NoteAttachment.StickerItem,
    editable: Boolean,
    onMove: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onDelete: () -> Unit,
) {
    val spec = StudyStickers.firstOrNull { it.kind == item.kind } ?: StudyStickers.first()
    val bg = Color(item.color)
    var showActions by remember { mutableStateOf(false) }
    val curMove by rememberUpdatedState(onMove)
    val curDragEnd by rememberUpdatedState(onDragEnd)
    // Arrasto imediato e fluido para qualquer lugar da página sem restrições
    var dragOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    val dragMod = if (editable) Modifier.pointerInput(item.id) {
        detectDragGestures(
            onDragStart = {
                dragging = true
            },
            onDrag = { change, dragAmount ->
                change.consume()
                dragOffset += dragAmount
            },
            onDragEnd = {
                val d = dragOffset
                dragOffset = androidx.compose.ui.geometry.Offset.Zero
                dragging = false
                curMove(d.x, d.y)
                curDragEnd()
            },
            onDragCancel = {
                dragOffset = androidx.compose.ui.geometry.Offset.Zero
                dragging = false
                curDragEnd()
            }
        )
    } else Modifier

    Row(
        Modifier
            .offset { androidx.compose.ui.unit.IntOffset(dragOffset.x.toInt(), dragOffset.y.toInt()) }
            .graphicsLayer { val sc = if (dragging) 1.12f else 1f; scaleX = sc; scaleY = sc },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = if (item.kind in setOf("TABELA_2X2", "TABELA_3X3", "QUADRO_COMP")) RoundedCornerShape(10.dp) else CircleShape,
            color = if (item.kind in setOf("TABELA_2X2", "TABELA_3X3", "QUADRO_COMP")) MaterialTheme.colorScheme.surface else bg,
            border = if (item.kind in setOf("TABELA_2X2", "TABELA_3X3", "QUADRO_COMP")) androidx.compose.foundation.BorderStroke(1.5.dp, bg) else null,
            shadowElevation = if (dragging) 10.dp else 4.dp,
            modifier = dragMod.clickable(enabled = editable) { showActions = !showActions }
        ) {
            when (item.kind) {
                "TABELA_2X2", "TABELA_3X3", "QUADRO_COMP" -> {
                    val cols = if (item.kind == "TABELA_3X3") 3 else 2
                    val rows = if (item.kind == "TABELA_3X3") 3 else 2
                    Column(Modifier.width(if (cols == 3) 210.dp else 170.dp)) {
                        Box(Modifier.fillMaxWidth().background(bg).padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(spec.label, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                        repeat(rows) { r ->
                            Row(Modifier.fillMaxWidth().height(26.dp)) {
                                repeat(cols) { c ->
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .border(0.6.dp, bg.copy(alpha = 0.45f))
                                    )
                                }
                            }
                        }
                    }
                }
                else -> {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(spec.icon, spec.label, tint = Color.White, modifier = Modifier.size(16.dp))
                        if (item.kind != "SETA_DIR" && item.kind != "SETA_BAIXO") {
                            Text(spec.label, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        if (showActions && editable) {
            FilledTonalIconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.Close, "Remover adesivo", Modifier.size(14.dp))
            }
        }
    }
}

data class SavedElement(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val strokes: List<InkStroke>,
)

fun loadSavedElements(ctx: Context): List<SavedElement> = runCatching {
    val f = File(ctx.filesDir, "elements.json")
    if (!f.exists()) return emptyList()
    val arr = JSONArray(f.readText())
    buildList {
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val strokes = deserializeStrokes(o.optString("strokes", ""))
            if (strokes.isNotEmpty()) {
                add(SavedElement(o.optString("id", UUID.randomUUID().toString()), o.optString("name", "Elemento"), strokes))
            }
        }
    }
}.getOrDefault(emptyList())

fun saveNormalizedElement(ctx: Context, name: String, rawStrokes: List<InkStroke>) {
    if (rawStrokes.isEmpty()) return
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
    for (s in rawStrokes) for (p in s.points) {
        if (p.x < minX) minX = p.x
        if (p.y < minY) minY = p.y
    }
    val norm = rawStrokes.map { s -> s.copy(points = s.points.map { it.copy(x = it.x - minX, y = it.y - minY) }) }
    val list = loadSavedElements(ctx).toMutableList()
    list.add(0, SavedElement(name = name.ifBlank { "Diagrama ${list.size + 1}" }, strokes = norm))
    val arr = JSONArray()
    list.take(30).forEach { el ->
        arr.put(JSONObject().put("id", el.id).put("name", el.name).put("strokes", serializeStrokes(el.strokes)))
    }
    File(ctx.filesDir, "elements.json").writeText(arr.toString())
}

fun deleteSavedElement(ctx: Context, id: String) {
    val list = loadSavedElements(ctx).filterNot { it.id == id }
    val arr = JSONArray()
    list.forEach { el ->
        arr.put(JSONObject().put("id", el.id).put("name", el.name).put("strokes", serializeStrokes(el.strokes)))
    }
    File(ctx.filesDir, "elements.json").writeText(arr.toString())
}

@Composable
fun StickerPickerDialog(
    savedElements: List<SavedElement> = emptyList(),
    onPick: (StudyStickerSpec) -> Unit,
    onPickElement: (SavedElement) -> Unit = {},
    onDeleteElement: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val isLimited = com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx)
    var tab by remember { mutableIntStateOf(0) }
    var selectedPackId by remember { mutableStateOf("TODOS") }
    val packs = remember {
        listOf(
            "TODOS" to "Todos os Packs",
            "stickers_essenciais" to "Marcadores & Destaques",
            "stickers_setas" to "Setas & Conectores",
            "stickers_postits" to "Post-its Neon",
            "stickers_rotulos" to "Tags, Washi & Carimbos",
            "stickers_vestibulares" to "Médicas & Exatas",
            "stickers_diagramas" to "Formas, Chaves & Tabelas",
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adesivos & Elementos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Adesivos (${StudyStickers.size})") })
                    FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Meus Elementos (${savedElements.size})") })
                }
                if (tab == 0) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        packs.forEach { (pId, pTitle) ->
                            FilterChip(
                                selected = selectedPackId == pId,
                                onClick = { selectedPackId = pId },
                                label = { Text(pTitle, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    val grouped = remember(selectedPackId) {
                        val list = if (selectedPackId == "TODOS") StudyStickers else StudyStickers.filter { it.packId == selectedPackId }
                        list.groupBy { it.packId to it.packTitle }
                    }
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        grouped.forEach { (meta, stickersInPack) ->
                            val pId = meta.first
                            val pTitle = meta.second
                            val isLockedInTest = isLimited &&
                                pId != "stickers_essenciais" && pId != "stickers_setas"
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(pTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                if (isLockedInTest) {
                                    Icon(Icons.Default.Lock, null, Modifier.size(13.dp), tint = Color(0xFFFF8F00))
                                }
                            }
                            stickersInPack.chunked(2).forEach { pair ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { st ->
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(st.defaultColor).copy(alpha = if (isLockedInTest) 0.45f else 1f),
                                            modifier = Modifier.weight(1f).clickable {
                                                if (!isLockedInTest) onPick(st)
                                            }
                                        ) {
                                            Row(
                                                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    if (isLockedInTest) Icons.Default.Lock else st.icon,
                                                    null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    st.label,
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else {
                    if (savedElements.isEmpty()) {
                        Text(
                            "Selecione qualquer desenho ou tabela com o Laço e toque no ícone de salvar em Elementos para reutilizar aqui.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(savedElements, key = { it.id }) { el ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth().clickable { onPickElement(el) }
                                ) {
                                    Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.AutoAwesomeMosaic, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(8.dp))
                                        Text(el.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        IconButton(onClick = { onDeleteElement(el.id) }, modifier = Modifier.size(24.dp)) {
                                            Icon(Icons.Default.DeleteOutline, "Remover", Modifier.size(16.dp))
                                        }
                                    }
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

// 4. Links internos entre páginas ou notas
@Composable
fun DraggableLinkChip(
    item: NoteAttachment.LinkItem,
    editable: Boolean,
    onClick: () -> Unit,
    onMove: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onDelete: () -> Unit,
) {
    val curMove by rememberUpdatedState(onMove)
    val curDragEnd by rememberUpdatedState(onDragEnd)
    val dragMod = if (editable) Modifier.pointerInput(item.id) {
        detectDragGestures(
            onDrag = { change, dragAmount ->
                change.consume()
                curMove(dragAmount.x, dragAmount.y)
            },
            onDragEnd = { curDragEnd() },
            onDragCancel = { curDragEnd() }
        )
    } else Modifier
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 3.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = dragMod.clickable { onClick() }
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(Icons.Default.Link, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
            Text(
                item.label,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp)
            )
            if (editable) {
                Icon(
                    Icons.Default.Close,
                    "Remover link",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp).clickable { onDelete() }
                )
            }
        }
    }
}

@Composable
fun InternalLinkDialog(
    notes: List<Note>,
    totalPages: Int,
    onCreate: (label: String, targetNoteId: String?, targetPage: Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var modeTab by remember { mutableIntStateOf(0) } // 0 = página deste PDF, 1 = outra nota
    var pageStr by remember { mutableStateOf("1") }
    var customLabel by remember { mutableStateOf("") }
    var selectedNote by remember { mutableStateOf<Note?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Criar Link Interno") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = modeTab == 0, onClick = { modeTab = 0 }, label = { Text("Ir para página") })
                    FilterChip(selected = modeTab == 1, onClick = { modeTab = 1 }, label = { Text("Abrir outra nota") })
                }
                OutlinedTextField(
                    value = customLabel,
                    onValueChange = { customLabel = it },
                    label = { Text("Texto do botão (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (modeTab == 0) {
                    OutlinedTextField(
                        value = pageStr,
                        onValueChange = { pageStr = it.filter(Char::isDigit) },
                        label = { Text("Número da página (1..${totalPages.coerceAtLeast(1)})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(notes.take(30), key = { it.id }) { nt ->
                            val sel = selectedNote?.id == nt.id
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.fillMaxWidth().clickable { selectedNote = nt }
                            ) {
                                Text(
                                    nt.title.ifBlank { "Sem título" },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (modeTab == 0) {
                    val p = (pageStr.toIntOrNull() ?: 1).coerceIn(1, totalPages.coerceAtLeast(1))
                    val lbl = customLabel.trim().ifBlank { "Ir para pág. $p" }
                    onCreate(lbl, null, p - 1)
                } else {
                    val nt = selectedNote ?: return@Button
                    val lbl = customLabel.trim().ifBlank { nt.title.ifBlank { "Abrir nota" } }
                    onCreate(lbl, nt.id, null)
                }
            }) { Text("Inserir Link") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

// 5. Recorte de trecho do PDF como imagem (Snapshot)
@Composable
fun PdfSnapshotOverlay(
    onCropDone: (leftNorm: Float, topNorm: Float, rightNorm: Float, bottomNorm: Float) -> Unit,
    onCancel: () -> Unit,
) {
    var start by remember { mutableStateOf<Offset?>(null) }
    var end by remember { mutableStateOf<Offset?>(null) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.25f))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset -> start = offset; end = offset },
                    onDrag = { change, _ -> change.consume(); end = change.position },
                    onDragEnd = {
                        val s = start; val e = end
                        if (s != null && e != null && size.width > 0 && size.height > 0) {
                            val l = (minOf(s.x, e.x) / size.width).coerceIn(0f, 1f)
                            val t = (minOf(s.y, e.y) / size.height).coerceIn(0f, 1f)
                            val r = (maxOf(s.x, e.x) / size.width).coerceIn(0f, 1f)
                            val b = (maxOf(s.y, e.y) / size.height).coerceIn(0f, 1f)
                            if (r - l > 0.04f && b - t > 0.04f) onCropDone(l, t, r, b) else onCancel()
                        } else onCancel()
                    },
                    onDragCancel = onCancel
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = start; val e = end
            if (s != null && e != null) {
                drawRect(
                    color = Color(0x332563EB),
                    topLeft = Offset(minOf(s.x, e.x), minOf(s.y, e.y)),
                    size = Size(abs(e.x - s.x), abs(e.y - s.y))
                )
                drawRect(
                    color = Color(0xFF2563EB),
                    topLeft = Offset(minOf(s.x, e.x), minOf(s.y, e.y)),
                    size = Size(abs(e.x - s.x), abs(e.y - s.y)),
                    style = Stroke(width = 3f)
                )
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Crop, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Arraste para recortar trecho do PDF", style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = onCancel, modifier = Modifier.size(22.dp)) { Icon(Icons.Default.Close, "Cancelar", Modifier.size(15.dp)) }
            }
        }
    }
}

suspend fun capturePdfRectSnapshot(
    ctx: Context,
    pdf: NoteAttachment.PdfItem,
    spec: PdfPageSpec,
    l: Float,
    t: Float,
    r: Float,
    b: Float,
): String? = withContext(Dispatchers.IO) {
    if (spec.srcPage < 0) return@withContext null
    val fullBmp = renderPdfPageThumbnail(pdf.path, spec.srcPage, 1400, spec.rotation) ?: return@withContext null
    try {
        val x = (l * fullBmp.width).toInt().coerceIn(0, fullBmp.width - 2)
        val y = (t * fullBmp.height).toInt().coerceIn(0, fullBmp.height - 2)
        val w = ((r - l) * fullBmp.width).toInt().coerceIn(10, fullBmp.width - x)
        val h = ((b - t) * fullBmp.height).toInt().coerceIn(10, fullBmp.height - y)
        val cropped = Bitmap.createBitmap(fullBmp, x, y, w, h)
        val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
        val out = File(dir, "snap_${UUID.randomUUID()}.png")
        FileOutputStream(out).use { cropped.compress(Bitmap.CompressFormat.PNG, 95, it) }
        cropped.recycle()
        out.absolutePath
    } finally {
        fullBmp.recycle()
    }
}

// 6. Fita de Estudo (Study Tape) + Snapshot flutuante + Pomodoro arrastável e personalizável + Alarme
@Composable
fun DraggableStudyTapeCard(
    item: NoteAttachment.StudyTapeItem,
    pageWidthPx: Int,
    editable: Boolean,
    onToggleReveal: () -> Unit,
    onUpdate: (NoteAttachment.StudyTapeItem) -> Unit,
    onMove: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onDelete: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    val curMove by rememberUpdatedState(onMove)
    val curDragEnd by rememberUpdatedState(onDragEnd)
    val dragMod = if (editable) Modifier.pointerInput(item.id) {
        detectDragGestures(
            onDrag = { change, dragAmount ->
                change.consume()
                curMove(dragAmount.x, dragAmount.y)
            },
            onDragEnd = { curDragEnd() },
            onDragCancel = { curDragEnd() }
        )
    } else Modifier
    val tapeWidthDp = ((pageWidthPx.coerceAtLeast(300) * item.widthNorm) / androidx.compose.ui.platform.LocalDensity.current.density).dp
    val baseColor = Color(item.color)

    Column {
        Box(
            modifier = Modifier
                .width(tapeWidthDp.coerceAtLeast(56.dp))
                .height(item.heightDp.dp)
                .clip(RoundedCornerShape(6.dp))
                .then(dragMod)
                .clickable { onToggleReveal() }
        ) {
            if (!item.revealed) {
                Canvas(Modifier.matchParentSize()) {
                    when (item.pattern) {
                        "GRADIENT" -> drawRect(
                            Brush.horizontalGradient(listOf(baseColor, baseColor.copy(alpha = 0.65f), baseColor))
                        )
                        "STRIPED" -> {
                            drawRect(baseColor.copy(alpha = 0.92f))
                            var sx = -size.height
                            while (sx < size.width + size.height) {
                                drawLine(
                                    Color.White.copy(alpha = 0.35f),
                                    Offset(sx, size.height),
                                    Offset(sx + size.height, 0f),
                                    strokeWidth = 6f
                                )
                                sx += 16f
                            }
                        }
                        "DOTS" -> {
                            drawRect(baseColor.copy(alpha = 0.92f))
                            var dx = 8f
                            while (dx < size.width) {
                                var dy = 8f
                                while (dy < size.height) {
                                    drawCircle(Color.White.copy(alpha = 0.45f), 2.5f, Offset(dx, dy))
                                    dy += 12f
                                }
                                dx += 12f
                            }
                        }
                        else -> drawRect(baseColor.copy(alpha = 0.95f))
                    }
                }
            } else {
                Box(
                    Modifier
                        .matchParentSize()
                        .border(1.5.dp, baseColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                        .background(baseColor.copy(alpha = 0.08f))
                )
            }
            if (editable) {
                Icon(
                    Icons.Default.Tune,
                    "Ajustar fita",
                    tint = if (item.revealed) baseColor else Color.White.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 4.dp)
                        .size(16.dp)
                        .clickable { editing = !editing }
                )
            }
        }
        if (editing && editable) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Larg.", style = MaterialTheme.typography.labelSmall)
                        IconButton({ onUpdate(item.copy(widthNorm = (item.widthNorm - 0.06f).coerceAtLeast(0.10f))) }, Modifier.size(24.dp)) {
                            Icon(Icons.Default.Remove, null, Modifier.size(14.dp))
                        }
                        IconButton({ onUpdate(item.copy(widthNorm = (item.widthNorm + 0.06f).coerceAtMost(0.90f))) }, Modifier.size(24.dp)) {
                            Icon(Icons.Default.Add, null, Modifier.size(14.dp))
                        }
                        Text("Alt.", style = MaterialTheme.typography.labelSmall)
                        IconButton({ onUpdate(item.copy(heightDp = (item.heightDp - 6f).coerceAtLeast(16f))) }, Modifier.size(24.dp)) {
                            Icon(Icons.Default.Remove, null, Modifier.size(14.dp))
                        }
                        IconButton({ onUpdate(item.copy(heightDp = (item.heightDp + 6f).coerceAtMost(96f))) }, Modifier.size(24.dp)) {
                            Icon(Icons.Default.Add, null, Modifier.size(14.dp))
                        }
                        IconButton(onDelete, Modifier.size(24.dp)) {
                            Icon(Icons.Default.DeleteOutline, "Remover fita", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(0xFFEC4899, 0xFFF59E0B, 0xFF3B82F6, 0xFF10B981, 0xFF8B5CF6, 0xFF1E293B).forEach { col ->
                            Box(
                                Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(col))
                                    .border(if (item.color == col.toInt()) 2.dp else 0.5.dp, Color.White, CircleShape)
                                    .clickable { onUpdate(item.copy(color = col.toInt())) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("SOLID" to "Lisa", "STRIPED" to "Listrada", "DOTS" to "Bolinhas", "GRADIENT" to "Degradê").forEach { (pat, lbl) ->
                            FilterChip(
                                selected = item.pattern == pat,
                                onClick = { onUpdate(item.copy(pattern = pat)) },
                                label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingPdfImageCard(
    item: NoteAttachment.ImageItem,
    pageWidthPx: Int,
    editable: Boolean,
    onUpdate: (NoteAttachment.ImageItem) -> Unit,
    onMove: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val bmp = remember(item.path) { android.graphics.BitmapFactory.decodeFile(item.path)?.asImageBitmap() } ?: return
    var selected by remember { mutableStateOf(false) }
    val curMove by rememberUpdatedState(onMove)
    val curDragEnd by rememberUpdatedState(onDragEnd)
    val dragMod = if (editable) Modifier.pointerInput(item.id) {
        detectDragGestures(
            onDrag = { change, dragAmount ->
                change.consume()
                curMove(dragAmount.x, dragAmount.y)
            },
            onDragEnd = { curDragEnd() },
            onDragCancel = { curDragEnd() }
        )
    } else Modifier
    val wDp = ((pageWidthPx.coerceAtLeast(300) * item.widthFraction) / androidx.compose.ui.platform.LocalDensity.current.density).dp

    Column {
        if (selected && editable) {
            Surface(shape = CircleShape, tonalElevation = 6.dp, shadowElevation = 4.dp, modifier = Modifier.padding(bottom = 4.dp)) {
                Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ onUpdate(item.copy(widthFraction = (item.widthFraction - 0.08f).coerceAtLeast(0.16f))) }, Modifier.size(26.dp)) {
                        Icon(Icons.Default.ZoomOut, "Diminuir", Modifier.size(15.dp))
                    }
                    IconButton({ onUpdate(item.copy(widthFraction = (item.widthFraction + 0.08f).coerceAtMost(0.95f))) }, Modifier.size(26.dp)) {
                        Icon(Icons.Default.ZoomIn, "Aumentar", Modifier.size(15.dp))
                    }
                    IconButton(onCopy, Modifier.size(26.dp)) {
                        Icon(Icons.Default.ContentCopy, "Copiar recorte", Modifier.size(15.dp))
                    }
                    IconButton(onDelete, Modifier.size(26.dp)) {
                        Icon(Icons.Default.DeleteOutline, "Excluir", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        Image(
            bitmap = bmp,
            contentDescription = "Recorte",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .width(wDp.coerceAtLeast(60.dp))
                .clip(RoundedCornerShape(6.dp))
                .let { m -> if (selected && editable) m.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)) else m }
                .then(dragMod)
                .clickable(enabled = editable) { selected = !selected }
        )
    }
}

fun playPomodoroAlarm(ctx: Context, soundSpec: String) {
    runCatching {
        if (soundSpec == "NONE") return
        if (soundSpec.startsWith("uri:")) {
            val uri = Uri.parse(soundSpec.removePrefix("uri:"))
            MediaPlayer().apply {
                setDataSource(ctx, uri)
                setOnCompletionListener { it.release() }
                prepare()
                start()
            }
        } else {
            val type = if (soundSpec == "ALARM") RingtoneManager.TYPE_ALARM else RingtoneManager.TYPE_NOTIFICATION
            val uri = RingtoneManager.getDefaultUri(type) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(ctx, uri)?.play()
        }
    }
}

@Composable
fun PomodoroCornerWidget(
    secondsLeft: Int,
    running: Boolean,
    isBreak: Boolean,
    onToggleRun: () -> Unit,
    onReset: () -> Unit,
    onOpenConfig: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mins = secondsLeft / 60
    val secs = secondsLeft % 60
    val curDrag by rememberUpdatedState(onDrag)
    Surface(
        shape = CircleShape,
        color = if (isBreak) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = modifier.pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                curDrag(dragAmount.x, dragAmount.y)
            }
        }
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Default.DragIndicator, "Mover", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                Modifier.clip(CircleShape).clickable { onOpenConfig() }.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.Timer, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    "${if (isBreak) "Pausa" else "Foco"} %02d:%02d".format(mins, secs),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(onClick = onToggleRun, modifier = Modifier.size(26.dp)) {
                Icon(if (running) Icons.Default.Pause else Icons.Default.PlayArrow, null, Modifier.size(16.dp))
            }
            IconButton(onClick = onReset, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.Refresh, "Reiniciar", Modifier.size(14.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.Close, "Fechar Pomodoro", Modifier.size(14.dp))
            }
        }
    }
}

@Composable
fun PomodoroConfigDialog(
    focusMinutes: Int,
    breakMinutes: Int,
    alarmSound: String,
    ambientSound: AmbientSoundType = AmbientSoundType.OFF,
    ambientVolume: Float = 0.45f,
    onAmbientChange: (AmbientSoundType, Float) -> Unit = { _, _ -> },
    onApply: (focusMin: Int, breakMin: Int, soundSpec: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var fMin by remember { mutableStateOf(focusMinutes.toString()) }
    var bMin by remember { mutableStateOf(breakMinutes.toString()) }
    var sound by remember { mutableStateOf(alarmSound) }
    var ambType by remember { mutableStateOf(ambientSound) }
    var ambVol by remember { mutableFloatStateOf(ambientVolume) }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) sound = "uri:$uri"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Personalizar Pomodoro") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fMin,
                        onValueChange = { fMin = it.filter(Char::isDigit).take(3) },
                        label = { Text("Foco (min)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = bMin,
                        onValueChange = { bMin = it.filter(Char::isDigit).take(2) },
                        label = { Text("Pausa (min)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("Som ambiente de foco (offline):", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AmbientSoundType.entries.forEach { t ->
                        FilterChip(
                            selected = ambType == t,
                            onClick = {
                                ambType = t
                                onAmbientChange(t, ambVol)
                            },
                            label = { Text(t.shortLabel) }
                        )
                    }
                }
                if (ambType != AmbientSoundType.OFF) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Slider(
                            value = ambVol,
                            onValueChange = {
                                ambVol = it
                                onAmbientChange(ambType, it)
                            },
                            valueRange = 0.05f..1.0f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text("Som do alarme ao finalizar:", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = sound == "NOTIFY", onClick = { sound = "NOTIFY" }, label = { Text("Notificação") })
                    FilterChip(selected = sound == "ALARM", onClick = { sound = "ALARM" }, label = { Text("Alarme do aparelho") })
                    FilterChip(selected = sound == "NONE", onClick = { sound = "NONE" }, label = { Text("Silencioso") })
                }
                OutlinedButton(
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.MusicNote, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (sound.startsWith("uri:")) "Áudio personalizado selecionado" else "Escolher música/som do aparelho")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val fm = (fMin.toIntOrNull() ?: 25).coerceIn(1, 180)
                val bm = (bMin.toIntOrNull() ?: 5).coerceIn(1, 60)
                onApply(fm, bm, sound)
            }) { Text("Aplicar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

// 7. Tela dividida interna (2ª nota / PDF lado a lado com pastas do DL Notes + Importar PDF)
@Composable
fun SplitNotePickerDialog(
    notes: List<Note>,
    folders: List<Folder> = emptyList(),
    currentNoteId: String?,
    onPick: (Note) -> Unit,
    onImportPdf: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(notes, selectedFolderId, currentNoteId, searchQuery) {
        val q = searchQuery.trim().lowercase()
        notes.filter {
            it.id != currentNoteId &&
                it.deletedAt == null &&
                (selectedFolderId == null || it.folderId == selectedFolderId) &&
                (q.isEmpty() || it.title.lowercase().contains(q) || it.plain.lowercase().contains(q))
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Abrir 2ª nota lado a lado") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar nota ou PDF do app…") },
                    leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (folders.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = selectedFolderId == null, onClick = { selectedFolderId = null }, label = { Text("Todas") })
                        folders.forEach { f ->
                            FilterChip(selected = selectedFolderId == f.id, onClick = { selectedFolderId = f.id }, label = { Text(f.name) })
                        }
                    }
                }
                LazyColumn(Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.id }) { nt ->
                        val isPdfNote = nt.attachments.contains("\"type\":\"pdf\"")
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth().clickable { onPick(nt) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    if (isPdfNote) Icons.Default.PictureAsPdf else Icons.Default.Description,
                                    null,
                                    tint = if (isPdfNote) Color(0xFFDC2626) else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    nt.title.ifBlank { "Sem título" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()
                TextButton(onClick = onImportPdf, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.FileOpen, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Importar novo PDF do aparelho")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )
}

@Composable
fun SplitSecondNotePane(
    note: Note,
    colorFilter: ColorFilter?,
    onSwapSides: () -> Unit = {},
    onOpenFull: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val splitAttachments = remember(note.attachments) { deserializeAttachments(note.attachments) }
    val splitPdfs = remember(splitAttachments) { splitAttachments.filterIsInstance<NoteAttachment.PdfItem>() }
    val splitPlain = remember(note.content, note.plain) {
        if (note.plain.isNotBlank()) note.plain else htmlToPlain(note.content)
    }

    // Monta lista de páginas instantaneamente (0ms se pdf.pages já existe; IO em background só se faltar)
    var splitPdfPages by remember(note.id, splitPdfs) {
        val immediate = buildList {
            var num = 1
            splitPdfs.forEach { pdf ->
                if (pdf.pages.isNotEmpty()) {
                    pdf.pages.forEach { sp -> add(Triple(pdf.path, sp, num++)) }
                }
            }
        }
        mutableStateOf(immediate)
    }
    var loadingPages by remember(note.id, splitPdfs) {
        mutableStateOf(splitPdfs.any { it.pages.isEmpty() })
    }
    LaunchedEffect(note.id, splitPdfs) {
        if (splitPdfs.any { it.pages.isEmpty() }) {
            loadingPages = true
            val resolved = withContext(Dispatchers.IO) {
                buildList {
                    var num = 1
                    splitPdfs.forEach { pdf ->
                        val specs = if (pdf.pages.isNotEmpty()) pdf.pages
                        else (0 until getPdfPageCount(pdf.path).coerceAtLeast(1)).map { PdfPageSpec(it, 0) }
                        specs.forEach { sp -> add(Triple(pdf.path, sp, num++)) }
                    }
                }
            }
            splitPdfPages = resolved
            loadingPages = false
        }
    }

    val splitListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val visibleSplitPage by remember(splitPdfPages.size) {
        derivedStateOf {
            (splitListState.firstVisibleItemIndex + 1).coerceIn(1, splitPdfPages.size.coerceAtLeast(1))
        }
    }

    Surface(
        tonalElevation = 2.dp,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(Modifier.fillMaxSize()) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 2.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        note.title.ifBlank { "Sem título" },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (splitPdfPages.size > 1) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "$visibleSplitPage/${splitPdfPages.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    IconButton(onClick = onSwapSides, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.SwapHoriz, "Inverter lados", Modifier.size(16.dp))
                    }
                    IconButton(onClick = onOpenFull, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, "Abrir em tela cheia", Modifier.size(16.dp))
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, "Fechar divisão", Modifier.size(16.dp))
                    }
                }
            }
            if (loadingPages && splitPdfPages.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp)
                }
            } else {
                LazyColumn(
                    state = splitListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (splitPdfPages.isNotEmpty()) {
                        items(
                            count = splitPdfPages.size,
                            key = { idx -> "${splitPdfPages[idx].first}_${splitPdfPages[idx].second.srcPage}_$idx" }
                        ) { idx ->
                            val (pdfPath, spec, pageNum) = splitPdfPages[idx]
                            if (spec.srcPage < 0) {
                                // Página virtual inserida: renderiza instantaneamente sem PdfRenderer
                                val tpl = virtualPaperTemplateFor(spec.srcPage, com.daniellucas.dlnotes.data.PaperTemplate.BLANK)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.707f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.White)
                                ) {
                                    PaperBackground(tpl, Modifier.fillMaxSize())
                                    Text(
                                        "Pág. $pageNum • ${virtualPaperShortLabel(spec.srcPage)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                                    )
                                }
                            } else {
                                PdfPageTile(pdfPath, spec, pageNum, colorFilter = colorFilter)
                            }
                        }
                    }
                    if (splitPlain.isNotBlank()) {
                        item(key = "split_plain_text") {
                            Text(splitPlain, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(4.dp))
                        }
                    } else if (splitPdfPages.isEmpty()) {
                        item(key = "split_empty") {
                            Text("Nota vazia.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
