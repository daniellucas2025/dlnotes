package com.daniellucas.dlnotes.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.daniellucas.dlnotes.data.MindMapMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daniellucas.dlnotes.browser.BrowserActivity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.daniellucas.dlnotes.data.PageStyle
import com.daniellucas.dlnotes.data.Note
import com.daniellucas.dlnotes.data.PaperTemplate
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichText
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditorDefaults
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date


@Composable
fun PaperBackground(t: PaperTemplate, modifier: Modifier, customSpec: String = "", pageIndex: Int = 0, previewMode: Boolean = false, darkPaperOverride: Boolean? = null) {
    if (customSpec.startsWith("custom_img:") || customSpec.startsWith("custom_pdf:") || customSpec.startsWith("asset_pdf:")) {
        val ctx = LocalContext.current
        val isAssetPdf = customSpec.startsWith("asset_pdf:")
        val isPdf = customSpec.startsWith("custom_pdf:") || isAssetPdf
        var bmp by remember(customSpec, pageIndex, previewMode) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(customSpec, pageIndex, previewMode) {
            bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val path = if (isAssetPdf) {
                        com.daniellucas.dlnotes.data.BuiltInPdfPlanners.resolveFile(ctx, customSpec).absolutePath
                    } else {
                        customSpec.substringAfter(":")
                    }
                    if (isPdf) {
                        val total = getPdfPageCount(path).coerceAtLeast(1)
                        val targetIdx = pageIndex.coerceAtLeast(0) % total
                        val renderW = if (previewMode) 280 else 1080
                        cachedPdfPageBitmap(path, targetIdx, renderW, 0)
                    } else android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap()
                }.getOrNull()
            }
        }
        val img = bmp
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = "Modelo personalizado",
                modifier = modifier,
                contentScale = if (isAssetPdf) ContentScale.FillBounds else ContentScale.FillWidth,
                alpha = if (isAssetPdf) 1f else 0.92f
            )
            return
        }
    }
    if (t == PaperTemplate.BLANK) return
    if (t == PaperTemplate.INFINITE_CANVAS) {
        Canvas(modifier) {
            val step = 28.dp.toPx()
            val dotColor = Color(0xFF94A3B8).copy(alpha = 0.35f)
            var y = step
            while (y < size.height) {
                var x = step
                while (x < size.width) {
                    drawCircle(dotColor, radius = 1.5f, center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        return
    }
    val onBg = MaterialTheme.colorScheme.onBackground
    val isDarkBg = darkPaperOverride ?: ((onBg.red + onBg.green + onBg.blue) / 3f > 0.5f)
    val line = if (isDarkBg) Color.White.copy(alpha = 0.16f) else Color(0xFF475569).copy(alpha = 0.24f)
    val accent = MaterialTheme.colorScheme.primary.copy(alpha = if (isDarkBg) 0.42f else 0.35f)
    Canvas(modifier) {
        val step = 28.dp.toPx()
        val w = size.width
        val h = size.height
        val isFullPage = w > 180.dp.toPx()
        val textColor = if (isDarkBg) Color.White.copy(alpha = 0.65f) else Color(0xFF1E293B).copy(alpha = 0.72f)
        fun drawLabel(txt: String, x: Float, y: Float, sizeDp: Float = 9.5f, bold: Boolean = true, alignCenter: Boolean = false) {
            if (!isFullPage) return
            drawContext.canvas.nativeCanvas.apply {
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = textColor.toArgb()
                    textSize = sizeDp.dp.toPx()
                    isFakeBoldText = bold
                    textAlign = if (alignCenter) android.graphics.Paint.Align.CENTER else android.graphics.Paint.Align.LEFT
                }
                drawText(txt, x, y, p)
            }
        }
        when (t) {
            PaperTemplate.LINED -> {
                val marginX = (w * 0.11f).coerceIn(8.dp.toPx(), 34.dp.toPx())
                drawLine(accent.copy(alpha = 0.35f), Offset(marginX, 0f), Offset(marginX, h), 1.2.dp.toPx())
                val lineStep = if (isFullPage) step else h / 9f
                var y = lineStep * 2f
                while (y < h) { drawLine(line, Offset(0f, y), Offset(w, y), 1.dp.toPx()); y += lineStep }
            }
            PaperTemplate.GRID -> {
                val gStep = if (isFullPage) step else w / 6f
                var y = 0f; while (y < h) { drawLine(line, Offset(0f, y), Offset(w, y), 1f); y += gStep }
                var x = 0f; while (x < w) { drawLine(line, Offset(x, 0f), Offset(x, h), 1f); x += gStep }
            }
            PaperTemplate.DOTTED -> {
                val dStep = if (isFullPage) step else w / 6f
                val r = if (isFullPage) 1.6.dp.toPx() else 1.1.dp.toPx()
                var y = dStep; while (y < h) { var x = dStep; while (x < w) { drawCircle(line, r, Offset(x, y)); x += dStep }; y += dStep }
            }
            PaperTemplate.CHECKLIST -> {
                val padX = w * 0.06f
                val boxSz = (w * 0.045f).coerceIn(5.dp.toPx(), 13.dp.toPx())
                val rStep = if (isFullPage) step * 1.25f else h / 8f
                var y = rStep * 1.8f
                drawLabel("LISTA DE TAREFAS & CHECKLIST", padX, rStep * 1.1f, 10f)
                while (y < h - rStep * 0.5f) {
                    drawRect(accent, Offset(padX, y - boxSz * 0.85f), androidx.compose.ui.geometry.Size(boxSz, boxSz), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
                    drawLine(line, Offset(padX + boxSz + padX * 0.6f, y), Offset(w - padX, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.TWO_COLUMN_LIST -> {
                val padX = w * 0.04f
                val midX = w * 0.5f
                val boxSz = (w * 0.04f).coerceIn(4.dp.toPx(), 11.dp.toPx())
                val topY = h * 0.12f
                val hdrH = (h * 0.045f).coerceIn(8.dp.toPx(), 22.dp.toPx())
                drawRect(accent.copy(alpha = 0.20f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(w - padX * 2, hdrH))
                drawLabel("PRIORIDADES / URGENTE", padX + 6.dp.toPx(), topY - hdrH * 0.28f)
                drawLabel("IMPORTANTES / ROTINA", midX + 6.dp.toPx(), topY - hdrH * 0.28f)
                drawLine(accent, Offset(midX, topY - hdrH), Offset(midX, h - padX), 1.3.dp.toPx())
                val rStep = if (isFullPage) step * 1.25f else (h - topY) / 7f
                var y = topY + rStep * 0.8f
                while (y < h - padX) {
                    drawRect(accent, Offset(padX, y - boxSz * 0.85f), androidx.compose.ui.geometry.Size(boxSz, boxSz), style = androidx.compose.ui.graphics.drawscope.Stroke(1.3.dp.toPx()))
                    drawLine(line, Offset(padX + boxSz + 4.dp.toPx(), y), Offset(midX - padX, y), 1.dp.toPx())
                    drawRect(accent, Offset(midX + padX, y - boxSz * 0.85f), androidx.compose.ui.geometry.Size(boxSz, boxSz), style = androidx.compose.ui.graphics.drawscope.Stroke(1.3.dp.toPx()))
                    drawLine(line, Offset(midX + padX + boxSz + 4.dp.toPx(), y), Offset(w - padX, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.DAILY_PLANNER -> {
                val padX = w * 0.04f
                val topBoxY = h * 0.04f
                val topBoxH = h * 0.13f
                // Cabeçalho de Prioridades do Dia
                drawRect(accent.copy(alpha = 0.16f), Offset(padX, topBoxY), androidx.compose.ui.geometry.Size(w - padX * 2, topBoxH))
                drawRect(accent, Offset(padX, topBoxY), androidx.compose.ui.geometry.Size(w - padX * 2, topBoxH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
                drawLabel("PRIORIDADES & FOCO DO DIA", padX + 8.dp.toPx(), topBoxY + 15.dp.toPx())
                // Divisão Horários (Esquerda 38%) vs Tarefas do Dia (Direita 62%)
                val splitX = w * 0.38f
                val bodyTop = topBoxY + topBoxH + h * 0.03f
                drawLabel("HORÁRIO (06h - 22h)", padX + 4.dp.toPx(), bodyTop + 10.dp.toPx())
                drawLabel("BLOCOS DE TAREFAS & NOTAS", splitX + 8.dp.toPx(), bodyTop + 10.dp.toPx())
                drawLine(accent, Offset(splitX, bodyTop), Offset(splitX, h - padX), 1.4.dp.toPx())
                val rStep = if (isFullPage) step * 1.15f else (h - bodyTop) / 7f
                var y = bodyTop + rStep
                var hour = 7
                while (y < h - padX) {
                    drawLine(line, Offset(padX, y), Offset(splitX - 4.dp.toPx(), y), 1.dp.toPx())
                    if (isFullPage && hour <= 22) {
                        drawLabel(String.format("%02d:00", hour), padX + 4.dp.toPx(), y - 5.dp.toPx(), 8.5f, bold = false)
                        hour++
                    }
                    val cR = (w * 0.015f).coerceIn(2.dp.toPx(), 4.dp.toPx())
                    drawCircle(accent.copy(alpha = 0.6f), cR, Offset(splitX + padX * 0.8f, y - cR), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                    drawLine(line, Offset(splitX + padX * 1.5f, y), Offset(w - padX, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.WEEKLY_PLANNER -> {
                val padX = w * 0.04f
                val topY = h * 0.06f
                val cols = 2
                val rows = 4
                val gap = w * 0.025f
                val cellW = (w - padX * 2 - gap) / cols
                val cellH = (h - topY - padX - gap * (rows - 1)) / rows
                val hdrH = (cellH * 0.22f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                val days = listOf("SEGUNDA-FEIRA", "TERÇA-FEIRA", "QUARTA-FEIRA", "QUINTA-FEIRA", "SEXTA-FEIRA", "SÁBADO", "DOMINGO", "METAS DA SEMANA")
                var dIdx = 0
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val cx = padX + c * (cellW + gap)
                        val cy = topY + r * (cellH + gap)
                        drawRect(accent.copy(alpha = 0.22f), Offset(cx, cy), androidx.compose.ui.geometry.Size(cellW, hdrH))
                        drawRect(line, Offset(cx, cy), androidx.compose.ui.geometry.Size(cellW, cellH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                        drawLabel(days.getOrElse(dIdx++) { "" }, cx + 6.dp.toPx(), cy + hdrH * 0.72f, 8.5f)
                        val lStep = (cellH - hdrH) / 4f
                        for (l in 1..3) {
                            val ly = cy + hdrH + l * lStep
                            drawLine(line.copy(alpha = 0.16f), Offset(cx + 4.dp.toPx(), ly), Offset(cx + cellW - 4.dp.toPx(), ly), 0.8.dp.toPx())
                        }
                    }
                }
            }
            PaperTemplate.MONTHLY_PLANNER -> {
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.04f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                val cols = 7
                val rows = 5
                val gridW = w - padX * 2
                val gridH = h - topY - padX * 1.5f
                val cw = gridW / cols
                val ch = gridH / rows
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(gridW, hdrH))
                val weekDays = listOf("SEG", "TER", "QUA", "QUI", "SEX", "SÁB", "DOM")
                for (c in 0 until cols) {
                    drawLabel(weekDays[c], padX + c * cw + cw * 0.5f, topY - hdrH * 0.25f, 8.5f, alignCenter = true)
                }
                for (r in 0..rows) {
                    val ry = topY + r * ch
                    drawLine(line, Offset(padX, ry), Offset(padX + gridW, ry), 1.dp.toPx())
                }
                for (c in 0..cols) {
                    val cx = padX + c * cw
                    drawLine(line, Offset(cx, topY - hdrH), Offset(cx, topY + gridH), 1.dp.toPx())
                }
            }
            PaperTemplate.STUDY_PLANNER -> {
                // Cronograma de Estudos: Matéria (34%), Teoria (20%), Questões (20%), Revisões D1, D7, D30 (26%)
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.045f).coerceIn(7.dp.toPx(), 22.dp.toPx())
                val fullW = w - padX * 2
                drawRect(accent.copy(alpha = 0.24f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(fullW, hdrH))
                val c1 = padX + fullW * 0.34f
                val c2 = c1 + fullW * 0.20f
                val c3 = c2 + fullW * 0.20f
                drawLabel("MATÉRIA / ASSUNTO", padX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("TEORIA", c1 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("QUESTÕES", c2 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("REVISÃO D1/D7/D30", c3 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                val rStep = if (isFullPage) 28.dp.toPx() else (h - topY - padX) / 7f
                var y = topY
                val revW = (padX + fullW - c3) / 3f
                val cR = (revW * 0.22f).coerceIn(1.8.dp.toPx(), 4.5.dp.toPx())
                while (y + rStep <= h - padX) {
                    drawLine(line, Offset(padX, y + rStep), Offset(padX + fullW, y + rStep), 1.dp.toPx())
                    for (i in 0 until 3) {
                        val rx = c3 + i * revW + revW * 0.5f
                        drawCircle(accent.copy(alpha = 0.55f), cR, Offset(rx, y + rStep * 0.5f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.1.dp.toPx()))
                    }
                    y += rStep
                }
                drawLine(accent, Offset(c1, topY - hdrH), Offset(c1, y), 1.2.dp.toPx())
                drawLine(accent, Offset(c2, topY - hdrH), Offset(c2, y), 1.2.dp.toPx())
                drawLine(accent, Offset(c3, topY - hdrH), Offset(c3, y), 1.2.dp.toPx())
            }
            PaperTemplate.FINANCIAL_PLANNER -> {
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.045f).coerceIn(7.dp.toPx(), 22.dp.toPx())
                val midX = w * 0.5f
                val botY = h * 0.80f
                val fullW = w - padX * 2
                // Top header
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(fullW, hdrH))
                drawLabel("ENTRADAS & RECEITAS (+)", padX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("SAÍDAS & DESPESAS (-)", midX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                // Coluna Receitas (esquerda) vs Despesas (direita)
                drawLine(accent, Offset(midX, topY - hdrH), Offset(midX, botY), 1.4.dp.toPx())
                val rStep = if (isFullPage) 26.dp.toPx() else (botY - topY) / 6f
                var y = topY + rStep
                while (y < botY) {
                    drawLine(line, Offset(padX, y), Offset(padX + fullW, y), 1.dp.toPx())
                    y += rStep
                }
                // Rodapé de Balanço e Saldo Final
                val footH = h - botY - padX * 1.2f
                drawRect(accent.copy(alpha = 0.16f), Offset(padX, botY + 4.dp.toPx()), androidx.compose.ui.geometry.Size(fullW, footH))
                drawRect(accent, Offset(padX, botY + 4.dp.toPx()), androidx.compose.ui.geometry.Size(fullW, footH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
                drawLabel("BALANÇO MENSAL & SALDO LÍQUIDO (R$):", padX + 8.dp.toPx(), botY + 20.dp.toPx(), 9.5f)
            }
            PaperTemplate.KANBAN_BOARD -> {
                val padX = w * 0.04f
                val topY = h * 0.07f
                val cols = 3
                val gap = w * 0.02f
                val colW = (w - padX * 2 - gap * 2) / cols
                val colH = h - topY - padX * 1.5f
                val hdrH = (colH * 0.07f).coerceIn(8.dp.toPx(), 24.dp.toPx())
                val titles = listOf("A FAZER", "FAZENDO", "FEITO")
                for (c in 0 until cols) {
                    val cx = padX + c * (colW + gap)
                    drawRect(accent.copy(alpha = 0.08f), Offset(cx, topY), androidx.compose.ui.geometry.Size(colW, colH))
                    drawRect(accent.copy(alpha = 0.24f), Offset(cx, topY), androidx.compose.ui.geometry.Size(colW, hdrH))
                    drawRect(line, Offset(cx, topY), androidx.compose.ui.geometry.Size(colW, colH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                    drawLabel(titles[c], cx + colW * 0.5f, topY + hdrH * 0.7f, 8.5f, alignCenter = true)
                    val cardH = (colH - hdrH) / 5.5f
                    var cardY = topY + hdrH + cardH * 0.2f
                    val padC = colW * 0.08f
                    while (cardY + cardH < topY + colH) {
                        drawRect(line.copy(alpha = 0.45f), Offset(cx + padC, cardY), androidx.compose.ui.geometry.Size(colW - padC * 2, cardH * 0.8f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                        cardY += cardH
                    }
                }
            }
            PaperTemplate.EISENHOWER_MATRIX -> {
                val padX = w * 0.04f
                val topY = h * 0.07f
                val matW = w - padX * 2
                val matH = h - topY - padX * 1.5f
                val midX = padX + matW * 0.5f
                val midY = topY + matH * 0.5f
                val hdrH = (matH * 0.06f).coerceIn(6.dp.toPx(), 22.dp.toPx())
                // Cabeçalhos dos 4 quadrantes
                drawRect(accent.copy(alpha = 0.24f), Offset(padX, topY), androidx.compose.ui.geometry.Size(matW * 0.5f, hdrH))
                drawRect(accent.copy(alpha = 0.16f), Offset(midX, topY), androidx.compose.ui.geometry.Size(matW * 0.5f, hdrH))
                drawRect(accent.copy(alpha = 0.16f), Offset(padX, midY), androidx.compose.ui.geometry.Size(matW * 0.5f, hdrH))
                drawRect(accent.copy(alpha = 0.09f), Offset(midX, midY), androidx.compose.ui.geometry.Size(matW * 0.5f, hdrH))
                drawLabel("1. URGENTE & IMPORTANTE (FAÇA)", padX + 6.dp.toPx(), topY + hdrH * 0.72f, 8.2f)
                drawLabel("2. NÃO URGENTE & IMP. (AGENDE)", midX + 6.dp.toPx(), topY + hdrH * 0.72f, 8.2f)
                drawLabel("3. URGENTE & NÃO IMP. (DELEGUE)", padX + 6.dp.toPx(), midY + hdrH * 0.72f, 8.2f)
                drawLabel("4. NÃO URGENTE / NÃO IMP. (ELIMINE)", midX + 6.dp.toPx(), midY + hdrH * 0.72f, 8.2f)
                // Borda externa e cruz central
                drawRect(accent, Offset(padX, topY), androidx.compose.ui.geometry.Size(matW, matH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx()))
                drawLine(accent, Offset(midX, topY), Offset(midX, topY + matH), 1.6.dp.toPx())
                drawLine(accent, Offset(padX, midY), Offset(padX + matW, midY), 1.6.dp.toPx())
            }
            PaperTemplate.VOCABULARY_LIST -> {
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.045f).coerceIn(7.dp.toPx(), 22.dp.toPx())
                val listW = w - padX * 2
                val c1 = padX + listW * 0.28f
                val c2 = c1 + listW * 0.42f
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(listW, hdrH))
                drawLabel("TERMO / CONCEITO", padX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("DEFINIÇÃO / SIGNIFICADO", c1 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("APLICAÇÃO / EXEMPLO", c2 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLine(accent, Offset(c1, topY - hdrH), Offset(c1, h - padX), 1.2.dp.toPx())
                drawLine(accent, Offset(c2, topY - hdrH), Offset(c2, h - padX), 1.2.dp.toPx())
                val rStep = if (isFullPage) 28.dp.toPx() else (h - topY - padX) / 7f
                var y = topY + rStep
                while (y < h - padX) {
                    drawLine(line, Offset(padX, y), Offset(padX + listW, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.CORNELL -> {
                val headerY = h * 0.11f
                val footerY = h * 0.80f
                val cueX = w * 0.30f
                // Cabeçalho de Tópico / Matéria / Data
                drawRect(accent.copy(alpha = 0.14f), Offset(0f, 0f), androidx.compose.ui.geometry.Size(w, headerY))
                drawLine(accent, Offset(0f, headerY), Offset(w, headerY), 1.8.dp.toPx())
                drawLabel("MÉTODO CORNELL • TEMA / DISCIPLINA:", 14.dp.toPx(), headerY * 0.62f, 9.5f)
                // Coluna de palavras-chave à esquerda
                drawLine(accent, Offset(cueX, headerY), Offset(cueX, footerY), 1.6.dp.toPx())
                drawLabel("TÓPICOS / CUE", 10.dp.toPx(), headerY + 16.dp.toPx(), 8.5f)
                drawLabel("ANOTAÇÕES & DESENVOLVIMENTO", cueX + 10.dp.toPx(), headerY + 16.dp.toPx(), 8.5f)
                // Linha divisória de Resumo no rodapé
                drawLine(accent, Offset(0f, footerY), Offset(w, footerY), 1.8.dp.toPx())
                drawRect(accent.copy(alpha = 0.10f), Offset(0f, footerY), androidx.compose.ui.geometry.Size(w, h - footerY))
                drawLabel("SÍNTESE & RESUMO FINAL", 14.dp.toPx(), footerY + 16.dp.toPx(), 8.5f)
                val rStep = if (isFullPage) step * 0.95f else (footerY - headerY) / 6f
                var y = headerY + rStep * 1.2f
                while (y < footerY) {
                    drawLine(line, Offset(cueX + 6.dp.toPx(), y), Offset(w - 8.dp.toPx(), y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.LAW_NOTEBOOK -> {
                // Caderno de Legislação & Artigos: Cabeçalho Lei/Artigo + 3 colunas (Artigo | Doutrina | Banca)
                val padX = w * 0.04f
                val topY = h * 0.10f
                val hdrH = (h * 0.045f).coerceIn(7.dp.toPx(), 22.dp.toPx())
                val fullW = w - padX * 2
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, topY - hdrH), androidx.compose.ui.geometry.Size(fullW, hdrH))
                val c1 = padX + fullW * 0.34f
                val c2 = c1 + fullW * 0.38f
                drawLabel("DISPOSITIVO / ARTIGO", padX + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("DOUTRINA & INTERPRETAÇÃO", c1 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLabel("ALERTA DE BANCA", c2 + 6.dp.toPx(), topY - hdrH * 0.28f, 8.5f)
                drawLine(accent, Offset(c1, topY - hdrH), Offset(c1, h - padX), 1.4.dp.toPx())
                drawLine(accent, Offset(c2, topY - hdrH), Offset(c2, h - padX), 1.4.dp.toPx())
                val rStep = if (isFullPage) 28.dp.toPx() else (h - topY - padX) / 7f
                var y = topY + rStep
                while (y < h - padX) {
                    drawLine(line, Offset(padX, y), Offset(padX + fullW, y), 1.dp.toPx())
                    y += rStep
                }
            }
            PaperTemplate.ERROR_NOTEBOOK -> {
                // Caderno de Erros & Simulado: Cards de erro (Questão/Banca | Meu Erro vs Fundamentação)
                val padX = w * 0.04f
                val topY = h * 0.06f
                val boxW = w - padX * 2
                val gap = h * 0.025f
                val cardH = (h - topY - padX - gap * 2) / 3f
                val hdrH = (cardH * 0.22f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                for (i in 0 until 3) {
                    val cy = topY + i * (cardH + gap)
                    drawRect(accent.copy(alpha = 0.20f), Offset(padX, cy), androidx.compose.ui.geometry.Size(boxW, hdrH))
                    drawRect(line, Offset(padX, cy), androidx.compose.ui.geometry.Size(boxW, cardH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.3.dp.toPx()))
                    val midX = padX + boxW * 0.48f
                    drawLabel("QUESTÃO #${i + 1} • DIAGNÓSTICO DO ERRO", padX + 6.dp.toPx(), cy + hdrH * 0.72f, 8.2f)
                    drawLabel("FUNDAMENTAÇÃO CORRETA / GABARITO", midX + 6.dp.toPx(), cy + hdrH * 0.72f, 8.2f)
                    drawLine(accent.copy(alpha = 0.65f), Offset(midX, cy + hdrH), Offset(midX, cy + cardH), 1.2.dp.toPx())
                    val lStep = (cardH - hdrH) / 4f
                    for (l in 1..3) {
                        val ly = cy + hdrH + l * lStep
                        drawLine(line.copy(alpha = 0.16f), Offset(padX + 4.dp.toPx(), ly), Offset(padX + boxW - 4.dp.toPx(), ly), 0.8.dp.toPx())
                    }
                }
            }
            PaperTemplate.CASE_LAW -> {
                // Fichamento de Súmulas & Informativos
                val padX = w * 0.04f
                val boxY = h * 0.05f
                val boxH = h * 0.18f
                val fullW = w - padX * 2
                val hdrH = (boxH * 0.28f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                drawRect(accent.copy(alpha = 0.16f), Offset(padX, boxY), androidx.compose.ui.geometry.Size(fullW, boxH))
                drawRect(accent, Offset(padX, boxY), androidx.compose.ui.geometry.Size(fullW, boxH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                drawLine(accent.copy(alpha = 0.5f), Offset(padX, boxY + hdrH), Offset(padX + fullW, boxY + hdrH), 1.dp.toPx())
                drawLabel("SÚMULA / INFORMATIVO STF-STJ • TESE FIXADA", padX + 8.dp.toPx(), boxY + hdrH * 0.72f, 8.8f)
                val bodyTop = boxY + boxH + h * 0.03f
                val footerY = h * 0.78f
                drawLabel("FUNDAMENTOS & ANÁLISE DO PRECEDENTE", padX + 4.dp.toPx(), bodyTop, 8.5f)
                val rStep = if (isFullPage) step * 0.95f else (footerY - bodyTop) / 5f
                var y = bodyTop + rStep
                while (y < footerY) {
                    drawLine(line, Offset(padX, y), Offset(padX + fullW, y), 1.dp.toPx())
                    y += rStep
                }
                val footH = h - footerY - padX * 1.2f
                drawRect(accent.copy(alpha = 0.12f), Offset(padX, footerY), androidx.compose.ui.geometry.Size(fullW, footH))
                drawRect(line, Offset(padX, footerY), androidx.compose.ui.geometry.Size(fullW, footH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                drawLabel("JULGADOS CORRELATOS / DISTINÇÃO (DISTINGUISHING)", padX + 8.dp.toPx(), footerY + 16.dp.toPx(), 8.5f)
            }
            PaperTemplate.SYLLABUS_CYCLE -> {
                // Ciclo de Estudos & Metas de Edital
                val padX = w * 0.04f
                val fullW = w - padX * 2
                val topY = h * 0.05f
                val cycleH = h * 0.14f
                val bGap = w * 0.02f
                val bW = (fullW - bGap * 3) / 4f
                for (b in 0 until 4) {
                    val bx = padX + b * (bW + bGap)
                    drawRect(accent.copy(alpha = 0.15f), Offset(bx, topY), androidx.compose.ui.geometry.Size(bW, cycleH))
                    drawRect(accent, Offset(bx, topY), androidx.compose.ui.geometry.Size(bW, cycleH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                    drawLabel("CICLO ${b + 1}", bx + bW * 0.5f, topY + 15.dp.toPx(), 8.2f, alignCenter = true)
                }
                val tblY = topY + cycleH + h * 0.03f
                val hdrH = (h * 0.045f).coerceIn(6.dp.toPx(), 20.dp.toPx())
                drawRect(accent.copy(alpha = 0.22f), Offset(padX, tblY), androidx.compose.ui.geometry.Size(fullW, hdrH))
                val c1 = padX + fullW * 0.52f
                val c2 = c1 + fullW * 0.24f
                drawLabel("TÓPICO DO EDITAL VERTICALIZADO", padX + 6.dp.toPx(), tblY + hdrH * 0.72f, 8.5f)
                drawLabel("CUMPRIDO", c1 + 6.dp.toPx(), tblY + hdrH * 0.72f, 8.5f)
                drawLabel("% ACERTO", c2 + 6.dp.toPx(), tblY + hdrH * 0.72f, 8.5f)
                val rStep = if (isFullPage) 24.dp.toPx() else (h - tblY - hdrH - padX) / 6f
                var y = tblY + hdrH
                val boxSz = (rStep * 0.45f).coerceIn(3.dp.toPx(), 11.dp.toPx())
                while (y + rStep <= h - padX) {
                    drawLine(line, Offset(padX, y + rStep), Offset(padX + fullW, y + rStep), 1.dp.toPx())
                    drawRect(accent, Offset(c1 + (c2 - c1 - boxSz) * 0.5f, y + (rStep - boxSz) * 0.5f), androidx.compose.ui.geometry.Size(boxSz, boxSz), style = androidx.compose.ui.graphics.drawscope.Stroke(1.1.dp.toPx()))
                    y += rStep
                }
                drawLine(line, Offset(c1, tblY), Offset(c1, y), 1.dp.toPx())
                drawLine(line, Offset(c2, tblY), Offset(c2, y), 1.dp.toPx())
            }
            PaperTemplate.ESSAY_SHEET -> {
                // Caderno de Redação & Peças Práticas
                val padX = w * 0.04f
                val leftM = w * 0.14f
                val rightM = w - padX
                val topY = h * 0.06f
                val botY = h * 0.80f
                drawLabel("FOLHA DE REDAÇÃO OFICIAL & PEÇA PRÁTICA (1 A 30 LINHAS)", padX + 4.dp.toPx(), topY - 6.dp.toPx(), 8.8f)
                drawRect(line, Offset(padX, topY), androidx.compose.ui.geometry.Size(rightM - padX, botY - topY), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
                drawLine(accent, Offset(leftM, topY), Offset(leftM, botY), 1.4.dp.toPx())
                val rStep = if (isFullPage) step * 0.9f else (botY - topY) / 9f
                var y = topY + rStep
                var lineNum = 1
                while (y < botY) {
                    drawLine(line, Offset(padX, y), Offset(rightM, y), 1.dp.toPx())
                    if (isFullPage && lineNum <= 30) {
                        drawLabel(String.format("%02d", lineNum++), padX + (leftM - padX) * 0.5f, y - 4.dp.toPx(), 8f, bold = false, alignCenter = true)
                    } else {
                        drawCircle(accent.copy(alpha = 0.45f), 1.6.dp.toPx(), Offset(padX + (leftM - padX) * 0.5f, y - rStep * 0.45f))
                    }
                    y += rStep
                }
                val footH = h - botY - padX * 1.5f
                drawRect(accent.copy(alpha = 0.14f), Offset(padX, botY + 6.dp.toPx()), androidx.compose.ui.geometry.Size(rightM - padX, footH))
                drawRect(accent, Offset(padX, botY + 6.dp.toPx()), androidx.compose.ui.geometry.Size(rightM - padX, footH), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                drawLabel("ESPELHO DE CORREÇÃO • COMPETÊNCIAS & NOTA FINAL:", padX + 8.dp.toPx(), botY + 22.dp.toPx(), 8.8f)
            }
            else -> {}
        }
    }
}

private sealed class UnifiedTemplateChoice(
    val spec: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val pageCount: Int,
    val isLandscape: Boolean,
    val proceduralTemplate: PaperTemplate? = null,
) {
    class PdfPlannerChoice(p: com.daniellucas.dlnotes.data.BuiltInPdfPlanner) : UnifiedTemplateChoice(
        spec = p.paperSpec,
        title = p.title,
        subtitle = p.subtitle,
        category = p.category,
        pageCount = p.pageCount,
        isLandscape = p.isLandscape,
        proceduralTemplate = null
    )

    class ProceduralChoice(tpl: PaperTemplate) : UnifiedTemplateChoice(
        spec = tpl.name,
        title = tpl.label,
        subtitle = tpl.category,
        category = "Básicos",
        pageCount = 1,
        isLandscape = false,
        proceduralTemplate = tpl
    )
}

@Composable
fun TemplatesPickerDialog(
    selected: PaperTemplate,
    currentSpec: String = "",
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cat by remember { mutableStateOf("Todos") }
    var searchQuery by remember { mutableStateOf("") }
    var tempSpec by remember(selected, currentSpec) {
        mutableStateOf(
            if (currentSpec.startsWith("custom_") || currentSpec.startsWith("asset_pdf:")) currentSpec
            else selected.name
        )
    }
    val imgTemplateLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    copyImageUriToAttachments(ctx, uri)
                }
                onPick("custom_img:$path")
            }
        }
    }
    val pdfTemplateLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val (path, _) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    copyUriToAttachments(ctx, uri, "pdf")
                }
                onPick("custom_pdf:$path")
            }
        }
    }
    val categories = com.daniellucas.dlnotes.data.BuiltInPdfPlanners.categories
    val allChoices = remember {
        val pdfChoices = com.daniellucas.dlnotes.data.BuiltInPdfPlanners.all.map { UnifiedTemplateChoice.PdfPlannerChoice(it) }
        val basicChoices = PaperTemplate.entries.map { UnifiedTemplateChoice.ProceduralChoice(it) }
        pdfChoices + basicChoices
    }
    val filtered = remember(cat, searchQuery) {
        val q = searchQuery.trim()
        allChoices.filter { item ->
            val matchCat = cat == "Todos" || item.category == cat
            val matchSearch = q.isEmpty() ||
                item.title.contains(q, ignoreCase = true) ||
                item.subtitle.contains(q, ignoreCase = true) ||
                item.category.contains(q, ignoreCase = true)
            matchCat && matchSearch
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Planners & Modelos de Página", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${filtered.size} modelos", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Botões para importar modelo personalizado por Imagem (PNG/JPG/JPEG) ou PDF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { imgTemplateLauncher.launch(arrayOf("image/*")) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Image, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Importar Imagem", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { pdfTemplateLauncher.launch(arrayOf("application/pdf")) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Importar PDF", style = MaterialTheme.typography.labelMedium)
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar planner, matéria ou cor (ex: Dark, Matcha, Creme)...", style = MaterialTheme.typography.bodySmall) },
                    leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(18.dp)) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, "Limpar", Modifier.size(16.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { c ->
                        val isSel = cat == c
                        FilterChip(
                            selected = isSel,
                            onClick = { cat = c },
                            label = { Text(c, style = MaterialTheme.typography.labelMedium) },
                            shape = CircleShape
                        )
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth().height(380.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(filtered, key = { _, it -> it.spec }) { idx, item ->
                        val isSel = tempSpec == item.spec
                        val isLockedTest = com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx) && (
                            (item.proceduralTemplate != null && item.proceduralTemplate !in setOf(PaperTemplate.BLANK, PaperTemplate.INFINITE_CANVAS, PaperTemplate.LINED, PaperTemplate.DAILY_PLANNER, PaperTemplate.WEEKLY_PLANNER)) ||
                            (item.proceduralTemplate == null && idx >= 4)
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (isLockedTest) {
                                        android.widget.Toast.makeText(ctx, "Disponível na versão completa", android.widget.Toast.LENGTH_SHORT).show()
                                    } else {
                                        tempSpec = item.spec
                                    }
                                }
                                .padding(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.74f),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    shadowElevation = 2.dp,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .border(
                                            if (isSel) 2.5.dp else 1.dp,
                                            if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            RoundedCornerShape(10.dp)
                                        )
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        if (item.proceduralTemplate != null) {
                                            PaperBackground(item.proceduralTemplate, Modifier.fillMaxSize())
                                        } else {
                                            PaperBackground(
                                                PaperTemplate.BLANK,
                                                modifier = if (item.isLandscape) Modifier.fillMaxWidth().aspectRatio(1.414f) else Modifier.fillMaxSize(),
                                                customSpec = item.spec,
                                                pageIndex = 0,
                                                previewMode = true
                                            )
                                        }
                                    }
                                }
                                if (item.pageCount > 1) {
                                    Surface(
                                        shape = RoundedCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 0.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Text(
                                            text = "${item.pageCount} pág.",
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                } else if (isLockedTest) {
                                    Surface(
                                        shape = RoundedCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 0.dp),
                                        color = Color(0xFFFF8F00),
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Icon(
                                            Icons.Default.Lock,
                                            contentDescription = "Bloqueado na versão de teste",
                                            tint = Color.White,
                                            modifier = Modifier.padding(3.dp).size(11.dp)
                                        )
                                    }
                                } else if (item.isLandscape) {
                                    Surface(
                                        shape = RoundedCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 0.dp),
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Text(
                                            text = "Paisagem",
                                            fontSize = 7.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondary,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                item.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                onClick = { onPick(tempSpec) },
                shape = CircleShape
            ) { Text("Aplicar") }
        }
    )
}
