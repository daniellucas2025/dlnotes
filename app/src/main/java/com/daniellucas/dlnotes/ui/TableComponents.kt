package com.daniellucas.dlnotes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
    val fillWidthCols = colCount <= 5
    var menuOpen by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 1.dp,
                    shadowElevation = 1.dp,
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
                            val rowBg = when {
                                isHeader -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
                                rIdx % 2 == 1 -> MaterialTheme.colorScheme.surface
                                else -> MaterialTheme.colorScheme.surfaceContainerLowest
                            }
                            Row(
                                modifier = if (fillWidthCols) Modifier.fillMaxWidth().height(IntrinsicSize.Min) else Modifier.height(IntrinsicSize.Min)
                            ) {
                                row.forEachIndexed { cIdx, cellText ->
                                    val cellMod = if (fillWidthCols) {
                                        Modifier.weight(1f).fillMaxHeight()
                                    } else {
                                        Modifier.width(108.dp).fillMaxHeight()
                                    }
                                    Box(
                                        modifier = cellMod
                                            .heightIn(min = 38.dp)
                                            .background(rowBg)
                                            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                                            .padding(
                                                start = 10.dp,
                                                end = if (editable && isHeader && cIdx == row.lastIndex) 30.dp else 10.dp,
                                                top = 8.dp,
                                                bottom = 8.dp
                                            ),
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
                                                    color = if (isHeader) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                                ),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        } else {
                                            Text(
                                                cellText,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isHeader) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Faixa sutil na borda inferior para adicionar linha em 1 toque (sem texto poluído)
                if (editable && normalized.size < 20) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 3.dp, start = 12.dp, end = 12.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f))
                            .clickable {
                                onUpdate(table.copy(rows = normalized + listOf(List(colCount) { "" })))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Adicionar linha",
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Faixa sutil na borda direita para adicionar coluna em 1 toque
            if (editable && colCount < 8) {
                Box(
                    modifier = Modifier
                        .padding(start = 3.dp, top = 8.dp)
                        .width(18.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f))
                        .clickable {
                            onUpdate(table.copy(rows = normalized.map { it + "" }))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "Adicionar coluna",
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Botão discreto de opções da tabela no canto superior direito
        if (editable) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = if (colCount < 8) 26.dp else 5.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable { menuOpen = true }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.MoreHoriz,
                            contentDescription = "Opções da tabela",
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    DropdownMenuItem(
                        text = { Text("Adicionar linha") },
                        leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) },
                        onClick = {
                            menuOpen = false
                            onUpdate(table.copy(rows = normalized + listOf(List(colCount) { "" })))
                        }
                    )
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
                    if (colCount < 8) {
                        DropdownMenuItem(
                            text = { Text("Adicionar coluna") },
                            leadingIcon = { Icon(Icons.Default.ViewColumn, null, Modifier.size(18.dp)) },
                            onClick = {
                                menuOpen = false
                                onUpdate(table.copy(rows = normalized.map { it + "" }))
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
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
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
