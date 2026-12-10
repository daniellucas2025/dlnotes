package com.daniellucas.dlnotes.ui

import android.app.Application
import androidx.core.text.HtmlCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.daniellucas.dlnotes.DLNotesApp
import com.daniellucas.dlnotes.data.*
import com.daniellucas.dlnotes.sync.DriveSync
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

private val TAG_REGEX = Regex("(?<=^|\\s)#([\\p{L}\\p{N}_]+)")
fun extractTags(text: String) = TAG_REGEX.findAll(text).map { it.groupValues[1].lowercase() }.distinct().joinToString(" ")
fun htmlToPlain(html: String) = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()

@OptIn(ExperimentalCoroutinesApi::class)
class NotesViewModel(app: Application) : AndroidViewModel(app) {
    private val db = (app as DLNotesApp).db
    private val settingsRepo = SettingsRepo(app)

    val settings = settingsRepo.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val query = MutableStateFlow("")
    val searchSourceFilter = MutableStateFlow(SearchSourceFilter.ALL)
    val folderFilter = MutableStateFlow<String?>(null)
    val favoritesOnly = MutableStateFlow(false)
    val copiedSnapshotPath = androidx.compose.runtime.mutableStateOf<String?>(null)

    private val unifiedNotesAndHits: StateFlow<Pair<List<Note>, Map<String, UnifiedSearchHit>>> = combine(
        folderFilter,
        favoritesOnly,
        query,
        searchSourceFilter,
        settings,
        NoteOcrIndexStore.revision,
    ) { args ->
        args
    }.flatMapLatest { args ->
        val f = args[0] as String?
        val fav = args[1] as Boolean
        val rawQ = args[2] as String
        val sourceFilter = args[3] as SearchSourceFilter
        val s = args[4] as AppSettings
        val dbFolder = if (f == "__PASTAS_ROOT__") null else f
        // Quando há busca ativa, traz todas as notas do escopo e aplica busca unificada (Notas + PDFs + Mapas + OCR)
        db.notes().observe(dbFolder, "", s.sortOrder.name, s.pinFavoritesTop)
            .map { list ->
                val targetWs = s.currentWorkspace.ifBlank { "Pessoal" }
                val inWorkspace = list.filter {
                    val noteWs = it.workspace.ifBlank { "Pessoal" }
                    noteWs.equals(targetWs, ignoreCase = true)
                }
                val byFolder = if (f == "__PASTAS_ROOT__" && rawQ.isBlank() && !fav) {
                    inWorkspace.filter { it.folderId == null }
                } else inWorkspace
                val byFav = if (fav) byFolder.filter { it.pinned } else byFolder

                val cleanQ = rawQ.trim()
                if (cleanQ.isBlank()) {
                    val byType = when (sourceFilter) {
                        SearchSourceFilter.ALL -> byFav
                        SearchSourceFilter.MINDMAPS -> byFav.filter { it.docType == "MINDMAP" || it.mindMapData.isNotBlank() }
                        SearchSourceFilter.FLASHCARDS -> byFav.filter { it.docType == "FLASHCARD" }
                        SearchSourceFilter.PDFS -> byFav.filter { it.docType != "MINDMAP" && it.docType != "FLASHCARD" && (it.attachments.contains("\"PDF\"", true) || it.attachments.contains(".pdf", true)) }
                        SearchSourceFilter.NOTES -> byFav.filter { it.docType != "MINDMAP" && it.docType != "FLASHCARD" && !it.attachments.contains("\"PDF\"", true) && !it.attachments.contains(".pdf", true) }
                        SearchSourceFilter.OCR -> {
                            val ocrMap = NoteOcrIndexStore.snapshot(getApplication())
                            byFav.filter { !ocrMap[it.id].isNullOrBlank() }
                        }
                    }
                    byType to emptyMap<String, UnifiedSearchHit>()
                } else {
                    val ocrMap = NoteOcrIndexStore.snapshot(getApplication())
                    val hits = LinkedHashMap<String, UnifiedSearchHit>()
                    val matched = ArrayList<Note>()
                    byFav.forEach { n ->
                        val hit = UnifiedSearchEngine.match(n, ocrMap[n.id].orEmpty(), cleanQ, sourceFilter)
                        if (hit != null) {
                            matched += n
                            hits[n.id] = hit
                        }
                    }
                    matched to hits
                }
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<Note>() to emptyMap())

    val notes: StateFlow<List<Note>> = unifiedNotesAndHits
        .map { it.first }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchHits: StateFlow<Map<String, UnifiedSearchHit>> = unifiedNotesAndHits
        .map { it.second }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val allTags: StateFlow<List<String>> = db.notes().observe(null, "", SortOrder.MODIFIED.name, false)
        .map { list -> list.flatMap { it.tags.split(' ') }.filter { it.isNotBlank() }.distinct().sorted() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trash = db.notes().observeTrash().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trashedFolders = db.folders().observeTrash().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val folders: StateFlow<List<Folder>> = combine(db.folders().observe(), settings) { list, s ->
        val targetWs = s.currentWorkspace.ifBlank { "Pessoal" }
        list.filter { (it.workspace.ifBlank { "Pessoal" }).equals(targetWs, ignoreCase = true) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folderCounts: StateFlow<Map<String, Int>> = combine(
        db.notes().observe(null, "", SortOrder.MODIFIED.name, false),
        folders
    ) { list, folderList ->
        val noteCounts = list.mapNotNull { it.folderId }.groupingBy { it }.eachCount()
        val subCounts = folderList.mapNotNull { it.parentId }.groupingBy { it }.eachCount()
        val rootNotes = list.count { it.folderId == null }
        val rootFolders = folderList.count { it.parentId == null }
        buildMap {
            put("__PASTAS_ROOT__", rootFolders + rootNotes)
            folderList.forEach { f ->
                put(f.id, (noteCounts[f.id] ?: 0) + (subCounts[f.id] ?: 0))
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val syncStatus = MutableStateFlow<String?>(null)
    private val autoSyncEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        viewModelScope.launch {
            runCatching {
                val onboardPrefs = getApplication<Application>().getSharedPreferences("dlnotes_onboarding", android.content.Context.MODE_PRIVATE)
                if (!onboardPrefs.getBoolean("welcome_created", false)) {
                    if (db.notes().all().isEmpty()) {
                        val welcomeHtml = "<b>Bem-vindo ao DL Notes!</b><br><br>" +
                            "• <b>S Pen &amp; Celular:</b> use o <b>Modo Mão</b> na barra móvel para rolar com 1 dedo sem riscar.<br>" +
                            "• <b>Personalize sua barra:</b> toque no ícone de ajustes no fim da barra móvel para reordenar ou ocultar ícones.<br>" +
                            "• <b>PDFs grandes:</b> abra PDFs pelo ícone de clipe, nomeie marcadores e acompanhe seu progresso em %.<br>" +
                            "• <b>Fita de Estudo:</b> toque na fita colorida abaixo para revelar e praticar revisão ativa!<br><br>" +
                            "Resposta de exemplo: <i>Legalidade, Impessoalidade, Moralidade, Publicidade e Eficiência (LIMPE).</i>"
                        val welcomeAtts = serializeAttachments(
                            listOf(
                                NoteAttachment.StudyTapeItem(
                                    pageIndex = 0,
                                    xNorm = 0.10f,
                                    yNorm = 0.56f,
                                    widthNorm = 0.72f,
                                    heightDp = 32f,
                                    color = 0xFFEC4899.toInt(),
                                    pattern = "STRIPED",
                                    revealed = false
                                )
                            )
                        )
                        db.notes().upsert(
                            Note(
                                title = "Bem-vindo ao DL Notes",
                                content = welcomeHtml,
                                plain = htmlToPlain(welcomeHtml),
                                paper = PaperTemplate.LINED.name,
                                attachments = welcomeAtts,
                                tags = "#Guia #Dicas",
                                pinned = true
                            )
                        )
                    }
                    onboardPrefs.edit().putBoolean("welcome_created", true).apply()
                }
            }
            settingsRepo.flow.first().let { s ->
                DriveSync.schedule(getApplication(), s.syncEnabled && s.googleEmail != null, s.syncWifiOnly, s.syncIntervalMinutes)
            }
            launch {
                @OptIn(kotlinx.coroutines.FlowPreview::class)
                autoSyncEvents.debounce(250L).collect {
                    val s = settings.value
                    if (s.syncEnabled && s.googleEmail != null) {
                        runCatching {
                            val count = DriveSync.syncNow(getApplication(), forceFullMediaCheck = false)
                            val time = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date())
                            syncStatus.value = "Sincronizado ($count notas) às $time"
                        }
                    }
                }
            }
            while (true) {
                val s = settings.value
                if (s.syncEnabled && s.googleEmail != null && s.syncIntervalMinutes > 0) {
                    val intervalMs = s.syncIntervalMinutes * 60_000L
                    val elapsed = System.currentTimeMillis() - (s.lastSyncAt ?: 0L)
                    if (elapsed >= intervalMs) {
                        runCatching {
                            val count = DriveSync.syncNow(getApplication())
                            val time = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date())
                            syncStatus.value = "Sincronizado ($count notas) às $time"
                        }
                    }
                }
                kotlinx.coroutines.delay(15_000L)
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        val next = transform(settings.value)
        settingsRepo.update(next)
        DriveSync.schedule(getApplication(), next.syncEnabled && next.googleEmail != null, next.syncWifiOnly, next.syncIntervalMinutes)
    }

    fun syncNow(forceFullMediaCheck: Boolean = true) = viewModelScope.launch {
        syncStatus.value = "Sincronizando…"
        syncStatus.value = runCatching {
            val count = DriveSync.syncNow(getApplication(), forceFullMediaCheck = forceFullMediaCheck)
            val fCount = folders.value.size
            val time = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date())
            val nLabel = if (count == 1) "1 nota" else "$count notas"
            val fLabel = if (fCount == 1) "1 pasta" else "$fCount pastas"
            "Sincronizado ($nLabel • $fLabel) às $time"
        }.getOrElse { "Erro: ${it.message ?: "falha na conexão"}" }
    }

    /** Verificação silenciosa e ultrarrápida em primeiro plano (baixa/envia apenas quando há mudança real). */
    fun syncFastTick() = viewModelScope.launch {
        val s = settings.value
        if (!s.syncEnabled || s.googleEmail.isNullOrBlank()) return@launch
        runCatching {
            DriveSync.syncNow(getApplication(), forceFullMediaCheck = false)
        }
    }

    private fun maybeSync() {
        val s = settings.value
        if (s.syncEnabled && s.googleEmail != null) {
            autoSyncEvents.tryEmit(Unit)
            DriveSync.triggerOnce(getApplication(), s.syncWifiOnly)
        }
    }

    suspend fun load(id: String) = db.notes().get(id)

    private fun safeDefaultFolderId(s: AppSettings): String? {
        val candidate = s.defaultFolderId ?: return null
        return if (folders.value.any { it.id == candidate }) candidate else null
    }

    fun newNote(initialText: String?) = settings.value.let { s ->
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val paperSpec = s.defaultPaperSpec.ifBlank { s.paper.name }
        Note(
            content = initialText.orEmpty(),
            plain = initialText.orEmpty(),
            folderId = activeFolder ?: safeDefaultFolderId(s),
            color = s.defaultColor,
            paper = paperSpec,
            workspace = s.currentWorkspace
        )
    }

    suspend fun createPdfNote(path: String, name: String): String {
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val paperSpec = s.defaultPaperSpec.ifBlank { s.paper.name }
        val n = Note(
            title = name.substringBeforeLast('.'),
            folderId = activeFolder ?: safeDefaultFolderId(s),
            color = s.defaultColor,
            paper = paperSpec,
            workspace = s.currentWorkspace,
            attachments = serializeAttachments(listOf(NoteAttachment.PdfItem(path = path, name = name)))
        )
        db.notes().upsert(n)
        maybeSync()
        return n.id
    }

    suspend fun createMergedPdfNote(items: List<Pair<String, String>>): String {
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val paperSpec = s.defaultPaperSpec.ifBlank { s.paper.name }
        val firstTitle = items.firstOrNull()?.second?.substringBeforeLast('.') ?: "PDF Unido"
        val pdfAttachments = items.map { (path, name) -> NoteAttachment.PdfItem(path = path, name = name) }
        val n = Note(
            title = firstTitle,
            folderId = activeFolder ?: safeDefaultFolderId(s),
            color = s.defaultColor,
            paper = paperSpec,
            workspace = s.currentWorkspace,
            attachments = serializeAttachments(pdfAttachments)
        )
        db.notes().upsert(n)
        maybeSync()
        return n.id
    }

    suspend fun createSeparatePdfNotes(items: List<Pair<String, String>>): List<String> {
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val paperSpec = s.defaultPaperSpec.ifBlank { s.paper.name }
        val createdIds = mutableListOf<String>()
        val baseTime = System.currentTimeMillis()
        items.forEachIndexed { idx, (path, name) ->
            val n = Note(
                title = name.substringBeforeLast('.'),
                folderId = activeFolder ?: safeDefaultFolderId(s),
                color = s.defaultColor,
                paper = paperSpec,
                workspace = s.currentWorkspace,
                attachments = serializeAttachments(listOf(NoteAttachment.PdfItem(path = path, name = name))),
                createdAt = baseTime + idx,
                updatedAt = baseTime + idx
            )
            db.notes().upsert(n)
            createdIds += n.id
        }
        maybeSync()
        return createdIds
    }

    fun save(note: Note) = viewModelScope.launch {
        val plain = htmlToPlain(note.content)
        if (note.title.isBlank() && plain.isBlank() && note.strokes.isBlank() && note.attachments.isBlank() && note.mindMapData.isBlank()) return@launch
        val existing = db.notes().get(note.id)
        if (existing != null &&
            existing.title == note.title &&
            existing.plain == plain &&
            existing.content == note.content &&
            existing.strokes == note.strokes &&
            existing.attachments == note.attachments &&
            existing.paper == note.paper &&
            existing.color == note.color &&
            existing.cover == note.cover &&
            existing.coverImage == note.coverImage &&
            existing.folderId == note.folderId &&
            existing.pinned == note.pinned &&
            existing.isLocked == note.isLocked &&
            existing.bookmarkedPages == note.bookmarkedPages &&
            existing.deletedAt == note.deletedAt &&
            existing.docType == note.docType &&
            existing.mindMapData == note.mindMapData &&
            existing.workspace == note.workspace
        ) {
            return@launch
        }
        val saved = note.copy(plain = plain, tags = extractTags(plain), updatedAt = System.currentTimeMillis())
        db.notes().upsert(saved)
        if (saved.docType != "MINDMAP") {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                NoteVersionHistoryStore.recordIfChanged(getApplication(), saved)
            }
        }
        maybeSync()
    }

    fun saveMindMapNote(note: Note) = viewModelScope.launch {
        if (note.mindMapData.isBlank()) return@launch
        db.notes().upsert(note.copy(docType = "MINDMAP", updatedAt = System.currentTimeMillis()))
        maybeSync()
    }

    fun saveFlashcardDeckNote(note: Note) = viewModelScope.launch {
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val existing = db.notes().get(note.id)
        val saved = note.copy(
            docType = "FLASHCARD",
            folderId = existing?.folderId ?: note.folderId ?: activeFolder ?: safeDefaultFolderId(s),
            workspace = existing?.workspace?.ifBlank { s.currentWorkspace } ?: s.currentWorkspace,
            updatedAt = System.currentTimeMillis(),
        )
        db.notes().upsert(saved)
        maybeSync()
    }

    suspend fun createMindMapFromDocument(doc: com.daniellucas.dlnotes.mindmap.MindMapDocument): String {
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val plain = com.daniellucas.dlnotes.mindmap.MindMapTreeOps.collectAllNodes(doc.root)
            .joinToString("\n") { it.text }
        val n = Note(
            id = doc.id,
            title = doc.title.ifBlank { doc.root.text },
            plain = plain,
            docType = "MINDMAP",
            mindMapData = com.daniellucas.dlnotes.mindmap.MindMapStorage.toJson(doc),
            folderId = activeFolder ?: safeDefaultFolderId(s),
            workspace = s.currentWorkspace,
            updatedAt = System.currentTimeMillis(),
        )
        db.notes().upsert(n)
        maybeSync()
        return n.id
    }

    suspend fun createNoteFromMarkdown(title: String, markdown: String): String {
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val html = markdown.lines().joinToString("<br>") { android.text.TextUtils.htmlEncode(it) }
        val plain = htmlToPlain(html)
        val n = Note(
            title = title.ifBlank { "Nota de Mapa Mental" },
            content = html,
            plain = plain,
            tags = extractTags(plain),
            folderId = activeFolder ?: safeDefaultFolderId(s),
            color = s.defaultColor,
            paper = s.defaultPaperSpec.ifBlank { s.paper.name },
            workspace = s.currentWorkspace,
        )
        db.notes().upsert(n)
        maybeSync()
        return n.id
    }

    suspend fun convertNoteToMindMap(note: Note): String {
        val sourceText = htmlToPlain(note.content).ifBlank { note.plain }
        val doc = com.daniellucas.dlnotes.mindmap.MindMapImportExport.fromMarkdown(
            md = sourceText,
            title = note.title.ifBlank { "Mapa Mental" },
        )
        val plain = com.daniellucas.dlnotes.mindmap.MindMapTreeOps.extractPlainSearchText(doc)
        val mapNote = Note(
            id = doc.id,
            title = doc.title,
            plain = plain,
            folderId = note.folderId,
            color = note.color,
            paper = "MINDMAP",
            docType = "MINDMAP",
            mindMapData = com.daniellucas.dlnotes.mindmap.MindMapStorage.toJson(doc),
            workspace = note.workspace.ifBlank { settings.value.currentWorkspace },
        )
        db.notes().upsert(mapNote)
        maybeSync()
        return mapNote.id
    }

    fun moveNoteToFolder(noteId: String, targetFolderId: String?) = viewModelScope.launch {
        val n = db.notes().get(noteId) ?: return@launch
        db.notes().upsert(n.copy(folderId = targetFolderId, updatedAt = System.currentTimeMillis()))
        maybeSync()
    }

    fun moveNotesToFolder(noteIds: Collection<String>, targetFolderId: String?) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        for (id in noteIds) {
            val n = db.notes().get(id) ?: continue
            db.notes().upsert(n.copy(folderId = targetFolderId, updatedAt = now))
        }
        maybeSync()
    }

    fun createFolderAndMove(name: String, color: Int = 0, parentId: String? = null, noteIds: Collection<String>) = viewModelScope.launch {
        val clean = name.trim()
        if (clean.isBlank()) return@launch
        val f = Folder(name = clean, color = color, parentId = parentId, workspace = settings.value.currentWorkspace)
        db.folders().upsert(f)
        val now = System.currentTimeMillis()
        for (id in noteIds) {
            val n = db.notes().get(id) ?: continue
            db.notes().upsert(n.copy(folderId = f.id, updatedAt = now))
        }
        maybeSync()
    }

    suspend fun createFolder(name: String, color: Int = 0, parentId: String? = null): String? {
        val clean = name.trim()
        if (clean.isBlank()) return null
        val f = Folder(name = clean, color = color, parentId = parentId, workspace = settings.value.currentWorkspace)
        db.folders().upsert(f)
        maybeSync()
        return f.id
    }

    fun moveFolderToParent(folderId: String, targetParentId: String?) = viewModelScope.launch {
        if (folderId == targetParentId) return@launch
        // Evita ciclo (mover pasta pai para dentro de sua própria subpasta)
        var cur = targetParentId
        while (cur != null) {
            if (cur == folderId) return@launch
            cur = folders.value.firstOrNull { it.id == cur }?.parentId
        }
        val f = folders.value.firstOrNull { it.id == folderId } ?: return@launch
        db.folders().upsert(f.copy(parentId = targetParentId, updatedAt = System.currentTimeMillis()))
        maybeSync()
    }

    fun togglePin(n: Note) = viewModelScope.launch { db.notes().upsert(n.copy(pinned = !n.pinned, updatedAt = System.currentTimeMillis())); maybeSync() }
    fun toggleLock(n: Note) = viewModelScope.launch { db.notes().upsert(n.copy(isLocked = !n.isLocked, updatedAt = System.currentTimeMillis())); maybeSync() }
    fun setCover(n: Note, cover: Int, coverImage: String = "") = viewModelScope.launch {
        db.notes().upsert(n.copy(cover = cover, coverImage = coverImage, updatedAt = System.currentTimeMillis()))
        maybeSync()
    }
    fun moveToTrash(n: Note) = viewModelScope.launch { db.notes().upsert(n.copy(deletedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())); maybeSync() }
    fun restore(n: Note) = viewModelScope.launch {
        // Se a pasta original ainda estiver na lixeira, restaura para "Todas as notas"
        val folderActive = n.folderId == null || folders.value.any { it.id == n.folderId }
        db.notes().upsert(n.copy(deletedAt = null, folderId = if (folderActive) n.folderId else null, updatedAt = System.currentTimeMillis()))
        maybeSync()
    }
    private suspend fun cleanupOrphanedLocalMedia() {
        val ctx = getApplication<Application>()
        val activeNotes = db.notes().all().filter { it.deletedAt == null || it.deletedAt > 0L }
        val referenced = hashSetOf<String>()
        activeNotes.forEach { note ->
            if (note.coverImage.isNotBlank() && !note.coverImage.startsWith("custom:") && !note.coverImage.startsWith("tpl:")) {
                referenced.add(note.coverImage.substringAfterLast('/'))
            }
            if (note.attachments.isNotBlank()) {
                runCatching {
                    val arr = org.json.JSONArray(note.attachments)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val p = obj.optString("uri").ifBlank { obj.optString("path") }
                        if (p.isNotBlank()) referenced.add(p.substringAfterLast('/'))
                    }
                }
            }
        }
        listOf("attachments", "covers").forEach { dirName ->
            val dir = java.io.File(ctx.filesDir, dirName)
            dir.listFiles()?.forEach { f ->
                if (f.isFile && !f.name.endsWith(".tmp") && f.name !in referenced) {
                    runCatching { f.delete() }
                }
            }
        }
    }

    fun deleteForever(n: Note) = viewModelScope.launch {
        db.notes().upsert(n.copy(title = "", content = "", plain = "", strokes = "", attachments = "", mindMapData = "", coverImage = "", tags = "", deletedAt = -1L, updatedAt = System.currentTimeMillis()))
        cleanupOrphanedLocalMedia()
        maybeSync()
    }
    fun emptyTrash() = viewModelScope.launch {
        val now = System.currentTimeMillis()
        trash.value.forEach { db.notes().upsert(it.copy(title = "", content = "", plain = "", strokes = "", attachments = "", mindMapData = "", coverImage = "", tags = "", deletedAt = -1L, updatedAt = now)) }
        trashedFolders.value.forEach { db.folders().upsert(it.copy(name = "", deletedAt = -1L, updatedAt = now)) }
        cleanupOrphanedLocalMedia()
        maybeSync()
    }

    fun addFolder(name: String, color: Int = 0, parentId: String? = null) = viewModelScope.launch {
        db.folders().upsert(Folder(name = name.trim(), color = color, parentId = parentId, workspace = settings.value.currentWorkspace)); maybeSync()
    }
    fun updateFolder(f: Folder) = viewModelScope.launch {
        db.folders().upsert(f.copy(name = f.name.trim(), updatedAt = System.currentTimeMillis())); maybeSync()
    }
    fun deleteFolder(f: Folder) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        // Move subpastas para o nível acima e envia a pasta (e suas notas) para a lixeira
        folders.value.filter { it.parentId == f.id }.forEach { child ->
            db.folders().upsert(child.copy(parentId = f.parentId, updatedAt = now))
        }
        db.notes().all().filter { it.folderId == f.id && it.deletedAt == null }.forEach { n ->
            db.notes().upsert(n.copy(deletedAt = now, updatedAt = now))
        }
        db.folders().upsert(f.copy(deletedAt = now, updatedAt = now))
        if (folderFilter.value == f.id) folderFilter.value = null
        maybeSync()
    }
    fun restoreFolder(f: Folder) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val parentActive = f.parentId == null || folders.value.any { it.id == f.parentId }
        db.folders().upsert(f.copy(deletedAt = null, parentId = if (parentActive) f.parentId else null, updatedAt = now))
        // Restaura também notas que estavam nessa pasta e foram para a lixeira
        db.notes().all().filter { it.folderId == f.id && it.deletedAt != null && it.deletedAt > 0 }.forEach { n ->
            db.notes().upsert(n.copy(deletedAt = null, updatedAt = now))
        }
        maybeSync()
    }
    fun deleteFolderForever(f: Folder) = viewModelScope.launch {
        db.notes().clearFolder(f.id)
        db.folders().upsert(f.copy(deletedAt = -1L, updatedAt = System.currentTimeMillis()))
        cleanupOrphanedLocalMedia()
        maybeSync()
    }

    // --- MÉTODOS DE PERFIS / WORKSPACES & PACOTE .DLNOTE ---

    fun switchWorkspace(name: String) = viewModelScope.launch {
        folderFilter.value = null
        updateSettings { it.copy(currentWorkspace = name.trim()) }
    }

    fun addWorkspace(name: String) = viewModelScope.launch {
        val clean = name.trim()
        if (clean.isBlank()) return@launch
        val current = settings.value.availableWorkspaces.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .toMutableList()
        val exists = current.firstOrNull { it.equals(clean, ignoreCase = true) }
        if (exists == null) {
            current.add(clean)
            updateSettings { it.copy(availableWorkspaces = current.joinToString(","), currentWorkspace = clean) }
        } else {
            updateSettings { it.copy(currentWorkspace = exists) }
        }
        folderFilter.value = null
    }

    fun moveNotesToWorkspace(noteIds: List<String>, targetWorkspace: String) = viewModelScope.launch {
        val target = targetWorkspace.trim()
        if (target.isBlank() || noteIds.isEmpty()) return@launch
        val now = System.currentTimeMillis()
        for (id in noteIds) {
            val n = db.notes().get(id) ?: continue
            if (!n.workspace.equals(target, ignoreCase = true)) {
                db.notes().upsert(
                    n.copy(
                        workspace = target,
                        folderId = null,
                        updatedAt = now
                    )
                )
            }
        }
        maybeSync()
    }

    fun duplicateNotesToWorkspace(noteIds: List<String>, targetWorkspace: String) = viewModelScope.launch {
        val target = targetWorkspace.trim()
        if (target.isBlank() || noteIds.isEmpty()) return@launch
        val now = System.currentTimeMillis()
        for (id in noteIds) {
            val n = db.notes().get(id) ?: continue
            val copyTitle = if (n.workspace.equals(target, ignoreCase = true)) {
                "${n.title.ifBlank { "Sem título" }} (Cópia)"
            } else {
                n.title
            }
            db.notes().upsert(
                n.copy(
                    id = java.util.UUID.randomUUID().toString(),
                    title = copyTitle,
                    workspace = target,
                    folderId = null,
                    pinned = false,
                    updatedAt = now
                )
            )
        }
        maybeSync()
    }

    fun renameWorkspace(oldName: String, newName: String) = viewModelScope.launch {
        val oldClean = oldName.trim()
        val newClean = newName.trim().replace(",", " ")
        if (oldClean.isBlank() || newClean.isBlank() || oldClean.equals(newClean, ignoreCase = true)) return@launch
        val currentList = parseWorkspaceList(settings.value.availableWorkspaces)
        if (currentList.any { it.equals(newClean, ignoreCase = true) }) return@launch
        val updatedList = currentList.map { if (it.equals(oldClean, ignoreCase = true)) newClean else it }
        val now = System.currentTimeMillis()
        db.folders().all().filter { it.workspace.equals(oldClean, ignoreCase = true) }.forEach { f ->
            db.folders().upsert(f.copy(workspace = newClean, updatedAt = now))
        }
        db.notes().all().filter { it.workspace.equals(oldClean, ignoreCase = true) }.forEach { n ->
            db.notes().upsert(n.copy(workspace = newClean, updatedAt = now))
        }
        updateSettings { st ->
            st.copy(
                availableWorkspaces = updatedList.joinToString(","),
                currentWorkspace = if (st.currentWorkspace.equals(oldClean, ignoreCase = true)) newClean else st.currentWorkspace
            )
        }
        maybeSync()
    }

    fun deleteWorkspace(name: String) = viewModelScope.launch {
        val clean = name.trim()
        val currentList = parseWorkspaceList(settings.value.availableWorkspaces)
        if (currentList.size <= 1) return@launch
        val remaining = currentList.filterNot { it.equals(clean, ignoreCase = true) }
        if (remaining.size == currentList.size) return@launch
        val fallback = remaining.firstOrNull { it.equals("Pessoal", ignoreCase = true) } ?: remaining.first()
        val now = System.currentTimeMillis()
        db.folders().all().filter { it.workspace.equals(clean, ignoreCase = true) }.forEach { f ->
            db.folders().upsert(f.copy(workspace = fallback, updatedAt = now))
        }
        db.notes().all().filter { it.workspace.equals(clean, ignoreCase = true) }.forEach { n ->
            db.notes().upsert(n.copy(workspace = fallback, updatedAt = now))
        }
        updateSettings { st ->
            st.copy(
                availableWorkspaces = remaining.joinToString(","),
                currentWorkspace = if (st.currentWorkspace.equals(clean, ignoreCase = true)) fallback else st.currentWorkspace
            )
        }
        folderFilter.value = null
        maybeSync()
    }

    fun moveFolderTreeToWorkspace(folderId: String, targetWorkspace: String) = viewModelScope.launch {
        val target = targetWorkspace.trim()
        if (target.isBlank()) return@launch
        val allFolders = db.folders().all()
        val rootFolder = allFolders.firstOrNull { it.id == folderId } ?: return@launch
        if (rootFolder.workspace.equals(target, ignoreCase = true)) return@launch

        // Coleta recursivamente a pasta raiz e todas as subpastas
        val treeIds = linkedSetOf(rootFolder.id)
        var added = true
        while (added) {
            added = false
            allFolders.forEach { f ->
                if (f.parentId != null && f.parentId in treeIds && treeIds.add(f.id)) {
                    added = true
                }
            }
        }
        val now = System.currentTimeMillis()
        allFolders.filter { it.id in treeIds }.forEach { f ->
            db.folders().upsert(
                f.copy(
                    workspace = target,
                    parentId = if (f.id == rootFolder.id) null else f.parentId,
                    updatedAt = now
                )
            )
        }
        db.notes().all().filter { it.folderId != null && it.folderId in treeIds }.forEach { n ->
            db.notes().upsert(n.copy(workspace = target, updatedAt = now))
        }
        if (folderFilter.value in treeIds) {
            folderFilter.value = null
        }
        maybeSync()
    }

    fun exportDlNote(note: Note): java.io.File {
        return DlNotePackageHelper.exportToDlNote(getApplication(), note)
    }

    suspend fun createNoteFromPlannerSpec(paperSpec: String): String {
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val builtIn = com.daniellucas.dlnotes.data.BuiltInPdfPlanners.findBySpec(paperSpec)
        val tplEnum = runCatching { PaperTemplate.valueOf(paperSpec) }.getOrNull()
        val noteTitle = builtIn?.title ?: tplEnum?.label ?: "Novo Planner"
        val n = Note(
            title = noteTitle,
            folderId = activeFolder ?: safeDefaultFolderId(s),
            color = s.defaultColor,
            paper = paperSpec,
            workspace = s.currentWorkspace
        )
        db.notes().upsert(n)
        maybeSync()
        return n.id
    }

    suspend fun importDlNote(uri: android.net.Uri): Note? {
        val targetWs = settings.value.currentWorkspace
        val note = DlNotePackageHelper.importDlNote(getApplication(), uri, targetWorkspace = targetWs)
        if (note != null) {
            db.notes().upsert(note)
            maybeSync()
        }
        return note
    }

    suspend fun createNoteFromUserTemplate(tpl: UserNoteTemplate): String {
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val n = Note(
            title = tpl.name,
            content = tpl.content,
            plain = tpl.plain,
            paper = tpl.paper,
            strokes = tpl.strokes,
            attachments = tpl.attachments,
            folderId = activeFolder ?: safeDefaultFolderId(s),
            color = tpl.color,
            cover = tpl.cover,
            workspace = s.currentWorkspace,
            updatedAt = System.currentTimeMillis(),
        )
        db.notes().upsert(n)
        maybeSync()
        return n.id
    }

    suspend fun createNoteWithImage(
        title: String,
        imagePath: String,
        sourceNoteId: String? = null,
        sourceLabel: String = "",
    ): String {
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }
        val items = buildList<NoteAttachment> {
            add(NoteAttachment.ImageItem(path = imagePath))
            if (!sourceNoteId.isNullOrBlank()) {
                add(
                    NoteAttachment.LinkItem(
                        label = sourceLabel.ifBlank { "Ver PDF de origem" },
                        targetNoteId = sourceNoteId,
                        pageIndex = 0,
                        xNorm = 0.06f,
                        yNorm = 0.03f,
                    )
                )
            }
        }
        val attJson = serializeAttachments(items)
        val n = Note(
            title = title.ifBlank { "Recorte de PDF" },
            paper = s.defaultPaperSpec.ifBlank { s.paper.name },
            attachments = attJson,
            folderId = activeFolder ?: safeDefaultFolderId(s),
            color = s.defaultColor,
            workspace = s.currentWorkspace,
            updatedAt = System.currentTimeMillis(),
        )
        db.notes().upsert(n)
        maybeSync()
        return n.id
    }

    suspend fun appendImageToNote(
        noteId: String,
        imagePath: String,
        sourceNoteId: String? = null,
        sourceLabel: String = "",
    ): Boolean {
        val n = db.notes().get(noteId) ?: return false
        val extras = buildList<NoteAttachment> {
            add(NoteAttachment.ImageItem(path = imagePath))
            if (!sourceNoteId.isNullOrBlank()) {
                add(
                    NoteAttachment.LinkItem(
                        label = sourceLabel.ifBlank { "Ver PDF de origem" },
                        targetNoteId = sourceNoteId,
                        pageIndex = 0,
                        xNorm = 0.06f,
                        yNorm = 0.04f,
                    )
                )
            }
        }
        val list = deserializeAttachments(n.attachments) + extras
        db.notes().upsert(n.copy(attachments = serializeAttachments(list), updatedAt = System.currentTimeMillis()))
        maybeSync()
        return true
    }

    suspend fun appendImageToMindMap(noteId: String, topicTitle: String, imagePath: String): Boolean {
        val n = db.notes().get(noteId) ?: return false
        val mmDoc = com.daniellucas.dlnotes.mindmap.MindMapStorage.fromJson(n.mindMapData) ?: return false
        val newNode = com.daniellucas.dlnotes.mindmap.MindMapNode(
            text = topicTitle.ifBlank { "Recorte PDF" },
            attachments = listOf(
                com.daniellucas.dlnotes.mindmap.NodeAttachmentRef(
                    kind = "IMAGE",
                    label = topicTitle.ifBlank { "Recorte PDF" },
                    uriOrPath = imagePath,
                )
            ),
        )
        val nextDoc = mmDoc.copy(
            root = com.daniellucas.dlnotes.mindmap.MindMapTreeOps.addChild(
                mmDoc.root,
                mmDoc.root.id,
                newNode,
                mmDoc.theme.paletteColors
            )
        )
        val json = com.daniellucas.dlnotes.mindmap.MindMapStorage.toJson(nextDoc)
        val plain = com.daniellucas.dlnotes.mindmap.MindMapTreeOps.extractPlainSearchText(nextDoc)
        db.notes().upsert(n.copy(mindMapData = json, plain = plain, updatedAt = System.currentTimeMillis()))
        maybeSync()
        return true
    }

    suspend fun mergeNotes(noteIds: List<String>): String? {
        if (noteIds.size < 2) return null
        val sourceNotes = noteIds.mapNotNull { db.notes().get(it) }.filter { it.docType != "MINDMAP" }
        if (sourceNotes.size < 2) return null
        val s = settings.value
        val activeFolder = folderFilter.value?.takeIf { it != "__PASTAS_ROOT__" }

        val mergedTitle = sourceNotes.take(2).joinToString(" + ") { it.title.ifBlank { "Nota" } } +
            if (sourceNotes.size > 2) " (+${sourceNotes.size - 2})" else ""

        val mergedHtml = buildString {
            sourceNotes.forEachIndexed { idx, n ->
                if (idx > 0) append("<br><hr><br>")
                val header = n.title.ifBlank { "Parte ${idx + 1}" }
                append("<h2>${android.text.TextUtils.htmlEncode(header)}</h2>")
                val body = n.content.ifBlank { n.plain.replace("\n", "<br>") }
                if (body.isNotBlank()) append(body)
            }
        }
        val mergedPlain = htmlToPlain(mergedHtml)

        val mergedAttachments = mutableListOf<NoteAttachment>()
        val mergedStrokes = mutableListOf<InkStroke>()
        var yOffset = 0f
        for (n in sourceNotes) {
            val atts = deserializeAttachments(n.attachments).filterNot { it is NoteAttachment.PageOrderItem }
            mergedAttachments.addAll(atts)
            val sts = deserializeStrokes(n.strokes)
            if (sts.isNotEmpty()) {
                val maxY = sts.maxOfOrNull { st -> st.points.maxOfOrNull { it.y } ?: 0f } ?: 0f
                mergedStrokes.addAll(sts.map { st ->
                    st.copy(points = st.points.map { pt -> pt.copy(y = pt.y + yOffset) })
                })
                yOffset += (maxY + 120f).coerceAtLeast(1528f)
            }
        }

        val firstPaper = sourceNotes.first().paper
        val combined = Note(
            title = mergedTitle,
            content = mergedHtml,
            plain = mergedPlain,
            paper = firstPaper,
            strokes = serializeStrokes(mergedStrokes),
            attachments = serializeAttachments(mergedAttachments),
            folderId = activeFolder ?: sourceNotes.first().folderId ?: s.defaultFolderId,
            color = sourceNotes.first().color,
            workspace = s.currentWorkspace,
            updatedAt = System.currentTimeMillis(),
        )
        db.notes().upsert(combined)
        maybeSync()
        return combined.id
    }
}

internal fun parseWorkspaceList(raw: String): List<String> =
    raw.split(",")
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase() }
        .ifEmpty { listOf("Pessoal") }
