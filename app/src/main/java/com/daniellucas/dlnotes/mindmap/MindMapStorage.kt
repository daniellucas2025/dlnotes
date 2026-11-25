package com.daniellucas.dlnotes.mindmap

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistência segura e versionada dos mapas mentais.
 * - Serialização JSON própria sem dependências extras.
 * - Salvamento atômico em arquivo temporário para recuperação após encerramento inesperado.
 * - Snapshots locais de histórico recente para recuperação de versões anteriores.
 */
object MindMapStorage {

    fun toJson(doc: MindMapDocument): String {
        return JSONObject().apply {
            put("id", doc.id)
            put("schemaVersion", doc.schemaVersion)
            put("title", doc.title)
            put("layout", doc.layout.name)
            put("theme", themeToJson(doc.theme))
            put("root", nodeToJson(doc.root))
            put("crossConnections", JSONArray().apply {
                doc.crossConnections.forEach { put(crossToJson(it)) }
            })
            put("boundaries", JSONArray().apply {
                doc.boundaries.forEach { put(boundaryToJson(it)) }
            })
            put("summaries", JSONArray().apply {
                doc.summaries.forEach { put(summaryToJson(it)) }
            })
            put("floatingBoxes", JSONArray().apply {
                doc.floatingBoxes.forEach { put(floatingBoxToJson(it)) }
            })
            put("inkStrokes", JSONArray().apply {
                doc.inkStrokes.forEach { put(inkStrokeToJson(it)) }
            })
            put("createdAt", doc.createdAt)
            put("updatedAt", doc.updatedAt)
        }.toString()
    }

    fun fromJson(raw: String): MindMapDocument? {
        if (raw.isBlank()) return null
        return runCatching {
            val o = JSONObject(raw)
            val layout = o.optString("layout", MindMapLayoutType.CLASSIC.name)
                .let { runCatching { MindMapLayoutType.valueOf(it) }.getOrDefault(MindMapLayoutType.CLASSIC) }
            val theme = o.optJSONObject("theme")?.let(::jsonToTheme) ?: MindMapThemeConfig()
            val root = o.optJSONObject("root")?.let(::jsonToNode) ?: MindMapDocument().root
            val cross = o.optJSONArray("crossConnections")?.let { arr ->
                List(arr.length()) { jsonToCross(arr.getJSONObject(it)) }
            } ?: emptyList()
            val boundaries = o.optJSONArray("boundaries")?.let { arr ->
                List(arr.length()) { jsonToBoundary(arr.getJSONObject(it)) }
            } ?: emptyList()
            val summaries = o.optJSONArray("summaries")?.let { arr ->
                List(arr.length()) { jsonToSummary(arr.getJSONObject(it)) }
            } ?: emptyList()
            val boxes = o.optJSONArray("floatingBoxes")?.let { arr ->
                List(arr.length()) { jsonToFloatingBox(arr.getJSONObject(it)) }
            } ?: emptyList()
            val strokes = o.optJSONArray("inkStrokes")?.let { arr ->
                List(arr.length()) { jsonToInkStroke(arr.getJSONObject(it)) }
            } ?: emptyList()

            MindMapDocument(
                id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                schemaVersion = o.optInt("schemaVersion", 1),
                title = o.optString("title", "Mapa Mental"),
                layout = layout,
                theme = theme,
                root = root,
                crossConnections = cross,
                boundaries = boundaries,
                summaries = summaries,
                floatingBoxes = boxes,
                inkStrokes = strokes,
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            )
        }.getOrNull()
    }

    private fun recoveryDir(ctx: Context): File = File(ctx.filesDir, "mindmaps_recovery").apply { mkdirs() }
    private fun versionsDir(ctx: Context, mapId: String): File = File(ctx.filesDir, "mindmaps_versions/$mapId").apply { mkdirs() }

    /** Salva rascunho atômico para recuperação caso o app feche inesperadamente. */
    fun saveCrashRecoveryDraft(ctx: Context, doc: MindMapDocument) {
        runCatching {
            val dir = recoveryDir(ctx)
            val target = File(dir, "${doc.id}.json")
            val tmp = File(dir, "${doc.id}.json.tmp")
            tmp.writeText(toJson(doc), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun loadCrashRecoveryDraft(ctx: Context, mapId: String): MindMapDocument? {
        return runCatching {
            val f = File(recoveryDir(ctx), "$mapId.json")
            if (!f.exists()) null else fromJson(f.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun clearCrashRecoveryDraft(ctx: Context, mapId: String) {
        runCatching {
            File(recoveryDir(ctx), "$mapId.json").delete()
            File(recoveryDir(ctx), "$mapId.json.tmp").delete()
        }
    }

    /** Salva uma versão nomeada/automática no histórico local (mantém até 15 versões). */
    fun saveVersionSnapshot(ctx: Context, doc: MindMapDocument) {
        runCatching {
            val dir = versionsDir(ctx, doc.id)
            val file = File(dir, "rev_${System.currentTimeMillis()}.json")
            file.writeText(toJson(doc), Charsets.UTF_8)
            val all = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            all.drop(15).forEach { it.delete() }
        }
    }

    fun listVersionSnapshots(ctx: Context, mapId: String): List<Pair<Long, MindMapDocument>> {
        val dir = versionsDir(ctx, mapId)
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { f ->
                val doc = fromJson(runCatching { f.readText(Charsets.UTF_8) }.getOrNull().orEmpty())
                if (doc != null) f.lastModified() to doc else null
            } ?: emptyList()
    }

    private fun themeToJson(t: MindMapThemeConfig) = JSONObject().apply {
        put("preset", t.preset.name)
        put("isDark", t.isDark)
        put("canvasBgColor", t.canvasBgColor)
        put("defaultEdgeStyle", t.defaultEdgeStyle.name)
        put("defaultEdgeWidth", t.defaultEdgeWidth.toDouble())
        put("paletteColors", JSONArray(t.paletteColors))
        put("shadowEnabled", t.shadowEnabled)
        put("nodeSpacingH", t.nodeSpacingH.toDouble())
        put("nodeSpacingV", t.nodeSpacingV.toDouble())
    }

    private fun jsonToTheme(o: JSONObject): MindMapThemeConfig {
        val preset = runCatching { MindMapThemePreset.valueOf(o.optString("preset")) }
            .getOrDefault(MindMapThemePreset.ONE_UI_BLUE)
        val edgeStyle = runCatching { EdgeStyle.valueOf(o.optString("defaultEdgeStyle")) }
            .getOrDefault(EdgeStyle.CURVED_BEZIER)
        val pal = o.optJSONArray("paletteColors")?.let { arr ->
            List(arr.length()) { arr.getInt(it) }.ifEmpty { DefaultBranchPalette }
        } ?: DefaultBranchPalette
        return MindMapThemeConfig(
            preset = preset,
            isDark = o.optBoolean("isDark", false),
            canvasBgColor = o.optInt("canvasBgColor", 0xFFF8FAFC.toInt()),
            defaultEdgeStyle = edgeStyle,
            defaultEdgeWidth = o.optDouble("defaultEdgeWidth", 2.8).toFloat(),
            paletteColors = pal,
            shadowEnabled = o.optBoolean("shadowEnabled", true),
            nodeSpacingH = o.optDouble("nodeSpacingH", 64.0).toFloat(),
            nodeSpacingV = o.optDouble("nodeSpacingV", 24.0).toFloat(),
        )
    }

    private fun styleToJson(s: NodeStyle) = JSONObject().apply {
        if (s.fillColor != null) put("fillColor", s.fillColor)
        if (s.borderColor != null) put("borderColor", s.borderColor)
        put("borderWidthDp", s.borderWidthDp.toDouble())
        if (s.branchColor != null) put("branchColor", s.branchColor)
        if (s.textColor != null) put("textColor", s.textColor)
        put("fontSizeSp", s.fontSizeSp.toDouble())
        put("bold", s.bold)
        put("italic", s.italic)
        put("underline", s.underline)
        put("fontFamily", s.fontFamily)
        put("alignment", s.alignment.name)
        put("shape", s.shape.name)
        put("alpha", s.alpha.toDouble())
        put("elevationDp", s.elevationDp.toDouble())
        put("paddingH", s.paddingH.toDouble())
        put("paddingV", s.paddingV.toDouble())
        if (s.fixedWidthDp != null) put("fixedWidthDp", s.fixedWidthDp.toDouble())
        if (s.fixedHeightDp != null) put("fixedHeightDp", s.fixedHeightDp.toDouble())
        if (s.preferredSide != 0) put("preferredSide", s.preferredSide)
    }

    private fun jsonToStyle(o: JSONObject) = NodeStyle(
        fillColor = if (o.has("fillColor") && !o.isNull("fillColor")) o.optInt("fillColor") else null,
        borderColor = if (o.has("borderColor") && !o.isNull("borderColor")) o.optInt("borderColor") else null,
        borderWidthDp = o.optDouble("borderWidthDp", 1.6).toFloat(),
        branchColor = if (o.has("branchColor") && !o.isNull("branchColor")) o.optInt("branchColor") else null,
        textColor = if (o.has("textColor") && !o.isNull("textColor")) o.optInt("textColor") else null,
        fontSizeSp = o.optDouble("fontSizeSp", 14.0).toFloat(),
        bold = o.optBoolean("bold", false),
        italic = o.optBoolean("italic", false),
        underline = o.optBoolean("underline", false),
        fontFamily = o.optString("fontFamily", "DEFAULT"),
        alignment = runCatching { NodeAlignment.valueOf(o.optString("alignment")) }.getOrDefault(NodeAlignment.CENTER),
        shape = runCatching { NodeShape.valueOf(o.optString("shape")) }.getOrDefault(NodeShape.ROUNDED_RECT),
        alpha = o.optDouble("alpha", 1.0).toFloat(),
        elevationDp = o.optDouble("elevationDp", 2.0).toFloat(),
        paddingH = o.optDouble("paddingH", 16.0).toFloat(),
        paddingV = o.optDouble("paddingV", 10.0).toFloat(),
        fixedWidthDp = if (o.has("fixedWidthDp") && !o.isNull("fixedWidthDp")) o.optDouble("fixedWidthDp").toFloat() else null,
        fixedHeightDp = if (o.has("fixedHeightDp") && !o.isNull("fixedHeightDp")) o.optDouble("fixedHeightDp").toFloat() else null,
        preferredSide = o.optInt("preferredSide", 0),
    )

    private fun taskToJson(t: NodeTaskInfo) = JSONObject().apply {
        put("isTask", t.isTask)
        put("completed", t.completed)
        put("priority", t.priority)
        put("progress", t.progress)
        if (t.startDateMs != null) put("startDateMs", t.startDateMs)
        if (t.dueDateMs != null) put("dueDateMs", t.dueDateMs)
        if (t.completedAtMs != null) put("completedAtMs", t.completedAtMs)
        put("progressMarker", t.progressMarker)
    }

    private fun jsonToTask(o: JSONObject) = NodeTaskInfo(
        isTask = o.optBoolean("isTask", true),
        completed = o.optBoolean("completed", false),
        priority = o.optInt("priority", 0),
        progress = o.optInt("progress", 0),
        startDateMs = if (o.has("startDateMs") && !o.isNull("startDateMs")) o.optLong("startDateMs") else null,
        dueDateMs = if (o.has("dueDateMs") && !o.isNull("dueDateMs")) o.optLong("dueDateMs") else null,
        completedAtMs = if (o.has("completedAtMs") && !o.isNull("completedAtMs")) o.optLong("completedAtMs") else null,
        progressMarker = o.optString("progressMarker", ""),
    )

    private fun attachToJson(a: NodeAttachmentRef) = JSONObject().apply {
        put("id", a.id)
        put("kind", a.kind)
        put("label", a.label)
        put("uriOrPath", a.uriOrPath)
        if (a.linkedNoteId != null) put("linkedNoteId", a.linkedNoteId)
    }

    private fun jsonToAttach(o: JSONObject) = NodeAttachmentRef(
        id = o.optString("id"),
        kind = o.optString("kind", "FILE"),
        label = o.optString("label", "Anexo"),
        uriOrPath = o.optString("uriOrPath", ""),
        linkedNoteId = if (o.has("linkedNoteId") && !o.isNull("linkedNoteId")) o.optString("linkedNoteId") else null,
    )

    private fun nodeToJson(n: MindMapNode): JSONObject = JSONObject().apply {
        put("id", n.id)
        put("text", n.text)
        put("noteBody", n.noteBody)
        put("comments", JSONArray(n.comments))
        put("tags", JSONArray(n.tags))
        put("markers", JSONArray(n.markers))
        put("emojis", JSONArray(n.emojis))
        put("stickers", JSONArray(n.stickers))
        if (n.iconName != null) put("iconName", n.iconName)
        put("collapsed", n.collapsed)
        put("style", styleToJson(n.style))
        if (n.task != null) put("task", taskToJson(n.task))
        put("attachments", JSONArray().apply { n.attachments.forEach { put(attachToJson(it)) } })
        put("manualOffsetX", n.manualOffsetX.toDouble())
        put("manualOffsetY", n.manualOffsetY.toDouble())
        put("children", JSONArray().apply { n.children.forEach { put(nodeToJson(it)) } })
    }

    private fun jsonToNode(o: JSONObject): MindMapNode {
        val comments = o.optJSONArray("comments")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList()
        val tags = o.optJSONArray("tags")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList()
        val markers = o.optJSONArray("markers")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList()
        val emojis = o.optJSONArray("emojis")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList()
        val stickers = o.optJSONArray("stickers")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList()
        val attaches = o.optJSONArray("attachments")?.let { a -> List(a.length()) { jsonToAttach(a.getJSONObject(it)) } } ?: emptyList()
        val children = o.optJSONArray("children")?.let { a -> List(a.length()) { jsonToNode(a.getJSONObject(it)) } } ?: emptyList()
        return MindMapNode(
            id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
            text = o.optString("text", ""),
            noteBody = o.optString("noteBody", ""),
            comments = comments,
            tags = tags,
            markers = markers,
            emojis = emojis,
            stickers = stickers,
            iconName = if (o.has("iconName") && !o.isNull("iconName")) o.optString("iconName") else null,
            collapsed = o.optBoolean("collapsed", false),
            style = o.optJSONObject("style")?.let(::jsonToStyle) ?: NodeStyle(),
            task = o.optJSONObject("task")?.let(::jsonToTask),
            attachments = attaches,
            manualOffsetX = o.optDouble("manualOffsetX", 0.0).toFloat(),
            manualOffsetY = o.optDouble("manualOffsetY", 0.0).toFloat(),
            children = children,
        )
    }

    private fun crossToJson(c: CrossConnection) = JSONObject().apply {
        put("id", c.id)
        put("fromNodeId", c.fromNodeId)
        put("toNodeId", c.toNodeId)
        put("label", c.label)
        put("color", c.color)
        put("dashed", c.dashed)
        put("controlOffsetX", c.controlOffsetX.toDouble())
        put("controlOffsetY", c.controlOffsetY.toDouble())
    }

    private fun jsonToCross(o: JSONObject) = CrossConnection(
        id = o.optString("id"),
        fromNodeId = o.optString("fromNodeId"),
        toNodeId = o.optString("toNodeId"),
        label = o.optString("label", ""),
        color = o.optInt("color", 0xFF7C3AED.toInt()),
        dashed = o.optBoolean("dashed", true),
        controlOffsetX = o.optDouble("controlOffsetX", 0.0).toFloat(),
        controlOffsetY = o.optDouble("controlOffsetY", -60.0).toFloat(),
    )

    private fun boundaryToJson(b: NodeBoundary) = JSONObject().apply {
        put("id", b.id)
        put("nodeIds", JSONArray(b.nodeIds))
        put("label", b.label)
        put("color", b.color)
        put("fillAlpha", b.fillAlpha.toDouble())
    }

    private fun jsonToBoundary(o: JSONObject) = NodeBoundary(
        id = o.optString("id"),
        nodeIds = o.optJSONArray("nodeIds")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList(),
        label = o.optString("label", ""),
        color = o.optInt("color", 0xFF2563EB.toInt()),
        fillAlpha = o.optDouble("fillAlpha", 0.12).toFloat(),
    )

    private fun summaryToJson(s: BranchSummary) = JSONObject().apply {
        put("id", s.id)
        put("parentNodeId", s.parentNodeId)
        put("childIds", JSONArray(s.childIds))
        put("label", s.label)
        put("color", s.color)
    }

    private fun jsonToSummary(o: JSONObject) = BranchSummary(
        id = o.optString("id"),
        parentNodeId = o.optString("parentNodeId"),
        childIds = o.optJSONArray("childIds")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList(),
        label = o.optString("label", "Resumo"),
        color = o.optInt("color", 0xFF059669.toInt()),
    )

    private fun floatingBoxToJson(f: FloatingTextBox) = JSONObject().apply {
        put("id", f.id)
        put("text", f.text)
        put("x", f.x.toDouble())
        put("y", f.y.toDouble())
        put("bgColor", f.bgColor)
        put("textColor", f.textColor)
    }

    private fun jsonToFloatingBox(o: JSONObject) = FloatingTextBox(
        id = o.optString("id"),
        text = o.optString("text", ""),
        x = o.optDouble("x", 120.0).toFloat(),
        y = o.optDouble("y", 120.0).toFloat(),
        bgColor = o.optInt("bgColor", 0xFFFFF59D.toInt()),
        textColor = o.optInt("textColor", 0xFF1E293B.toInt()),
    )

    private fun inkStrokeToJson(s: MindMapInkStroke) = JSONObject().apply {
        put("id", s.id)
        put("color", s.color)
        put("width", s.width.toDouble())
        put("penTypeName", s.penTypeName)
        put("alpha", s.alpha.toDouble())
        put("points", JSONArray().apply {
            s.points.forEach { p ->
                put(JSONObject().put("x", p.x.toDouble()).put("y", p.y.toDouble()).put("p", p.pressure.toDouble()))
            }
        })
    }

    private fun jsonToInkStroke(o: JSONObject): MindMapInkStroke {
        val pts = o.optJSONArray("points")?.let { arr ->
            List(arr.length()) { idx ->
                val p = arr.getJSONObject(idx)
                MindMapInkPoint(
                    x = p.optDouble("x", 0.0).toFloat(),
                    y = p.optDouble("y", 0.0).toFloat(),
                    pressure = p.optDouble("p", 0.5).toFloat(),
                )
            }
        } ?: emptyList()
        return MindMapInkStroke(
            id = o.optString("id"),
            points = pts,
            color = o.optInt("color", 0xFF2563EB.toInt()),
            width = o.optDouble("width", 4.0).toFloat(),
            penTypeName = o.optString("penTypeName", "BALLPOINT"),
            alpha = o.optDouble("alpha", 1.0).toFloat(),
        )
    }
}
