package com.daniellucas.dlnotes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun InsertTableDialog(
    onConfirm: (rows: Int, cols: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var rows by remember { mutableIntStateOf(3) }
    var cols by remember { mutableIntStateOf(3) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Inserir tabela", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Linhas", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(onClick = { if (rows > 1) rows-- }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Remove, "Menos linhas", Modifier.size(16.dp))
                        }
                        Text("$rows", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        FilledTonalIconButton(onClick = { if (rows < 15) rows++ }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Add, "Mais linhas", Modifier.size(16.dp))
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Colunas", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(onClick = { if (cols > 1) cols-- }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Remove, "Menos colunas", Modifier.size(16.dp))
                        }
                        Text("$cols", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        FilledTonalIconButton(onClick = { if (cols < 8) cols++ }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Add, "Mais colunas", Modifier.size(16.dp))
                        }
                    }
                }
                val previewRows = rows.coerceAtMost(6)
                val previewCols = cols.coerceAtMost(6)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(previewRows) { r ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                repeat(previewCols) {
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .height(14.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(
                                                if (r == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                                                else MaterialTheme.colorScheme.surfaceVariant
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(rows, cols) }) { Text("Inserir (${rows}×${cols})") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

private data class TableVisualPalette(
    val key: String,
    val label: String,
    val headerBg: androidx.compose.ui.graphics.Color,
    val headerText: androidx.compose.ui.graphics.Color,
    val rowEvenBg: androidx.compose.ui.graphics.Color,
    val rowOddBg: androidx.compose.ui.graphics.Color,
    val borderColor: androidx.compose.ui.graphics.Color,
    val swatch: androidx.compose.ui.graphics.Color,
)

@Composable
private fun resolveTablePalette(themeKey: String): TableVisualPalette {
    val onBg = MaterialTheme.colorScheme.onBackground
    val isDark = (onBg.red + onBg.green + onBg.blue) / 3f > 0.5f
    return when (themeKey) {
        "GREEN" -> if (isDark) TableVisualPalette(
            "GREEN", "Esmeralda",
            androidx.compose.ui.graphics.Color(0xFF064E3B), androidx.compose.ui.graphics.Color(0xFFD1FAE5),
            androidx.compose.ui.graphics.Color(0xFF0F172A), androidx.compose.ui.graphics.Color(0xFF13222A),
            androidx.compose.ui.graphics.Color(0xFF10B981).copy(alpha = 0.45f), androidx.compose.ui.graphics.Color(0xFF10B981)
        ) else TableVisualPalette(
            "GREEN", "Esmeralda",
            androidx.compose.ui.graphics.Color(0xFFD1FAE5), androidx.compose.ui.graphics.Color(0xFF065F46),
            androidx.compose.ui.graphics.Color(0xFFFFFFFF), androidx.compose.ui.graphics.Color(0xFFF0FDF4),
            androidx.compose.ui.graphics.Color(0xFF6EE7B7), androidx.compose.ui.graphics.Color(0xFF10B981)
        )
        "PURPLE" -> if (isDark) TableVisualPalette(
            "PURPLE", "Roxo Estudo",
            androidx.compose.ui.graphics.Color(0xFF4C1D95), androidx.compose.ui.graphics.Color(0xFFEDE9FE),
            androidx.compose.ui.graphics.Color(0xFF0F172A), androidx.compose.ui.graphics.Color(0xFF1C1630),
            androidx.compose.ui.graphics.Color(0xFFA78BFA).copy(alpha = 0.45f), androidx.compose.ui.graphics.Color(0xFF8B5CF6)
        ) else TableVisualPalette(
            "PURPLE", "Roxo Estudo",
            androidx.compose.ui.graphics.Color(0xFFEDE9FE), androidx.compose.ui.graphics.Color(0xFF5B21B6),
            androidx.compose.ui.graphics.Color(0xFFFFFFFF), androidx.compose.ui.graphics.Color(0xFFFAF5FF),
            androidx.compose.ui.graphics.Color(0xFFC4B5FD), androidx.compose.ui.graphics.Color(0xFF8B5CF6)
        )
        "AMBER" -> if (isDark) TableVisualPalette(
            "AMBER", "Âmbar",
            androidx.compose.ui.graphics.Color(0xFF78350F), androidx.compose.ui.graphics.Color(0xFFFEF3C7),
            androidx.compose.ui.graphics.Color(0xFF0F172A), androidx.compose.ui.graphics.Color(0xFF231D15),
            androidx.compose.ui.graphics.Color(0xFFFBBF24).copy(alpha = 0.45f), androidx.compose.ui.graphics.Color(0xFFF59E0B)
        ) else TableVisualPalette(
            "AMBER", "Âmbar",
            androidx.compose.ui.graphics.Color(0xFFFEF3C7), androidx.compose.ui.graphics.Color(0xFF92400E),
            androidx.compose.ui.graphics.Color(0xFFFFFFFF), androidx.compose.ui.graphics.Color(0xFFFFFBEB),
            androidx.compose.ui.graphics.Color(0xFFFCD34D), androidx.compose.ui.graphics.Color(0xFFF59E0B)
        )
        "GRAPHITE" -> if (isDark) TableVisualPalette(
            "GRAPHITE", "Grafite",
            androidx.compose.ui.graphics.Color(0xFF334155), androidx.compose.ui.graphics.Color(0xFFF1F5F9),
            androidx.compose.ui.graphics.Color(0xFF0F172A), androidx.compose.ui.graphics.Color(0xFF1E293B),
            androidx.compose.ui.graphics.Color(0xFF64748B).copy(alpha = 0.5f), androidx.compose.ui.graphics.Color(0xFF64748B)
        ) else TableVisualPalette(
            "GRAPHITE", "Grafite",
            androidx.compose.ui.graphics.Color(0xFFE2E8F0), androidx.compose.ui.graphics.Color(0xFF1E293B),
            androidx.compose.ui.graphics.Color(0xFFFFFFFF), androidx.compose.ui.graphics.Color(0xFFF8FAFC),
            androidx.compose.ui.graphics.Color(0xFFCBD5E1), androidx.compose.ui.graphics.Color(0xFF64748B)
        )
        "TRANSPARENT" -> TableVisualPalette(
            "TRANSPARENT", "Transparente",
            androidx.compose.ui.graphics.Color.Transparent, MaterialTheme.colorScheme.onSurface,
            androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Transparent,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), androidx.compose.ui.graphics.Color(0xFF94A3B8)
        )
        else -> if (isDark) TableVisualPalette(
            "BLUE", "Azul Clássico",
            androidx.compose.ui.graphics.Color(0xFF1E3A8A), androidx.compose.ui.graphics.Color(0xFFDBEAFE),
            androidx.compose.ui.graphics.Color(0xFF0F172A), androidx.compose.ui.graphics.Color(0xFF162033),
            androidx.compose.ui.graphics.Color(0xFF60A5FA).copy(alpha = 0.45f), androidx.compose.ui.graphics.Color(0xFF3B82F6)
        ) else TableVisualPalette(
            "BLUE", "Azul Clássico",
            androidx.compose.ui.graphics.Color(0xFFDBEAFE), androidx.compose.ui.graphics.Color(0xFF1E40AF),
            androidx.compose.ui.graphics.Color(0xFFFFFFFF), androidx.compose.ui.graphics.Color(0xFFF8FAFC),
            androidx.compose.ui.graphics.Color(0xFF93C5FD), androidx.compose.ui.graphics.Color(0xFF3B82F6)
        )
    }
}

@Composable
fun EditableTableCard(
    table: NoteAttachment.TableItem,
    editable: Boolean,
    onUpdate: (NoteAttachment.TableItem) -> Unit,
    onDelete: () -> Unit,
    onDragStart: (() -> Unit)? = null,
    onDragDelta: ((Float, Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val rows = table.rows.ifEmpty { listOf(listOf("", "")) }
    val colCount = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    val normalized = rows.map { r -> if (r.size < colCount) r + List(colCount - r.size) { "" } else r.take(colCount) }
    val effColWeights = List(colCount) { idx -> table.colWeights.getOrElse(idx) { 1f }.coerceIn(0.4f, 3.0f) }
    val effRowHeights = List(normalized.size) { idx -> table.rowHeights.getOrElse(idx) { 38f }.coerceIn(28f, 140f) }
    val fillWidthCols = colCount <= 5
    val palette = resolveTablePalette(table.styleTheme)
    var menuOpen by remember { mutableStateOf(false) }
    var resizeDialogOpen by remember { mutableStateOf(false) }
    var styleDialogOpen by remember { mutableStateOf(false) }
    val curDragStart by rememberUpdatedState(onDragStart)
    val curDragDelta by rememberUpdatedState(onDragDelta)

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        // Mini barra de controle acoplada acima da tabela (somente no modo Texto — zero sobreposição nas células!)
        if (editable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onDragDelta != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .pointerInput(table.id) {
                                detectDragGestures(
                                    onDragStart = { curDragStart?.invoke() },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        curDragDelta?.invoke(dragAmount.x, dragAmount.y)
                                    }
                                )
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(Icons.Default.DragIndicator, "Mover tabela", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Mover", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (normalized.size < 20) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                            onUpdate(table.copy(rows = normalized + listOf(List(colCount) { "" })))
                        }
                    ) {
                        Text("+ Lin", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                    }
                }
                if (colCount < 8) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                            onUpdate(table.copy(rows = normalized.map { it + "" }))
                        }
                    ) {
                        Text("+ Col", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                    }
                }
                Box {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { menuOpen = true }
                    ) {
                        Icon(
                            Icons.Default.MoreHoriz,
                            contentDescription = "Opções da tabela",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp).size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Estilo da tabela (${palette.label})") },
                            leadingIcon = { Icon(Icons.Default.Palette, null, Modifier.size(18.dp)) },
                            onClick = { menuOpen = false; styleDialogOpen = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Personalizar tamanhos (Colunas & Linhas)") },
                            leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(18.dp)) },
                            onClick = { menuOpen = false; resizeDialogOpen = true }
                        )
                        HorizontalDivider()
                        if (normalized.size > 1) {
                            DropdownMenuItem(
                                text = { Text("Remover última linha") },
                                leadingIcon = { Icon(Icons.Default.Remove, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuOpen = false
                                    onUpdate(table.copy(rows = normalized.dropLast(1)))
                                }
                            )
                        }
                        if (colCount > 1) {
                            DropdownMenuItem(
                                text = { Text("Remover última coluna") },
                                leadingIcon = { Icon(Icons.Default.Remove, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuOpen = false
                                    onUpdate(table.copy(rows = normalized.map { it.dropLast(1) }))
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Excluir tabela", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
        }

        // Cartão principal da tabela: borda externa única arredondada + divisórias internas limpas (sem borda dupla)
        Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.2.dp, palette.borderColor),
            color = if (table.styleTheme == "TRANSPARENT") androidx.compose.ui.graphics.Color.Transparent else palette.rowEvenBg,
            shadowElevation = if (table.styleTheme == "TRANSPARENT") 0.dp else 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            val gridModifier = if (fillWidthCols) {
                Modifier.fillMaxWidth()
            } else {
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            }
            Column(modifier = gridModifier) {
                normalized.forEachIndexed { rIdx, row ->
                    val isHeader = rIdx == 0
                    val rowMinH = effRowHeights[rIdx].dp
                    val rowBg = when {
                        isHeader -> palette.headerBg
                        rIdx % 2 == 1 -> palette.rowEvenBg
                        else -> palette.rowOddBg
                    }
                    if (rIdx > 0) {
                        HorizontalDivider(
                            thickness = if (rIdx == 1) 1.4.dp else 0.7.dp,
                            color = palette.borderColor.copy(alpha = if (rIdx == 1) 0.95f else 0.65f)
                        )
                    }
                    Row(
                        modifier = (if (fillWidthCols) Modifier.fillMaxWidth() else Modifier)
                            .height(IntrinsicSize.Min)
                            .background(rowBg)
                    ) {
                        row.forEachIndexed { cIdx, cellText ->
                            if (cIdx > 0) {
                                VerticalDivider(
                                    thickness = 0.7.dp,
                                    color = palette.borderColor.copy(alpha = 0.65f),
                                    modifier = Modifier.fillMaxHeight()
                                )
                            }
                            val cWeight = effColWeights[cIdx]
                            val cellMod = if (fillWidthCols) {
                                Modifier.weight(cWeight).fillMaxHeight()
                            } else {
                                Modifier.width((112f * cWeight).dp).fillMaxHeight()
                            }
                            Box(
                                modifier = cellMod
                                    .heightIn(min = rowMinH)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                val txtColor = if (isHeader) palette.headerText else MaterialTheme.colorScheme.onSurface
                                if (editable) {
                                    BasicTextField(
                                        value = cellText,
                                        onValueChange = { nv ->
                                            val updated = normalized.mapIndexed { ri, r ->
                                                if (ri != rIdx) r else r.mapIndexed { ci, v -> if (ci == cIdx) nv else v }
                                            }
                                            onUpdate(table.copy(rows = updated))
                                        },
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
                                            color = txtColor
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Text(
                                        cellText,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
                                        color = txtColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (styleDialogOpen) {
            val themes = listOf(
                Triple("BLUE", "Azul Clássico", androidx.compose.ui.graphics.Color(0xFF3B82F6)),
                Triple("GREEN", "Esmeralda", androidx.compose.ui.graphics.Color(0xFF10B981)),
                Triple("PURPLE", "Roxo Estudo", androidx.compose.ui.graphics.Color(0xFF8B5CF6)),
                Triple("AMBER", "Âmbar", androidx.compose.ui.graphics.Color(0xFFF59E0B)),
                Triple("GRAPHITE", "Grafite", androidx.compose.ui.graphics.Color(0xFF64748B)),
                Triple("TRANSPARENT", "Transparente (só grade)", androidx.compose.ui.graphics.Color(0xFFCBD5E1)),
            )
            AlertDialog(
                onDismissRequest = { styleDialogOpen = false },
                title = { Text("Estilo visual da tabela", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        themes.forEach { (key, label, swatch) ->
                            val selected = table.styleTheme == key
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                                    onUpdate(table.copy(styleTheme = key))
                                    styleDialogOpen = false
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(Modifier.size(20.dp).clip(CircleShape).background(swatch))
                                    Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                                    if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { styleDialogOpen = false }) { Text("Fechar") } }
            )
        }

        if (resizeDialogOpen) {
            var draftWidthFrac by remember(resizeDialogOpen) { mutableFloatStateOf(table.widthFraction) }
            val draftCols = remember(resizeDialogOpen) { mutableStateListOf<Float>().apply { addAll(effColWeights) } }
            val draftRows = remember(resizeDialogOpen) { mutableStateListOf<Float>().apply { addAll(effRowHeights) } }
            AlertDialog(
                onDismissRequest = { resizeDialogOpen = false },
                title = { Text("Tamanhos da Tabela", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Largura total: ${(draftWidthFrac * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Slider(value = draftWidthFrac, onValueChange = { draftWidthFrac = it }, valueRange = 0.45f..1.0f)
                        HorizontalDivider()
                        Text("Largura das Colunas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        draftCols.forEachIndexed { ci, w ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Col ${ci + 1}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(42.dp))
                                Slider(
                                    value = w,
                                    onValueChange = { draftCols[ci] = it },
                                    valueRange = 0.45f..2.5f,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(String.format("%.1fx", w), style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(34.dp))
                            }
                        }
                        HorizontalDivider()
                        Text("Altura das Linhas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        draftRows.forEachIndexed { ri, h ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Lin ${ri + 1}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(42.dp))
                                Slider(
                                    value = h,
                                    onValueChange = { draftRows[ri] = it },
                                    valueRange = 28f..120f,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("${h.toInt()}dp", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(38.dp))
                            }
                        }
                        TextButton(
                            onClick = {
                                draftWidthFrac = 0.92f
                                for (i in draftCols.indices) draftCols[i] = 1f
                                for (i in draftRows.indices) draftRows[i] = 38f
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Resetar tamanhos padrão") }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        onUpdate(
                            table.copy(
                                widthFraction = draftWidthFrac.coerceIn(0.45f, 1.0f),
                                colWeights = draftCols.toList(),
                                rowHeights = draftRows.toList()
                            )
                        )
                        resizeDialogOpen = false
                    }) { Text("Aplicar") }
                },
                dismissButton = { TextButton(onClick = { resizeDialogOpen = false }) { Text("Cancelar") } }
            )
        }
    }
}

fun tableToMarkdown(rows: List<List<String>>): String {
    if (rows.isEmpty()) return ""
    val cols = rows.maxOf { it.size }.coerceAtLeast(1)
    val norm = rows.map { r -> if (r.size < cols) r + List(cols - r.size) { "" } else r.take(cols) }
    val sb = StringBuilder()
    sb.appendLine("| " + norm[0].joinToString(" | ") { it.replace("|", "/").ifBlank { " " } } + " |")
    sb.appendLine("| " + List(cols) { "---" }.joinToString(" | ") + " |")
    for (i in 1 until norm.size) {
        sb.appendLine("| " + norm[i].joinToString(" | ") { it.replace("|", "/").ifBlank { " " } } + " |")
    }
    return sb.toString().trim()
}

fun parseMarkdownTable(md: String): List<List<String>>? {
    val lines = md.lines().map { it.trim() }.filter { it.startsWith("|") && it.endsWith("|") }
    if (lines.size < 2) return null
    val dataLines = lines.filterNot { l -> l.replace("|", "").replace("-", "").replace(":", "").trim().isEmpty() }
    if (dataLines.isEmpty()) return null
    return dataLines.map { l ->
        l.removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
    }
}

@Composable
fun MindMapTableEditorDialog(
    initialRows: List<List<String>>,
    onSave: (List<List<String>>) -> Unit,
    onDismiss: () -> Unit,
) {
    var table by remember { mutableStateOf(NoteAttachment.TableItem(rows = initialRows)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar Tabela", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                EditableTableCard(
                    table = table,
                    editable = true,
                    onUpdate = { table = it },
                    onDelete = onDismiss
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(table.rows) }) { Text("Salvar tabela") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
