package com.daniellucas.dlnotes.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daniellucas.dlnotes.data.Note
import com.daniellucas.dlnotes.mindmap.DefaultBranchPalette
import com.daniellucas.dlnotes.mindmap.EdgeStyle
import com.daniellucas.dlnotes.mindmap.MindMapDocument
import com.daniellucas.dlnotes.mindmap.MindMapLayoutType
import com.daniellucas.dlnotes.mindmap.MindMapNode
import com.daniellucas.dlnotes.mindmap.MindMapStorage
import com.daniellucas.dlnotes.mindmap.MindMapThemeConfig
import com.daniellucas.dlnotes.mindmap.NodeShape
import com.daniellucas.dlnotes.mindmap.NodeStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class DeckCard(
    val id: String = UUID.randomUUID().toString(),
    val front: String,
    val back: String,
    val category: String = "Geral",
    val errorCount: Int = 0,
    val reviewCount: Int = 0,
    val intervalDays: Int = 0,
    val nextReviewAt: Long = 0L,
    val sourceNoteId: String? = null,
    val sourceLabel: String = "",
    val sourcePageIndex: Int = -1,
)

data class FlashcardDeckData(
    val title: String = "Novo Baralho de Flashcards",
    val description: String = "",
    val accentColor: Int = 0xFF4F46E5.toInt(),
    val cards: List<DeckCard> = emptyList(),
)

object FlashcardDeckStorage {
    private const val DAY_MS = 86_400_000L
    private val CLOZE_REGEX = Regex("\\{\\{([^}]+)\\}\\}")

    val accentPalette = listOf(
        0xFF4F46E5.toInt(), // Índigo
        0xFF2563EB.toInt(), // Azul
        0xFF059669.toInt(), // Esmeralda
        0xFFD97706.toInt(), // Âmbar
        0xFF7C3AED.toInt(), // Roxo
        0xFFDC2626.toInt(), // Vermelho
        0xFF0891B2.toInt(), // Ciano
    )

    fun hasCloze(text: String): Boolean = CLOZE_REGEX.containsMatchIn(text)

    fun renderClozeFront(text: String): String =
        CLOZE_REGEX.replace(text, "_____")

    fun renderClozeBack(frontWithCloze: String, extraBack: String): String {
        val revealed = CLOZE_REGEX.replace(frontWithCloze) { m -> "[${m.groupValues[1].trim()}]" }
        return if (extraBack.isBlank()) revealed else "$revealed\n\n$extraBack"
    }

    /** Aplica agendamento SM-2 por data e atualiza o Caderno de Erros automaticamente. */
    fun applySm2Rating(card: DeckCard, level: Int, nowMs: Long = System.currentTimeMillis()): DeckCard {
        val nextReviews = card.reviewCount + 1
        return when (level) {
            0 -> card.copy(
                errorCount = card.errorCount + 1,
                reviewCount = nextReviews,
                intervalDays = 0,
                nextReviewAt = nowMs,
            )
            1 -> card.copy(
                errorCount = card.errorCount + 1,
                reviewCount = nextReviews,
                intervalDays = 1,
                nextReviewAt = nowMs + DAY_MS,
            )
            2 -> {
                val days = if (card.intervalDays <= 0) 3 else (card.intervalDays * 2).coerceAtMost(30)
                card.copy(
                    reviewCount = nextReviews,
                    intervalDays = days,
                    nextReviewAt = nowMs + days * DAY_MS,
                )
            }
            else -> {
                val days = if (card.intervalDays <= 0) 7 else (card.intervalDays * 3).coerceAtMost(60)
                card.copy(
                    reviewCount = nextReviews,
                    intervalDays = days,
                    nextReviewAt = nowMs + days * DAY_MS,
                )
            }
        }
    }

    fun isDueToday(card: DeckCard, nowMs: Long = System.currentTimeMillis()): Boolean =
        card.nextReviewAt <= 0L || card.nextReviewAt <= nowMs

    fun toJson(deck: FlashcardDeckData): String = JSONObject().apply {
        put("version", 2)
        put("title", deck.title)
        put("description", deck.description)
        put("accentColor", deck.accentColor)
        put("cards", JSONArray().apply {
            deck.cards.forEach { c ->
                put(
                    JSONObject().apply {
                        put("id", c.id)
                        put("front", c.front)
                        put("back", c.back)
                        put("category", c.category)
                        if (c.errorCount > 0) put("errorCount", c.errorCount)
                        if (c.reviewCount > 0) put("reviewCount", c.reviewCount)
                        if (c.intervalDays > 0) put("intervalDays", c.intervalDays)
                        if (c.nextReviewAt > 0L) put("nextReviewAt", c.nextReviewAt)
                        if (!c.sourceNoteId.isNullOrBlank()) put("sourceNoteId", c.sourceNoteId)
                        if (c.sourceLabel.isNotBlank()) put("sourceLabel", c.sourceLabel)
                        if (c.sourcePageIndex >= 0) put("sourcePageIndex", c.sourcePageIndex)
                    }
                )
            }
        })
    }.toString()

    fun fromJson(raw: String, fallbackTitle: String = "Baralho de Flashcards"): FlashcardDeckData {
        if (raw.isBlank()) return FlashcardDeckData(title = fallbackTitle)
        return runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("cards") ?: JSONArray()
            val list = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val front = item.optString("front", "").trim()
                    val back = item.optString("back", "").trim()
                    if (front.isNotBlank() || back.isNotBlank()) {
                        add(
                            DeckCard(
                                id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                                front = front,
                                back = back,
                                category = item.optString("category", "Geral").ifBlank { "Geral" },
                                errorCount = item.optInt("errorCount", 0),
                                reviewCount = item.optInt("reviewCount", 0),
                                intervalDays = item.optInt("intervalDays", 0),
                                nextReviewAt = item.optLong("nextReviewAt", 0L),
                                sourceNoteId = item.optString("sourceNoteId", "").ifBlank { null },
                                sourceLabel = item.optString("sourceLabel", ""),
                                sourcePageIndex = item.optInt("sourcePageIndex", -1),
                            )
                        )
                    }
                }
            }
            FlashcardDeckData(
                title = o.optString("title", fallbackTitle).ifBlank { fallbackTitle },
                description = o.optString("description", ""),
                accentColor = o.optInt("accentColor", 0xFF4F46E5.toInt()),
                cards = list,
            )
        }.getOrDefault(FlashcardDeckData(title = fallbackTitle))
    }

    fun toSearchPlain(deck: FlashcardDeckData): String = buildString {
        appendLine("${deck.cards.size} cartões")
        if (deck.description.isNotBlank()) appendLine(deck.description)
        deck.cards.forEach { c ->
            appendLine("${c.front} — ${c.back}")
        }
    }.trim()

    fun parseBatchText(raw: String, defaultCategory: String = "Importado"): List<DeckCard> {
        return raw.lines().mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.isBlank()) return@mapNotNull null
            val sep = when {
                "::" in trimmed -> "::"
                " | " in trimmed -> " | "
                " - " in trimmed -> " - "
                ";" in trimmed -> ";"
                else -> return@mapNotNull null
            }
            val parts = trimmed.split(sep, limit = 2)
            val f = parts.getOrNull(0)?.trim().orEmpty()
            val b = parts.getOrNull(1)?.trim().orEmpty()
            if (f.isBlank() || b.isBlank()) null
            else DeckCard(front = f, back = b, category = defaultCategory)
        }
    }

    fun countDueToday(rawJson: String, nowMs: Long = System.currentTimeMillis()): Int {
        if (rawJson.isBlank()) return 0
        return runCatching {
            val arr = JSONObject(rawJson).optJSONArray("cards") ?: return 0
            var count = 0
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val next = o.optLong("nextReviewAt", 0L)
                if (next <= 0L || next <= nowMs) count++
            }
            count
        }.getOrDefault(0)
    }

    fun countErrorsFast(rawJson: String): Int {
        if (rawJson.isBlank()) return 0
        return runCatching {
            val arr = JSONObject(rawJson).optJSONArray("cards") ?: return 0
            var count = 0
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optInt("errorCount", 0) > 0) count++
            }
            count
        }.getOrDefault(0)
    }

    /** Extrai cartões candidatos de uma Nota, PDF ou Mapa Mental mantendo link de origem. */
    fun extractCandidateCardsFromNote(candidate: Note): List<DeckCard> {
        val label = candidate.title.ifBlank { if (candidate.docType == "MINDMAP") "Mapa Mental" else "Nota" }
        if (candidate.docType == "MINDMAP" && candidate.mindMapData.isNotBlank()) {
            val mm = MindMapStorage.fromJson(candidate.mindMapData) ?: return emptyList()
            return buildMindMapFlashcards(mm.root).map { fc ->
                DeckCard(
                    front = fc.prompt,
                    back = fc.answer,
                    category = label,
                    sourceNoteId = candidate.id,
                    sourceLabel = "Mapa: $label",
                    sourcePageIndex = -1,
                )
            }
        }
        val out = mutableListOf<DeckCard>()
        // 1. Extrai fitas de estudo, caixas de texto e tabelas dos anexos
        val atts = deserializeAttachments(candidate.attachments)
        atts.forEach { att ->
            when (att) {
                is NoteAttachment.StudyTapeItem -> {
                    out += DeckCard(
                        front = "Fita de Estudo (Pág. ${att.pageIndex + 1}) — $label",
                        back = "Tente recordar o conteúdo coberto pela fita na página ${att.pageIndex + 1} e toque em 'Ver origem' para conferir.",
                        category = "Fita de Estudo",
                        sourceNoteId = candidate.id,
                        sourceLabel = "$label • Pág. ${att.pageIndex + 1}",
                        sourcePageIndex = att.pageIndex,
                    )
                }
                is NoteAttachment.TextBoxItem -> {
                    val txt = att.text.trim()
                    if (txt.isNotBlank()) {
                        out += DeckCard(
                            front = "$label (Pág. ${att.pageIndex + 1})",
                            back = txt,
                            category = "Caixa de Texto",
                            sourceNoteId = candidate.id,
                            sourceLabel = "$label • Pág. ${att.pageIndex + 1}",
                            sourcePageIndex = att.pageIndex,
                        )
                    }
                }
                is NoteAttachment.TableItem -> {
                    val header = att.title.ifBlank {
                        att.rows.firstOrNull()?.filter { it.isNotBlank() }?.joinToString(" | ").orEmpty()
                    }
                    val body = att.rows.drop(1).mapNotNull { row ->
                        val r = row.filter { it.isNotBlank() }.joinToString(" • ")
                        r.takeIf { it.isNotBlank() }
                    }.joinToString("\n")
                    if (header.isNotBlank() && body.isNotBlank()) {
                        out += DeckCard(
                            front = header,
                            back = body,
                            category = "Tabela",
                            sourceNoteId = candidate.id,
                            sourceLabel = "$label • Pág. ${att.pageIndex + 1}",
                            sourcePageIndex = att.pageIndex,
                        )
                    }
                }
                else -> Unit
            }
        }
        // 2. Linhas "Pergunta :: Resposta" no texto da nota
        val fromLines = parseBatchText(candidate.plain, label).map {
            it.copy(sourceNoteId = candidate.id, sourceLabel = label, sourcePageIndex = 0)
        }
        out += fromLines
        // 3. Fallback com o resumo da nota
        if (out.isEmpty() && candidate.plain.isNotBlank()) {
            out += DeckCard(
                front = label,
                back = candidate.plain.trim().take(500),
                category = "Nota",
                sourceNoteId = candidate.id,
                sourceLabel = label,
                sourcePageIndex = 0,
            )
        }
        return out
    }

    /** Gera texto estruturado para uma Nota "Caderno de Erros" a partir dos cartões errados. */
    fun buildErrorNotebookMarkdown(deck: FlashcardDeckData): String {
        val errors = deck.cards.filter { it.errorCount > 0 }.sortedByDescending { it.errorCount }
        val target = errors.ifEmpty { deck.cards }
        return buildString {
            appendLine("CADERNO DE ERROS — ${deck.title}")
            appendLine("Total de pontos para reforçar: ${target.size}")
            appendLine()
            target.forEachIndexed { idx, c ->
                val frontShown = if (hasCloze(c.front)) renderClozeFront(c.front) else c.front
                val backShown = if (hasCloze(c.front)) renderClozeBack(c.front, c.back) else c.back
                val errTag = if (c.errorCount > 0) " (${c.errorCount}× erro)" else ""
                appendLine("${idx + 1}. [${c.category}]$errTag $frontShown")
                appendLine("   → Resposta: $backShown")
                if (c.sourceLabel.isNotBlank()) appendLine("   • Origem: ${c.sourceLabel}")
                appendLine()
            }
        }.trim()
    }

    /** Converte um Baralho (ou só o Caderno de Erros) em um Mapa Mental agrupado por categoria. */
    fun buildMindMapFromDeck(deck: FlashcardDeckData, onlyErrors: Boolean = false): MindMapDocument {
        val cards = (if (onlyErrors) deck.cards.filter { it.errorCount > 0 } else deck.cards).ifEmpty { deck.cards }
        val grouped = cards.groupBy { it.category.ifBlank { "Geral" } }
        val catNodes = grouped.entries.mapIndexed { idx, (cat, items) ->
            val col = DefaultBranchPalette[idx % DefaultBranchPalette.size]
            MindMapNode(
                text = cat,
                style = NodeStyle(branchColor = col),
                children = items.take(24).map { c ->
                    val frontClean = if (hasCloze(c.front)) renderClozeFront(c.front) else c.front
                    val backClean = if (hasCloze(c.front)) renderClozeBack(c.front, c.back) else c.back
                    MindMapNode(
                        text = frontClean.take(100),
                        noteBody = backClean,
                        style = NodeStyle(branchColor = col),
                        children = if (backClean.isNotBlank()) listOf(
                            MindMapNode(text = backClean.take(140), style = NodeStyle(branchColor = col))
                        ) else emptyList(),
                    )
                },
            )
        }
        val title = if (onlyErrors) "Mapa de Erros — ${deck.title}" else "Mapa — ${deck.title}"
        return MindMapDocument(
            title = title,
            layout = MindMapLayoutType.CLASSIC,
            theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.CURVED_BEZIER),
            root = MindMapNode(
                text = title,
                style = NodeStyle(
                    fillColor = deck.accentColor,
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 17f,
                    shape = NodeShape.PILL,
                ),
                children = catNodes,
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlashcardDeckScreen(
    vm: NotesViewModel,
    noteId: String?,
    onOpenDocument: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val allNotes by vm.notes.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var resolvedId by rememberSaveable(noteId) { mutableStateOf(noteId ?: UUID.randomUUID().toString()) }
    var backingNote by remember { mutableStateOf<Note?>(null) }
    var deck by remember { mutableStateOf<FlashcardDeckData?>(null) }

    // 0 = Todos, 1 = Para Hoje (SM-2), 2 = Caderno de Erros
    var activeTab by remember { mutableIntStateOf(0) }
    var studyDeckOverride by remember { mutableStateOf<List<DeckCard>?>(null) }
    var editingCard by remember { mutableStateOf<DeckCard?>(null) }
    var showNewCardDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showBatchImportDialog by remember { mutableStateOf(false) }
    var showPullFromDocDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var filterCategory by remember { mutableStateOf("Todos") }

    LaunchedEffect(noteId) {
        val loaded = noteId?.let { vm.load(it) }
        backingNote = loaded
        deck = if (loaded != null) {
            resolvedId = loaded.id
            FlashcardDeckStorage.fromJson(loaded.content, loaded.title.ifBlank { "Baralho de Flashcards" })
        } else {
            FlashcardDeckData(title = "Novo Baralho de Flashcards")
        }
    }

    val currentDeck = deck
    if (currentDeck == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    fun persistDeck(d: FlashcardDeckData) {
        val base = backingNote ?: Note(
            id = resolvedId,
            docType = "FLASHCARD",
            workspace = settings.currentWorkspace.ifBlank { "Pessoal" },
        )
        val updated = base.copy(
            id = resolvedId,
            title = d.title.ifBlank { "Baralho de Flashcards" },
            content = FlashcardDeckStorage.toJson(d),
            plain = FlashcardDeckStorage.toSearchPlain(d),
            docType = "FLASHCARD",
            color = d.accentColor,
            updatedAt = System.currentTimeMillis(),
        )
        backingNote = updated
        vm.saveFlashcardDeckNote(updated)
    }

    LaunchedEffect(currentDeck) {
        delay(500L)
        persistDeck(currentDeck)
    }

    // Atualização ao vivo quando outro aparelho sincroniza este mesmo baralho aberto
    val remoteSyncTick by com.daniellucas.dlnotes.sync.DriveSync.remoteNotesUpdatedTick.collectAsStateWithLifecycle()
    LaunchedEffect(remoteSyncTick) {
        if (remoteSyncTick == 0L) return@LaunchedEffect
        val fresh = vm.load(resolvedId) ?: return@LaunchedEffect
        val curUpdated = backingNote?.updatedAt ?: 0L
        if (fresh.updatedAt > curUpdated) {
            backingNote = fresh
            deck = FlashcardDeckStorage.fromJson(fresh.content, fresh.title.ifBlank { "Baralho de Flashcards" })
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            deck?.let { persistDeck(it) }
        }
    }

    val accent = Color(currentDeck.accentColor)
    val nowMs = System.currentTimeMillis()
    val dueCards = remember(currentDeck.cards) {
        currentDeck.cards.filter { FlashcardDeckStorage.isDueToday(it, nowMs) }
    }
    val errorCards = remember(currentDeck.cards) {
        currentDeck.cards.filter { it.errorCount > 0 }.sortedByDescending { it.errorCount }
    }
    val tabCards = when (activeTab) {
        1 -> dueCards
        2 -> errorCards
        else -> currentDeck.cards
    }
    val categories = remember(tabCards) {
        val distinct = tabCards.map { it.category }.distinct()
        if (distinct.size > 1) listOf("Todos") + distinct else emptyList()
    }
    val visibleCards = remember(tabCards, filterCategory) {
        if (filterCategory == "Todos" || filterCategory !in categories) tabCards
        else tabCards.filter { it.category == filterCategory }
    }

    fun exportErrorNotebookNote() {
        scope.launch {
            val md = FlashcardDeckStorage.buildErrorNotebookMarkdown(currentDeck)
            val newNoteId = vm.createNoteFromMarkdown("Caderno de Erros — ${currentDeck.title}", md)
            Toast.makeText(ctx, "Caderno de Erros criado como Nota!", Toast.LENGTH_SHORT).show()
            onOpenDocument(newNoteId)
        }
    }

    fun exportDeckToMindMap(onlyErrors: Boolean) {
        scope.launch {
            val mapDoc = FlashcardDeckStorage.buildMindMapFromDeck(currentDeck, onlyErrors = onlyErrors)
            val mapNoteId = vm.createMindMapFromDocument(mapDoc)
            Toast.makeText(ctx, "Mapa Mental gerado com sucesso!", Toast.LENGTH_SHORT).show()
            onOpenDocument(mapNoteId)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        persistDeck(currentDeck)
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                    }
                },
                title = {
                    Column(modifier = Modifier.clickable { showRenameDialog = true }) {
                        Text(
                            currentDeck.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${currentDeck.cards.size} cartões • ${dueCards.size} p/ hoje • ${errorCards.size} erros",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (visibleCards.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = { studyDeckOverride = visibleCards },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Estudar")
                        }
                    }
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(Icons.Default.MoreVert, "Opções do baralho")
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Renomear / Cor do baralho") },
                                leadingIcon = { Icon(Icons.Default.Edit, null) },
                                onClick = { showMoreMenu = false; showRenameDialog = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Puxar de Nota / PDF / Mapa") },
                                leadingIcon = { Icon(Icons.Default.Download, null) },
                                onClick = { showMoreMenu = false; showPullFromDocDialog = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Importar lista (Pergunta :: Resposta)") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                                onClick = { showMoreMenu = false; showBatchImportDialog = true },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Gerar Nota: Caderno de Erros") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, null) },
                                enabled = currentDeck.cards.isNotEmpty(),
                                onClick = { showMoreMenu = false; exportErrorNotebookNote() },
                            )
                            DropdownMenuItem(
                                text = { Text("Gerar Mapa Mental deste Baralho") },
                                leadingIcon = { Icon(Icons.Default.AccountTree, null) },
                                enabled = currentDeck.cards.isNotEmpty(),
                                onClick = { showMoreMenu = false; exportDeckToMindMap(onlyErrors = false) },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewCardDialog = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Novo Cartão") },
                containerColor = accent,
                contentColor = Color.White,
            )
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Abas intuitivas: Todos | Para Hoje (SM-2) | Caderno de Erros
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val tabs = listOf(
                    "Todos (${currentDeck.cards.size})",
                    "Hoje (${dueCards.size})",
                    "Erros (${errorCards.size})",
                )
                tabs.forEachIndexed { idx, lbl ->
                    SegmentedButton(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx; filterCategory = "Todos" },
                        shape = SegmentedButtonDefaults.itemShape(idx, tabs.size),
                    ) {
                        Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Banner contextual do Caderno de Erros
            if (activeTab == 2) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFDC2626).copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, Color(0xFFDC2626).copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Warning, null, tint = Color(0xFFDC2626), modifier = Modifier.size(20.dp))
                            Text(
                                "Caderno de Erros (${errorCards.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFDC2626),
                            )
                        }
                        Text(
                            "Cartões marcados como 'Errei' ou 'Difícil' entram automaticamente aqui ordenados pelos mais errados.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (errorCards.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { studyDeckOverride = errorCards },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Estudar Erros", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { exportErrorNotebookNote() },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Gerar Nota", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            } else if (currentDeck.cards.isEmpty()) {
                // Atalhos rápidos quando o baralho está vazio
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showPullFromDocDialog = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Puxar Nota/Mapa", maxLines = 1)
                    }
                    OutlinedButton(onClick = { showBatchImportDialog = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Colar Lista", maxLines = 1)
                    }
                }
            }

            // Filtros por categoria
            if (categories.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = filterCategory == cat,
                            onClick = { filterCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) },
                            shape = CircleShape,
                        )
                    }
                }
            }

            if (visibleCards.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            if (activeTab == 2) Icons.Default.CheckCircle else Icons.Default.Style,
                            null,
                            Modifier.size(48.dp),
                            tint = if (activeTab == 2) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                        Text(
                            when (activeTab) {
                                1 -> "Tudo revisado por hoje!"
                                2 -> "Nenhum erro pendente!"
                                else -> "Nenhum cartão neste baralho"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            when (activeTab) {
                                1 -> "Todos os cartões estão em dia pela revisão espaçada."
                                2 -> "Cartões errados ou difíceis durante o estudo aparecerão aqui automaticamente."
                                else -> "Toque em '+ Novo Cartão' ou puxe de uma Nota, PDF ou Mapa Mental."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(visibleCards, key = { _, item -> item.id }) { idx, card ->
                        val hasCloze = FlashcardDeckStorage.hasCloze(card.front)
                        val frontDisplay = if (hasCloze) FlashcardDeckStorage.renderClozeFront(card.front) else card.front
                        val backDisplay = if (hasCloze) FlashcardDeckStorage.renderClozeBack(card.front, card.back) else card.back
                        ElevatedCard(
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingCard = card },
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(shape = CircleShape, color = accent.copy(alpha = 0.14f)) {
                                        Text(
                                            "#${idx + 1} • ${card.category}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                    if (hasCloze) {
                                        Surface(shape = CircleShape, color = Color(0xFF0891B2).copy(alpha = 0.15f)) {
                                            Text(
                                                "Lacuna",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF0891B2),
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    if (card.errorCount > 0) {
                                        Surface(shape = CircleShape, color = Color(0xFFDC2626).copy(alpha = 0.14f)) {
                                            Text(
                                                "${card.errorCount}× erro",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFDC2626),
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    if (activeTab == 2 && card.errorCount > 0) {
                                        IconButton(
                                            onClick = {
                                                deck = currentDeck.copy(
                                                    cards = currentDeck.cards.map {
                                                        if (it.id == card.id) it.copy(errorCount = 0) else it
                                                    }
                                                )
                                            },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(Icons.Default.CheckCircle, "Marcar erro como superado", Modifier.size(17.dp), tint = Color(0xFF059669))
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            val dup = card.copy(id = UUID.randomUUID().toString(), errorCount = 0, reviewCount = 0, nextReviewAt = 0L)
                                            deck = currentDeck.copy(cards = currentDeck.cards + dup)
                                        },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(Icons.Default.ContentCopy, "Duplicar cartão", Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            deck = currentDeck.copy(cards = currentDeck.cards.filterNot { it.id == card.id })
                                        },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(Icons.Default.Delete, "Excluir cartão", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                                Text(frontDisplay, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                Text(
                                    backDisplay,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!card.sourceNoteId.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onOpenDocument(card.sourceNoteId) }
                                            .padding(vertical = 2.dp),
                                    ) {
                                        Icon(Icons.Default.Link, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                        Text(
                                            card.sourceLabel.ifBlank { "Abrir origem" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Sessão de Estudo 3D com persistência SM-2 + Caderno de Erros + Link de Origem
    studyDeckOverride?.let { sessionCards ->
        val reviewItems = remember(sessionCards) {
            sessionCards.map { c ->
                FlashcardItem(
                    pageIndex = c.sourcePageIndex,
                    prompt = c.front,
                    answer = c.back,
                    category = c.category,
                    cardId = c.id,
                    sourceNoteId = c.sourceNoteId,
                    sourceLabel = c.sourceLabel,
                )
            }
        }
        FlashcardsReviewDialog(
            cards = reviewItems,
            onJumpToPage = {},
            onDismiss = { studyDeckOverride = null },
            title = if (activeTab == 2) "Caderno de Erros — ${currentDeck.title}" else currentDeck.title,
            onRateCard = { ratedItem, level ->
                if (ratedItem.cardId.isNotBlank()) {
                    val updatedCards = currentDeck.cards.map { c ->
                        if (c.id == ratedItem.cardId) FlashcardDeckStorage.applySm2Rating(c, level)
                        else c
                    }
                    deck = currentDeck.copy(cards = updatedCards)
                }
            },
            onOpenSource = { srcId, _ ->
                studyDeckOverride = null
                onOpenDocument(srcId)
            },
        )
    }

    // Criar / Editar Cartão (com suporte rápido a Lacuna {{...}})
    if (showNewCardDialog || editingCard != null) {
        val target = editingCard
        var frontDraft by remember(target?.id) { mutableStateOf(target?.front.orEmpty()) }
        var backDraft by remember(target?.id) { mutableStateOf(target?.back.orEmpty()) }
        var catDraft by remember(target?.id) { mutableStateOf(target?.category ?: "Geral") }

        AlertDialog(
            onDismissRequest = {
                showNewCardDialog = false
                editingCard = null
            },
            title = { Text(if (target == null) "Novo Cartão" else "Editar Cartão") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = frontDraft,
                        onValueChange = { frontDraft = it },
                        label = { Text("Pergunta / Frente (use {{termo}} p/ lacuna)") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(
                            onClick = { frontDraft = (frontDraft.trimEnd() + " {{palavra}}").trimStart() },
                            label = { Text("+ Lacuna {{...}}", style = MaterialTheme.typography.labelSmall) },
                        )
                        if (FlashcardDeckStorage.hasCloze(frontDraft)) {
                            Text("Lacuna ativa!", style = MaterialTheme.typography.labelSmall, color = Color(0xFF0891B2))
                        }
                    }
                    OutlinedTextField(
                        value = backDraft,
                        onValueChange = { backDraft = it },
                        label = { Text(if (FlashcardDeckStorage.hasCloze(frontDraft)) "Explicação extra (opcional)" else "Resposta / Verso") },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = catDraft,
                        onValueChange = { catDraft = it },
                        label = { Text("Categoria / Assunto") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                val canSave = frontDraft.isNotBlank() && (backDraft.isNotBlank() || FlashcardDeckStorage.hasCloze(frontDraft))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (target == null) {
                        TextButton(
                            enabled = canSave,
                            onClick = {
                                val created = DeckCard(
                                    front = frontDraft.trim(),
                                    back = backDraft.trim(),
                                    category = catDraft.trim().ifBlank { "Geral" },
                                )
                                deck = currentDeck.copy(cards = currentDeck.cards + created)
                                frontDraft = ""
                                backDraft = ""
                            },
                        ) { Text("Salvar e +1") }
                    }
                    Button(
                        enabled = canSave,
                        onClick = {
                            val updatedCard = (target ?: DeckCard(front = "", back = "")).copy(
                                front = frontDraft.trim(),
                                back = backDraft.trim(),
                                category = catDraft.trim().ifBlank { "Geral" },
                            )
                            deck = if (target == null) {
                                currentDeck.copy(cards = currentDeck.cards + updatedCard)
                            } else {
                                currentDeck.copy(cards = currentDeck.cards.map { if (it.id == target.id) updatedCard else it })
                            }
                            showNewCardDialog = false
                            editingCard = null
                        },
                    ) { Text("Salvar") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewCardDialog = false; editingCard = null }) { Text("Cancelar") }
            },
        )
    }

    // Renomear / Cor do Baralho
    if (showRenameDialog) {
        var titleDraft by remember(currentDeck.title) { mutableStateOf(currentDeck.title) }
        var descDraft by remember(currentDeck.description) { mutableStateOf(currentDeck.description) }
        var colDraft by remember(currentDeck.accentColor) { mutableIntStateOf(currentDeck.accentColor) }

        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Configurar Baralho") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it },
                        label = { Text("Nome do baralho") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = descDraft,
                        onValueChange = { descDraft = it },
                        label = { Text("Descrição (opcional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Cor de destaque", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlashcardDeckStorage.accentPalette.forEach { col ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(col))
                                    .clickable { colDraft = col },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (colDraft == col) {
                                    Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    deck = currentDeck.copy(
                        title = titleDraft.trim().ifBlank { "Baralho de Flashcards" },
                        description = descDraft.trim(),
                        accentColor = colDraft,
                    )
                    showRenameDialog = false
                }) { Text("Aplicar") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancelar") }
            },
        )
    }

    // Importar lista em lote
    if (showBatchImportDialog) {
        var batchText by remember { mutableStateOf("") }
        var batchCat by remember { mutableStateOf("Importado") }
        AlertDialog(
            onDismissRequest = { showBatchImportDialog = false },
            title = { Text("Importar Lista de Flashcards") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Digite ou cole 1 cartão por linha usando '::' entre pergunta e resposta.\nEx.: Princípio da Legalidade :: Só fazer o que a lei autoriza",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = batchCat,
                        onValueChange = { batchCat = it },
                        label = { Text("Categoria") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = batchText,
                        onValueChange = { batchText = it },
                        label = { Text("Pergunta :: Resposta") },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val imported = FlashcardDeckStorage.parseBatchText(batchText, batchCat.trim().ifBlank { "Importado" })
                    if (imported.isNotEmpty()) {
                        deck = currentDeck.copy(cards = currentDeck.cards + imported)
                    }
                    showBatchImportDialog = false
                }) { Text("Importar") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchImportDialog = false }) { Text("Cancelar") }
            },
        )
    }

    // Puxar cartões de Nota / PDF / Mapa Mental com prévia selecionável + anti-duplicata
    if (showPullFromDocDialog) {
        var pickedNote by remember { mutableStateOf<Note?>(null) }
        val existingFronts = remember(currentDeck.cards) {
            currentDeck.cards.map { it.front.trim().lowercase() }.toSet()
        }
        val candidates = remember(allNotes, resolvedId) {
            allNotes.filter { it.id != resolvedId && it.docType != "FLASHCARD" && it.deletedAt == null }
        }
        val extracted = remember(pickedNote) {
            pickedNote?.let { FlashcardDeckStorage.extractCandidateCardsFromNote(it) }.orEmpty()
        }
        val selectedIds = remember(extracted) {
            mutableStateMapOf<String, Boolean>().apply {
                extracted.forEach { c -> put(c.id, c.front.trim().lowercase() !in existingFronts) }
            }
        }

        AlertDialog(
            onDismissRequest = { showPullFromDocDialog = false },
            title = {
                Text(if (pickedNote == null) "Puxar de Nota, PDF ou Mapa" else "Selecionar cartões (${extracted.size})")
            },
            text = {
                if (pickedNote == null) {
                    if (candidates.isEmpty()) {
                        Text("Nenhuma nota, PDF ou mapa mental disponível neste perfil.")
                    } else {
                        LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(candidates) { _, c ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { pickedNote = c },
                                ) {
                                    Row(
                                        Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            if (c.docType == "MINDMAP") Icons.Default.AccountTree else Icons.Default.Description,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(c.title.ifBlank { "Sem título" }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                if (c.docType == "MINDMAP") "Mapa Mental" else "Nota / PDF",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (extracted.isEmpty()) {
                    Text("Não encontramos cartões prontos neste documento.")
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(extracted) { _, card ->
                            val isDup = card.front.trim().lowercase() in existingFronts
                            val checked = selectedIds[card.id] == true
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedIds[card.id] = !checked },
                            ) {
                                Row(
                                    Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Checkbox(checked = checked, onCheckedChange = { selectedIds[card.id] = it })
                                    Column(Modifier.weight(1f)) {
                                        Text(card.front, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(card.back, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (isDup) {
                                            Text("Já existe neste baralho", style = MaterialTheme.typography.labelSmall, color = Color(0xFFD97706))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (pickedNote != null && extracted.isNotEmpty()) {
                    val chosen = extracted.filter { selectedIds[it.id] == true }
                    Button(
                        enabled = chosen.isNotEmpty(),
                        onClick = {
                            deck = currentDeck.copy(cards = currentDeck.cards + chosen)
                            Toast.makeText(ctx, "${chosen.size} cartão(ões) adicionado(s)!", Toast.LENGTH_SHORT).show()
                            showPullFromDocDialog = false
                        },
                    ) { Text("Adicionar (${chosen.size})") }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (pickedNote != null) pickedNote = null else showPullFromDocDialog = false
                }) { Text(if (pickedNote != null) "Voltar" else "Fechar") }
            },
        )
    }
}

/**
 * Ponte leve reutilizável em Notas, PDFs e Mapas Mentais:
 * envia 1 ou mais cartões diretamente para um Baralho de Flashcards existente ou novo, preservando link de origem.
 */
@Composable
fun SendToFlashcardDeckDialog(
    vm: NotesViewModel,
    cardsToSend: List<DeckCard>,
    suggestedDeckTitle: String,
    onDismiss: () -> Unit,
    onSent: (deckId: String, count: Int) -> Unit = { _, _ -> },
) {
    val allNotes by vm.notes.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val existingDecks = remember(allNotes) {
        allNotes.filter { it.docType == "FLASHCARD" && it.deletedAt == null }
    }
    var newDeckName by remember(suggestedDeckTitle) { mutableStateOf(suggestedDeckTitle.ifBlank { "Novo Baralho" }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enviar para Baralho (${cardsToSend.size})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cardsToSend.isEmpty()) {
                    Text("Nenhum cartão disponível para enviar neste momento.")
                } else {
                    Text(
                        "Escolha um baralho existente ou crie um novo para receber ${cardsToSend.size} cartão(ões) com link de origem:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (existingDecks.isNotEmpty()) {
                        LazyColumn(Modifier.heightIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(existingDecks) { _, deckNote ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val cur = FlashcardDeckStorage.fromJson(deckNote.content, deckNote.title)
                                            val existingKeys = cur.cards.map { it.front.trim().lowercase() }.toSet()
                                            val fresh = cardsToSend.filter { it.front.trim().lowercase() !in existingKeys }
                                            val merged = cur.copy(cards = cur.cards + (fresh.ifEmpty { cardsToSend }))
                                            vm.saveFlashcardDeckNote(
                                                deckNote.copy(
                                                    content = FlashcardDeckStorage.toJson(merged),
                                                    plain = FlashcardDeckStorage.toSearchPlain(merged),
                                                )
                                            )
                                            onSent(deckNote.id, fresh.size.coerceAtLeast(cardsToSend.size))
                                            onDismiss()
                                        },
                                ) {
                                    Row(
                                        Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(Icons.Default.Style, null, tint = MaterialTheme.colorScheme.primary)
                                        Text(deckNote.title.ifBlank { "Baralho" }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                    OutlinedTextField(
                        value = newDeckName,
                        onValueChange = { newDeckName = it },
                        label = { Text("Ou criar novo baralho") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            if (cardsToSend.isNotEmpty()) {
                Button(
                    enabled = newDeckName.isNotBlank(),
                    onClick = {
                        val newId = UUID.randomUUID().toString()
                        val newDeck = FlashcardDeckData(
                            title = newDeckName.trim(),
                            cards = cardsToSend,
                        )
                        vm.saveFlashcardDeckNote(
                            Note(
                                id = newId,
                                title = newDeck.title,
                                content = FlashcardDeckStorage.toJson(newDeck),
                                plain = FlashcardDeckStorage.toSearchPlain(newDeck),
                                docType = "FLASHCARD",
                                color = newDeck.accentColor,
                                workspace = settings.currentWorkspace.ifBlank { "Pessoal" },
                            )
                        )
                        onSent(newId, cardsToSend.size)
                        onDismiss()
                    },
                ) { Text("Criar e Enviar") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
