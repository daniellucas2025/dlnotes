package com.daniellucas.dlnotes.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daniellucas.dlnotes.data.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

fun formatRelativeDate(ts: Long): String {
    val cal = java.util.Calendar.getInstance()
    val todayYear = cal.get(java.util.Calendar.YEAR)
    val todayDay = cal.get(java.util.Calendar.DAY_OF_YEAR)
    cal.timeInMillis = ts
    val y = cal.get(java.util.Calendar.YEAR)
    val d = cal.get(java.util.Calendar.DAY_OF_YEAR)
    val timeStr = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))
    return when {
        y == todayYear && d == todayDay -> "Hoje, $timeStr"
        y == todayYear && d == todayDay - 1 -> "Ontem, $timeStr"
        System.currentTimeMillis() - ts in 0L..(7L * 24L * 3600L * 1000L) -> {
            val days = ((System.currentTimeMillis() - ts) / (24L * 3600L * 1000L)).coerceAtLeast(1)
            "Há $days dias"
        }
        else -> DateFormat.getDateInstance(DateFormat.SHORT).format(Date(ts))
    }
}

@Composable
fun NoteCard(n: Note, modifier: Modifier = Modifier, simple: Boolean = false) {
    val attachments = remember(n.attachments) { deserializeAttachments(n.attachments) }
    val firstPdf = remember(attachments) { attachments.filterIsInstance<NoteAttachment.PdfItem>().firstOrNull() }
    val firstImg = remember(attachments) { attachments.filterIsInstance<NoteAttachment.ImageItem>().firstOrNull() }

    if (n.cover == -1 && n.coverImage.isNotBlank() && !simple) {
        val tpl = remember(n.coverImage) { parseCoverTemplate(n.coverImage) }
        val custom = remember(n.coverImage) { parseCustomCover(n.coverImage) }
        var imgBmp by remember(n.coverImage) { mutableStateOf<ImageBitmap?>(null) }
        if (tpl == null && custom == null) {
            LaunchedEffect(n.coverImage) {
                imgBmp = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(n.coverImage)?.asImageBitmap() }.getOrNull() }
            }
        }
        Card(modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(145.dp)) {
                    when {
                        tpl != null -> {
                            val pal = CoverTriPalettes.getOrElse(tpl.paletteIdx) { CoverTriPalettes[0] }
                            val st = CoverStickers.getOrElse(tpl.stickerIdx) { "" }
                            CoverDesignCanvas(pal, tpl.tabIdx, tpl.layoutIdx, st, Modifier.fillMaxSize())
                        }
                        custom != null -> {
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(custom.first, custom.second))))
                            Box(Modifier.fillMaxHeight().width(12.dp).background(custom.third))
                        }
                        imgBmp != null -> {
                            Image(imgBmp!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                    if (firstPdf != null || n.docType == "MINDMAP") {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xCC1E293B),
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        ) {
                            Text(
                                if (n.docType == "MINDMAP") "Mapa" else "PDF",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.title.ifBlank { "Sem título" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (n.pinned) Icon(Icons.Default.PushPin, "Fixada", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(formatRelativeDate(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }

    val cover = NoteCovers.getOrNull(n.cover)?.takeIf { n.cover > 0 }
    if (cover != null && !simple) {
        Card(modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(145.dp)
                    .background(Brush.verticalGradient(listOf(cover.top, cover.bottom)))) {
                    Box(Modifier.fillMaxHeight().width(12.dp).background(cover.spine))
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.title.ifBlank { "Sem título" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (n.pinned) Icon(Icons.Default.PushPin, "Fixada", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(formatRelativeDate(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }

    val isPlannerPdf = n.paper.startsWith("asset_pdf:") || n.paper.startsWith("custom_pdf:")
    if (!n.isLocked && n.cover == 0 && !simple && (firstPdf != null || firstImg != null || isPlannerPdf)) {
        val ctx = LocalContext.current
        val firstSpec = firstPdf?.pages?.firstOrNull()
        val pageIdx = firstSpec?.takeIf { it.srcPage >= 0 }?.srcPage ?: 0
        val rot = firstSpec?.rotation ?: 0
        var thumb by remember(firstPdf?.path, pageIdx, rot, firstImg?.path, n.paper) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(firstPdf?.path, pageIdx, rot, firstImg?.path, n.paper) {
            thumb = withContext(Dispatchers.IO) {
                when {
                    firstPdf != null -> cachedPdfPageBitmap(firstPdf.path, pageIdx, 420, rot)
                    isPlannerPdf -> runCatching {
                        val p = if (n.paper.startsWith("asset_pdf:")) {
                            com.daniellucas.dlnotes.data.BuiltInPdfPlanners.resolveFile(ctx, n.paper).absolutePath
                        } else n.paper.substringAfter(":")
                        cachedPdfPageBitmap(p, 0, 420, 0)
                    }.getOrNull()
                    firstImg != null -> runCatching {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(firstImg.path, opts)
                        var s = 1
                        while (opts.outWidth / s > 420) s *= 2
                        BitmapFactory.decodeFile(firstImg.path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
                    }.getOrNull()
                    else -> null
                }
            }
        }
        if (thumb != null) {
            Card(modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(145.dp).background(Color.White)) {
                        Image(thumb!!, "Capa Página 1", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        if (firstPdf != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xCC1E293B),
                                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                            ) {
                                Text("PDF", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(n.title.ifBlank { "Sem título" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (n.pinned) Icon(Icons.Default.PushPin, "Fixada", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Text(formatRelativeDate(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            return
        }
    }

    val bg = when {
        n.color == 0 -> Color.Unspecified
        (n.color ushr 24) != 0 || n.color in 1..4 -> resolveNotePageBg(n.color, Color.Unspecified)
        else -> NoteColors.getOrElse(n.color) { Color.Unspecified }
    }
    val hasColoredBg = bg != Color.Unspecified
    val isDarkCard = hasColoredBg && (bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f) < 0.45f
    val primaryTextCol = if (isDarkCard) Color(0xFFF8FAFC) else Color(0xFF111827)
    val secondaryTextCol = when {
        isDarkCard -> Color(0xFFCBD5E1)
        hasColoredBg -> Color(0xFF374151)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val preview = if (n.docType == "FLASHCARD") n.plain else n.plain.ifBlank { htmlToPlain(n.content) }
    Card(modifier.fillMaxWidth(), colors = if (hasColoredBg) CardDefaults.cardColors(containerColor = bg, contentColor = primaryTextCol) else CardDefaults.cardColors()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.titleMedium, maxLines = if (simple) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                else Spacer(Modifier.weight(1f))
                if (n.docType == "MINDMAP") Icon(Icons.Default.AccountTree, "Mapa mental", Modifier.size(14.dp), tint = if (hasColoredBg) Color(0xFF1D4ED8) else MaterialTheme.colorScheme.primary)
                if (n.docType == "FLASHCARD") Icon(Icons.Default.Style, "Flashcards", Modifier.size(15.dp), tint = if (isDarkCard) Color.White else MaterialTheme.colorScheme.primary)
                if (n.attachments.contains("\"pdf\"")) Icon(Icons.Default.PictureAsPdf, "PDF", Modifier.size(14.dp))
                if (n.attachments.contains("\"image\"")) Icon(Icons.Default.Image, "Imagem", Modifier.size(14.dp))
                if (n.attachments.contains("\"audio\"")) Icon(Icons.Default.Mic, "Áudio", Modifier.size(14.dp))
                if (n.strokes.isNotBlank()) Icon(Icons.Default.Brush, "Desenho", Modifier.size(14.dp))
                if (n.isLocked) Icon(Icons.Default.Lock, "Bloqueada", Modifier.size(14.dp).padding(start = 2.dp))
                if (n.pinned) Icon(Icons.Default.PushPin, "Fixada", Modifier.size(15.dp).padding(start = 2.dp))
            }
            if (!simple) {
                if (n.isLocked) {
                    Text("🔒 Nota protegida", style = MaterialTheme.typography.bodyMedium, color = secondaryTextCol)
                } else if (n.docType == "FLASHCARD") {
                    val dueCount = remember(n.content, n.updatedAt) { FlashcardDeckStorage.countDueToday(n.content) }
                    val errCount = remember(n.content, n.updatedAt) { FlashcardDeckStorage.countErrorsFast(n.content) }
                    if (dueCount > 0 || errCount > 0) {
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (dueCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isDarkCard) Color.White.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        "$dueCount p/ hoje",
                                        color = if (isDarkCard) Color.White else MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            if (errCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isDarkCard) Color(0xFFFCA5A5).copy(alpha = 0.25f) else Color(0xFFDC2626).copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        "$errCount erros",
                                        color = if (isDarkCard) Color(0xFFFECACA) else Color(0xFFDC2626),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (preview.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(preview, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                } else if (preview.isNotBlank()) {
                    Text(preview, style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
                }
                val noteTags = n.tags.split(' ', ',').map { it.trim() }.filter { it.startsWith("#") && it.length > 1 }
                if (!n.isLocked && noteTags.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    val tagColors = listOf(
                        Color(0xFF0284C7), Color(0xFF7C3AED), Color(0xFF059669),
                        Color(0xFFD97706), Color(0xFFDB2777), Color(0xFFDC2626)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        noteTags.take(3).forEach { tg ->
                            val c = tagColors[(tg.hashCode() and 0x7fffffff) % tagColors.size]
                            Surface(shape = RoundedCornerShape(6.dp), color = c.copy(alpha = 0.16f)) {
                                Text(
                                    tg,
                                    color = c,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(formatRelativeDate(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = secondaryTextCol)
        }
    }
}
