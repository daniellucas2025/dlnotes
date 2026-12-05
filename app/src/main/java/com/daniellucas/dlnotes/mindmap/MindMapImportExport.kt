package com.daniellucas.dlnotes.mindmap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.awxkee.jxlcoder.JxlCoder
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.StringReader
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class MindMapExportOptions(
    val scale: Float = 2f,
    val transparentBackground: Boolean = false,
    val marginPx: Float = 48f,
    val landscapePdf: Boolean = true,
    val jpgQuality: Int = 92,
)

/**
 * Importação e exportação de mapas mentais:
 * - Exportação: PNG, JPG, PDF (multipágina para mapas grandes), SVG, Texto estruturado, Markdown, OPML.
 * - Importação: OPML, Markdown estruturado, .xmind (content.json / content.xml).
 */
object MindMapImportExport {

    fun toMarkdown(doc: MindMapDocument): String {
        val sb = StringBuilder()
        fun walk(n: MindMapNode, depth: Int) {
            val prefix = when (depth) {
                0 -> "# "
                1 -> "## "
                2 -> "### "
                else -> "${"  ".repeat(depth - 3)}- "
            }
            val taskPrefix = when {
                n.task?.completed == true -> "[x] "
                n.task != null -> "[ ] "
                else -> ""
            }
            val tagsSuffix = if (n.tags.isNotEmpty()) " ${n.tags.joinToString(" ") { "#$it" }}" else ""
            sb.appendLine("$prefix$taskPrefix${n.text}$tagsSuffix")
            if (n.noteBody.isNotBlank()) {
                sb.appendLine("${"  ".repeat(depth)}> ${n.noteBody.replace("\n", " ")}")
            }
            n.children.forEach { walk(it, depth + 1) }
        }
        walk(doc.root, 0)
        return sb.toString().trimEnd()
    }

    fun toStructuredText(doc: MindMapDocument): String {
        val sb = StringBuilder()
        sb.appendLine(doc.title)
        sb.appendLine("=".repeat(doc.title.length.coerceIn(4, 40)))
        fun walk(n: MindMapNode, indent: String, isLast: Boolean, isRoot: Boolean) {
            if (isRoot) {
                sb.appendLine(n.text)
            } else {
                val branch = if (isLast) "└── " else "├── "
                val check = when {
                    n.task?.completed == true -> "[✓] "
                    n.task != null -> "[ ] "
                    else -> ""
                }
                sb.appendLine("$indent$branch$check${n.text}")
            }
            val childIndent = if (isRoot) "" else indent + if (isLast) "    " else "│   "
            n.children.forEachIndexed { idx, c ->
                walk(c, childIndent, idx == n.children.lastIndex, false)
            }
        }
        walk(doc.root, "", isLast = true, isRoot = true)
        return sb.toString().trimEnd()
    }

    fun toOpml(doc: MindMapDocument): String {
        fun esc(s: String) = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<opml version="2.0">""")
        sb.appendLine("""  <head><title>${esc(doc.title)}</title></head>""")
        sb.appendLine("""  <body>""")
        fun walk(n: MindMapNode, indent: String) {
            val noteAttr = if (n.noteBody.isNotBlank()) """ _note="${esc(n.noteBody)}"""" else ""
            if (n.children.isEmpty()) {
                sb.appendLine("""$indent<outline text="${esc(n.text)}"$noteAttr/>""")
            } else {
                sb.appendLine("""$indent<outline text="${esc(n.text)}"$noteAttr>""")
                n.children.forEach { walk(it, "$indent  ") }
                sb.appendLine("""$indent</outline>""")
            }
        }
        walk(doc.root, "    ")
        sb.appendLine("""  </body>""")
        sb.appendLine("""</opml>""")
        return sb.toString()
    }

    fun fromMarkdown(md: String, title: String = "Mapa Importado"): MindMapDocument {
        val lines = md.lines().mapNotNull { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith(">")) return@mapNotNull null
            val level: Int
            var clean: String
            when {
                trimmed.startsWith("#") -> {
                    val hashes = trimmed.takeWhile { it == '#' }.length
                    level = (hashes - 1).coerceAtLeast(0)
                    clean = trimmed.drop(hashes).trim()
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                    val spaces = raw.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 2 else 1 }
                    level = 1 + (spaces / 2)
                    clean = trimmed.drop(2).trim()
                }
                else -> {
                    val spaces = raw.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 2 else 1 }
                    level = if (spaces == 0) 0 else 1 + (spaces / 2)
                    clean = trimmed
                }
            }
            var task: NodeTaskInfo? = null
            if (clean.startsWith("[x] ", ignoreCase = true)) {
                task = NodeTaskInfo(completed = true, progress = 100)
                clean = clean.drop(4).trim()
            } else if (clean.startsWith("[ ] ")) {
                task = NodeTaskInfo(completed = false, progress = 0)
                clean = clean.drop(4).trim()
            }
            if (clean.isEmpty()) null else Triple(level, clean, task)
        }
        if (lines.isEmpty()) return MindMapDocument(title = title)

        data class MutableN(val text: String, val level: Int, val color: Int, val task: NodeTaskInfo?, val children: MutableList<MutableN> = mutableListOf())
        val firstIsRoot = lines.first().first == 0
        val rootM = if (firstIsRoot) {
            MutableN(lines.first().second, 0, DefaultBranchPalette[0], lines.first().third)
        } else {
            MutableN(title, 0, DefaultBranchPalette[0], null)
        }
        val stack = mutableListOf(rootM)
        var branchIdx = 0
        for (i in (if (firstIsRoot) 1 else 0) until lines.size) {
            val (lvl, txt, task) = lines[i]
            val eff = lvl.coerceAtLeast(1)
            while (stack.size > 1 && stack.last().level >= eff) {
                stack.removeAt(stack.lastIndex)
            }
            val parent = stack.last()
            val col = if (parent === rootM) DefaultBranchPalette[(++branchIdx) % DefaultBranchPalette.size] else parent.color
            val child = MutableN(txt, eff, col, task)
            parent.children += child
            stack += child
        }
        fun freeze(m: MutableN, isRoot: Boolean): MindMapNode = MindMapNode(
            text = m.text,
            task = m.task,
            style = if (isRoot) NodeStyle(fillColor = m.color, textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 17f)
            else NodeStyle(branchColor = m.color),
            children = m.children.map { freeze(it, false) }
        )
        val rootNode = freeze(rootM, true)
        return MindMapDocument(title = rootNode.text, root = rootNode)
    }

    fun fromOpml(xml: String, fallbackTitle: String = "Mapa OPML"): MindMapDocument? {
        return runCatching {
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            parser.setInput(StringReader(xml))
            data class MNode(val text: String, val note: String, val children: MutableList<MNode> = mutableListOf())
            var docTitle = fallbackTitle
            val stack = mutableListOf<MNode>()
            val topOutlines = mutableListOf<MNode>()
            var inTitle = false

            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name.equals("title", ignoreCase = true)) {
                            inTitle = true
                        } else if (parser.name.equals("outline", ignoreCase = true)) {
                            val txt = parser.getAttributeValue(null, "text")
                                ?: parser.getAttributeValue(null, "title")
                                ?: "Tópico"
                            val note = parser.getAttributeValue(null, "_note").orEmpty()
                            val m = MNode(txt, note)
                            if (stack.isEmpty()) topOutlines += m else stack.last().children += m
                            stack += m
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inTitle && parser.text.isNotBlank()) docTitle = parser.text.trim()
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("title", ignoreCase = true)) inTitle = false
                        else if (parser.name.equals("outline", ignoreCase = true) && stack.isNotEmpty()) {
                            stack.removeAt(stack.lastIndex)
                        }
                    }
                }
                ev = parser.next()
            }

            fun convert(m: MNode, isRoot: Boolean, branchCol: Int): MindMapNode = MindMapNode(
                text = m.text,
                noteBody = m.note,
                style = if (isRoot) NodeStyle(fillColor = branchCol, textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 17f)
                else NodeStyle(branchColor = branchCol),
                children = m.children.mapIndexed { idx, c ->
                    val col = if (isRoot) DefaultBranchPalette[idx % DefaultBranchPalette.size] else branchCol
                    convert(c, false, col)
                }
            )
            val root = if (topOutlines.size == 1) {
                convert(topOutlines.first(), true, DefaultBranchPalette[0])
            } else {
                convert(MNode(docTitle, "", topOutlines), true, DefaultBranchPalette[0])
            }
            MindMapDocument(title = docTitle, root = root)
        }.getOrNull()
    }

    /**
     * Importa arquivos .xmind (ZIP contendo `content.json` do XMind Zen/2020+ ou `content.xml` legado).
     * Limitação documentada: temas visuais proprietários avançados e anexos binários internos do .xmind
     * são mapeados para a estrutura nativa de tópicos, notas, marcadores e etiquetas do DL Notes.
     */
    fun fromXMindStream(input: InputStream): Result<MindMapDocument> = runCatching {
        var contentJson: String? = null
        var contentXml: String? = null
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when (entry.name) {
                    "content.json" -> contentJson = zis.readBytes().toString(Charsets.UTF_8)
                    "content.xml" -> contentXml = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        when {
            !contentJson.isNullOrBlank() -> parseXMindContentJson(contentJson!!)
            !contentXml.isNullOrBlank() -> parseXMindContentXml(contentXml!!)
            else -> error("Arquivo .xmind inválido ou sem content.json / content.xml legível.")
        }
    }

    private fun parseXMindContentJson(raw: String): MindMapDocument {
        val sheets = JSONArray(raw)
        val firstSheet = sheets.getJSONObject(0)
        val sheetTitle = firstSheet.optString("title", "Mapa XMind")
        val rootObj = firstSheet.getJSONObject("rootTopic")

        fun parseTopic(o: JSONObject, isRoot: Boolean, branchCol: Int): MindMapNode {
            val title = o.optString("title", "Tópico")
            val noteText = o.optJSONObject("notes")?.optJSONObject("plain")?.optString("content", "").orEmpty()
            val attached = o.optJSONObject("children")?.optJSONArray("attached") ?: JSONArray()
            val children = List(attached.length()) { idx ->
                val cCol = if (isRoot) DefaultBranchPalette[idx % DefaultBranchPalette.size] else branchCol
                parseTopic(attached.getJSONObject(idx), false, cCol)
            }
            val labels = o.optJSONArray("labels")?.let { arr -> List(arr.length()) { arr.optString(it) } } ?: emptyList()
            return MindMapNode(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                text = title,
                noteBody = noteText,
                tags = labels,
                style = if (isRoot) NodeStyle(fillColor = branchCol, textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 17f)
                else NodeStyle(branchColor = branchCol),
                children = children,
            )
        }
        val root = parseTopic(rootObj, true, DefaultBranchPalette[0])
        return MindMapDocument(title = sheetTitle.ifBlank { root.text }, root = root)
    }

    private fun parseXMindContentXml(raw: String): MindMapDocument {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(StringReader(raw))
        data class XTopic(var title: String = "Tópico", val children: MutableList<XTopic> = mutableListOf())
        val stack = mutableListOf<XTopic>()
        var rootTopic: XTopic? = null
        var inTitle = false
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "topic") {
                        val t = XTopic()
                        if (stack.isEmpty()) {
                            if (rootTopic == null) rootTopic = t
                        } else {
                            stack.last().children += t
                        }
                        stack += t
                    } else if (parser.name == "title") {
                        inTitle = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inTitle && stack.isNotEmpty() && parser.text.isNotBlank()) {
                        stack.last().title = parser.text.trim()
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "title") inTitle = false
                    else if (parser.name == "topic" && stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                }
            }
            ev = parser.next()
        }
        fun convert(x: XTopic, isRoot: Boolean, col: Int): MindMapNode = MindMapNode(
            text = x.title,
            style = if (isRoot) NodeStyle(fillColor = col, textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 17f)
            else NodeStyle(branchColor = col),
            children = x.children.mapIndexed { idx, c ->
                convert(c, false, if (isRoot) DefaultBranchPalette[idx % DefaultBranchPalette.size] else col)
            }
        )
        val root = convert(rootTopic ?: XTopic("Mapa XMind"), true, DefaultBranchPalette[0])
        return MindMapDocument(title = root.text, root = root)
    }

    fun toSvg(doc: MindMapDocument, options: MindMapExportOptions = MindMapExportOptions()): String {
        val layout = MindMapLayoutEngine.compute(doc)
        val w = (layout.contentWidth + options.marginPx * 2f).roundToInt().coerceAtLeast(320)
        val h = (layout.contentHeight + options.marginPx * 2f).roundToInt().coerceAtLeast(240)
        val ox = -layout.minX + options.marginPx
        val oy = -layout.minY + options.marginPx

        fun hex(c: Int) = String.format("#%06X", 0xFFFFFF and c)
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        val sb = StringBuilder()
        sb.appendLine("""<svg xmlns="http://www.w3.org/2000/svg" width="$w" height="$h" viewBox="0 0 $w $h">""")
        if (!options.transparentBackground) {
            sb.appendLine("""  <rect width="100%" height="100%" fill="${hex(doc.theme.canvasBgColor)}"/>""")
        }
        // Conexões
        layout.nodes.forEach { p ->
            if (p.parentId == null) return@forEach
            val sx = p.parentX + p.parentW / 2f + ox
            val sy = p.parentY + p.parentH / 2f + oy
            val ex = p.x + p.width / 2f + ox
            val ey = p.y + p.height / 2f + oy
            val mx = (sx + ex) / 2f
            sb.appendLine("""  <path d="M $sx $sy C $mx $sy, $mx $ey, $ex $ey" fill="none" stroke="${hex(p.effectiveBranchColor)}" stroke-width="${doc.theme.defaultEdgeWidth}" stroke-linecap="round"/>""")
        }
        // Nós
        layout.nodes.forEach { p ->
            val nx = p.x + ox
            val ny = p.y + oy
            val fill = p.node.style.fillColor ?: if (p.depth == 0) p.effectiveBranchColor else if (doc.theme.isDark) 0xFF1E293B.toInt() else 0xFFFFFFFF.toInt()
            val stroke = p.node.style.borderColor ?: p.effectiveBranchColor
            val txtCol = p.node.style.textColor ?: if (p.depth == 0 || doc.theme.isDark) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt()
            sb.appendLine("""  <rect x="$nx" y="$ny" width="${p.width}" height="${p.height}" rx="14" fill="${hex(fill)}" stroke="${hex(stroke)}" stroke-width="${p.node.style.borderWidthDp}"/>""")
            val tx = nx + p.width / 2f
            val ty = ny + p.height / 2f + 5f
            sb.appendLine("""  <text x="$tx" y="$ty" text-anchor="middle" font-family="sans-serif" font-size="${p.node.style.fontSizeSp}" font-weight="${if (p.depth == 0 || p.node.style.bold) "bold" else "normal"}" fill="${hex(txtCol)}">${esc(p.node.text)}</text>""")
        }
        sb.appendLine("</svg>")
        return sb.toString()
    }

    fun renderToBitmap(doc: MindMapDocument, options: MindMapExportOptions = MindMapExportOptions()): Bitmap {
        val exportMeasurer = object : MindMapNodeMeasurer {
            override val unit: Float = 1f
            private val tp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
            override fun measure(node: MindMapNode, depth: Int): Pair<Float, Float> {
                val m = MindMapNodeMetrics
                val fontSp = m.fontSp(node, depth)
                tp.textSize = fontSp
                tp.typeface = if (m.isBold(node, depth)) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                val label = m.displayText(node)
                val maxW = (node.style.fixedWidthDp ?: m.AUTO_MAX_TEXT_W).toInt().coerceAtLeast(48)
                val sl = android.text.StaticLayout.Builder.obtain(label, 0, label.length, tp, maxW).build()
                var maxLineW = 0f
                for (i in 0 until sl.lineCount) maxLineW = max(maxLineW, sl.getLineWidth(i))
                val commentsW = m.commentsLabel(node)?.let { tp.measureText(it) } ?: 0f
                val badges = m.badgesWidthDp(node, commentsW)
                val imgH = if (m.hasImageAttachment(node)) m.IMAGE_THUMB_H + 4f else 0f
                val metaH = if (node.tags.isNotEmpty()) m.META_FONT_SP * m.LINE_HEIGHT_MULT else 0f
                val w = max(node.style.fixedWidthDp ?: 0f, maxLineW + badges + m.PAD_H * 2f + m.SLACK).coerceAtLeast(m.MIN_W)
                val h = max(node.style.fixedHeightDp ?: 0f, sl.height + metaH + imgH + m.PAD_V * 2f + 4f).coerceAtLeast(m.MIN_H)
                return w to h
            }
        }
        val layout = MindMapLayoutEngine.compute(doc, exportMeasurer)
        val rawW = layout.contentWidth + options.marginPx * 2f
        val rawH = layout.contentHeight + options.marginPx * 2f
        val safeScale = options.scale.coerceIn(1f, 3f)
        val bmpW = (rawW * safeScale).roundToInt().coerceIn(480, 4096)
        val bmpH = (rawH * safeScale).roundToInt().coerceIn(360, 4096)
        val scaleX = bmpW / rawW
        val scaleY = bmpH / rawH
        val s = min(scaleX, scaleY)

        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (!options.transparentBackground) {
            c.drawColor(doc.theme.canvasBgColor)
        }
        c.scale(s, s)
        c.translate(-layout.minX + options.marginPx, -layout.minY + options.marginPx)

        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = doc.theme.defaultEdgeWidth
            strokeCap = Paint.Cap.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

        layout.nodes.forEach { p ->
            if (p.parentId == null) return@forEach
            edgePaint.color = p.effectiveBranchColor
            val sx = p.parentX + p.parentW / 2f
            val sy = p.parentY + p.parentH / 2f
            val ex = p.x + p.width / 2f
            val ey = p.y + p.height / 2f
            val mx = (sx + ex) / 2f
            val path = Path().apply {
                moveTo(sx, sy)
                cubicTo(mx, sy, mx, ey, ex, ey)
            }
            c.drawPath(path, edgePaint)
        }

        layout.nodes.forEach { p ->
            val rect = RectF(p.x, p.y, p.x + p.width, p.y + p.height)
            val fill = p.node.style.fillColor ?: if (p.depth == 0) p.effectiveBranchColor else if (doc.theme.isDark) 0xFF1E293B.toInt() else 0xFFFFFFFF.toInt()
            val border = p.node.style.borderColor ?: p.effectiveBranchColor
            val txtCol = p.node.style.textColor ?: if (p.depth == 0 || doc.theme.isDark) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt()
            fillPaint.color = fill
            borderPaint.color = border
            borderPaint.strokeWidth = p.node.style.borderWidthDp
            c.drawRoundRect(rect, 14f, 14f, fillPaint)
            c.drawRoundRect(rect, 14f, 14f, borderPaint)

            textPaint.color = txtCol
            textPaint.textSize = p.node.style.fontSizeSp
            textPaint.typeface = Typeface.create(
                Typeface.DEFAULT,
                when {
                    (p.depth == 0 || p.node.style.bold) && p.node.style.italic -> Typeface.BOLD_ITALIC
                    p.depth == 0 || p.node.style.bold -> Typeface.BOLD
                    p.node.style.italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
            )
            val label = if (p.node.text.length > 34) p.node.text.take(33) + "…" else p.node.text
            val baseline = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
            c.drawText(label, rect.centerX(), baseline, textPaint)
        }

        // Traços de escrita manual / S Pen
        doc.inkStrokes.forEach { st ->
            if (st.points.size < 2) return@forEach
            edgePaint.color = st.color
            edgePaint.strokeWidth = st.width
            val path = Path().apply {
                moveTo(st.points.first().x, st.points.first().y)
                st.points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            c.drawPath(path, edgePaint)
        }

        return bmp
    }

    fun exportImageFile(ctx: Context, doc: MindMapDocument, asJpg: Boolean, options: MindMapExportOptions = MindMapExportOptions()): File {
        val effOptions = if (asJpg) options.copy(transparentBackground = false) else options
        val bmp = renderToBitmap(doc, effOptions)
        val dir = File(ctx.cacheDir, "mindmap_exports").apply { mkdirs() }
        val ext = if (asJpg) "jpg" else "png"
        val file = File(dir, "mindmap_${System.currentTimeMillis()}.$ext")
        FileOutputStream(file).use { fos ->
            bmp.compress(if (asJpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, options.jpgQuality, fos)
        }
        return file
    }

    /** Exporta para PDF com suporte automático a divisão em múltiplas páginas para mapas grandes. */
    fun exportPdfFile(ctx: Context, doc: MindMapDocument, options: MindMapExportOptions = MindMapExportOptions()): File {
        val bmp = renderToBitmap(doc, options.copy(transparentBackground = false))
        val pageW = if (options.landscapePdf) 842 else 595
        val pageH = if (options.landscapePdf) 595 else 842
        val margin = 24
        val usableW = pageW - margin * 2
        val usableH = pageH - margin * 2

        val pdf = PdfDocument()
        val cols = max(1, ceil(bmp.width.toFloat() / (usableW * 2f)).toInt())
        val rows = max(1, ceil(bmp.height.toFloat() / (usableH * 2f)).toInt())

        if (cols == 1 && rows == 1) {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            val scale = min(usableW.toFloat() / bmp.width, usableH.toFloat() / bmp.height)
            val dstW = bmp.width * scale
            val dstH = bmp.height * scale
            val left = margin + (usableW - dstW) / 2f
            val top = margin + (usableH - dstH) / 2f
            page.canvas.drawBitmap(bmp, null, RectF(left, top, left + dstW, top + dstH), null)
            pdf.finishPage(page)
        } else {
            val tileW = bmp.width / cols
            val tileH = bmp.height / rows
            var pageNum = 1
            for (r in 0 until rows) {
                for (cIdx in 0 until cols) {
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create())
                    val src = android.graphics.Rect(cIdx * tileW, r * tileH, min(bmp.width, (cIdx + 1) * tileW), min(bmp.height, (r + 1) * tileH))
                    val dst = RectF(margin.toFloat(), margin.toFloat(), (pageW - margin).toFloat(), (pageH - margin).toFloat())
                    page.canvas.drawBitmap(bmp, src, dst, null)
                    pdf.finishPage(page)
                }
            }
        }
        val dir = File(ctx.cacheDir, "mindmap_exports").apply { mkdirs() }
        val out = File(dir, "mindmap_${System.currentTimeMillis()}.pdf")
        FileOutputStream(out).use { pdf.writeTo(it) }
        pdf.close()
        return out
    }

    /** Exporta o mapa mental em formato JPEG XL (.jxl) ultra-compacto usando [JxlCoder]. */
    fun exportJxlFile(ctx: Context, doc: MindMapDocument, options: MindMapExportOptions = MindMapExportOptions()): File {
        val bmp = renderToBitmap(doc, options.copy(transparentBackground = false))
        val encoded = JxlCoder.encode(bmp)
        val dir = File(ctx.cacheDir, "mindmap_exports").apply { mkdirs() }
        val out = File(dir, "mindmap_${System.currentTimeMillis()}.jxl")
        out.writeBytes(encoded)
        return out
    }

    /** Carrega Bitmap de arquivo local, com suporte nativo a JPEG XL (.jxl) e formatos padrão. */
    fun loadBitmapFromPath(path: String, maxSizePx: Int = 360): Bitmap? = runCatching {
        val f = File(path)
        if (!f.exists()) return null
        if (path.endsWith(".jxl", ignoreCase = true)) {
            val bytes = f.readBytes()
            JxlCoder.decodeSampled(bytes, maxSizePx, maxSizePx)
        } else {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            var sample = 1
            while (opts.outWidth / sample > maxSizePx || opts.outHeight / sample > maxSizePx) {
                sample *= 2
            }
            BitmapFactory.Options().apply { inSampleSize = sample }.let {
                BitmapFactory.decodeFile(path, it)
            }
        }
    }.getOrNull()

    /** Exporta o mapa mental no formato padrão `.xmind` (ZIP com content.json compatível com XMind). */
    fun exportXMindFile(ctx: Context, doc: MindMapDocument): File {
        fun topicToJson(n: MindMapNode): JSONObject = JSONObject().apply {
            put("id", n.id)
            put("title", n.text)
            if (n.noteBody.isNotBlank()) {
                put("notes", JSONObject().put("plain", JSONObject().put("content", n.noteBody)))
            }
            if (n.tags.isNotEmpty()) {
                put("labels", JSONArray(n.tags))
            }
            if (n.children.isNotEmpty()) {
                val attached = JSONArray()
                n.children.forEach { attached.put(topicToJson(it)) }
                put("children", JSONObject().put("attached", attached))
            }
        }
        val sheet = JSONObject().apply {
            put("id", doc.id)
            put("title", doc.title.ifBlank { doc.root.text })
            put("rootTopic", topicToJson(doc.root))
        }
        val contentJson = JSONArray().put(sheet).toString(2)
        val metadataJson = JSONObject().put("creator", JSONObject().put("name", "DL Notes")).toString(2)
        val manifestJson = JSONObject().put("file-entries", JSONObject().put("content.json", JSONObject()).put("metadata.json", JSONObject())).toString(2)

        val dir = File(ctx.cacheDir, "mindmap_exports").apply { mkdirs() }
        val out = File(dir, "mindmap_${System.currentTimeMillis()}.xmind")
        ZipOutputStream(FileOutputStream(out)).use { zip ->
            listOf(
                "content.json" to contentJson,
                "metadata.json" to metadataJson,
                "manifest.json" to manifestJson,
            ).forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out
    }

    /**
     * Converte um texto com marcadores/indentação (-, *, •, 1.) em uma árvore de subtópicos do Mapa Mental.
     */
    fun parseIndentedTextToNodes(raw: String): List<MindMapNode> {
        val parsedLines = raw.lines().mapNotNull { line ->
            val expanded = line.replace("\t", "  ")
            val trimmed = expanded.trim()
            if (trimmed.isBlank()) return@mapNotNull null
            val indent = expanded.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            val cleanText = trimmed
                .replace(Regex("^([-*•+]\\s+|\\d+[.)]\\s+)"), "")
                .trim()
            if (cleanText.isBlank()) null else (indent to cleanText)
        }
        if (parsedLines.isEmpty()) return emptyList()

        data class MutableNode(val text: String, val indent: Int, val children: MutableList<MutableNode> = mutableListOf())
        val roots = mutableListOf<MutableNode>()
        val stack = ArrayDeque<MutableNode>()
        for ((indent, text) in parsedLines) {
            val node = MutableNode(text, indent)
            while (stack.isNotEmpty() && stack.last().indent >= indent) {
                stack.removeLast()
            }
            if (stack.isEmpty()) roots += node else stack.last().children += node
            stack.addLast(node)
        }
        fun toImmutable(m: MutableNode): MindMapNode =
            MindMapNode(text = m.text, children = m.children.map(::toImmutable))
        return roots.map(::toImmutable)
    }
}
