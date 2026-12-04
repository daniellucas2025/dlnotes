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
