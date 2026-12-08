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
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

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
        val edgeStyle = doc.theme.defaultEdgeStyle
        val edgeWidth = doc.theme.defaultEdgeWidth

        fun hex(c: Int) = String.format("#%06X", 0xFFFFFF and c)
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        fun f(v: Float) = String.format(java.util.Locale.US, "%.2f", v)

        fun appendSvgStyledEdge(
            sb: StringBuilder,
            sx: Float, sy: Float, ex: Float, ey: Float,
            verticalFlow: Boolean,
            colHex: String,
            isPrimary: Boolean,
        ) {
            when (edgeStyle) {
                EdgeStyle.STRAIGHT -> {
                    sb.appendLine("""  <line x1="${f(sx)}" y1="${f(sy)}" x2="${f(ex)}" y2="${f(ey)}" stroke="$colHex" stroke-width="${f(edgeWidth)}" stroke-linecap="round"/>""")
                }
                EdgeStyle.ORTHOGONAL -> {
                    val d = if (verticalFlow) {
                        val my = (sy + ey) / 2f
                        "M ${f(sx)} ${f(sy)} L ${f(sx)} ${f(my)} L ${f(ex)} ${f(my)} L ${f(ex)} ${f(ey)}"
                    } else {
                        val mx = (sx + ex) / 2f
                        "M ${f(sx)} ${f(sy)} L ${f(mx)} ${f(sy)} L ${f(mx)} ${f(ey)} L ${f(ex)} ${f(ey)}"
                    }
                    sb.appendLine("""  <path d="$d" fill="none" stroke="$colHex" stroke-width="${f(edgeWidth)}" stroke-linecap="round" stroke-linejoin="round"/>""")
                }
                EdgeStyle.ROUNDED_ORTHOGONAL -> {
                    val dx = ex - sx
                    val dy = ey - sy
                    val r = min(14f, min(abs(dx) * 0.45f, abs(dy) * 0.45f))
                    val d = if (r < 1.5f) {
                        "M ${f(sx)} ${f(sy)} L ${f(ex)} ${f(ey)}"
                    } else if (verticalFlow) {
                        val my = (sy + ey) / 2f
                        val syDir = sign(dy)
                        val sxDir = sign(dx)
                        "M ${f(sx)} ${f(sy)} L ${f(sx)} ${f(my - syDir * r)} Q ${f(sx)} ${f(my)} ${f(sx + sxDir * r)} ${f(my)} L ${f(ex - sxDir * r)} ${f(my)} Q ${f(ex)} ${f(my)} ${f(ex)} ${f(my + syDir * r)} L ${f(ex)} ${f(ey)}"
                    } else {
                        val mx = (sx + ex) / 2f
                        val sxDir = sign(dx)
                        val syDir = sign(dy)
                        "M ${f(sx)} ${f(sy)} L ${f(mx - sxDir * r)} ${f(sy)} Q ${f(mx)} ${f(sy)} ${f(mx)} ${f(sy + syDir * r)} L ${f(mx)} ${f(ey - syDir * r)} Q ${f(mx)} ${f(ey)} ${f(mx + sxDir * r)} ${f(ey)} L ${f(ex)} ${f(ey)}"
                    }
                    sb.appendLine("""  <path d="$d" fill="none" stroke="$colHex" stroke-width="${f(edgeWidth)}" stroke-linecap="round"/>""")
                }
                EdgeStyle.ORGANIC_TAPERED -> {
                    val startHalf = edgeWidth * if (isPrimary) 1.55f else 0.95f
                    val endHalf = (edgeWidth * 0.42f).coerceAtLeast(0.9f)
                    if (hypot(ex - sx, ey - sy) < 4f) {
                        sb.appendLine("""  <line x1="${f(sx)}" y1="${f(sy)}" x2="${f(ex)}" y2="${f(ey)}" stroke="$colHex" stroke-width="${f(edgeWidth)}" stroke-linecap="round"/>""")
                    } else {
                        val d = if (verticalFlow) {
                            val my = (sy + ey) / 2f
                            "M ${f(sx - startHalf)} ${f(sy)} C ${f(sx - startHalf * 0.65f)} ${f(my)}, ${f(ex - endHalf)} ${f(my)}, ${f(ex - endHalf)} ${f(ey)} L ${f(ex + endHalf)} ${f(ey)} C ${f(ex + endHalf)} ${f(my)}, ${f(sx + startHalf * 0.65f)} ${f(my)}, ${f(sx + startHalf)} ${f(sy)} Z"
                        } else {
                            val mx = (sx + ex) / 2f
                            "M ${f(sx)} ${f(sy - startHalf)} C ${f(mx)} ${f(sy - startHalf * 0.65f)}, ${f(mx)} ${f(ey - endHalf)}, ${f(ex)} ${f(ey - endHalf)} L ${f(ex)} ${f(ey + endHalf)} C ${f(mx)} ${f(ey + endHalf)}, ${f(mx)} ${f(sy + startHalf * 0.65f)}, ${f(sx)} ${f(sy + startHalf)} Z"
                        }
                        sb.appendLine("""  <path d="$d" fill="$colHex"/>""")
                    }
                }
                EdgeStyle.CURVED_BEZIER -> {
                    val d = if (verticalFlow) {
                        val my = (sy + ey) / 2f
                        "M ${f(sx)} ${f(sy)} C ${f(sx)} ${f(my)}, ${f(ex)} ${f(my)}, ${f(ex)} ${f(ey)}"
                    } else {
                        val mx = (sx + ex) / 2f
                        "M ${f(sx)} ${f(sy)} C ${f(mx)} ${f(sy)}, ${f(mx)} ${f(ey)}, ${f(ex)} ${f(ey)}"
                    }
                    sb.appendLine("""  <path d="$d" fill="none" stroke="$colHex" stroke-width="${f(edgeWidth)}" stroke-linecap="round"/>""")
                }
            }
        }

        val sb = StringBuilder()
        sb.appendLine("""<svg xmlns="http://www.w3.org/2000/svg" width="$w" height="$h" viewBox="0 0 $w $h">""")
        if (!options.transparentBackground) {
            sb.appendLine("""  <rect width="100%" height="100%" fill="${hex(doc.theme.canvasBgColor)}"/>""")
        }

        val rootNode = layout.nodes.firstOrNull { it.depth == 0 }
        val matrixHasTwoCols = doc.layout == MindMapLayoutType.MATRIX &&
            layout.nodes.any { it.depth == 1 && it.side < 0 } &&
            layout.nodes.any { it.depth == 1 && it.side > 0 }

        // Eixos estruturais (Espinha de Peixe, Linha do Tempo e Matriz)
        if (rootNode != null) {
            when (doc.layout) {
                MindMapLayoutType.FISHBONE -> {
                    val minX = (layout.nodes.minOfOrNull { it.x } ?: 0f) + ox
                    val spineY = rootNode.y + rootNode.height / 2f + oy
                    sb.appendLine("""  <line x1="${f(minX - 24f)}" y1="${f(spineY)}" x2="${f(rootNode.x + ox)}" y2="${f(spineY)}" stroke="${hex(rootNode.effectiveBranchColor)}" stroke-width="${f(edgeWidth * 1.45f)}" stroke-linecap="round"/>""")
                }
                MindMapLayoutType.TIMELINE -> {
                    val milestones = layout.nodes.filter { it.depth == 1 }
                    if (milestones.isNotEmpty()) {
                        val spineY = rootNode.y + rootNode.height / 2f + oy
                        val startX = rootNode.x + rootNode.width + ox
                        val endX = milestones.maxOf { it.x + it.width / 2f } + ox + 18f
                        sb.appendLine("""  <line x1="${f(startX)}" y1="${f(spineY)}" x2="${f(endX)}" y2="${f(spineY)}" stroke="${hex(rootNode.effectiveBranchColor)}" stroke-opacity="0.78" stroke-width="${f(edgeWidth * 1.35f)}" stroke-linecap="round"/>""")
                    }
                }
                MindMapLayoutType.MATRIX -> {
                    if (matrixHasTwoCols) {
                        val cells = layout.nodes.filter { it.depth == 1 }
                        val trunkX = rootNode.x + rootNode.width / 2f + ox
                        val startY = rootNode.y + rootNode.height + oy
                        val endY = cells.maxOf { it.y + it.height / 2f } + oy
                        sb.appendLine("""  <line x1="${f(trunkX)}" y1="${f(startY)}" x2="${f(trunkX)}" y2="${f(endY)}" stroke="${hex(rootNode.effectiveBranchColor)}" stroke-opacity="0.65" stroke-width="${f(edgeWidth * 1.15f)}" stroke-linecap="round"/>""")
                    }
                }
                else -> Unit
            }
        }

        // Conexões sem cruzamentos respeitando os 5 estilos de linha
        layout.nodes.forEach { p ->
            if (p.parentId == null) return@forEach
            val colHex = hex(p.effectiveBranchColor)
            if (p.side == 3) {
                val isAbove = (p.y + p.height / 2f) < (p.parentY + p.parentH / 2f)
                val sx = p.parentX + 12f + ox
                val sy = (if (isAbove) p.parentY else p.parentY + p.parentH) + oy
                val ex = p.x + ox
                val ey = p.y + p.height / 2f + oy
                val d = when (edgeStyle) {
                    EdgeStyle.STRAIGHT, EdgeStyle.ORTHOGONAL -> "M ${f(sx)} ${f(sy)} L ${f(sx)} ${f(ey)} L ${f(ex)} ${f(ey)}"
                    EdgeStyle.ROUNDED_ORTHOGONAL -> {
                        val r = min(10f, min(abs(ex - sx), abs(ey - sy)) * 0.5f)
                        if (r > 1f) "M ${f(sx)} ${f(sy)} L ${f(sx)} ${f(ey - sign(ey - sy) * r)} Q ${f(sx)} ${f(ey)} ${f(sx + sign(ex - sx) * r)} ${f(ey)} L ${f(ex)} ${f(ey)}"
                        else "M ${f(sx)} ${f(sy)} L ${f(sx)} ${f(ey)} L ${f(ex)} ${f(ey)}"
                    }
                    EdgeStyle.CURVED_BEZIER, EdgeStyle.ORGANIC_TAPERED -> "M ${f(sx)} ${f(sy)} Q ${f(sx)} ${f(ey)} ${f(ex)} ${f(ey)}"
                }
                sb.appendLine("""  <path d="$d" fill="none" stroke="$colHex" stroke-width="${f(edgeWidth)}" stroke-linecap="round"/>""")
                return@forEach
            }
            if (doc.layout == MindMapLayoutType.TIMELINE && p.depth == 1 && rootNode != null) {
                val spineY = rootNode.y + rootNode.height / 2f + oy
                val anchorX = p.x + p.width / 2f + ox
                val targetY = (if (p.side < 0) p.y + p.height else p.y) + oy
                appendSvgStyledEdge(sb, anchorX, spineY, anchorX, targetY, true, colHex, true)
                sb.appendLine("""  <circle cx="${f(anchorX)}" cy="${f(spineY)}" r="${f(max(5.5f, edgeWidth * 2.1f))}" fill="$colHex"/>""")
                return@forEach
            }
            if (doc.layout == MindMapLayoutType.MATRIX && p.depth == 1 && matrixHasTwoCols && rootNode != null) {
                val trunkX = rootNode.x + rootNode.width / 2f + ox
                val ey = p.y + p.height / 2f + oy
                val ex = (if (p.side < 0) p.x + p.width else p.x) + ox
                appendSvgStyledEdge(sb, trunkX, ey, ex, ey, false, colHex, true)
                sb.appendLine("""  <circle cx="${f(trunkX)}" cy="${f(ey)}" r="${f(max(4f, edgeWidth * 1.4f))}" fill="$colHex"/>""")
                return@forEach
            }
            val sx: Float
            val sy: Float
            val ex: Float
            val ey: Float
            val verticalFlow: Boolean
            when {
                doc.layout == MindMapLayoutType.VERTICAL_DOWN ||
                    doc.layout == MindMapLayoutType.HIERARCHY_TREE ||
                    doc.layout == MindMapLayoutType.ORG_CHART ||
                    doc.layout == MindMapLayoutType.COMPARISON ||
                    doc.layout == MindMapLayoutType.MATRIX -> {
                    sx = p.parentX + p.parentW / 2f + ox
                    sy = p.parentY + p.parentH + oy
                    ex = p.x + p.width / 2f + ox
                    ey = p.y + oy
                    verticalFlow = true
                }
                doc.layout == MindMapLayoutType.FISHBONE -> {
                    if (p.depth == 1) {
                        val rootX = rootNode?.x ?: p.parentX
                        val gapToRoot = (rootX - (p.x + p.width)).coerceAtLeast(16f)
                        sx = min(rootX - 14f, p.x + p.width + min(38f, gapToRoot * 0.42f)) + ox
                        sy = p.parentY + p.parentH / 2f + oy
                        ex = p.x + p.width / 2f + ox
                        ey = (if (p.side < 0) p.y + p.height else p.y) + oy
                        verticalFlow = true
                    } else {
                        sx = p.parentX + p.parentW / 2f + ox
                        sy = p.parentY + p.parentH / 2f + oy
                        ex = p.x + p.width + ox
                        ey = p.y + p.height / 2f + oy
                        verticalFlow = false
                    }
                }
                else -> {
                    val parentCenterX = p.parentX + p.parentW / 2f
                    val childCenterX = p.x + p.width / 2f
                    if (childCenterX >= parentCenterX) {
                        sx = p.parentX + p.parentW + ox
                        ex = p.x + ox
                    } else {
                        sx = p.parentX + ox
                        ex = p.x + p.width + ox
                    }
                    sy = p.parentY + p.parentH / 2f + oy
                    ey = p.y + p.height / 2f + oy
                    verticalFlow = false
                }
            }
            appendSvgStyledEdge(sb, sx, sy, ex, ey, verticalFlow, colHex, p.depth == 1)
        }
        // Nós
        layout.nodes.forEach { p ->
            val nx = p.x + ox
            val ny = p.y + oy
            val fill = p.node.style.fillColor ?: if (p.depth == 0) p.effectiveBranchColor else if (doc.theme.isDark) 0xFF1E293B.toInt() else 0xFFFFFFFF.toInt()
            val stroke = p.node.style.borderColor ?: p.effectiveBranchColor
            val txtCol = p.node.style.textColor ?: if (p.depth == 0 || doc.theme.isDark) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt()
            sb.appendLine("""  <rect x="${f(nx)}" y="${f(ny)}" width="${f(p.width)}" height="${f(p.height)}" rx="14" fill="${hex(fill)}" stroke="${hex(stroke)}" stroke-width="${f(p.node.style.borderWidthDp)}"/>""")
            val tx = nx + p.width / 2f
            val ty = ny + p.height / 2f + 5f
            sb.appendLine("""  <text x="${f(tx)}" y="${f(ty)}" text-anchor="middle" font-family="sans-serif" font-size="${f(p.node.style.fontSizeSp)}" font-weight="${if (p.depth == 0 || p.node.style.bold) "bold" else "normal"}" fill="${hex(txtCol)}">${esc(p.node.text)}</text>""")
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
            strokeJoin = Paint.Join.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

        val edgeStyle = doc.theme.defaultEdgeStyle
        val edgeWidth = doc.theme.defaultEdgeWidth
        val rootNode = layout.nodes.firstOrNull { it.depth == 0 }
        val matrixHasTwoCols = doc.layout == MindMapLayoutType.MATRIX &&
            layout.nodes.any { it.depth == 1 && it.side < 0 } &&
            layout.nodes.any { it.depth == 1 && it.side > 0 }

        fun drawBitmapStyledEdge(
            sx: Float, sy: Float, ex: Float, ey: Float,
            verticalFlow: Boolean,
            color: Int,
            isPrimary: Boolean,
        ) {
            edgePaint.color = color
            edgePaint.strokeWidth = edgeWidth
            when (edgeStyle) {
                EdgeStyle.STRAIGHT -> {
                    c.drawLine(sx, sy, ex, ey, edgePaint)
                }
                EdgeStyle.ORTHOGONAL -> {
                    val path = Path().apply {
                        moveTo(sx, sy)
                        if (verticalFlow) {
                            val my = (sy + ey) / 2f
                            lineTo(sx, my)
                            lineTo(ex, my)
                            lineTo(ex, ey)
                        } else {
                            val mx = (sx + ex) / 2f
                            lineTo(mx, sy)
                            lineTo(mx, ey)
                            lineTo(ex, ey)
                        }
                    }
                    c.drawPath(path, edgePaint)
                }
                EdgeStyle.ROUNDED_ORTHOGONAL -> {
                    val dx = ex - sx
                    val dy = ey - sy
                    val r = min(14f, min(abs(dx) * 0.45f, abs(dy) * 0.45f))
                    val path = Path().apply {
                        moveTo(sx, sy)
                        if (r < 1.5f) {
                            lineTo(ex, ey)
                        } else if (verticalFlow) {
                            val my = (sy + ey) / 2f
                            val syDir = sign(dy)
                            val sxDir = sign(dx)
                            lineTo(sx, my - syDir * r)
                            quadTo(sx, my, sx + sxDir * r, my)
                            lineTo(ex - sxDir * r, my)
                            quadTo(ex, my, ex, my + syDir * r)
                            lineTo(ex, ey)
                        } else {
                            val mx = (sx + ex) / 2f
                            val sxDir = sign(dx)
                            val syDir = sign(dy)
                            lineTo(mx - sxDir * r, sy)
                            quadTo(mx, sy, mx, sy + syDir * r)
                            lineTo(mx, ey - syDir * r)
                            quadTo(mx, ey, mx + sxDir * r, ey)
                            lineTo(ex, ey)
                        }
                    }
                    c.drawPath(path, edgePaint)
                }
                EdgeStyle.ORGANIC_TAPERED -> {
                    val startHalf = edgeWidth * if (isPrimary) 1.55f else 0.95f
                    val endHalf = (edgeWidth * 0.42f).coerceAtLeast(0.9f)
                    if (hypot(ex - sx, ey - sy) < 4f) {
                        c.drawLine(sx, sy, ex, ey, edgePaint)
                        return
                    }
                    fillPaint.color = color
                    val path = Path().apply {
                        if (verticalFlow) {
                            val my = (sy + ey) / 2f
                            moveTo(sx - startHalf, sy)
                            cubicTo(sx - startHalf * 0.65f, my, ex - endHalf, my, ex - endHalf, ey)
                            lineTo(ex + endHalf, ey)
                            cubicTo(ex + endHalf, my, sx + startHalf * 0.65f, my, sx + startHalf, sy)
                            close()
                        } else {
                            val mx = (sx + ex) / 2f
                            moveTo(sx, sy - startHalf)
                            cubicTo(mx, sy - startHalf * 0.65f, mx, ey - endHalf, ex, ey - endHalf)
                            lineTo(ex, ey + endHalf)
                            cubicTo(mx, ey + endHalf, mx, sy + startHalf * 0.65f, sx, sy + startHalf)
                            close()
                        }
                    }
                    c.drawPath(path, fillPaint)
                }
                EdgeStyle.CURVED_BEZIER -> {
                    val path = Path().apply {
                        moveTo(sx, sy)
                        if (verticalFlow) {
                            val my = (sy + ey) / 2f
                            cubicTo(sx, my, ex, my, ex, ey)
                        } else {
                            val mx = (sx + ex) / 2f
                            cubicTo(mx, sy, mx, ey, ex, ey)
                        }
                    }
                    c.drawPath(path, edgePaint)
                }
            }
        }

        // Eixos estruturais sem cruzamentos
        if (rootNode != null) {
            when (doc.layout) {
                MindMapLayoutType.FISHBONE -> {
                    val minX = layout.nodes.minOfOrNull { it.x } ?: 0f
                    val spineY = rootNode.y + rootNode.height / 2f
                    edgePaint.color = rootNode.effectiveBranchColor
                    edgePaint.strokeWidth = edgeWidth * 1.45f
                    c.drawLine(minX - 24f, spineY, rootNode.x, spineY, edgePaint)
                }
                MindMapLayoutType.TIMELINE -> {
                    val milestones = layout.nodes.filter { it.depth == 1 }
                    if (milestones.isNotEmpty()) {
                        val spineY = rootNode.y + rootNode.height / 2f
                        val startX = rootNode.x + rootNode.width
                        val endX = milestones.maxOf { it.x + it.width / 2f } + 18f
                        edgePaint.color = rootNode.effectiveBranchColor
                        edgePaint.strokeWidth = edgeWidth * 1.35f
                        c.drawLine(startX, spineY, endX, spineY, edgePaint)
                    }
                }
                MindMapLayoutType.MATRIX -> {
                    if (matrixHasTwoCols) {
                        val cells = layout.nodes.filter { it.depth == 1 }
                        val trunkX = rootNode.x + rootNode.width / 2f
                        val startY = rootNode.y + rootNode.height
                        val endY = cells.maxOf { it.y + it.height / 2f }
                        edgePaint.color = rootNode.effectiveBranchColor
                        edgePaint.strokeWidth = edgeWidth * 1.15f
                        c.drawLine(trunkX, startY, trunkX, endY, edgePaint)
                    }
                }
                else -> Unit
            }
        }

        layout.nodes.forEach { p ->
            if (p.parentId == null) return@forEach
            val col = p.effectiveBranchColor
            if (p.side == 3) {
                val isAbove = (p.y + p.height / 2f) < (p.parentY + p.parentH / 2f)
                val sx = p.parentX + 12f
                val sy = if (isAbove) p.parentY else p.parentY + p.parentH
                val ex = p.x
                val ey = p.y + p.height / 2f
                edgePaint.color = col
                edgePaint.strokeWidth = edgeWidth
                val path = Path().apply {
                    moveTo(sx, sy)
                    when (edgeStyle) {
                        EdgeStyle.STRAIGHT, EdgeStyle.ORTHOGONAL -> {
                            lineTo(sx, ey)
                            lineTo(ex, ey)
                        }
                        EdgeStyle.ROUNDED_ORTHOGONAL -> {
                            val r = min(10f, min(abs(ex - sx), abs(ey - sy)) * 0.5f)
                            if (r > 1f) {
                                lineTo(sx, ey - sign(ey - sy) * r)
                                quadTo(sx, ey, sx + sign(ex - sx) * r, ey)
                            } else {
                                lineTo(sx, ey)
                            }
                            lineTo(ex, ey)
                        }
                        EdgeStyle.CURVED_BEZIER, EdgeStyle.ORGANIC_TAPERED -> {
                            quadTo(sx, ey, ex, ey)
                        }
                    }
                }
                c.drawPath(path, edgePaint)
                return@forEach
            }
            if (doc.layout == MindMapLayoutType.TIMELINE && p.depth == 1 && rootNode != null) {
                val spineY = rootNode.y + rootNode.height / 2f
                val anchorX = p.x + p.width / 2f
                val targetY = if (p.side < 0) p.y + p.height else p.y
                drawBitmapStyledEdge(anchorX, spineY, anchorX, targetY, true, col, true)
                fillPaint.color = col
                c.drawCircle(anchorX, spineY, max(5.5f, edgeWidth * 2.1f), fillPaint)
                return@forEach
            }
            if (doc.layout == MindMapLayoutType.MATRIX && p.depth == 1 && matrixHasTwoCols && rootNode != null) {
                val trunkX = rootNode.x + rootNode.width / 2f
                val ey = p.y + p.height / 2f
                val ex = if (p.side < 0) p.x + p.width else p.x
                drawBitmapStyledEdge(trunkX, ey, ex, ey, false, col, true)
                fillPaint.color = col
                c.drawCircle(trunkX, ey, max(4f, edgeWidth * 1.4f), fillPaint)
                return@forEach
            }
            val sx: Float
            val sy: Float
            val ex: Float
            val ey: Float
            val verticalFlow: Boolean
            when {
                doc.layout == MindMapLayoutType.VERTICAL_DOWN ||
                    doc.layout == MindMapLayoutType.HIERARCHY_TREE ||
                    doc.layout == MindMapLayoutType.ORG_CHART ||
                    doc.layout == MindMapLayoutType.COMPARISON ||
                    doc.layout == MindMapLayoutType.MATRIX -> {
                    sx = p.parentX + p.parentW / 2f
                    sy = p.parentY + p.parentH
                    ex = p.x + p.width / 2f
                    ey = p.y
                    verticalFlow = true
                }
                doc.layout == MindMapLayoutType.FISHBONE -> {
                    if (p.depth == 1) {
                        val rootX = rootNode?.x ?: p.parentX
                        val gapToRoot = (rootX - (p.x + p.width)).coerceAtLeast(16f)
                        sx = min(rootX - 14f, p.x + p.width + min(38f, gapToRoot * 0.42f))
                        sy = p.parentY + p.parentH / 2f
                        ex = p.x + p.width / 2f
                        ey = if (p.side < 0) p.y + p.height else p.y
                        verticalFlow = true
                    } else {
                        sx = p.parentX + p.parentW / 2f
                        sy = p.parentY + p.parentH / 2f
                        ex = p.x + p.width
                        ey = p.y + p.height / 2f
                        verticalFlow = false
                    }
                }
                else -> {
                    val parentCenterX = p.parentX + p.parentW / 2f
                    val childCenterX = p.x + p.width / 2f
                    if (childCenterX >= parentCenterX) {
                        sx = p.parentX + p.parentW
                        ex = p.x
                    } else {
                        sx = p.parentX
                        ex = p.x + p.width
                    }
                    sy = p.parentY + p.parentH / 2f
                    ey = p.y + p.height / 2f
                    verticalFlow = false
                }
            }
            drawBitmapStyledEdge(sx, sy, ex, ey, verticalFlow, col, p.depth == 1)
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
