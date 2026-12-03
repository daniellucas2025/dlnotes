package com.daniellucas.dlnotes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
        title = { Text("Inserir tabela") },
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
                // Pré-visualização compacta estilo Samsung Notes
                val previewRows = rows.coerceAtMost(6)
                val previewCols = cols.coerceAtMost(6)
                Surface(
                    shape = RoundedCornerShape(8.dp),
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
                                                if (r == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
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

@Composable
fun EditableTableCard(
    table: NoteAttachment.TableItem,
    editable: Boolean,
    onUpdate: (NoteAttachment.TableItem) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = table.rows.ifEmpty { listOf(listOf("", "")) }
    val colCount = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    val normalized = rows.map { r -> if (r.size < colCount) r + List(colCount - r.size) { "" } else r.take(colCount) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (editable) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.TableChart, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Tabela ${normalized.size}×$colCount", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    TextButton(
                        onClick = { onUpdate(table.copy(rows = normalized + listOf(List(colCount) { "" }))) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(26.dp)
                    ) { Text("+ Linha", style = MaterialTheme.typography.labelSmall) }
                    if (normalized.size > 1) {
                        TextButton(
                            onClick = { onUpdate(table.copy(rows = normalized.dropLast(1))) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp)
                        ) { Text("- Linha", style = MaterialTheme.typography.labelSmall) }
                    }
                    if (colCount < 8) {
                        TextButton(
                            onClick = { onUpdate(table.copy(rows = normalized.map { it + "" })) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp)
                        ) { Text("+ Coluna", style = MaterialTheme.typography.labelSmall) }
                    }
                    if (colCount > 1) {
                        TextButton(
                            onClick = { onUpdate(table.copy(rows = normalized.map { it.dropLast(1) })) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp)
                        ) { Text("- Coluna", style = MaterialTheme.typography.labelSmall) }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Delete, "Excluir tabela", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                val cellWidth = if (colCount <= 3) 118.dp else 96.dp
                normalized.forEachIndexed { rIdx, row ->
                    Row(Modifier.intrinsicSizeWidthSafe()) {
                        row.forEachIndexed { cIdx, cellText ->
                            val isHeader = rIdx == 0
                            Box(
                                Modifier
                                    .width(cellWidth)
                                    .heightIn(min = 36.dp)
                                    .background(
                                        if (isHeader) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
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
                                            fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Text(
                                        cellText,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.intrinsicSizeWidthSafe(): Modifier = this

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
        title = { Text("Tabela do Tópico") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                EditableTableCard(
                    table = table,
                    editable = true,
                    onUpdate = { table = it },
                    onDelete = onDismiss
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(table.rows) }) { Text("Salvar no tópico") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
