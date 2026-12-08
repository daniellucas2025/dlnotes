package com.daniellucas.dlnotes.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

data class PdfPageSpec(val srcPage: Int, val rotation: Int = 0)

sealed class NoteAttachment {
    abstract val id: String
    data class ImageItem(
        override val id: String = UUID.randomUUID().toString(),
        val path: String,
        val widthFraction: Float = 0.85f,
        val align: Int = 1, // 0 = Esquerda, 1 = Centro, 2 = Direita
        val pageIndex: Int = 0,
        val xNorm: Float = 0.08f,
        val yNorm: Float = 0.12f,
    ) : NoteAttachment()
    data class PdfItem(
        override val id: String = UUID.randomUUID().toString(),
        val path: String,
        val name: String,
        val pages: List<PdfPageSpec> = emptyList(),
        val scrollHorizontal: Boolean = false,
        val twoPageSpread: Boolean = false,
        val colorFilterMode: Int = 0,
    ) : NoteAttachment()
    data class AudioItem(override val id: String = UUID.randomUUID().toString(), val path: String, val name: String) : NoteAttachment()
    data class CheckItem(override val id: String = UUID.randomUUID().toString(), val text: String, val done: Boolean = false) : NoteAttachment()
    data class TextBoxItem(
        override val id: String = UUID.randomUUID().toString(),
        val pageIndex: Int = 0,
        val xNorm: Float = 0.1f,
        val yNorm: Float = 0.15f,
        val text: String = "",
        val title: String = "",
        val collapsed: Boolean = false,
        val bgColor: Int = 0xFFFFF59D.toInt(),
        val textColor: Int = 0xFF1E1E1E.toInt(),
        val fontSizeSp: Float = 15f,
    ) : NoteAttachment()
    data class StickerItem(
        override val id: String = UUID.randomUUID().toString(),
        val pageIndex: Int = 0,
        val xNorm: Float = 0.4f,
        val yNorm: Float = 0.2f,
        val kind: String = "IMPORTANTE",
        val color: Int = 0xFFEF4444.toInt(),
        val sizeDp: Float = 64f,
    ) : NoteAttachment()
    data class LinkItem(
        override val id: String = UUID.randomUUID().toString(),
        val pageIndex: Int = 0,
        val xNorm: Float = 0.12f,
        val yNorm: Float = 0.2f,
        val label: String = "Link",
        val targetNoteId: String? = null,
        val targetPageIndex: Int? = null,
    ) : NoteAttachment()
    data class StudyTapeItem(
        override val id: String = UUID.randomUUID().toString(),
        val pageIndex: Int = 0,
        val xNorm: Float = 0.15f,
        val yNorm: Float = 0.25f,
        val widthNorm: Float = 0.34f,
        val heightDp: Float = 28f,
        val color: Int = 0xFFEC4899.toInt(),
        val pattern: String = "SOLID", // "SOLID" | "STRIPED" | "DOTS" | "GRADIENT"
        val revealed: Boolean = false,
    ) : NoteAttachment()
    data class PageOrderItem(
        override val id: String = "page_order",
        val pages: List<Int> = listOf(0),
    ) : NoteAttachment()
    data class TableItem(
        override val id: String = UUID.randomUUID().toString(),
        val pageIndex: Int = 0,
        val rows: List<List<String>> = listOf(listOf("Coluna 1", "Coluna 2", "Coluna 3"), listOf("", "", ""), listOf("", "", "")),
        val title: String = "",
        val xNorm: Float = 0.04f,
        val yNorm: Float = 0.08f,
        val widthFraction: Float = 0.92f,
        val colWeights: List<Float> = emptyList(),
        val rowHeights: List<Float> = emptyList(),
        val styleTheme: String = "BLUE",
    ) : NoteAttachment()
}

fun serializeAttachments(list: List<NoteAttachment>): String {
    if (list.isEmpty()) return ""
    val arr = JSONArray()
    for (a in list) {
        val o = JSONObject().put("id", a.id)
        when (a) {
            is NoteAttachment.ImageItem -> o.put("type", "image")
                .put("path", a.path)
                .put("wf", a.widthFraction.toDouble())
                .put("al", a.align)
                .put("page", a.pageIndex)
                .put("x", a.xNorm.toDouble())
                .put("y", a.yNorm.toDouble())
            is NoteAttachment.PdfItem -> {
                o.put("type", "pdf").put("path", a.path).put("name", a.name)
                    .put("sh", a.scrollHorizontal)
                    .put("tps", a.twoPageSpread)
                    .put("cfm", a.colorFilterMode)
                if (a.pages.isNotEmpty()) {
                    val pa = JSONArray()
                    for (pg in a.pages) pa.put("${pg.srcPage}:${pg.rotation}")
                    o.put("pages", pa)
                }
            }
            is NoteAttachment.AudioItem -> o.put("type", "audio").put("path", a.path).put("name", a.name)
            is NoteAttachment.CheckItem -> o.put("type", "check").put("text", a.text).put("done", a.done)
            is NoteAttachment.TextBoxItem -> o.put("type", "textbox")
                .put("page", a.pageIndex)
                .put("x", a.xNorm.toDouble())
                .put("y", a.yNorm.toDouble())
                .put("text", a.text)
                .put("title", a.title)
                .put("collapsed", a.collapsed)
                .put("bg", a.bgColor)
                .put("fg", a.textColor)
                .put("fs", a.fontSizeSp.toDouble())
            is NoteAttachment.StickerItem -> o.put("type", "sticker")
                .put("page", a.pageIndex)
                .put("x", a.xNorm.toDouble())
                .put("y", a.yNorm.toDouble())
                .put("kind", a.kind)
                .put("color", a.color)
                .put("sz", a.sizeDp.toDouble())
            is NoteAttachment.LinkItem -> o.put("type", "link")
                .put("page", a.pageIndex)
                .put("x", a.xNorm.toDouble())
                .put("y", a.yNorm.toDouble())
                .put("label", a.label)
                .apply {
                    a.targetNoteId?.let { put("tnid", it) }
                    a.targetPageIndex?.let { put("tpg", it) }
                }
            is NoteAttachment.StudyTapeItem -> o.put("type", "tape")
                .put("page", a.pageIndex)
                .put("x", a.xNorm.toDouble())
                .put("y", a.yNorm.toDouble())
                .put("wn", a.widthNorm.toDouble())
                .put("hd", a.heightDp.toDouble())
                .put("color", a.color)
                .put("pat", a.pattern)
                .put("rev", a.revealed)
            is NoteAttachment.PageOrderItem -> {
                val pa = JSONArray()
                for (p in a.pages) pa.put(p)
                o.put("type", "page_order").put("pages", pa)
            }
            is NoteAttachment.TableItem -> {
                val ra = JSONArray()
                for (row in a.rows) {
                    val ca = JSONArray()
                    for (cell in row) ca.put(cell)
                    ra.put(ca)
                }
                val cw = JSONArray()
                for (w in a.colWeights) cw.put(w.toDouble())
                val rh = JSONArray()
                for (h in a.rowHeights) rh.put(h.toDouble())
                o.put("type", "table")
                    .put("page", a.pageIndex)
                    .put("title", a.title)
                    .put("rows", ra)
                    .put("x", a.xNorm.toDouble())
                    .put("y", a.yNorm.toDouble())
                    .put("wf", a.widthFraction.toDouble())
                    .put("cw", cw)
                    .put("rh", rh)
                    .put("theme", a.styleTheme)
            }
        }
        arr.put(o)
    }
    return arr.toString()
}

fun deserializeAttachments(json: String): List<NoteAttachment> {
    if (json.isBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id", UUID.randomUUID().toString())
                when (o.optString("type")) {
                    "image" -> add(NoteAttachment.ImageItem(
                        id = id,
                        path = o.getString("path"),
                        widthFraction = o.optDouble("wf", 0.85).toFloat().coerceIn(0.18f, 1f),
                        align = o.optInt("al", 1).coerceIn(0, 2),
                        pageIndex = o.optInt("page", 0),
                        xNorm = o.optDouble("x", 0.08).toFloat().coerceIn(0f, 0.9f),
                        yNorm = o.optDouble("y", 0.12).toFloat().coerceIn(0f, 0.9f),
                    ))
                    "pdf" -> {
                        val pa = o.optJSONArray("pages")
                        val pages = if (pa == null) emptyList() else buildList {
                            for (j in 0 until pa.length()) {
                                val parts = pa.optString(j).split(":")
                                val src = parts.getOrNull(0)?.toIntOrNull() ?: continue
                                val rot = parts.getOrNull(1)?.toIntOrNull() ?: 0
                                add(PdfPageSpec(src, rot))
                            }
                        }
                        add(NoteAttachment.PdfItem(
                            id = id,
                            path = o.getString("path"),
                            name = o.optString("name", "Documento.pdf"),
                            pages = pages,
                            scrollHorizontal = o.optBoolean("sh", false),
                            twoPageSpread = o.optBoolean("tps", false),
                            colorFilterMode = o.optInt("cfm", 0),
                        ))
                    }
                    "audio" -> add(NoteAttachment.AudioItem(id, o.getString("path"), o.optString("name", "Áudio")))
                    "check" -> add(NoteAttachment.CheckItem(id, o.optString("text", ""), o.optBoolean("done", false)))
                    "textbox" -> add(NoteAttachment.TextBoxItem(
                        id = id,
                        pageIndex = o.optInt("page", 0),
                        xNorm = o.optDouble("x", 0.1).toFloat().coerceIn(0f, 0.92f),
                        yNorm = o.optDouble("y", 0.15).toFloat().coerceIn(0f, 0.92f),
                        text = o.optString("text", ""),
                        title = o.optString("title", ""),
                        collapsed = o.optBoolean("collapsed", false),
                        bgColor = o.optInt("bg", 0xFFFFF59D.toInt()),
                        textColor = o.optInt("fg", 0xFF1E1E1E.toInt()),
                        fontSizeSp = o.optDouble("fs", 15.0).toFloat().coerceIn(10f, 36f),
                    ))
                    "sticker" -> add(NoteAttachment.StickerItem(
                        id = id,
                        pageIndex = o.optInt("page", 0),
                        xNorm = o.optDouble("x", 0.4).toFloat().coerceIn(0f, 0.92f),
                        yNorm = o.optDouble("y", 0.2).toFloat().coerceIn(0f, 0.92f),
                        kind = o.optString("kind", "IMPORTANTE"),
                        color = o.optInt("color", 0xFFEF4444.toInt()),
                        sizeDp = o.optDouble("sz", 64.0).toFloat().coerceIn(36f, 140f),
                    ))
                    "link" -> add(NoteAttachment.LinkItem(
                        id = id,
                        pageIndex = o.optInt("page", 0),
                        xNorm = o.optDouble("x", 0.12).toFloat().coerceIn(0f, 0.92f),
                        yNorm = o.optDouble("y", 0.2).toFloat().coerceIn(0f, 0.92f),
                        label = o.optString("label", "Link"),
                        targetNoteId = o.optString("tnid").takeIf { it.isNotBlank() },
                        targetPageIndex = if (o.has("tpg")) o.optInt("tpg") else null,
                    ))
                    "tape" -> add(NoteAttachment.StudyTapeItem(
                        id = id,
                        pageIndex = o.optInt("page", 0),
                        xNorm = o.optDouble("x", 0.15).toFloat().coerceIn(0f, 0.92f),
                        yNorm = o.optDouble("y", 0.25).toFloat().coerceIn(0f, 0.92f),
                        widthNorm = o.optDouble("wn", 0.34).toFloat().coerceIn(0.10f, 0.90f),
                        heightDp = o.optDouble("hd", 28.0).toFloat().coerceIn(16f, 96f),
                        color = o.optInt("color", 0xFFEC4899.toInt()),
                        pattern = o.optString("pat", "SOLID"),
                        revealed = o.optBoolean("rev", false),
                    ))
                    "page_order" -> {
                        val pa = o.optJSONArray("pages")
                        val pages = if (pa == null) listOf(0) else buildList {
                            for (j in 0 until pa.length()) add(pa.optInt(j, 0))
                        }.ifEmpty { listOf(0) }
                        add(NoteAttachment.PageOrderItem(id = id, pages = pages))
                    }
                    "table" -> {
                        val ra = o.optJSONArray("rows")
                        val rows = if (ra == null) listOf(listOf("", "")) else buildList {
                            for (r in 0 until ra.length()) {
                                val ca = ra.optJSONArray(r) ?: continue
                                add(List(ca.length()) { c -> ca.optString(c, "") })
                            }
                        }.ifEmpty { listOf(listOf("", "")) }
                        val cwArr = o.optJSONArray("cw")
                        val colWeights = if (cwArr != null) List(cwArr.length()) { idx -> cwArr.optDouble(idx, 1.0).toFloat().coerceIn(0.4f, 3.0f) } else emptyList()
                        val rhArr = o.optJSONArray("rh")
                        val rowHeights = if (rhArr != null) List(rhArr.length()) { idx -> rhArr.optDouble(idx, 38.0).toFloat().coerceIn(28f, 140f) } else emptyList()
                        add(
                            NoteAttachment.TableItem(
                                id = id,
                                pageIndex = o.optInt("page", 0),
                                rows = rows,
                                title = o.optString("title", ""),
                                xNorm = o.optDouble("x", 0.04).toFloat().coerceIn(0f, 0.85f),
                                yNorm = o.optDouble("y", 0.08).toFloat().coerceIn(0f, 0.90f),
                                widthFraction = o.optDouble("wf", 0.92).toFloat().coerceIn(0.40f, 1.0f),
                                colWeights = colWeights,
                                rowHeights = rowHeights,
                                styleTheme = o.optString("theme", "BLUE"),
                            )
                        )
                    }
                }
            }
        }
    }.getOrDefault(emptyList())
}

fun copyUriToAttachments(ctx: Context, uri: Uri, ext: String): Pair<String, String> {
    val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
    val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "Anexo.$ext"
    val out = File(dir, "${UUID.randomUUID()}.$ext")
    ctx.contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(out).use { input.copyTo(it) } }
    return out.absolutePath to name
}

/** Importa imagem em qualquer formato (JPEG, PNG, WEBP, HEIC/HEIF, BMP, GIF), preservando transparência e orientação EXIF. */
fun copyImageUriToAttachments(ctx: Context, uri: Uri): String {
    val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
    return runCatching {
        val src = ImageDecoder.createSource(ctx.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val maxDim = maxOf(info.size.width, info.size.height)
            if (maxDim > 2200) {
                val scale = 2200f / maxDim
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1)
                )
            }
        }
        val out = File(dir, "${UUID.randomUUID()}.png")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        out.absolutePath
    }.getOrElse {
        copyUriToAttachments(ctx, uri, "jpg").first
    }
}

fun startVoiceRecording(ctx: Context): Pair<MediaRecorder, File> {
    val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
    val file = File(dir, "${UUID.randomUUID()}.m4a")
    val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
    rec.apply {
        setAudioSource(MediaRecorder.AudioSource.MIC)
        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        setAudioEncodingBitRate(128000)
        setAudioSamplingRate(44100)
        setOutputFile(file.absolutePath)
        prepare()
        start()
    }
    return rec to file
}

private val pdfImageCacheMaxKb: Int = (Runtime.getRuntime().maxMemory() / 1024L / 6L).toInt().coerceIn(24 * 1024, 96 * 1024)
private val pdfImageCache = object : android.util.LruCache<String, ImageBitmap>(pdfImageCacheMaxKb) {
    override fun sizeOf(key: String, value: ImageBitmap): Int {
        val kb = (value.width.toLong() * value.height.toLong() * 4L) / 1024L
        return kb.toInt().coerceAtLeast(1)
    }
}
private val pdfAspectCache = object : android.util.LruCache<String, Float>(512) {}

object AudioBookmarkBus {
    val seekRequestMs = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)
}

fun getPdfPageAspectRatio(path: String, pageIndex: Int, rotationDeg: Int = 0): Float {
    val key = "$path#$pageIndex#$rotationDeg"
    pdfAspectCache.get(key)?.let { return it }
    val ratio = PdfRendererPool.withRenderer(path) { r ->
        if (pageIndex !in 0 until r.pageCount) return@withRenderer 0.707f
        r.openPage(pageIndex).use { p ->
            val rot = ((rotationDeg % 360) + 360) % 360
            val w = if (rot == 90 || rot == 270) p.height.toFloat() else p.width.toFloat()
            val h = if (rot == 90 || rot == 270) p.width.toFloat() else p.height.toFloat()
            (w / h.coerceAtLeast(1f)).coerceIn(0.35f, 3.0f)
        }
    } ?: 0.707f
    pdfAspectCache.put(key, ratio)
    return ratio
}

private object PdfRendererPool {
    private data class Entry(val fd: ParcelFileDescriptor, val renderer: PdfRenderer, val lock: Any = Any())
    private val map = object : LinkedHashMap<String, Entry>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean {
            if (size > 3 && eldest != null) {
                runCatching { eldest.value.renderer.close() }
                runCatching { eldest.value.fd.close() }
                return true
            }
            return false
        }
    }

    fun <T> withRenderer(path: String, block: (PdfRenderer) -> T): T? {
        val f = File(path)
        if (!f.exists() || f.length() == 0L) return null
        val entry = synchronized(map) {
            map[path] ?: runCatching {
                val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(fd)
                Entry(fd, renderer).also { map[path] = it }
            }.getOrNull()
        } ?: return null
        return synchronized(entry.lock) {
            runCatching { block(entry.renderer) }.getOrElse {
                synchronized(map) {
                    map.remove(path)
                    runCatching { entry.renderer.close() }
                    runCatching { entry.fd.close() }
                }
                null
            }
        }
    }
}

fun cachedPdfPageBitmap(path: String, pageIndex: Int, widthPx: Int = 760, rotationDeg: Int = 0): ImageBitmap? {
    val key = "$path#$pageIndex#$widthPx#$rotationDeg"
    return pdfImageCache.get(key) ?: renderPdfPageThumbnail(path, pageIndex, widthPx, rotationDeg)
        ?.asImageBitmap()?.also { pdfImageCache.put(key, it) }
}

@Composable
fun PdfPageTile(
    path: String,
    spec: PdfPageSpec,
    pageNumber: Int,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
    renderWidthPx: Int = 760,
) {
    if (spec.srcPage < 0) {
        Surface(
            color = Color.White,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth().aspectRatio(0.707f)
        ) {}
        return
    }
    var aspect by remember(path, spec.srcPage, spec.rotation) {
        mutableFloatStateOf(pdfAspectCache.get("$path#${spec.srcPage}#${spec.rotation}") ?: 0.707f)
    }
    var bmp by remember(path, spec.srcPage, spec.rotation, renderWidthPx) {
        mutableStateOf(
            pdfImageCache.get("$path#${spec.srcPage}#$renderWidthPx#${spec.rotation}")
                ?: pdfImageCache.get("$path#${spec.srcPage}#760#${spec.rotation}")
        )
    }
    LaunchedEffect(path, spec.srcPage, spec.rotation, renderWidthPx) {
        withContext(Dispatchers.IO) {
            aspect = getPdfPageAspectRatio(path, spec.srcPage, spec.rotation)
        }
        val key = "$path#${spec.srcPage}#$renderWidthPx#${spec.rotation}"
        if (pdfImageCache.get(key) == null) {
            bmp = withContext(Dispatchers.IO) {
                cachedPdfPageBitmap(path, spec.srcPage, renderWidthPx, spec.rotation)
            }
        }
        // Pré-carrega página anterior e próximas 2 páginas em segundo plano para rolagem fluida
        withContext(Dispatchers.IO) {
            val total = getPdfPageCount(path)
            for (next in listOf(spec.srcPage + 1, spec.srcPage + 2, spec.srcPage - 1)) {
                if (next in 0 until total && pdfImageCache.get("$path#$next#$renderWidthPx#${spec.rotation}") == null) {
                    cachedPdfPageBitmap(path, next, renderWidthPx, spec.rotation)
                }
            }
        }
    }
    if (bmp != null) {
        Image(bmp!!, "Página $pageNumber", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth, colorFilter = colorFilter)
    } else {
        Box(Modifier.fillMaxWidth().aspectRatio(aspect).background(Color.White))
    }
}

@Composable
fun PdfAttachmentView(item: NoteAttachment.PdfItem, editable: Boolean, onRemove: () -> Unit) {
    var pageCount by remember(item.path) { mutableIntStateOf(0) }
    LaunchedEffect(item.path) {
        pageCount = withContext(Dispatchers.IO) { getPdfPageCount(item.path) }
    }
    val displayPages = remember(pageCount, item.pages) {
        if (item.pages.isNotEmpty()) item.pages
        else (0 until pageCount).map { PdfPageSpec(it, 0) }
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Column(Modifier.fillMaxWidth()) {
            displayPages.forEachIndexed { idx, spec ->
                if (idx > 0) Spacer(Modifier.height(8.dp))
                PdfPageTile(item.path, spec, idx + 1)
            }
        }
    }
}

fun copyUriToCovers(ctx: Context, uri: Uri): String? = runCatching {
    val dir = File(ctx.filesDir, "covers").apply { mkdirs() }
    val out = File(dir, "${UUID.randomUUID()}.jpg")
    ctx.contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(out).use { input.copyTo(it) } }
    out.absolutePath
}.getOrNull()

fun getPdfPageCount(path: String): Int =
    PdfRendererPool.withRenderer(path) { it.pageCount } ?: 0

fun renderPdfPageThumbnail(path: String, pageIndex: Int, widthPx: Int = 420, rotationDeg: Int = 0): Bitmap? =
    PdfRendererPool.withRenderer(path) { r ->
        if (pageIndex !in 0 until r.pageCount) return@withRenderer null
        r.openPage(pageIndex).use { p ->
            val h = (p.height.toFloat() / p.width * widthPx).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(android.graphics.Color.WHITE)
            p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val rot = ((rotationDeg % 360) + 360) % 360
            if (rot == 0) bmp
            else {
                val m = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }
                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { bmp.recycle() }
            }
        }
    }

sealed class PdfPageOp {
    data class Existing(val pageIndex: Int, val rotationDeg: Int = 0) : PdfPageOp()
    object Blank : PdfPageOp()
}

fun rebuildPdfPages(ctx: Context, sourcePath: String, ops: List<PdfPageOp>): String? = runCatching {
    val src = File(sourcePath)
    if (!src.exists() || ops.isEmpty()) return null
    val doc = PdfDocument()
    ParcelFileDescriptor.open(src, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { r ->
            ops.forEachIndexed { idx, op ->
                when (op) {
                    is PdfPageOp.Blank -> {
                        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, idx + 1).create())
                        page.canvas.drawColor(android.graphics.Color.WHITE)
                        doc.finishPage(page)
                    }
                    is PdfPageOp.Existing -> {
                        if (op.pageIndex !in 0 until r.pageCount) return@forEachIndexed
                        r.openPage(op.pageIndex).use { p ->
                            val w = 1080
                            val h = (p.height.toFloat() / p.width * w).toInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawColor(android.graphics.Color.WHITE)
                            p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val rot = ((op.rotationDeg % 360) + 360) % 360
                            val finalBmp = if (rot == 0) bmp else {
                                val m = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }
                                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { bmp.recycle() }
                            }
                            val page = doc.startPage(PdfDocument.PageInfo.Builder(finalBmp.width, finalBmp.height, idx + 1).create())
                            page.canvas.drawBitmap(finalBmp, 0f, 0f, null)
                            doc.finishPage(page)
                            finalBmp.recycle()
                        }
                    }
                }
            }
        }
    }
    val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
    val out = File(dir, "${UUID.randomUUID()}.pdf")
    FileOutputStream(out).use { doc.writeTo(it) }
    doc.close()
    out.absolutePath
}.getOrNull()

private fun rotateAndCropBitmapToFile(
    ctx: Context,
    sourcePath: String,
    rotationDeg: Int,
    cropLeftNorm: Float = 0f,
    cropTopNorm: Float = 0f,
    cropRightNorm: Float = 1f,
    cropBottomNorm: Float = 1f,
): String? = runCatching {
    val srcBmp = BitmapFactory.decodeFile(sourcePath) ?: return null
    val rot = ((rotationDeg % 360) + 360) % 360
    val rotatedBmp = if (rot == 0) srcBmp else {
        val m = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }
        Bitmap.createBitmap(srcBmp, 0, 0, srcBmp.width, srcBmp.height, m, true).also {
            if (it != srcBmp) srcBmp.recycle()
        }
    }
    val l = (cropLeftNorm.coerceIn(0f, 0.95f) * rotatedBmp.width).roundToInt().coerceIn(0, rotatedBmp.width - 1)
    val t = (cropTopNorm.coerceIn(0f, 0.95f) * rotatedBmp.height).roundToInt().coerceIn(0, rotatedBmp.height - 1)
    val r = (cropRightNorm.coerceIn(0.05f, 1f) * rotatedBmp.width).roundToInt().coerceIn(l + 1, rotatedBmp.width)
    val b = (cropBottomNorm.coerceIn(0.05f, 1f) * rotatedBmp.height).roundToInt().coerceIn(t + 1, rotatedBmp.height)
    val croppedBmp = if (l == 0 && t == 0 && r == rotatedBmp.width && b == rotatedBmp.height) {
        rotatedBmp
    } else {
        Bitmap.createBitmap(rotatedBmp, l, t, r - l, b - t).also {
            if (it != rotatedBmp) rotatedBmp.recycle()
        }
    }
    val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
    val out = File(dir, "${UUID.randomUUID()}.png")
    FileOutputStream(out).use { croppedBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    croppedBmp.recycle()
    out.absolutePath
}.getOrNull()

@Composable
fun ImageAttachmentView(
    item: NoteAttachment.ImageItem,
    editable: Boolean,
    onUpdate: (NoteAttachment.ImageItem) -> Unit = {},
    onRemove: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bmp by remember(item.path) { mutableStateOf<ImageBitmap?>(null) }
    var selected by remember { mutableStateOf(false) }
    var showCropDialog by remember { mutableStateOf(false) }
    var liveWidthFraction by remember(item.widthFraction) { mutableFloatStateOf(item.widthFraction.coerceIn(0.18f, 1f)) }
    var containerWidthPx by remember { mutableIntStateOf(1) }

    LaunchedEffect(editable) {
        if (!editable) selected = false
    }

    LaunchedEffect(item.path) {
        bmp = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(item.path, opts)
                var sample = 1
                while (opts.outWidth / sample > 1440) sample *= 2
                BitmapFactory.decodeFile(item.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }

    val img = bmp ?: return
    val boxAlignment = when (item.align) {
        0 -> Alignment.CenterStart
        2 -> Alignment.CenterEnd
        else -> Alignment.Center
    }
    val selBlue = Color(0xFF2563EB)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .onSizeChanged { if (it.width > 0) containerWidthPx = it.width },
        horizontalAlignment = when (item.align) {
            0 -> Alignment.Start
            2 -> Alignment.End
            else -> Alignment.CenterHorizontally
        }
    ) {
        // Barra flutuante quando a imagem está selecionada
        if (editable && selected) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TextButton(
                        onClick = { showCropDialog = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Crop, "Cortar", Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Cortar", style = MaterialTheme.typography.labelLarge)
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                val newPath = withContext(Dispatchers.IO) {
                                    rotateAndCropBitmapToFile(ctx, item.path, 90)
                                }
                                if (newPath != null) onUpdate(item.copy(path = newPath))
                            }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, "Girar 90°", Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onUpdate(item.copy(align = 0)) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.FormatAlignLeft,
                            "Alinhar à esquerda",
                            Modifier.size(18.dp),
                            tint = if (item.align == 0) MaterialTheme.colorScheme.primary else LocalContentColor.current
                        )
                    }
                    IconButton(
                        onClick = { onUpdate(item.copy(align = 1)) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.FormatAlignCenter,
                            "Centralizar",
                            Modifier.size(18.dp),
                            tint = if (item.align == 1) MaterialTheme.colorScheme.primary else LocalContentColor.current
                        )
                    }
                    IconButton(
                        onClick = { onUpdate(item.copy(align = 2)) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.FormatAlignRight,
                            "Alinhar à direita",
                            Modifier.size(18.dp),
                            tint = if (item.align == 2) MaterialTheme.colorScheme.primary else LocalContentColor.current
                        )
                    }
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.DeleteOutline, "Remover imagem", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    }
                    IconButton(
                        onClick = { selected = false },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Check, "Concluir", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = boxAlignment
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(liveWidthFraction.coerceIn(0.18f, 1f))
                    .let { m ->
                        if (editable && selected) m.border(2.dp, selBlue, RoundedCornerShape(4.dp))
                        else m
                    }
                    .clickable(enabled = editable) { selected = !selected }
            ) {
                Image(
                    bitmap = img,
                    contentDescription = "Imagem",
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth
                )

                if (editable && selected) {
                    // Função auxiliar para alças de redimensionamento nos cantos e laterais
                    @Composable
                    fun ResizeHandle(alignment: Alignment, sign: Float) {
                        Box(
                            modifier = Modifier
                                .align(alignment)
                                .size(24.dp)
                                .pointerInput(containerWidthPx, sign) {
                                    detectDragGestures(
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val deltaFrac = (dragAmount.x * sign) / containerWidthPx.coerceAtLeast(1).toFloat()
                                            liveWidthFraction = (liveWidthFraction + deltaFrac * 1.35f).coerceIn(0.18f, 1f)
                                        },
                                        onDragEnd = {
                                            onUpdate(item.copy(widthFraction = liveWidthFraction))
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .border(2.5.dp, selBlue, CircleShape)
                            )
                        }
                    }

                    ResizeHandle(Alignment.TopStart, -1f)
                    ResizeHandle(Alignment.TopEnd, 1f)
                    ResizeHandle(Alignment.BottomStart, -1f)
                    ResizeHandle(Alignment.BottomEnd, 1f)
                    ResizeHandle(Alignment.CenterStart, -1f)
                    ResizeHandle(Alignment.CenterEnd, 1f)
                }
            }
        }
    }

    if (showCropDialog) {
        ImageCropDialog(
            imagePath = item.path,
            onDismiss = { showCropDialog = false },
            onCropped = { newPath ->
                showCropDialog = false
                onUpdate(item.copy(path = newPath))
            }
        )
    }
}

@Composable
fun ImageCropDialog(
    imagePath: String,
    onDismiss: () -> Unit,
    onCropped: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var rotationDeg by remember { mutableIntStateOf(0) }
    var rawBmp by remember(imagePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(imagePath) {
        rawBmp = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(imagePath, opts)
                var sample = 1
                while (opts.outWidth / sample > 1600) sample *= 2
                BitmapFactory.decodeFile(imagePath, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }

    val displayBmp = remember(rawBmp, rotationDeg) {
        val src = rawBmp ?: return@remember null
        val rot = ((rotationDeg % 360) + 360) % 360
        if (rot == 0) src.asImageBitmap()
        else {
            val m = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true).asImageBitmap()
        }
    }

    var cropLeft by remember { mutableFloatStateOf(0.06f) }
    var cropTop by remember { mutableFloatStateOf(0.06f) }
    var cropRight by remember { mutableFloatStateOf(0.94f) }
    var cropBottom by remember { mutableFloatStateOf(0.94f) }
    var selectedPreset by remember { mutableStateOf("Livre") }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var dragTarget by remember { mutableStateOf("NONE") }

    fun applyPreset(preset: String) {
        selectedPreset = preset
        val img = displayBmp ?: return
        val imgRatio = img.width.toFloat() / img.height.coerceAtLeast(1)
        when (preset) {
            "Livre", "Original" -> {
                cropLeft = 0.05f; cropTop = 0.05f; cropRight = 0.95f; cropBottom = 0.95f
            }
            "1:1" -> {
                val targetW = if (imgRatio >= 1f) (0.8f / imgRatio).coerceIn(0.2f, 0.9f) else 0.8f
                val targetH = if (imgRatio < 1f) (0.8f * imgRatio).coerceIn(0.2f, 0.9f) else 0.8f
                cropLeft = 0.5f - targetW / 2f; cropRight = 0.5f + targetW / 2f
                cropTop = 0.5f - targetH / 2f; cropBottom = 0.5f + targetH / 2f
            }
            "4:3" -> {
                cropLeft = 0.1f; cropRight = 0.9f; cropTop = 0.15f; cropBottom = 0.85f
            }
            "16:9" -> {
                cropLeft = 0.06f; cropRight = 0.94f; cropTop = 0.22f; cropBottom = 0.78f
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF121212)
        ) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                // Cabeçalho do editor de recorte
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Cancelar", tint = Color.White)
                    }
                    Text(
                        "Cortar e redimensionar imagem",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            cropLeft = 0.0f; cropTop = 0.0f; cropRight = 1.0f; cropBottom = 1.0f
                            rotationDeg = 0
                            selectedPreset = "Original"
                        }
                    ) {
                        Text("Restaurar", color = Color(0xFF93C5FD))
                    }
                }

                // Área central interativa com a imagem e a grade de corte
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val img = displayBmp
                    if (img != null) {
                        val aspect = img.width.toFloat() / img.height.coerceAtLeast(1)
                        Box(
                            modifier = Modifier
                                .aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 0.75f)
                                .onSizeChanged { boxSize = it }
                                .pointerInput(boxSize) {
                                    detectDragGestures(
                                        onDragStart = { pos ->
                                            val w = boxSize.width.coerceAtLeast(1).toFloat()
                                            val h = boxSize.height.coerceAtLeast(1).toFloat()
                                            val nx = pos.x / w
                                            val ny = pos.y / h
                                            val tol = 0.09f
                                            dragTarget = when {
                                                abs(nx - cropLeft) < tol && abs(ny - cropTop) < tol -> "TL"
                                                abs(nx - cropRight) < tol && abs(ny - cropTop) < tol -> "TR"
                                                abs(nx - cropLeft) < tol && abs(ny - cropBottom) < tol -> "BL"
                                                abs(nx - cropRight) < tol && abs(ny - cropBottom) < tol -> "BR"
                                                abs(nx - cropLeft) < tol && ny in cropTop..cropBottom -> "L"
                                                abs(nx - cropRight) < tol && ny in cropTop..cropBottom -> "R"
                                                abs(ny - cropTop) < tol && nx in cropLeft..cropRight -> "T"
                                                abs(ny - cropBottom) < tol && nx in cropLeft..cropRight -> "B"
                                                nx in cropLeft..cropRight && ny in cropTop..cropBottom -> "MOVE"
                                                else -> "NONE"
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val w = boxSize.width.coerceAtLeast(1).toFloat()
                                            val h = boxSize.height.coerceAtLeast(1).toFloat()
                                            val dx = dragAmount.x / w
                                            val dy = dragAmount.y / h
                                            val minSpan = 0.12f
                                            when (dragTarget) {
                                                "TL" -> {
                                                    cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - minSpan)
                                                    cropTop = (cropTop + dy).coerceIn(0f, cropBottom - minSpan)
                                                }
                                                "TR" -> {
                                                    cropRight = (cropRight + dx).coerceIn(cropLeft + minSpan, 1f)
                                                    cropTop = (cropTop + dy).coerceIn(0f, cropBottom - minSpan)
                                                }
                                                "BL" -> {
                                                    cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - minSpan)
                                                    cropBottom = (cropBottom + dy).coerceIn(cropTop + minSpan, 1f)
                                                }
                                                "BR" -> {
                                                    cropRight = (cropRight + dx).coerceIn(cropLeft + minSpan, 1f)
                                                    cropBottom = (cropBottom + dy).coerceIn(cropTop + minSpan, 1f)
                                                }
                                                "L" -> cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - minSpan)
                                                "R" -> cropRight = (cropRight + dx).coerceIn(cropLeft + minSpan, 1f)
                                                "T" -> cropTop = (cropTop + dy).coerceIn(0f, cropBottom - minSpan)
                                                "B" -> cropBottom = (cropBottom + dy).coerceIn(cropTop + minSpan, 1f)
                                                "MOVE" -> {
                                                    val spanW = cropRight - cropLeft
                                                    val spanH = cropBottom - cropTop
                                                    val nl = (cropLeft + dx).coerceIn(0f, 1f - spanW)
                                                    val nt = (cropTop + dy).coerceIn(0f, 1f - spanH)
                                                    cropLeft = nl; cropRight = nl + spanW
                                                    cropTop = nt; cropBottom = nt + spanH
                                                }
                                            }
                                        },
                                        onDragEnd = { dragTarget = "NONE" }
                                    )
                                }
                        ) {
                            Image(
                                bitmap = img,
                                contentDescription = "Imagem para corte",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.FillBounds
                            )
                            ComposeCanvas(Modifier.fillMaxSize()) {
                                val w = size.width
                                val h = size.height
                                val lx = cropLeft * w
                                val ty = cropTop * h
                                val rx = cropRight * w
                                val by = cropBottom * h
                                val cw = (rx - lx).coerceAtLeast(1f)
                                val ch = (by - ty).coerceAtLeast(1f)

                                // Máscara escura ao redor da área de corte
                                val mask = Color.Black.copy(alpha = 0.58f)
                                drawRect(mask, Offset(0f, 0f), Size(w, ty))
                                drawRect(mask, Offset(0f, by), Size(w, h - by))
                                drawRect(mask, Offset(0f, ty), Size(lx, ch))
                                drawRect(mask, Offset(rx, ty), Size(w - rx, ch))

                                // Grade de terços dentro do recorte
                                val gridColor = Color.White.copy(alpha = 0.45f)
                                drawLine(gridColor, Offset(lx + cw / 3f, ty), Offset(lx + cw / 3f, by), strokeWidth = 1.dp.toPx())
                                drawLine(gridColor, Offset(lx + cw * 2f / 3f, ty), Offset(lx + cw * 2f / 3f, by), strokeWidth = 1.dp.toPx())
                                drawLine(gridColor, Offset(lx, ty + ch / 3f), Offset(rx, ty + ch / 3f), strokeWidth = 1.dp.toPx())
                                drawLine(gridColor, Offset(lx, ty + ch * 2f / 3f), Offset(rx, ty + ch * 2f / 3f), strokeWidth = 1.dp.toPx())

                                // Moldura branca do recorte
                                drawRect(Color.White, Offset(lx, ty), Size(cw, ch), style = Stroke(width = 2.dp.toPx()))

                                // Cantoneiras em L para o recorte
                                val cornerLen = 20.dp.toPx()
                                val cornerStroke = 4.dp.toPx()
                                // Top-Left
                                drawLine(Color.White, Offset(lx, ty), Offset(lx + cornerLen, ty), cornerStroke)
                                drawLine(Color.White, Offset(lx, ty), Offset(lx, ty + cornerLen), cornerStroke)
                                // Top-Right
                                drawLine(Color.White, Offset(rx - cornerLen, ty), Offset(rx, ty), cornerStroke)
                                drawLine(Color.White, Offset(rx, ty), Offset(rx, ty + cornerLen), cornerStroke)
                                // Bottom-Left
                                drawLine(Color.White, Offset(lx, by - cornerLen), Offset(lx, by), cornerStroke)
                                drawLine(Color.White, Offset(lx, by), Offset(lx + cornerLen, by), cornerStroke)
                                // Bottom-Right
                                drawLine(Color.White, Offset(rx - cornerLen, by), Offset(rx, by), cornerStroke)
                                drawLine(Color.White, Offset(rx, by - cornerLen), Offset(rx, by), cornerStroke)
                            }
                        }
                    }
                }

                // Proporções e rotação da imagem
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("Livre", "Original", "1:1", "4:3", "16:9").forEach { preset ->
                        FilterChip(
                            selected = selectedPreset == preset,
                            onClick = { applyPreset(preset) },
                            label = { Text(preset) }
                        )
                    }
                    AssistChip(
                        onClick = { rotationDeg = (rotationDeg + 90) % 360 },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.RotateRight, null, Modifier.size(18.dp)) },
                        label = { Text("Girar 90°") }
                    )
                }

                // Barra inferior Cancelar / Concluir
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancelar", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val out = withContext(Dispatchers.IO) {
                                    rotateAndCropBitmapToFile(
                                        ctx = ctx,
                                        sourcePath = imagePath,
                                        rotationDeg = rotationDeg,
                                        cropLeftNorm = cropLeft,
                                        cropTopNorm = cropTop,
                                        cropRightNorm = cropRight,
                                        cropBottomNorm = cropBottom
                                    )
                                }
                                if (out != null) onCropped(out) else onDismiss()
                            }
                        }
                    ) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Concluir")
                    }
                }
            }
        }
    }
}

@Composable
fun AudioAttachmentView(item: NoteAttachment.AudioItem, editable: Boolean, onRemove: () -> Unit) {
    var playing by remember { mutableStateOf(false) }
    var prepared by remember(item.path) { mutableStateOf(false) }
    var speed by remember(item.path) { mutableFloatStateOf(1.0f) }
    var progress by remember { mutableFloatStateOf(0f) }
    val player = remember(item.path) { MediaPlayer() }
    val seekReq by AudioBookmarkBus.seekRequestMs.collectAsState()

    fun applySpeed(targetSpeed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && prepared) {
            runCatching {
                val wasPlaying = player.isPlaying
                player.playbackParams = player.playbackParams.setSpeed(targetSpeed)
                if (!wasPlaying && player.isPlaying) player.pause()
            }
        }
    }

    fun ensurePrepared(): Boolean {
        if (prepared) return true
        return runCatching {
            player.reset()
            player.setDataSource(item.path)
            player.prepare()
            player.setOnCompletionListener {
                playing = false
                progress = 0f
                runCatching { player.seekTo(0) }
            }
            prepared = true
            applySpeed(speed)
            true
        }.getOrDefault(false)
    }

    LaunchedEffect(seekReq) {
        val targetMs = seekReq ?: return@LaunchedEffect
        AudioBookmarkBus.seekRequestMs.value = null
        if (ensurePrepared()) {
            runCatching {
                val safeMs = targetMs.toInt().coerceIn(0, player.duration.coerceAtLeast(1))
                player.seekTo(safeMs)
                player.start()
                applySpeed(speed)
                playing = true
            }
        }
    }

    DisposableEffect(item.path) {
        onDispose { runCatching { if (player.isPlaying) player.stop(); player.release() } }
    }

    LaunchedEffect(playing) {
        while (playing) {
            val dur = runCatching { player.duration }.getOrDefault(1).coerceAtLeast(1)
            val pos = runCatching { player.currentPosition }.getOrDefault(0)
            progress = (pos.toFloat() / dur).coerceIn(0f, 1f)
            if (!runCatching { player.isPlaying }.getOrDefault(false)) playing = false
            delay(150)
        }
    }

    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = {
                    if (playing) {
                        runCatching { player.pause() }
                        playing = false
                    } else if (ensurePrepared()) {
                        runCatching {
                            player.start()
                            applySpeed(speed)
                            playing = true
                        }
                    }
                },
                modifier = Modifier.size(34.dp)
            ) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Tocar ou pausar áudio") }
            IconButton(
                onClick = {
                    if (ensurePrepared()) {
                        runCatching {
                            val next = (player.currentPosition - 10_000).coerceAtLeast(0)
                            player.seekTo(next)
                            val dur = player.duration.coerceAtLeast(1)
                            progress = (next.toFloat() / dur).coerceIn(0f, 1f)
                        }
                    }
                },
                modifier = Modifier.size(28.dp)
            ) { Icon(Icons.Default.Replay10, "Voltar 10s", Modifier.size(18.dp)) }
            IconButton(
                onClick = {
                    if (ensurePrepared()) {
                        runCatching {
                            val dur = player.duration.coerceAtLeast(1)
                            val next = (player.currentPosition + 10_000).coerceAtMost(dur)
                            player.seekTo(next)
                            progress = (next.toFloat() / dur).coerceIn(0f, 1f)
                        }
                    }
                },
                modifier = Modifier.size(28.dp)
            ) { Icon(Icons.Default.Forward10, "Avançar 10s", Modifier.size(18.dp)) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(item.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth().padding(top = 4.dp))
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.clickable {
                    val opts = listOf(1.0f, 1.25f, 1.5f, 2.0f)
                    val idx = opts.indexOfFirst { kotlin.math.abs(it - speed) < 0.05f }
                    speed = opts[(idx + 1) % opts.size]
                    applySpeed(speed)
                }
            ) {
                Text(
                    String.format(java.util.Locale.US, "%.2gx", speed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
            if (editable) IconButton(onRemove, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.DeleteOutline, "Remover áudio", Modifier.size(18.dp)) }
        }
    }
}

@Composable
fun CheckAttachmentRow(
    item: NoteAttachment.CheckItem,
    editable: Boolean,
    onToggle: () -> Unit,
    onText: (String) -> Unit,
    onAddBelow: () -> Unit = {},
    onRemove: () -> Unit,
    requestFocus: Boolean = false,
) {
    val focusReq = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(requestFocus) {
        if (requestFocus) runCatching { focusReq.requestFocus() }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(item.done, { onToggle() })
        if (editable) {
            OutlinedTextField(
                value = item.text,
                onValueChange = { next ->
                    if (next.contains('\n')) {
                        val cleaned = next.replace("\n", "")
                        if (cleaned.isEmpty()) {
                            onRemove()
                        } else {
                            onText(cleaned)
                            onAddBelow()
                        }
                    } else {
                        onText(next)
                    }
                },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(
                    textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current
                ),
                placeholder = { Text("Item da lista") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onNext = {
                    if (item.text.isEmpty()) onRemove() else onAddBelow()
                }),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusReq)
                    .onPreviewKeyEvent { kev ->
                        if (kev.key == androidx.compose.ui.input.key.Key.Backspace &&
                            kev.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
                            item.text.isEmpty()
                        ) {
                            onRemove()
                            true
                        } else false
                    }
            )
            IconButton(onAddBelow, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Add, "Nova caixa abaixo", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onRemove, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, "Remover", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Text(item.text, textDecoration = if (item.done) TextDecoration.LineThrough else null,
                color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current,
                modifier = Modifier.weight(1f))
        }
    }
}

/** Exporta a nota (PDFs com todas as anotações embutidas / Flatten PDF, traços S Pen, adesivos e notas) e compartilha. */
suspend fun exportAndSharePdf(
    ctx: Context,
    title: String,
    plain: String,
    attachments: List<NoteAttachment>,
    strokes: List<InkStroke>,
    paperSpec: String = "",
    pageRange: IntRange? = null,
    onlyPages: Set<Int>? = null,
) {
    val file = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        val pageW = 1080; val pageH = 1528
        var pageNum = 1
        val pdfItems = attachments.filterIsInstance<NoteAttachment.PdfItem>()
        val textBoxes = attachments.filterIsInstance<NoteAttachment.TextBoxItem>()
        val stickers = attachments.filterIsInstance<NoteAttachment.StickerItem>()
        val tables = attachments.filterIsInstance<NoteAttachment.TableItem>()
        val templatePdfPath = when {
            paperSpec.startsWith("asset_pdf:") -> runCatching { com.daniellucas.dlnotes.data.BuiltInPdfPlanners.resolveFile(ctx, paperSpec).absolutePath }.getOrNull()
            paperSpec.startsWith("custom_pdf:") -> paperSpec.substringAfter(":")
            else -> null
        }

        fun drawInkList(c: android.graphics.Canvas, list: List<InkStroke>, yOffset: Float = 0f, scaleX: Float = 1f, scaleY: Float = 1f) {
            for (s in list) {
                if (s.points.isEmpty()) continue
                val rwScale = if (s.refWidth > 0f) pageW.toFloat() / s.refWidth else 1f
                val isAccentUnderline = s.lineStyle == StrokeLineStyle.UNDERLINE || s.lineStyle == StrokeLineStyle.WAVY
                val effAlphaFloat = if (s.pen == PenType.HIGHLIGHTER && isAccentUnderline) (s.alpha * 0.88f).coerceIn(0.25f, 0.96f) else (s.pen.alpha * s.alpha)
                val baseAlpha = (effAlphaFloat * 255).toInt().coerceIn(15, 255)
                val effStrokeW = if (s.pen == PenType.HIGHLIGHTER && isAccentUnderline) {
                    (s.width * 0.28f).coerceIn(2.0f, 7.0f) * rwScale
                } else s.width * rwScale * 1.15f
                if (s.filled && s.points.size >= 4) {
                    val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = s.color; style = Paint.Style.FILL
                        alpha = (baseAlpha * 0.30f).toInt().coerceIn(20, 120)
                    }
                    val path = android.graphics.Path().apply {
                        moveTo(s.points[0].x * rwScale * scaleX, (s.points[0].y * rwScale - yOffset) * scaleY)
                        for (i in 1 until s.points.size) {
                            lineTo(s.points[i].x * rwScale * scaleX, (s.points[i].y * rwScale - yOffset) * scaleY)
                        }
                        close()
                    }
                    c.drawPath(path, fp)
                }
                val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = s.color; strokeWidth = effStrokeW; style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                    alpha = baseAlpha
                }
                if (s.lineStyle == StrokeLineStyle.WAVY && s.points.size >= 2) {
                    val samples = buildWavySampleOffsets(
                        s.points,
                        amplitude = (effStrokeW / rwScale * 0.72f).coerceIn(2.0f, 6.5f),
                        wavelength = (effStrokeW / rwScale * 4.0f).coerceIn(10f, 28f),
                    )
                    val path = android.graphics.Path().apply {
                        moveTo(samples[0].x * rwScale * scaleX, (samples[0].y * rwScale - yOffset) * scaleY)
                        for (i in 1 until samples.size) {
                            lineTo(samples[i].x * rwScale * scaleX, (samples[i].y * rwScale - yOffset) * scaleY)
                        }
                    }
                    c.drawPath(path, sp)
                } else {
                    for (i in 1 until s.points.size) {
                        val a = s.points[i - 1]; val b = s.points[i]
                        c.drawLine(a.x * rwScale * scaleX, (a.y * rwScale - yOffset) * scaleY, b.x * rwScale * scaleX, (b.y * rwScale - yOffset) * scaleY, sp)
                    }
                }
            }
        }

        fun drawPageOverlays(c: android.graphics.Canvas, pageIdx: Int, w: Int, h: Int) {
            textBoxes.filter { it.pageIndex == pageIdx && it.text.isNotBlank() }.forEach { tb ->
                val x = tb.xNorm * w; val y = tb.yNorm * h
                val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (tb.bgColor == 0) 0xEEFFF59D.toInt() else tb.bgColor }
                val fgP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tb.textColor; textSize = 24f }
                val boxW = 340f; val lines = tb.text.chunked(28).take(4)
                val boxH = (lines.size * 30f + 32f).coerceAtLeast(60f)
                c.drawRoundRect(android.graphics.RectF(x, y, x + boxW, y + boxH), 14f, 14f, bgP)
                lines.forEachIndexed { li, line -> c.drawText(line, x + 14f, y + 34f + li * 30f, fgP) }
            }
            stickers.filter { it.pageIndex == pageIdx }.forEach { st ->
                val x = st.xNorm * w; val y = st.yNorm * h
                val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = st.color }
                val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 22f; isFakeBoldText = true }
                c.drawRoundRect(android.graphics.RectF(x, y, x + 160f, y + 48f), 24f, 24f, bgP)
                c.drawText(st.kind.take(12), x + 16f, y + 32f, txtP)
            }
            tables.filter { it.pageIndex == pageIdx && it.rows.isNotEmpty() }.forEach { tb ->
                val cols = tb.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                val tableW = (w * tb.widthFraction.coerceIn(0.45f, 1.0f)).coerceAtLeast(220f)
                val startX = (tb.xNorm * w).coerceIn(0f, (w - tableW).coerceAtLeast(0f))
                val weights = List(cols) { ci -> tb.colWeights.getOrElse(ci) { 1f }.coerceIn(0.4f, 3.0f) }
                val totalWeight = weights.sum().coerceAtLeast(0.1f)
                val colWidths = weights.map { tableW * (it / totalWeight) }
                val (hdrColor, altColor, brdColor) = when (tb.styleTheme) {
                    "GREEN" -> Triple(0xFFD1FAE5.toInt(), 0xFFF0FDF4.toInt(), 0xFF34D399.toInt())
                    "PURPLE" -> Triple(0xFFEDE9FE.toInt(), 0xFFFAF5FF.toInt(), 0xFFA78BFA.toInt())
                    "AMBER" -> Triple(0xFFFEF3C7.toInt(), 0xFFFFFBEB.toInt(), 0xFFFBBF24.toInt())
                    "GRAPHITE" -> Triple(0xFFE2E8F0.toInt(), 0xFFF8FAFC.toInt(), 0xFF94A3B8.toInt())
                    "TRANSPARENT" -> Triple(0x00000000, 0x00000000, 0xFF64748B.toInt())
                    else -> Triple(0xFFDBEAFE.toInt(), 0xFFF8FAFC.toInt(), 0xFF93C5FD.toInt())
                }
                val borderP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = brdColor; style = Paint.Style.STROKE; strokeWidth = 1.5f
                }
                val headerP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = hdrColor; style = Paint.Style.FILL }
                val cellP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (tb.styleTheme == "TRANSPARENT") 0x00000000 else 0xF7FFFFFF.toInt(); style = Paint.Style.FILL }
                val altP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = altColor; style = Paint.Style.FILL }
                val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0F172A.toInt(); textSize = 20f }
                var curTop = (tb.yNorm * h).coerceIn(0f, (h - 80f).coerceAtLeast(0f))
                tb.rows.forEachIndexed { rIdx, row ->
                    val rowH = (tb.rowHeights.getOrElse(rIdx) { 38f } * 1.15f).coerceIn(32f, 160f)
                    var curLeft = startX
                    for (cIdx in 0 until cols) {
                        val cw = colWidths[cIdx]
                        val rect = android.graphics.RectF(curLeft, curTop, curLeft + cw, curTop + rowH)
                        val fillP = when {
                            rIdx == 0 -> headerP
                            rIdx % 2 == 0 -> altP
                            else -> cellP
                        }
                        if (fillP.color != 0) c.drawRect(rect, fillP)
                        c.drawRect(rect, borderP)
                        txtP.isFakeBoldText = rIdx == 0
                        val maxChars = (cw / 12f).toInt().coerceAtLeast(4)
                        val cellTxt = row.getOrNull(cIdx).orEmpty().take(maxChars)
                        c.drawText(cellTxt, curLeft + 10f, curTop + rowH * 0.62f, txtP)
                        curLeft += cw
                    }
                    curTop += rowH
                }
            }
        }

        if (pdfItems.size == 1 && !com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx)) {
            val singlePdf = pdfItems.first()
            val specs = if (singlePdf.pages.isNotEmpty()) singlePdf.pages else (0 until getPdfPageCount(singlePdf.path)).map { PdfPageSpec(it, 0) }
            val hasOnlyOriginalPages = specs.all { it.srcPage >= 0 && it.rotation == 0 }
            if (hasOnlyOriginalPages && File(singlePdf.path).exists()) {
                val vectorOut = runCatching {
                    com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ctx)
                    val outDir = File(ctx.cacheDir, "exports").apply { mkdirs() }
                    val outFile = File(outDir, (title.ifBlank { "Nota" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")) + ".pdf")
                    com.tom_roush.pdfbox.pdmodel.PDDocument.load(File(singlePdf.path)).use { srcDoc ->
                        com.tom_roush.pdfbox.pdmodel.PDDocument().use { dstDoc ->
                            specs.forEachIndexed { globalIdx, spec ->
                                if (pageRange != null && globalIdx !in pageRange) return@forEachIndexed
                                if (onlyPages != null && globalIdx !in onlyPages) return@forEachIndexed
                                if (spec.srcPage !in 0 until srcDoc.numberOfPages) return@forEachIndexed
                                val imported = dstDoc.importPage(srcDoc.getPage(spec.srcPage))
                                val box = imported.mediaBox
                                val editorW = 1080f
                                val editorH = (box.height / box.width.coerceAtLeast(1f)) * editorW
                                val yStart = globalIdx * editorH
                                val yEnd = yStart + editorH
                                val pageStrokes = strokes.filter { s -> s.points.any { it.y in yStart..yEnd } }
                                if (pageStrokes.isNotEmpty()) {
                                    val sx = box.width / editorW
                                    val sy = box.height / editorH
                                    com.tom_roush.pdfbox.pdmodel.PDPageContentStream(
                                        dstDoc, imported,
                                        com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode.APPEND,
                                        true, true
                                    ).use { cs ->
                                        for (st in pageStrokes) {
                                            if (st.points.size < 2) continue
                                            val r = android.graphics.Color.red(st.color)
                                            val g = android.graphics.Color.green(st.color)
                                            val b = android.graphics.Color.blue(st.color)
                                            cs.setStrokingColor(r, g, b)
                                            cs.setLineWidth((st.width * sx).coerceAtLeast(0.8f))
                                            cs.setLineCapStyle(1)
                                            cs.setLineJoinStyle(1)
                                            cs.moveTo(st.points[0].x * sx, box.height - (st.points[0].y - yStart) * sy)
                                            for (pi in 1 until st.points.size) {
                                                cs.lineTo(st.points[pi].x * sx, box.height - (st.points[pi].y - yStart) * sy)
                                            }
                                            cs.stroke()
                                        }
                                    }
                                }
                            }
                            dstDoc.save(outFile)
                        }
                    }
                    outFile
                }.getOrNull()
                if (vectorOut != null && vectorOut.exists() && vectorOut.length() > 0L) {
                    return@withContext vectorOut
                }
            }
        }
        if (pdfItems.isNotEmpty()) {
            var globalIdx = 0
            for (pdf in pdfItems) {
                val specs = if (pdf.pages.isNotEmpty()) pdf.pages else (0 until getPdfPageCount(pdf.path)).map { PdfPageSpec(it, 0) }
                for (spec in specs) {
                    if ((pageRange != null && globalIdx !in pageRange) || (onlyPages != null && globalIdx !in onlyPages)) {
                        globalIdx++
                        continue
                    }
                    val bmp = if (spec.srcPage >= 0) renderPdfPageThumbnail(pdf.path, spec.srcPage, pageW, spec.rotation) else null
                    val curW = bmp?.width ?: pageW
                    val curH = bmp?.height ?: pageH
                    val pg = doc.startPage(PdfDocument.PageInfo.Builder(curW, curH, pageNum++).create())
                    val c = pg.canvas
                    c.drawColor(android.graphics.Color.WHITE)
                    if (bmp != null) {
                        c.drawBitmap(bmp, 0f, 0f, null)
                        bmp.recycle()
                    } else if (spec.srcPage < 0) {
                        drawVirtualPaperOnCanvas(c, virtualPaperTemplateFor(spec.srcPage), curW, curH)
                    }
                    val yStart = globalIdx * curH.toFloat()
                    val yEnd = yStart + curH
                    val pageStrokes = strokes.filter { s -> s.points.any { it.y in yStart..yEnd } }
                    drawInkList(c, pageStrokes, yOffset = yStart)
                    drawPageOverlays(c, globalIdx, curW, curH)
                    doc.finishPage(pg)
                    globalIdx++
                }
            }
        } else if (templatePdfPath != null && File(templatePdfPath).exists()) {
            val tplPages = getPdfPageCount(templatePdfPath).coerceAtLeast(1)
            for (pIdx in 0 until tplPages) {
                val bmp = renderPdfPageThumbnail(templatePdfPath, pIdx, pageW, 0)
                val curW = bmp?.width ?: pageW
                val curH = bmp?.height ?: pageH
                val pg = doc.startPage(PdfDocument.PageInfo.Builder(curW, curH, pageNum++).create())
                val c = pg.canvas
                c.drawColor(android.graphics.Color.WHITE)
                if (bmp != null) {
                    c.drawBitmap(bmp, 0f, 0f, null)
                    bmp.recycle()
                }
                if (pIdx == 0 && plain.isNotBlank()) {
                    val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; color = android.graphics.Color.DKGRAY }
                    var y = 100f
                    plain.lines().forEach { line ->
                        if (y < curH - 80) { c.drawText(line.take(65), 60f, y, pBody); y += 40f }
                    }
                }
                val yStart = pIdx * curH.toFloat()
                val yEnd = yStart + curH
                val pageStrokes = strokes.filter { s -> s.points.any { it.y in yStart..yEnd } }
                drawInkList(c, pageStrokes, yOffset = yStart)
                drawPageOverlays(c, pIdx, curW, curH)
                doc.finishPage(pg)
            }
        } else {
            val page1 = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create())
            val c = page1.canvas
            c.drawColor(android.graphics.Color.WHITE)
            val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 46f; isFakeBoldText = true; color = android.graphics.Color.BLACK }
            val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; color = android.graphics.Color.DKGRAY }
            var y = 80f
            if (title.isNotBlank()) { c.drawText(title, 60f, y, pTitle); y += 64f }
            plain.lines().forEach { line ->
                if (y < pageH - 80) { c.drawText(line.take(65), 60f, y, pBody); y += 40f }
            }
            drawInkList(c, strokes)
            drawPageOverlays(c, 0, pageW, pageH)
            doc.finishPage(page1)
        }

        attachments.filterIsInstance<NoteAttachment.ImageItem>().forEach { img ->
            val bmp = BitmapFactory.decodeFile(img.path) ?: return@forEach
            val pg = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create())
            val scale = (pageW - 80f) / bmp.width
            val dst = android.graphics.RectF(40f, 40f, 40f + bmp.width * scale, 40f + bmp.height * scale)
            pg.canvas.drawBitmap(bmp, null, dst, null)
            doc.finishPage(pg)
        }

        val out = File(ctx.cacheDir, "${title.ifBlank { "DLNotes" }.take(30)}.pdf")
        FileOutputStream(out).use { doc.writeTo(it) }
        doc.close()
        out
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    runCatching {
        ctx.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Exportar PDF com anotações"
        ))
    }
}

suspend fun exportAndShareMarkdown(ctx: Context, title: String, plain: String, attachments: List<NoteAttachment>) {
    val file = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        if (title.isNotBlank()) sb.append("# ").append(title).append("\n\n")
        if (plain.isNotBlank()) sb.append(plain.trimEnd()).append("\n\n")
        val checks = attachments.filterIsInstance<NoteAttachment.CheckItem>()
        if (checks.isNotEmpty()) {
            sb.append("## Tarefas\n")
            checks.forEach { c -> sb.append(if (c.done) "- [x] " else "- [ ] ").append(c.text).append('\n') }
            sb.append('\n')
        }
        val boxes = attachments.filterIsInstance<NoteAttachment.TextBoxItem>().filter { it.text.isNotBlank() }
        if (boxes.isNotEmpty()) {
            sb.append("## Anotações na página\n")
            boxes.forEach { b -> sb.append("- (Pág. ${b.pageIndex + 1}) ").append(b.text).append('\n') }
        }
        val out = File(ctx.cacheDir, "${title.ifBlank { "DLNotes" }.take(30)}.md")
        if (com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx)) {
            sb.append("\n---\n*Exportado na versão de teste DLNotes*\n")
        }
        out.writeText(sb.toString(), Charsets.UTF_8)
        out
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    runCatching {
        ctx.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/markdown").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Exportar Markdown"
        ))
    }
}

suspend fun exportAndSharePng(ctx: Context, title: String, plain: String, attachments: List<NoteAttachment>, strokes: List<InkStroke>, paperSpec: String = "") {
    val file = withContext(Dispatchers.IO) {
        val pageW = 1080; val pageH = 1528
        val bmp = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        val firstPdf = attachments.filterIsInstance<NoteAttachment.PdfItem>().firstOrNull()
        val templatePdfPath = when {
            paperSpec.startsWith("asset_pdf:") -> runCatching { com.daniellucas.dlnotes.data.BuiltInPdfPlanners.resolveFile(ctx, paperSpec).absolutePath }.getOrNull()
            paperSpec.startsWith("custom_pdf:") -> paperSpec.substringAfter(":")
            else -> null
        }
        if (firstPdf != null) {
            val spec = firstPdf.pages.firstOrNull() ?: PdfPageSpec(0, 0)
            cachedPdfPageBitmap(firstPdf.path, spec.srcPage, pageW, spec.rotation)?.let { pdfBmp ->
                c.drawBitmap(pdfBmp.asAndroidBitmap(), null, android.graphics.RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), null)
            }
        } else if (templatePdfPath != null) {
            cachedPdfPageBitmap(templatePdfPath, 0, pageW, 0)?.let { pdfBmp ->
                c.drawBitmap(pdfBmp.asAndroidBitmap(), null, android.graphics.RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), null)
            }
        }
        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 46f; isFakeBoldText = true; color = android.graphics.Color.BLACK }
        val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; color = android.graphics.Color.DKGRAY }
        var y = 80f
        if (firstPdf == null && templatePdfPath == null) {
            if (title.isNotBlank()) { c.drawText(title, 60f, y, pTitle); y += 64f }
            plain.lines().forEach { line -> if (y < pageH - 80) { c.drawText(line.take(65), 60f, y, pBody); y += 40f } }
        }
        for (s in strokes) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = s.color; strokeWidth = s.width * 1.4f; style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                alpha = (s.pen.alpha * 255).toInt()
            }
            for (i in 1 until s.points.size) {
                val a = s.points[i - 1]; val b = s.points[i]
                c.drawLine(a.x, a.y, b.x, b.y, sp)
            }
        }
        if (com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx)) {
            val wmP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.DKGRAY; textSize = 24f; isFakeBoldText = true; alpha = 160 }
            c.drawText("Versão de Teste • DLNotes", pageW - 330f, pageH - 28f, wmP)
        }
        val out = File(ctx.cacheDir, "${title.ifBlank { "DLNotes" }.take(30)}.png")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        bmp.recycle()
        out
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    runCatching {
        ctx.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Exportar Imagem PNG"
        ))
    }
}

suspend fun printNoteAsPdf(ctx: Context, title: String, plain: String, attachments: List<NoteAttachment>, strokes: List<InkStroke>, paperSpec: String = "") {
    val file = withContext(Dispatchers.IO) {
        val firstPdf = attachments.filterIsInstance<NoteAttachment.PdfItem>().firstOrNull()
        val templatePdfPath = when {
            paperSpec.startsWith("asset_pdf:") -> runCatching { com.daniellucas.dlnotes.data.BuiltInPdfPlanners.resolveFile(ctx, paperSpec).absolutePath }.getOrNull()
            paperSpec.startsWith("custom_pdf:") -> paperSpec.substringAfter(":")
            else -> null
        }
        if (firstPdf != null && strokes.isEmpty() && File(firstPdf.path).exists()) {
            File(firstPdf.path)
        } else if (templatePdfPath != null && strokes.isEmpty() && plain.isBlank() && File(templatePdfPath).exists()) {
            File(templatePdfPath)
        } else {
            val doc = PdfDocument()
            val pageW = 1080; val pageH = 1528
            var pageNum = 1
            val page1 = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create())
            val c = page1.canvas
            c.drawColor(android.graphics.Color.WHITE)
            if (firstPdf != null) {
                val spec = firstPdf.pages.firstOrNull() ?: PdfPageSpec(0, 0)
                cachedPdfPageBitmap(firstPdf.path, spec.srcPage, pageW, spec.rotation)?.let { pdfBmp ->
                    c.drawBitmap(pdfBmp.asAndroidBitmap(), null, android.graphics.RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), null)
                }
            } else if (templatePdfPath != null) {
                cachedPdfPageBitmap(templatePdfPath, 0, pageW, 0)?.let { pdfBmp ->
                    c.drawBitmap(pdfBmp.asAndroidBitmap(), null, android.graphics.RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), null)
                }
            } else {
                val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 46f; isFakeBoldText = true; color = android.graphics.Color.BLACK }
                val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; color = android.graphics.Color.DKGRAY }
                var y = 80f
                if (title.isNotBlank()) { c.drawText(title, 60f, y, pTitle); y += 64f }
                plain.lines().forEach { line -> if (y < pageH - 80) { c.drawText(line.take(65), 60f, y, pBody); y += 40f } }
            }
            for (s in strokes) {
                val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = s.color; strokeWidth = s.width * 1.4f; style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                    alpha = (s.pen.alpha * 255).toInt()
                }
                for (i in 1 until s.points.size) {
                    val a = s.points[i - 1]; val b = s.points[i]
                    c.drawLine(a.x, a.y, b.x, b.y, sp)
                }
            }
            doc.finishPage(page1)
            val out = File(ctx.cacheDir, "${title.ifBlank { "DLNotes" }.take(30)}_print.pdf")
            FileOutputStream(out).use { doc.writeTo(it) }
            doc.close()
            out
        }
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    runCatching {
        ctx.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Imprimir / Salvar PDF"
        ))
    }
}

fun virtualPaperTemplateFor(srcPage: Int, fallback: com.daniellucas.dlnotes.data.PaperTemplate = com.daniellucas.dlnotes.data.PaperTemplate.BLANK): com.daniellucas.dlnotes.data.PaperTemplate =
    when (srcPage) {
        -1 -> com.daniellucas.dlnotes.data.PaperTemplate.BLANK
        -2 -> com.daniellucas.dlnotes.data.PaperTemplate.LINED
        -3 -> com.daniellucas.dlnotes.data.PaperTemplate.GRID
        -4 -> com.daniellucas.dlnotes.data.PaperTemplate.DOTTED
        -5 -> com.daniellucas.dlnotes.data.PaperTemplate.CORNELL
        else -> fallback
    }

internal fun drawVirtualPaperOnCanvas(c: android.graphics.Canvas, template: com.daniellucas.dlnotes.data.PaperTemplate, w: Int, h: Int) {
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(55, 100, 116, 139)
        strokeWidth = 1.6f
    }
    val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(95, 239, 68, 68)
        strokeWidth = 2f
    }
    when (template) {
        com.daniellucas.dlnotes.data.PaperTemplate.LINED -> {
            val step = (h / 28f).coerceAtLeast(36f)
            var y = step * 2f
            while (y < h - 30f) {
                c.drawLine(40f, y, w - 40f, y, linePaint)
                y += step
            }
            c.drawLine(w * 0.12f, 0f, w * 0.12f, h.toFloat(), marginPaint)
        }
        com.daniellucas.dlnotes.data.PaperTemplate.GRID -> {
            val step = (w / 24f).coerceAtLeast(32f)
            var x = step
            while (x < w) { c.drawLine(x, 0f, x, h.toFloat(), linePaint); x += step }
            var y = step
            while (y < h) { c.drawLine(0f, y, w.toFloat(), y, linePaint); y += step }
        }
        com.daniellucas.dlnotes.data.PaperTemplate.DOTTED -> {
            val step = (w / 22f).coerceAtLeast(36f)
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(90, 100, 116, 139) }
            var y = step
            while (y < h) {
                var x = step
                while (x < w) {
                    c.drawCircle(x, y, 2.5f, dotPaint)
                    x += step
                }
                y += step
            }
        }
        com.daniellucas.dlnotes.data.PaperTemplate.CORNELL -> {
            val topY = h * 0.11f
            val botY = h * 0.84f
            val colX = w * 0.28f
            c.drawLine(40f, topY, w - 40f, topY, marginPaint)
            c.drawLine(40f, botY, w - 40f, botY, marginPaint)
            c.drawLine(colX, topY, colX, botY, marginPaint)
            val step = (h / 28f).coerceAtLeast(36f)
            var y = topY + step
            while (y < botY - 12f) {
                c.drawLine(colX + 12f, y, w - 40f, y, linePaint)
                y += step
            }
        }
        else -> {}
    }
}

/**
 * Exporta a nota ou PDF como 1 única imagem PNG contínua (Long Screenshot), ideal para WhatsApp/Telegram.
 */
suspend fun exportAndShareLongImage(
    ctx: Context,
    title: String,
    plain: String,
    attachments: List<NoteAttachment>,
    strokes: List<InkStroke>,
    paperTemplate: com.daniellucas.dlnotes.data.PaperTemplate = com.daniellucas.dlnotes.data.PaperTemplate.BLANK,
    pageBgArgb: Int = android.graphics.Color.WHITE,
) {
    val file = withContext(Dispatchers.IO) {
        val pageW = 1080
        val pageH = 1528
        val pdfItems = attachments.filterIsInstance<NoteAttachment.PdfItem>()
        val pageList = mutableListOf<Pair<String?, PdfPageSpec?>>()
        if (pdfItems.isNotEmpty()) {
            for (pdf in pdfItems) {
                val specs = if (pdf.pages.isNotEmpty()) pdf.pages else (0 until getPdfPageCount(pdf.path).coerceAtLeast(1)).map { PdfPageSpec(it, 0) }
                specs.forEach { sp -> pageList += pdf.path to sp }
            }
        } else {
            val maxStrokeY = strokes.maxOfOrNull { s -> s.points.maxOfOrNull { it.y } ?: 0f } ?: 0f
            val textPages = ((plain.lines().size * 42f + 180f) / pageH).toInt().coerceAtLeast(1)
            val strokePages = ((maxStrokeY / pageH).toInt() + 1).coerceAtLeast(1)
            val totalP = maxOf(textPages, strokePages).coerceIn(1, 8)
            repeat(totalP) { pageList += null to null }
        }
        val cappedPages = pageList.take(8)
        val totalH = (cappedPages.size * pageH).coerceIn(pageH, 12500)
        val bmp = Bitmap.createBitmap(pageW, totalH, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(pageBgArgb)

        cappedPages.forEachIndexed { idx, (pdfPath, spec) ->
            val topY = idx * pageH.toFloat()
            c.save()
            c.translate(0f, topY)
            if (pdfPath != null && spec != null) {
                if (spec.srcPage >= 0) {
                    val tile = renderPdfPageThumbnail(pdfPath, spec.srcPage, pageW, spec.rotation)
                    if (tile != null) {
                        c.drawBitmap(tile, null, android.graphics.RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), null)
                        tile.recycle()
                    }
                } else {
                    c.drawRect(0f, 0f, pageW.toFloat(), pageH.toFloat(), Paint().apply { color = android.graphics.Color.WHITE })
                    drawVirtualPaperOnCanvas(c, virtualPaperTemplateFor(spec.srcPage), pageW, pageH)
                }
            } else {
                drawVirtualPaperOnCanvas(c, paperTemplate, pageW, pageH)
                if (idx == 0) {
                    val isDarkBg = (android.graphics.Color.red(pageBgArgb) * 0.299 + android.graphics.Color.green(pageBgArgb) * 0.587 + android.graphics.Color.blue(pageBgArgb) * 0.114) < 120.0
                    val textCol = if (isDarkBg) android.graphics.Color.WHITE else android.graphics.Color.DKGRAY
                    val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f; isFakeBoldText = true; color = textCol }
                    val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; color = textCol }
                    var y = 84f
                    if (title.isNotBlank()) { c.drawText(title.take(40), 56f, y, pTitle); y += 64f }
                    plain.lines().forEach { line ->
                        if (y < totalH - 60f) { c.drawText(line.take(65), 56f, y, pBody); y += 40f }
                    }
                }
            }
            c.restore()
            if (idx > 0) {
                val sep = Paint().apply { color = android.graphics.Color.argb(70, 128, 128, 128); strokeWidth = 3f }
                c.drawLine(0f, topY, pageW.toFloat(), topY, sep)
            }
        }

        // Desenha todos os traços diretamente no canvas contínuo
        for (s in strokes) {
            if (s.points.size < 2) continue
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = s.color
                strokeWidth = s.width
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                alpha = ((if (s.pen == PenType.TAPE && s.revealed) 0.14f else s.pen.alpha * s.alpha) * 255).toInt().coerceIn(20, 255)
            }
            for (i in 1 until s.points.size) {
                val a = s.points[i - 1]; val b = s.points[i]
                c.drawLine(a.x, a.y, b.x, b.y, sp)
            }
        }

        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val safeName = title.ifBlank { "DLNotes" }.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(36)
        val out = File(dir, "${safeName}_continuo.png")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
        bmp.recycle()
        out
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    runCatching {
        ctx.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                "Compartilhar imagem contínua"
            )
        )
    }
}
