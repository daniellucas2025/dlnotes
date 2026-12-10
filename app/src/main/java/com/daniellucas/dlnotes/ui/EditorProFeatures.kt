package com.daniellucas.dlnotes.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Aba de documento aberto no editor para troca rápida estilo navegador (C5 / S12). */
data class OpenDocTab(
    val id: String,
    val title: String,
    val isPdf: Boolean,
)

object OpenDocumentTabsStore {
    private const val MAX_TABS = 6
    val tabs = mutableStateListOf<OpenDocTab>()

    fun registerOpen(id: String, title: String, isPdf: Boolean) {
        if (id.isBlank()) return
        val cleanTitle = title.ifBlank { if (isPdf) "PDF sem título" else "Nota sem título" }
        val idx = tabs.indexOfFirst { it.id == id }
        if (idx >= 0) {
            if (tabs[idx].title != cleanTitle || tabs[idx].isPdf != isPdf) {
                tabs[idx] = OpenDocTab(id, cleanTitle, isPdf)
            }
        } else {
            if (tabs.size >= MAX_TABS) tabs.removeAt(0)
            tabs.add(OpenDocTab(id, cleanTitle, isPdf))
        }
    }

    fun closeTab(id: String): String? {
        val idx = tabs.indexOfFirst { it.id == id }
        if (idx < 0) return tabs.lastOrNull()?.id
        tabs.removeAt(idx)
        return tabs.getOrNull((idx - 1).coerceAtLeast(0))?.id
    }
}

@Composable
fun OpenDocumentTabStrip(
    activeNoteId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onAddTabClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openTabs = OpenDocumentTabsStore.tabs
    if (openTabs.size < 2) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            openTabs.forEach { tab ->
                val selected = tab.id == activeNoteId
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (selected) 1.dp else 0.6.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { if (!selected) onSelectTab(tab.id) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(start = 8.dp, end = 4.dp)
                    ) {
                        Icon(
                            if (tab.isPdf) Icons.Default.PictureAsPdf else Icons.Default.Description,
                            null,
                            Modifier.size(13.dp),
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            tab.title,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 128.dp)
                        )
                        Box(
                            Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .clickable { onCloseTab(tab.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Close,
                                "Fechar aba",
                                Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            HoverTip("Abrir outro documento em aba") {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .clickable { onAddTabClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, "Nova aba", Modifier.size(15.dp))
                }
            }
        }
    }
}

/** Definição das 3 camadas de tinta por página (C4 — ideal para ocultar/mostrar respostas de questões). */
data class InkLayerMeta(val id: Int, val name: String, val subtitle: String)

val DefaultInkLayers = listOf(
    InkLayerMeta(0, "Principal", "Grifos e anotações fixas"),
    InkLayerMeta(1, "Respostas / Revisão", "Oculte para refazer questões"),
    InkLayerMeta(2, "Extra", "Rascunhos e camada livre"),
)

@Composable
fun InkLayersDialog(
    activeLayerId: Int,
    hiddenLayers: Set<Int>,
    strokeCountsByLayer: Map<Int, Int>,
    onSelectActiveLayer: (Int) -> Unit,
    onToggleLayerVisibility: (Int) -> Unit,
    onClearLayer: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Camadas de Anotação", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Separe seus grifos fixos das resoluções de exercícios para ocultar ou exibir com 1 toque.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DefaultInkLayers.forEach { layer ->
                    val isActive = layer.id == activeLayerId
                    val isHidden = layer.id in hiddenLayers
                    val count = strokeCountsByLayer[layer.id] ?: 0
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            if (isActive) 1.5.dp else 0.8.dp,
                            if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectActiveLayer(layer.id) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = isActive,
                                onClick = { onSelectActiveLayer(layer.id) },
                                modifier = Modifier.size(22.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${layer.name} ($count)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    layer.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onToggleLayerVisibility(layer.id) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    if (isHidden) "Mostrar camada" else "Ocultar camada",
                                    Modifier.size(18.dp),
                                    tint = if (isHidden) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            if (count > 0) {
                                IconButton(
                                    onClick = { onClearLayer(layer.id) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        "Limpar camada",
                                        Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Concluir") } }
    )
}

/** Captura a cor RGB exata de um pixel da janela atual via PixelCopy (Conta-gotas S6). */
fun capturePixelColorFromWindow(
    activity: Activity?,
    screenX: Int,
    screenY: Int,
    onCaptured: (Int?) -> Unit,
) {
    val win = activity?.window
    if (win == null) {
        onCaptured(null)
        return
    }
    val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    val safeX = screenX.coerceAtLeast(0)
    val safeY = screenY.coerceAtLeast(0)
    val rect = AndroidRect(safeX, safeY, safeX + 1, safeY + 1)
    runCatching {
        PixelCopy.request(
            win,
            rect,
            bmp,
            { result ->
                val color = if (result == PixelCopy.SUCCESS) bmp.getPixel(0, 0) else null
                bmp.recycle()
                onCaptured(color)
            },
            Handler(Looper.getMainLooper())
        )
    }.onFailure {
        bmp.recycle()
        onCaptured(null)
    }
}
