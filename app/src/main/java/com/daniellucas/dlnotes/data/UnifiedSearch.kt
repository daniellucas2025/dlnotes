package com.daniellucas.dlnotes.data

import android.content.Context
import com.daniellucas.dlnotes.mindmap.MindMapStorage
import com.daniellucas.dlnotes.mindmap.MindMapTreeOps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer

enum class SearchSourceFilter(val label: String) {
    ALL("Todos"),
    NOTES("Notas"),
    PDFS("PDFs"),
    MINDMAPS("Mapas"),
    FLASHCARDS("Flashcards"),
    OCR("OCR"),
}

data class UnifiedSearchHit(
    val noteId: String,
    val sourceLabel: String,
    val snippet: String,
)

/**
 * Índice local persistente de texto manuscrito reconhecido via OCR (por noteId).
 * Permite que a busca global na tela inicial encontre palavras escritas à mão instantaneamente.
 */
object NoteOcrIndexStore {
    private val lock = Any()
    private var loaded = false
    private val cache = LinkedHashMap<String, String>()
    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private fun indexFile(ctx: Context): File = File(ctx.filesDir, "dlnotes_ocr_index.json")

    private fun ensureLoaded(ctx: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            runCatching {
                val f = indexFile(ctx)
                if (f.exists()) {
                    val o = JSONObject(f.readText(Charsets.UTF_8))
                    val keys = o.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = o.optString(k, "")
                        if (v.isNotBlank()) cache[k] = v
                    }
                }
            }
            loaded = true
        }
    }

    fun get(ctx: Context, noteId: String): String {
        ensureLoaded(ctx)
        return synchronized(lock) { cache[noteId].orEmpty() }
    }

    fun snapshot(ctx: Context): Map<String, String> {
        ensureLoaded(ctx)
        return synchronized(lock) { HashMap(cache) }
    }

    fun save(ctx: Context, noteId: String, recognizedText: String) {
        if (noteId.isBlank()) return
        ensureLoaded(ctx)
        val clean = recognizedText.trim()
        synchronized(lock) {
            if (clean.isBlank()) cache.remove(noteId) else cache[noteId] = clean
            runCatching {
                val o = JSONObject()
                cache.forEach { (k, v) -> o.put(k, v) }
                indexFile(ctx).writeText(o.toString(), Charsets.UTF_8)
            }
        }
        _revision.value = _revision.value + 1L
    }
}

/**
 * Motor puro de busca global unificada:
 * pesquisa sem acentos e sem distinção de maiúsculas em Notas, PDFs/anexos, Mapas Mentais e OCR manuscrito.
 */
object UnifiedSearchEngine {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun normalize(input: String): String {
        if (input.isEmpty()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "").lowercase()
    }

    private fun isPdfNote(note: Note): Boolean =
        note.attachments.contains("\"PDF\"", ignoreCase = true) ||
            note.attachments.contains(".pdf", ignoreCase = true)

    private fun extractSnippet(source: String, normalizedQuery: String): String {
        val lines = source.lines().map { it.trim() }.filter { it.isNotBlank() }
        val matched = lines.firstOrNull { normalize(it).contains(normalizedQuery) }
            ?: source.trim()
        return if (matched.length > 96) matched.take(93) + "…" else matched
    }

    /** Extrai textos pesquisáveis de anexos JSON (PDFs, caixas de texto, tabelas, fitas de estudo, marcadores). */
    fun extractAttachmentsSearchText(attachmentsJson: String): String {
        if (attachmentsJson.isBlank()) return ""
        return runCatching {
            val arr = JSONArray(attachmentsJson)
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                listOf("name", "label", "text", "content", "title", "answer", "note", "caption").forEach { key ->
                    val v = o.optString(key, "").trim()
                    if (v.isNotBlank()) sb.appendLine(v)
                }
                // Células de tabelas móveis
                val cells = o.optJSONArray("cells")
                if (cells != null) {
                    for (r in 0 until cells.length()) {
                        val row = cells.optJSONArray(r) ?: continue
                        val rowParts = mutableListOf<String>()
                        for (c in 0 until row.length()) {
                            val cell = row.optString(c, "").trim()
                            if (cell.isNotBlank()) rowParts += cell
                        }
                        if (rowParts.isNotEmpty()) sb.appendLine(rowParts.joinToString(" | "))
                    }
                }
            }
            sb.toString()
        }.getOrDefault("")
    }

    /** Extrai texto pesquisável completo de um Mapa Mental (título, tópicos, notas, tags e comentários). */
    fun extractMindMapSearchText(mindMapJson: String): String {
        if (mindMapJson.isBlank()) return ""
        val doc = MindMapStorage.fromJson(mindMapJson) ?: return ""
        val sb = StringBuilder()
        if (doc.title.isNotBlank()) sb.appendLine(doc.title)
        MindMapTreeOps.collectAllNodes(doc.root).forEach { n ->
            if (n.text.isNotBlank()) sb.appendLine(n.text)
            if (n.noteBody.isNotBlank()) sb.appendLine(n.noteBody)
            if (n.tags.isNotEmpty()) sb.appendLine(n.tags.joinToString(" ") { "#$it" })
            n.comments.forEach { c -> if (c.isNotBlank()) sb.appendLine(c) }
        }
        doc.floatingBoxes.forEach { b -> if (b.text.isNotBlank()) sb.appendLine(b.text) }
        return sb.toString()
    }

    fun match(
        note: Note,
        ocrText: String,
        rawQuery: String,
        filter: SearchSourceFilter = SearchSourceFilter.ALL,
    ): UnifiedSearchHit? {
        val cleanQuery = rawQuery.trim().removePrefix("#")
        if (cleanQuery.isBlank()) return null
        val nq = normalize(cleanQuery)
        if (nq.isBlank()) return null

        val isMindMap = note.docType == "MINDMAP" || note.mindMapData.isNotBlank()
        val isFlashcard = note.docType == "FLASHCARD"
        val hasPdf = !isMindMap && !isFlashcard && isPdfNote(note)

        // 1. OCR Manuscrito
        if (filter == SearchSourceFilter.ALL || filter == SearchSourceFilter.OCR) {
            if (ocrText.isNotBlank() && normalize(ocrText).contains(nq)) {
                return UnifiedSearchHit(
                    noteId = note.id,
                    sourceLabel = "OCR Manuscrito",
                    snippet = extractSnippet(ocrText, nq),
                )
            }
            if (filter == SearchSourceFilter.OCR) return null
        }

        // 2. Mapa Mental
        if (isMindMap) {
            if (filter != SearchSourceFilter.ALL && filter != SearchSourceFilter.MINDMAPS) return null
            val titleMatch = normalize(note.title).contains(nq) || normalize(note.tags).contains(nq)
            val mapText = extractMindMapSearchText(note.mindMapData)
            if (mapText.isNotBlank() && normalize(mapText).contains(nq)) {
                return UnifiedSearchHit(
                    noteId = note.id,
                    sourceLabel = "Mapa Mental",
                    snippet = extractSnippet(mapText, nq),
                )
            }
            if (titleMatch || normalize(note.plain).contains(nq)) {
                return UnifiedSearchHit(
                    noteId = note.id,
                    sourceLabel = "Mapa Mental",
                    snippet = extractSnippet(note.plain.ifBlank { note.title }, nq),
                )
            }
            return null
        }

        // 2b. Baralho de Flashcards
        if (isFlashcard) {
            if (filter != SearchSourceFilter.ALL && filter != SearchSourceFilter.FLASHCARDS) return null
            val deckText = listOf(note.title, note.plain, note.tags).filter { it.isNotBlank() }.joinToString("\n")
            if (normalize(deckText).contains(nq)) {
                return UnifiedSearchHit(
                    noteId = note.id,
                    sourceLabel = "Flashcards",
                    snippet = extractSnippet(deckText, nq),
                )
            }
            return null
        }

        // 3. PDF (título, texto, anexos/caixas/tabelas/marcadores)
        if (hasPdf) {
            if (filter != SearchSourceFilter.ALL && filter != SearchSourceFilter.PDFS) return null
            val attText = extractAttachmentsSearchText(note.attachments)
            if (attText.isNotBlank() && normalize(attText).contains(nq)) {
                return UnifiedSearchHit(
                    noteId = note.id,
                    sourceLabel = "PDF",
                    snippet = extractSnippet(attText, nq),
                )
            }
            val baseText = listOf(note.title, note.plain, note.tags).filter { it.isNotBlank() }.joinToString("\n")
            if (normalize(baseText).contains(nq)) {
                return UnifiedSearchHit(
                    noteId = note.id,
                    sourceLabel = "PDF",
                    snippet = extractSnippet(baseText, nq),
                )
            }
            return null
        }

        // 4. Nota comum (título, texto, tags, tabelas/caixas de texto)
        if (filter != SearchSourceFilter.ALL && filter != SearchSourceFilter.NOTES) return null
        val attText = extractAttachmentsSearchText(note.attachments)
        val combined = listOf(note.title, note.plain, note.tags, attText).filter { it.isNotBlank() }.joinToString("\n")
        if (normalize(combined).contains(nq)) {
            return UnifiedSearchHit(
                noteId = note.id,
                sourceLabel = "Nota",
                snippet = extractSnippet(combined, nq),
            )
        }
        return null
    }
}
