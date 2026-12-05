package com.daniellucas.dlnotes.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daniellucas.dlnotes.BuildConfig

private const val WHATS_NEW_PREFS = "dlnotes_whats_new_prefs"
private const val KEY_LAST_VERSION = "last_seen_version_code"

fun shouldShowWhatsNew(ctx: Context): Boolean {
    if (!hasSeenOnboardingPref(ctx)) return false
    val last = ctx.getSharedPreferences(WHATS_NEW_PREFS, Context.MODE_PRIVATE).getInt(KEY_LAST_VERSION, 0)
    return last < BuildConfig.VERSION_CODE
}

fun markWhatsNewSeen(ctx: Context) {
    ctx.getSharedPreferences(WHATS_NEW_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putInt(KEY_LAST_VERSION, BuildConfig.VERSION_CODE)
        .apply()
}

@Composable
fun WhatsNewDialog(onDismiss: () -> Unit) {
    val highlights = listOf(
        "Extrair texto dos grifos do PDF em 1 toque + Sumário automático em notas de texto e Quadro Branco Infinito",
        "Mesclar Notas / Unir PDFs na seleção múltipla + Lembrete de Revisão Espaçada (1, 3, 7, 15 e 30 dias)",
        "Mapa Mental: barra de Progresso de Estudo/Edital, colar texto com marcadores → Mapa Mental e navegação por setas",
        "Sincronização Google Drive com proteção contra conflito (salva cópia no Histórico) e otimizações de RAM/CPU"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Text("Novidades da v${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "O DL Notes foi atualizado com melhorias de estudo, produtividade e desempenho:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        highlights.forEach { item ->
                            Row(verticalAlignment = Alignment.Top) {
                                Text("• ", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text(item, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Entendi") }
        }
    )
}
