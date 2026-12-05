package com.daniellucas.dlnotes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Rótulo curto para miniaturas de páginas virtuais inseridas em um PDF.
 */
fun virtualPaperShortLabel(srcPage: Int): String = when (srcPage) {
    -2 -> "Pautada"
    -3 -> "Quadriculada"
    -4 -> "Pontilhada"
    -5 -> "Cornell"
    else -> "Lisa"
}

/**
 * Diálogo de seleção de cor de fundo da folha (14 presets + RGB livre #HEX + inversão de tinta).
 */
@Composable
fun PageBackgroundColorDialog(
    currentColorCode: Int,
    hasStrokes: Boolean,
    onSelectColor: (code: Int, swatch: Color) -> Unit,
    onInvertInkNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val defaultSurface = MaterialTheme.colorScheme.surface
    val presets = listOf(
        Triple(0, "Padrão", defaultSurface),
        Triple(1, "Branco", Color(0xFFFFFFFF)),
        Triple(2, "Creme", Color(0xFFFDF6E3)),
        Triple(0xFFF5ECD7.toInt(), "Sépia", Color(0xFFF5ECD7)),
        Triple(0xFFFEF9C3.toInt(), "Amarelo", Color(0xFFFEF9C3)),
        Triple(0xFFECFDF5.toInt(), "Menta", Color(0xFFECFDF5)),
        Triple(0xFFEFF6FF.toInt(), "Azul gelo", Color(0xFFEFF6FF)),
        Triple(0xFFF5F3FF.toInt(), "Lavanda", Color(0xFFF5F3FF)),
        Triple(0xFFFDF2F8.toInt(), "Rosa", Color(0xFFFDF2F8)),
        Triple(0xFFFFF7ED.toInt(), "Pêssego", Color(0xFFFFF7ED)),
        Triple(3, "Cinza", Color(0xFFF1F5F9)),
        Triple(0xFF2B303B.toInt(), "Ardósia", Color(0xFF2B303B)),
        Triple(0xFF0F172A.toInt(), "Noturno", Color(0xFF0F172A)),
        Triple(4, "Escuro", Color(0xFF1A1D24)),
    )
    val initialCol = resolveNotePageBg(currentColorCode, defaultSurface)
    var customR by remember { mutableFloatStateOf(initialCol.red * 255f) }
    var customG by remember { mutableFloatStateOf(initialCol.green * 255f) }
    var customB by remember { mutableFloatStateOf(initialCol.blue * 255f) }
    val customColor = Color(
        customR.toInt().coerceIn(0, 255),
        customG.toInt().coerceIn(0, 255),
        customB.toInt().coerceIn(0, 255)
    )
    val hexString = String.format(
        "#%02X%02X%02X",
        customR.toInt().coerceIn(0, 255),
        customG.toInt().coerceIn(0, 255),
        customB.toInt().coerceIn(0, 255)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cor de fundo da folha", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Cores prontas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                presets.chunked(4).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { (code, label, swatch) ->
                            val isSel = currentColorCode == code
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSelectColor(code, swatch)
                                        onDismiss()
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(
                                            width = if (isSel) 2.5.dp else 1.dp,
                                            color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSel) {
                                        val darkSwatch = (swatch.red * 0.299f + swatch.green * 0.587f + swatch.blue * 0.114f) < 0.5f
                                        Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = if (darkSwatch) Color.White else Color.Black)
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                        repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                HorizontalDivider()
                Text("Cor personalizada (RGB)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(customColor)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Prévia: $hexString", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("Ajuste abaixo para criar qualquer tom de papel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Vermelho (R): ${customR.toInt()}", style = MaterialTheme.typography.labelSmall)
                    Slider(value = customR, onValueChange = { customR = it }, valueRange = 0f..255f)
                    Text("Verde (G): ${customG.toInt()}", style = MaterialTheme.typography.labelSmall)
                    Slider(value = customG, onValueChange = { customG = it }, valueRange = 0f..255f)
                    Text("Azul (B): ${customB.toInt()}", style = MaterialTheme.typography.labelSmall)
                    Slider(value = customB, onValueChange = { customB = it }, valueRange = 0f..255f)
                }
                Button(
                    onClick = {
                        val argb = android.graphics.Color.rgb(
                            customR.toInt().coerceIn(0, 255),
                            customG.toInt().coerceIn(0, 255),
                            customB.toInt().coerceIn(0, 255)
                        )
                        onSelectColor(argb, customColor)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Aplicar cor personalizada ($hexString)") }
                if (hasStrokes) {
                    OutlinedButton(
                        onClick = onInvertInkNow,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Inverter tinta da nota (Preto ↔ Branco)") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )
}

@Composable
fun InkInvertConfirmDialog(
    toWhite: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (toWhite) "Converter traços para branco?" else "Converter traços brancos para preto?") },
        text = {
            Text(
                if (toWhite) "Você escolheu um papel escuro. Deseja converter automaticamente os traços escuros desta nota para branco para melhorar a leitura?"
                else "Você voltou para um papel claro. Deseja converter automaticamente os traços brancos desta nota para preto?"
            )
        },
        confirmButton = { Button(onClick = onConfirm) { Text("Converter") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Manter") } }
    )
}

/**
 * Diálogo para inserir 1..5 folhas virtuais (Pautada, Lisa, Quadriculada, Pontilhada ou Cornell)
 * antes ou depois de uma página específica do PDF.
 */
@Composable
fun InsertPdfVirtualPageDialog(
    anchorPageIndex: Int,
    onInsert: (templateCode: Int, insertAfter: Boolean, count: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTplCode by remember { mutableIntStateOf(-2) }
    var insertAfter by remember { mutableStateOf(true) }
    var pageCountToInsert by remember { mutableIntStateOf(1) }
    val tplOptions = listOf(
        Triple(-2, "Pautada (8mm)", "Linhas universitárias com margem"),
        Triple(-1, "Lisa (Em branco)", "Folha branca limpa para esquemas"),
        Triple(-3, "Quadriculada (5mm)", "Grade técnica para cálculos e gráficos"),
        Triple(-4, "Pontilhada (5mm)", "Bullet journal discreto"),
        Triple(-5, "Método Cornell", "Tópicos à esquerda, resumo embaixo"),
    )
    val pageNum = anchorPageIndex.coerceAtLeast(0) + 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Inserir folha no meio do PDF", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Onde inserir (Pág. referência: $pageNum)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !insertAfter,
                        onClick = { insertAfter = false },
                        label = { Text("Antes da pág. $pageNum") }
                    )
                    FilterChip(
                        selected = insertAfter,
                        onClick = { insertAfter = true },
                        label = { Text("Depois da pág. $pageNum") }
                    )
                }
                Text("Tipo de folha", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                tplOptions.forEach { (code, name, desc) ->
                    val sel = selectedTplCode == code
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        tonalElevation = if (sel) 4.dp else 1.dp,
                        border = if (sel) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedTplCode = code }
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (sel) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                Text("Quantidade de folhas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 5).forEach { q ->
                        FilterChip(
                            selected = pageCountToInsert == q,
                            onClick = { pageCountToInsert = q },
                            label = { Text("$q") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onInsert(selectedTplCode, insertAfter, pageCountToInsert)
                onDismiss()
            }) { Text("Inserir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
