package com.daniellucas.dlnotes.ui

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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daniellucas.dlnotes.data.Note
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class DeckCard(
    val id: String = UUID.randomUUID().toString(),
    val front: String,
    val back: String,
    val category: String = "Geral",
)

data class FlashcardDeckData(
    val title: String = "Novo Baralho de Flashcards",
    val description: String = "",
    val accentColor: Int = 0xFF4F46E5.toInt(),
    val cards: List<DeckCard> = emptyList(),
)

object FlashcardDeckStorage {
    val accentPalette = listOf(
        0xFF4F46E5.toInt(), // Índigo
        0xFF2563EB.toInt(), // Azul
        0xFF059669.toInt(), // Esmeralda
        0xFFD97706.toInt(), // Âmbar
        0xFF7C3AED.toInt(), // Roxo
        0xFFDC2626.toInt(), // Vermelho
        0xFF0891B2.toInt(), // Ciano
    )

    fun toJson(deck: FlashcardDeckData): String = JSONObject().apply {
        put("version", 1)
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

    /** Converte linhas no formato "Pergunta :: Resposta" ou "Pergunta | Resposta" em cartões. */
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

    fun countCardsFast(rawJson: String): Int {
        if (rawJson.isBlank()) return 0
        return runCatching {
            JSONObject(rawJson).optJSONArray("cards")?.length() ?: 0
        }.getOrDefault(0)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlashcardDeckScreen(
    vm: NotesViewModel,
    noteId: String?,
    onBack: () -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()

    var resolvedId by rememberSaveable(noteId) { mutableStateOf(noteId ?: UUID.randomUUID().toString()) }
    var backingNote by remember { mutableStateOf<Note?>(null) }
    var deck by remember { mutableStateOf<FlashcardDeckData?>(null) }

    var showStudySession by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<DeckCard?>(null) }
    var showNewCardDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showBatchImportDialog by remember { mutableStateOf(false) }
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
        delay(600L)
        persistDeck(currentDeck)
    }

    DisposableEffect(Unit) {
        onDispose {
            deck?.let { persistDeck(it) }
        }
    }

    val accent = Color(currentDeck.accentColor)
    val categories = remember(currentDeck.cards) {
        val distinct = currentDeck.cards.map { it.category }.distinct()
        if (distinct.size > 1) listOf("Todos") + distinct else emptyList()
    }
    val visibleCards = remember(currentDeck.cards, filterCategory) {
        if (filterCategory == "Todos") currentDeck.cards
        else currentDeck.cards.filter { it.category == filterCategory }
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
                    Column(
                        modifier = Modifier.clickable { showRenameDialog = true },
                    ) {
                        Text(
                            currentDeck.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${currentDeck.cards.size} ${if (currentDeck.cards.size == 1) "cartão" else "cartões"} • toque para renomear",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (currentDeck.cards.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = { showStudySession = true },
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
                                text = { Text("Importar lista em lote (Pergunta :: Resposta)") },
                                leadingIcon = { Icon(Icons.Default.PlaylistAdd, null) },
                                onClick = { showMoreMenu = false; showBatchImportDialog = true },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Card de resumo + botão principal de estudo
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = accent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Style, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (currentDeck.cards.isEmpty()) "Baralho pronto para começar"
                            else "${currentDeck.cards.size} cartões prontos para revisão",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            currentDeck.description.ifBlank {
                                "Modo autônomo com virada 3D, 4 níveis de memória, TTS e inversão."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                }
            }

            // Ação rápida de preenchimento quando o baralho está vazio
            if (currentDeck.cards.isEmpty()) {
                OutlinedButton(
                    onClick = { showBatchImportDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.PlaylistAdd, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Importar lista (Pergunta :: Resposta)")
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
                        Icon(Icons.Default.Style, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        Text("Nenhum cartão neste baralho", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Toque em '+ Novo Cartão' ou importe uma lista em lote.",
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
                                    Surface(
                                        shape = CircleShape,
                                        color = accent.copy(alpha = 0.14f),
                                    ) {
                                        Text(
                                            "#${idx + 1} • ${card.category}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(
                                        onClick = { editingCard = card },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(Icons.Default.Edit, "Editar cartão", Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            val dup = card.copy(id = UUID.randomUUID().toString())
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
                                Text(
                                    card.front,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                Text(
                                    card.back,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Sessão de Estudo 3D integrada
    if (showStudySession) {
        val reviewItems = remember(visibleCards) {
            visibleCards.map { c ->
                FlashcardItem(
                    pageIndex = -1,
                    prompt = c.front,
                    answer = c.back,
                    category = c.category,
                )
            }
        }
        FlashcardsReviewDialog(
            cards = reviewItems,
            onJumpToPage = {},
            onDismiss = { showStudySession = false },
            title = currentDeck.title,
        )
    }

    // Criar / Editar Cartão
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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = frontDraft,
                        onValueChange = { frontDraft = it },
                        label = { Text("Pergunta / Frente") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = backDraft,
                        onValueChange = { backDraft = it },
                        label = { Text("Resposta / Verso") },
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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (target == null) {
                        TextButton(
                            enabled = frontDraft.isNotBlank() && backDraft.isNotBlank(),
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
                        enabled = frontDraft.isNotBlank() && backDraft.isNotBlank(),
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
}
