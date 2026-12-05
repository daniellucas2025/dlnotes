package com.daniellucas.dlnotes.ui

import android.content.Context
import android.graphics.RectF
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer
import java.util.concurrent.atomic.AtomicBoolean

data class PdfSearchMatch(
    val pageIndex: Int,
    val rects: List<RectF>,
    val snippet: String,
)

data class PdfOutlineEntry(
    val title: String,
    val pageIndex: Int,
    val level: Int,
)

private val pdfBoxReady = AtomicBoolean(false)

private fun ensurePdfBoxInit(ctx: Context) {
    if (pdfBoxReady.compareAndSet(false, true)) {
        runCatching { PDFBoxResourceLoader.init(ctx.applicationContext) }
    }
}

internal fun normalizeForSearch(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        .lowercase()

private data class CachedPdfPageText(
    val chars: List<Pair<Char, RectF?>>,
    val rawText: String,
    val normText: String,
    val normToRawIdx: IntArray,
)

private val pdfPageTextCache = android.util.LruCache<String, CachedPdfPageText>(160)

private fun rotateNormalizedRect(r: RectF, rotationDeg: Int): RectF = when (((rotationDeg % 360) + 360) % 360) {
    90 -> RectF(1f - r.bottom, r.left, 1f - r.top, r.right)
    180 -> RectF(1f - r.right, 1f - r.bottom, 1f - r.left, 1f - r.top)
    270 -> RectF(r.top, 1f - r.right, r.bottom, 1f - r.left)
    else -> r
}

/**
 * Pesquisa [query] dentro de todas as páginas de [pdfItems] na ordem exata em que são exibidas
 * no editor, retornando ocorrências com retângulos normalizados [0..1] para destaque visual.
 */
suspend fun searchPdfOccurrences(
    ctx: Context,
    pdfItems: List<NoteAttachment.PdfItem>,
    query: String,
): List<PdfSearchMatch> = withContext(Dispatchers.IO) {
    val qNorm = normalizeForSearch(query.trim())
    if (qNorm.isEmpty() || pdfItems.isEmpty()) return@withContext emptyList()
    ensurePdfBoxInit(ctx)

    val results = mutableListOf<PdfSearchMatch>()
    var globalPageIdx = 0

    for (pdf in pdfItems) {
        val file = File(pdf.path)
        if (!file.exists()) continue
        val fileStamp = "${file.absolutePath}#${file.lastModified()}"
        runCatching {
            val cachedSpecs = pdf.pages.takeIf { it.isNotEmpty() }
            val allCached = cachedSpecs != null && cachedSpecs.all { spec ->
                pdfPageTextCache.get("$fileStamp#${spec.srcPage}") != null
            }
            if (allCached) {
                for (spec in cachedSpecs!!) {
                    val entry = pdfPageTextCache.get("$fileStamp#${spec.srcPage}")
                    if (entry != null) {
                        var searchFrom = 0
                        while (searchFrom < entry.normText.length) {
                            val hit = entry.normText.indexOf(qNorm, searchFrom)
                            if (hit < 0) break
                            val rawStart = entry.normToRawIdx[hit]
                            val rawEnd = entry.normToRawIdx[(hit + qNorm.length - 1).coerceAtMost(entry.normToRawIdx.lastIndex)]
                            val lineRects = mutableListOf<RectF>()
                            var curRect: RectF? = null
                            for (ri in rawStart..rawEnd) {
                                val r = entry.chars.getOrNull(ri)?.second ?: continue
                                if (curRect == null) curRect = RectF(r)
                                else if (kotlin.math.abs(r.centerY() - curRect.centerY()) < 0.025f) curRect.union(r)
                                else {
                                    lineRects += rotateNormalizedRect(curRect, spec.rotation)
                                    curRect = RectF(r)
                                }
                            }
                            if (curRect != null) lineRects += rotateNormalizedRect(curRect, spec.rotation)
                            val snipStart = (rawStart - 18).coerceAtLeast(0)
                            val snipEnd = (rawEnd + 24).coerceAtMost(entry.rawText.length)
                            val snippet = entry.rawText.substring(snipStart, snipEnd).trim()
                            results += PdfSearchMatch(globalPageIdx, lineRects, snippet)
                            searchFrom = hit + qNorm.length
                        }
                    }
                    globalPageIdx++
                }
            } else {
                PDDocument.load(file).use { doc ->
                    val specs = if (pdf.pages.isNotEmpty()) pdf.pages
                    else (0 until doc.numberOfPages).map { PdfPageSpec(it, 0) }

                    for (spec in specs) {
                        val srcPageIdx = spec.srcPage
                        if (srcPageIdx in 0 until doc.numberOfPages) {
                            val cacheKey = "$fileStamp#$srcPageIdx"
                            val entry = pdfPageTextCache.get(cacheKey) ?: run {
                                val pdPage = doc.getPage(srcPageIdx)
                                val crop = pdPage.cropBox ?: pdPage.mediaBox
                                val pageW = crop.width.coerceAtLeast(1f)
                                val pageH = crop.height.coerceAtLeast(1f)

                                val chars = mutableListOf<Pair<Char, RectF?>>()
                                val stripper = object : PDFTextStripper() {
                                    init {
                                        sortByPosition = true
                                    }
                                    override fun writeWordSeparator() {
                                        chars += ' ' to null
                                    }
                                    override fun writeLineSeparator() {
                                        chars += ' ' to null
                                    }
                                    override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                                        if (textPositions != null && textPositions.isNotEmpty()) {
                                            for (tp in textPositions) {
                                                val uni = tp.unicode ?: continue
                                                val left = (tp.xDirAdj / pageW).coerceIn(0f, 1f)
                                                val top = ((tp.yDirAdj - tp.heightDir) / pageH).coerceIn(0f, 1f)
                                                val right = ((tp.xDirAdj + tp.widthDirAdj) / pageW).coerceIn(0f, 1f)
                                                val bottom = ((tp.yDirAdj + tp.heightDir * 0.2f) / pageH).coerceIn(0f, 1f)
                                                val rect = RectF(left, top, right, bottom)
                                                for (ch in uni) {
                                                    chars += ch to rect
                                                }
                                            }
                                        } else if (!text.isNullOrEmpty()) {
                                            for (ch in text) chars += ch to null
                                        }
                                    }
                                }
                                stripper.startPage = srcPageIdx + 1
                                stripper.endPage = srcPageIdx + 1
                                stripper.getText(doc)

                                val rawText = buildString(chars.size) { chars.forEach { append(it.first) } }
                                val normBuilder = StringBuilder(rawText.length)
                                val normIdxList = ArrayList<Int>(rawText.length)
                                for (i in rawText.indices) {
                                    val normChar = normalizeForSearch(rawText[i].toString())
                                    for (nc in normChar) {
                                        normBuilder.append(nc)
                                        normIdxList.add(i)
                                    }
                                }
                                CachedPdfPageText(
                                    chars = chars,
                                    rawText = rawText,
                                    normText = normBuilder.toString(),
                                    normToRawIdx = normIdxList.toIntArray(),
                                ).also { pdfPageTextCache.put(cacheKey, it) }
                            }

                            var searchFrom = 0
                            while (searchFrom < entry.normText.length) {
                                val hit = entry.normText.indexOf(qNorm, searchFrom)
                                if (hit < 0) break
                                val rawStart = entry.normToRawIdx[hit]
                                val rawEnd = entry.normToRawIdx[(hit + qNorm.length - 1).coerceAtMost(entry.normToRawIdx.lastIndex)]
                                val lineRects = mutableListOf<RectF>()
                                var curRect: RectF? = null
                                for (ri in rawStart..rawEnd) {
                                    val r = entry.chars.getOrNull(ri)?.second ?: continue
                                    if (curRect == null) {
                                        curRect = RectF(r)
                                    } else if (kotlin.math.abs(r.centerY() - curRect.centerY()) < 0.025f) {
                                        curRect.union(r)
                                    } else {
                                        lineRects += rotateNormalizedRect(curRect, spec.rotation)
                                        curRect = RectF(r)
                                    }
                                }
                                if (curRect != null) lineRects += rotateNormalizedRect(curRect, spec.rotation)
                                val snipStart = (rawStart - 18).coerceAtLeast(0)
                                val snipEnd = (rawEnd + 24).coerceAtMost(entry.rawText.length)
                                val snippet = entry.rawText.substring(snipStart, snipEnd).trim()
                                results += PdfSearchMatch(globalPageIdx, lineRects, snippet)
                                searchFrom = hit + qNorm.length
                            }
                        }
                        globalPageIdx++
                    }
                }
            }
        }
    }
    results
}

/**
 * Extrai o sumário/índice original (Outline / Bookmarks) dos PDFs anexados,
 * mapeando cada capítulo para o índice global de página no editor.
 */
suspend fun extractPdfOutline(
    ctx: Context,
    pdfItems: List<NoteAttachment.PdfItem>,
): List<PdfOutlineEntry> = withContext(Dispatchers.IO) {
    if (pdfItems.isEmpty()) return@withContext emptyList()
    ensurePdfBoxInit(ctx)
    val out = mutableListOf<PdfOutlineEntry>()
    var baseGlobalIdx = 0

    for (pdf in pdfItems) {
        val file = File(pdf.path)
        if (!file.exists()) continue
        runCatching {
            PDDocument.load(file).use { doc ->
                val specs = if (pdf.pages.isNotEmpty()) pdf.pages
                else (0 until doc.numberOfPages).map { PdfPageSpec(it, 0) }
                val srcToGlobal = HashMap<Int, Int>()
                specs.forEachIndexed { localIdx, spec ->
                    if (spec.srcPage >= 0 && !srcToGlobal.containsKey(spec.srcPage)) {
                        srcToGlobal[spec.srcPage] = baseGlobalIdx + localIdx
                    }
                }
                val outline = doc.documentCatalog?.documentOutline
                fun walk(item: PDOutlineItem?, level: Int) {
                    var cur = item
                    while (cur != null) {
                        val title = cur.title?.trim().orEmpty()
                        if (title.isNotEmpty()) {
                            val targetPage = runCatching { cur.findDestinationPage(doc) }.getOrNull()
                            val srcIdx = if (targetPage != null) doc.pages.indexOf(targetPage) else -1
                            val gIdx = srcToGlobal[srcIdx]
                            if (gIdx != null) {
                                out += PdfOutlineEntry(title = title, pageIndex = gIdx, level = level.coerceAtMost(3))
                            }
                        }
                        walk(cur.firstChild, level + 1)
                        cur = cur.nextSibling
                    }
                }
                walk(outline?.firstChild, 0)
                baseGlobalIdx += specs.size
            }
        }
    }
    out
}

data class NoteHeadingItem(val level: Int, val text: String)

fun extractOutlineHeadingsFromHtml(html: String, plain: String = ""): List<NoteHeadingItem> {
    val result = mutableListOf<NoteHeadingItem>()
    val hRegex = Regex("<h([1-3])[^>]*>(.*?)</h\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    hRegex.findAll(html).forEach { m ->
        val lvl = m.groupValues[1].toIntOrNull() ?: 1
        val clean = m.groupValues[2].replace(Regex("<[^>]+>"), " ").replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isNotBlank()) result += NoteHeadingItem(lvl, clean)
    }
    if (result.isEmpty() && plain.isNotBlank()) {
        plain.lines().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("### ") -> result += NoteHeadingItem(3, t.removePrefix("### ").trim())
                t.startsWith("## ") -> result += NoteHeadingItem(2, t.removePrefix("## ").trim())
                t.startsWith("# ") -> result += NoteHeadingItem(1, t.removePrefix("# ").trim())
            }
        }
    }
    return result
}

/**
 * Extrai o texto do PDF posicionado sob os traços de marca-texto (PenType.HIGHLIGHTER),
 * agrupado por página para gerar um resumo pronto de revisão em 1 toque.
 */
suspend fun extractHighlightedPdfText(
    ctx: Context,
    pdfItems: List<NoteAttachment.PdfItem>,
    strokes: List<InkStroke>,
    avgPageHeightPx: Float = 1528f,
    pageWidthPx: Float = 1080f,
): String = withContext(Dispatchers.IO) {
    val hlStrokes = strokes.filter { it.pen == PenType.HIGHLIGHTER && it.points.isNotEmpty() }
    if (hlStrokes.isEmpty() || pdfItems.isEmpty()) return@withContext ""
    ensurePdfBoxInit(ctx)

    val byPage = hlStrokes.groupBy { s ->
        ((s.points.first().y / avgPageHeightPx).toInt()).coerceAtLeast(0)
    }.toSortedMap()

    val sb = StringBuilder()
    var globalPage = 0
    for (pdf in pdfItems) {
        val file = File(pdf.path)
        if (!file.exists()) continue
        runCatching {
            PDDocument.load(file).use { doc ->
                val specs = if (pdf.pages.isNotEmpty()) pdf.pages
                else (0 until doc.numberOfPages).map { PdfPageSpec(it, 0) }
                for (spec in specs) {
                    val pageHighlights = byPage[globalPage]
                    if (!pageHighlights.isNullOrEmpty() && spec.srcPage in 0 until doc.numberOfPages) {
                        val pdPage = doc.getPage(spec.srcPage)
                        val crop = pdPage.cropBox ?: pdPage.mediaBox
                        val pW = crop.width.coerceAtLeast(1f)
                        val pH = crop.height.coerceAtLeast(1f)
                        val chars = mutableListOf<Pair<Char, RectF?>>()
                        val stripper = object : PDFTextStripper() {
                            init { sortByPosition = true }
                            override fun writeWordSeparator() { chars += ' ' to null }
                            override fun writeLineSeparator() { chars += '\n' to null }
                            override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                                if (!textPositions.isNullOrEmpty()) {
                                    for (tp in textPositions) {
                                        val uni = tp.unicode ?: continue
                                        val r = RectF(
                                            (tp.xDirAdj / pW).coerceIn(0f, 1f),
                                            ((tp.yDirAdj - tp.heightDir) / pH).coerceIn(0f, 1f),
                                            ((tp.xDirAdj + tp.widthDirAdj) / pW).coerceIn(0f, 1f),
                                            ((tp.yDirAdj + tp.heightDir * 0.25f) / pH).coerceIn(0f, 1f),
                                        )
                                        for (ch in uni) chars += ch to r
                                    }
                                }
                            }
                        }
                        stripper.startPage = spec.srcPage + 1
                        stripper.endPage = spec.srcPage + 1
                        stripper.getText(doc)

                        val snippets = mutableListOf<String>()
                        for (st in pageHighlights) {
                            var mnX = Float.MAX_VALUE; var mxX = -Float.MAX_VALUE
                            var mnY = Float.MAX_VALUE; var mxY = -Float.MAX_VALUE
                            for (pt in st.points) {
                                val lx = (pt.x / pageWidthPx).coerceIn(0f, 1f)
                                val ly = ((pt.y - globalPage * avgPageHeightPx) / avgPageHeightPx).coerceIn(0f, 1f)
                                if (lx < mnX) mnX = lx; if (lx > mxX) mxX = lx
                                if (ly < mnY) mnY = ly; if (ly > mxY) mxY = ly
                            }
                            val padY = (st.width / avgPageHeightPx).coerceAtLeast(0.015f)
                            val box = RectF((mnX - 0.01f).coerceAtLeast(0f), (mnY - padY).coerceAtLeast(0f), (mxX + 0.01f).coerceAtMost(1f), (mxY + padY).coerceAtMost(1f))
                            val hitText = buildString {
                                var prevHit = false
                                for ((ch, r) in chars) {
                                    if (r != null) {
                                        val rr = rotateNormalizedRect(r, spec.rotation)
                                        val inside = RectF.intersects(box, rr)
                                        if (inside) {
                                            append(ch)
                                            prevHit = true
                                        } else if (prevHit) {
                                            append(' ')
                                            prevHit = false
                                        }
                                    } else if (prevHit) {
                                        append(' ')
                                    }
                                }
                            }.replace(Regex("\\s+"), " ").trim()
                            if (hitText.length >= 2 && hitText !in snippets) {
                                snippets += hitText
                            }
                        }
                        if (snippets.isNotEmpty()) {
                            sb.appendLine("## Página ${globalPage + 1}")
                            snippets.forEach { sb.appendLine("• $it") }
                            sb.appendLine()
                        }
                    }
                    globalPage++
                }
            }
        }
    }
    sb.toString().trim()
}
