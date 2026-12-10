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

data class PdfNormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val height: Float get() = (bottom - top).coerceAtLeast(0.004f)
}

data class PdfTextWord(
    val index: Int,
    val text: String,
    val rect: PdfNormRect,
)

data class PdfTextSelection(
    val globalPageIdx: Int,
    val words: List<PdfTextWord>,
    val startIdx: Int,
    val endIdx: Int,
) {
    val safeStart: Int get() = minOf(startIdx, endIdx).coerceIn(0, (words.size - 1).coerceAtLeast(0))
    val safeEnd: Int get() = maxOf(startIdx, endIdx).coerceIn(0, (words.size - 1).coerceAtLeast(0))
    val selectedWords: List<PdfTextWord>
        get() = if (words.isEmpty()) emptyList() else words.subList(safeStart, safeEnd + 1)
    val selectedText: String
        get() = selectedWords.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ").trim()
    val lineRects: List<PdfNormRect>
        get() = mergeWordRectsIntoLines(selectedWords.map { it.rect })
}

enum class PdfWebSearchProvider(val label: String, val badge: String) {
    GEMINI("Peça ao Gemini", "IA"),
    CHATGPT("Perguntar ao ChatGPT", "IA"),
    PERPLEXITY("Perguntar ao Perplexity", "IA"),
    TRANSLATE("Traduzir", "PT"),
    GOOGLE("Pesquisa do Google", "Web"),
    BING("Pesquisa do Bing", "Web"),
    DICTIONARY("Dicionário", "Web"),
}

fun buildPdfWebSearchUrl(provider: PdfWebSearchProvider, rawText: String): String {
    val clean = rawText.trim().take(4000)
    val enc = java.net.URLEncoder.encode(clean, "UTF-8")
    val aiPrompt = java.net.URLEncoder.encode("Explique de forma clara:\n\n$clean", "UTF-8")
    val dictQuery = java.net.URLEncoder.encode("significado de $clean", "UTF-8")
    return when (provider) {
        PdfWebSearchProvider.GEMINI -> "https://gemini.google.com/app?q=$aiPrompt"
        PdfWebSearchProvider.CHATGPT -> "https://chatgpt.com/?q=$aiPrompt"
        PdfWebSearchProvider.PERPLEXITY -> "https://www.perplexity.ai/search?q=$aiPrompt"
        PdfWebSearchProvider.TRANSLATE -> "https://translate.google.com/?sl=auto&tl=pt&text=$enc"
        PdfWebSearchProvider.GOOGLE -> "https://www.google.com/search?q=$enc"
        PdfWebSearchProvider.BING -> "https://www.bing.com/search?q=$enc"
        PdfWebSearchProvider.DICTIONARY -> "https://www.google.com/search?q=$dictQuery"
    }
}

fun openPdfSelectionInWebSearch(ctx: Context, provider: PdfWebSearchProvider, selectedText: String) {
    val clean = selectedText.trim()
    if (clean.isEmpty()) return
    if (provider == PdfWebSearchProvider.GEMINI) {
        runCatching {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Prompt IA", "Explique de forma clara:\n\n$clean"))
            android.widget.Toast.makeText(ctx, "Abrindo Gemini (seleção copiada caso precise colar)", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val url = buildPdfWebSearchUrl(provider, clean)
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }.onFailure {
        android.widget.Toast.makeText(ctx, "Não foi possível abrir o navegador.", android.widget.Toast.LENGTH_SHORT).show()
    }
}

fun mergeWordRectsIntoLines(rects: List<PdfNormRect>): List<PdfNormRect> {
    if (rects.isEmpty()) return emptyList()
    val out = mutableListOf<PdfNormRect>()
    var cur = rects[0]
    for (i in 1 until rects.size) {
        val r = rects[i]
        val lineTol = maxOf(cur.height, r.height) * 0.65f + 0.008f
        if (kotlin.math.abs(r.centerY - cur.centerY) <= lineTol) {
            cur = PdfNormRect(
                left = minOf(cur.left, r.left),
                top = minOf(cur.top, r.top),
                right = maxOf(cur.right, r.right),
                bottom = maxOf(cur.bottom, r.bottom),
            )
        } else {
            out += cur
            cur = r
        }
    }
    out += cur
    return out
}

fun findNearestPdfWordIndex(words: List<PdfTextWord>, xNorm: Float, yNorm: Float): Int {
    if (words.isEmpty()) return -1
    // 1) Acerto direto dentro do retângulo (com leve margem de toque)
    val direct = words.indexOfFirst { w ->
        xNorm >= w.rect.left - 0.012f && xNorm <= w.rect.right + 0.012f &&
            yNorm >= w.rect.top - 0.012f && yNorm <= w.rect.bottom + 0.012f
    }
    if (direct >= 0) return direct
    // 2) Palavra mais próxima ponderando distância vertical (prioriza mesma linha)
    var bestIdx = -1
    var bestScore = Float.MAX_VALUE
    for (i in words.indices) {
        val r = words[i].rect
        val dx = when {
            xNorm < r.left -> r.left - xNorm
            xNorm > r.right -> xNorm - r.right
            else -> 0f
        }
        val dy = when {
            yNorm < r.top -> r.top - yNorm
            yNorm > r.bottom -> yNorm - r.bottom
            else -> 0f
        }
        val score = dx + dy * 2.8f
        if (score < bestScore) {
            bestScore = score
            bestIdx = i
        }
    }
    return if (bestScore <= 0.16f) bestIdx else -1
}

/** Encontra a palavra mais próxima sem limite de distância — ideal ao arrastar as alças gota da seleção. */
fun findClosestPdfWordForDrag(words: List<PdfTextWord>, xNorm: Float, yNorm: Float): Int {
    if (words.isEmpty()) return -1
    var bestIdx = 0
    var bestScore = Float.MAX_VALUE
    for (i in words.indices) {
        val r = words[i].rect
        val dx = when {
            xNorm < r.left -> r.left - xNorm
            xNorm > r.right -> xNorm - r.right
            else -> 0f
        }
        val dy = when {
            yNorm < r.top -> r.top - yNorm
            yNorm > r.bottom -> yNorm - r.bottom
            else -> 0f
        }
        val score = dx + dy * 8.0f
        if (score < bestScore) {
            bestScore = score
            bestIdx = i
        }
    }
    return bestIdx
}

fun expandPdfSelectionToSentence(words: List<PdfTextWord>, anchorIdx: Int): Pair<Int, Int> {
    if (words.isEmpty()) return 0 to 0
    val safeAnchor = anchorIdx.coerceIn(0, words.lastIndex)
    var s = safeAnchor
    while (s > 0) {
        val prevText = words[s - 1].text
        if (prevText.endsWith(".") || prevText.endsWith("!") || prevText.endsWith("?") || prevText.endsWith(";")) break
        if (safeAnchor - s >= 28) break
        s--
    }
    var e = safeAnchor
    while (e < words.lastIndex) {
        val curText = words[e].text
        if (curText.endsWith(".") || curText.endsWith("!") || curText.endsWith("?") || curText.endsWith(";")) break
        if (e - safeAnchor >= 36) break
        e++
    }
    return s to e
}

/**
 * Extrai a lista de palavras com caixas normalizadas [0..1] (já respeitando a rotação da página)
 * para permitir seleção direta de texto, cópia, marcação alinhada e busca em IA/Web.
 */
suspend fun extractPdfPageWords(
    ctx: Context,
    pdfPath: String,
    spec: PdfPageSpec,
): List<PdfTextWord> = withContext(Dispatchers.IO) {
    if (spec.srcPage < 0) return@withContext emptyList()
    val file = File(pdfPath)
    if (!file.exists()) return@withContext emptyList()
    ensurePdfBoxInit(ctx)

    val cacheKey = "${file.absolutePath}#${file.lastModified()}#${spec.srcPage}"
    val cached = pdfPageTextCache.get(cacheKey)
    val chars: List<Pair<Char, RectF?>> = cached?.chars ?: runCatching {
        PDDocument.load(file).use { doc ->
            if (spec.srcPage !in 0 until doc.numberOfPages) return@use emptyList()
            val pdPage = doc.getPage(spec.srcPage)
            val crop = pdPage.cropBox ?: pdPage.mediaBox
            val pageW = crop.width.coerceAtLeast(1f)
            val pageH = crop.height.coerceAtLeast(1f)
            val outChars = mutableListOf<Pair<Char, RectF?>>()
            val stripper = object : PDFTextStripper() {
                init {
                    sortByPosition = true
                }
                override fun writeWordSeparator() { outChars += ' ' to null }
                override fun writeLineSeparator() { outChars += ' ' to null }
                override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                    if (textPositions != null && textPositions.isNotEmpty()) {
                        for (tp in textPositions) {
                            val uni = tp.unicode ?: continue
                            val left = (tp.xDirAdj / pageW).coerceIn(0f, 1f)
                            val top = ((tp.yDirAdj - tp.heightDir) / pageH).coerceIn(0f, 1f)
                            val right = ((tp.xDirAdj + tp.widthDirAdj) / pageW).coerceIn(0f, 1f)
                            val bottom = ((tp.yDirAdj + tp.heightDir * 0.2f) / pageH).coerceIn(0f, 1f)
                            val rect = RectF(left, top, right, bottom)
                            for (ch in uni) outChars += ch to rect
                        }
                    } else if (!text.isNullOrEmpty()) {
                        for (ch in text) outChars += ch to null
                    }
                }
            }
            stripper.startPage = spec.srcPage + 1
            stripper.endPage = spec.srcPage + 1
            stripper.getText(doc)
            outChars
        }
    }.getOrDefault(emptyList())

    if (chars.isEmpty()) return@withContext emptyList()

    val words = mutableListOf<PdfTextWord>()
    val buf = StringBuilder()
    var curRect: RectF? = null

    fun flush() {
        val t = buf.toString().trim()
        val r = curRect
        if (t.isNotEmpty() && r != null) {
            val rot = rotateNormalizedRect(r, spec.rotation)
            words += PdfTextWord(
                index = words.size,
                text = t,
                rect = PdfNormRect(rot.left, rot.top, rot.right, rot.bottom),
            )
        }
        buf.setLength(0)
        curRect = null
    }

    for ((ch, r) in chars) {
        if (ch.isWhitespace() || r == null) {
            flush()
        } else {
            val existing = curRect
            if (existing != null && kotlin.math.abs(r.centerY() - existing.centerY()) > 0.025f) {
                flush()
            }
            buf.append(ch)
            curRect = if (curRect == null) RectF(r) else RectF(curRect).apply { union(r) }
        }
    }
    flush()
    words
}

/** Hiperlink nativo embutido em uma página PDF (sumários clicáveis, planners digitais e links externos — C6). */
data class PdfInternalLink(
    val rect: PdfNormRect,
    val targetSrcPage: Int?,
    val uri: String?,
)

private val pdfPageLinksCache = android.util.LruCache<String, List<PdfInternalLink>>(160)

fun findPdfLinkAt(links: List<PdfInternalLink>, xNorm: Float, yNorm: Float): PdfInternalLink? {
    if (links.isEmpty()) return null
    return links.firstOrNull { lk ->
        xNorm >= lk.rect.left - 0.008f && xNorm <= lk.rect.right + 0.008f &&
            yNorm >= lk.rect.top - 0.008f && yNorm <= lk.rect.bottom + 0.008f
    }
}

suspend fun extractPdfPageLinks(
    ctx: Context,
    pdfPath: String,
    spec: PdfPageSpec,
): List<PdfInternalLink> = withContext(Dispatchers.IO) {
    if (spec.srcPage < 0) return@withContext emptyList()
    val file = File(pdfPath)
    if (!file.exists()) return@withContext emptyList()
    ensurePdfBoxInit(ctx)

    val cacheKey = "${file.absolutePath}#${file.lastModified()}#${spec.srcPage}#${spec.rotation}"
    pdfPageLinksCache.get(cacheKey)?.let { return@withContext it }

    val extracted = runCatching {
        PDDocument.load(file).use { doc ->
            if (spec.srcPage !in 0 until doc.numberOfPages) return@use emptyList()
            val pdPage = doc.getPage(spec.srcPage)
            val crop = pdPage.cropBox ?: pdPage.mediaBox
            val pageW = crop.width.coerceAtLeast(1f)
            val pageH = crop.height.coerceAtLeast(1f)
            val out = mutableListOf<PdfInternalLink>()
            for (annot in pdPage.annotations) {
                val link = annot as? com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink ?: continue
                val r = link.rectangle ?: continue
                // PDF coordinates have origin at bottom-left; normalize to top-left [0..1]
                val left = ((r.lowerLeftX - crop.lowerLeftX) / pageW).coerceIn(0f, 1f)
                val right = ((r.upperRightX - crop.lowerLeftX) / pageW).coerceIn(0f, 1f)
                val top = (1f - ((r.upperRightY - crop.lowerLeftY) / pageH)).coerceIn(0f, 1f)
                val bottom = (1f - ((r.lowerLeftY - crop.lowerLeftY) / pageH)).coerceIn(0f, 1f)
                if (right <= left || bottom <= top) continue
                val rot = rotateNormalizedRect(RectF(left, top, right, bottom), spec.rotation)
                var targetPageIdx: Int? = null
                var targetUri: String? = null
                when (val act = link.action) {
                    is com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo -> {
                        val dest = act.destination
                        if (dest is com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination) {
                            val resolved = dest.retrievePageNumber()
                            if (resolved in 0 until doc.numberOfPages) targetPageIdx = resolved
                            else if (dest.page != null) {
                                val idx = doc.pages.indexOf(dest.page)
                                if (idx >= 0) targetPageIdx = idx
                            }
                        }
                    }
                    is com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI -> {
                        targetUri = act.uri?.takeIf { it.isNotBlank() }
                    }
                }
                if (targetPageIdx == null && targetUri == null) {
                    val dest = runCatching { link.destination }.getOrNull()
                    if (dest is com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination) {
                        val resolved = dest.retrievePageNumber()
                        if (resolved in 0 until doc.numberOfPages) targetPageIdx = resolved
                        else if (dest.page != null) {
                            val idx = doc.pages.indexOf(dest.page)
                            if (idx >= 0) targetPageIdx = idx
                        }
                    }
                }
                if (targetPageIdx != null || targetUri != null) {
                    out += PdfInternalLink(
                        rect = PdfNormRect(rot.left, rot.top, rot.right, rot.bottom),
                        targetSrcPage = targetPageIdx,
                        uri = targetUri,
                    )
                }
            }
            out
        }
    }.getOrDefault(emptyList())

    pdfPageLinksCache.put(cacheKey, extracted)
    extracted
}
