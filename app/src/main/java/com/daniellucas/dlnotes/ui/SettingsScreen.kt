package com.daniellucas.dlnotes.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daniellucas.dlnotes.BuildConfig
import com.daniellucas.dlnotes.data.*
import com.daniellucas.dlnotes.sync.DriveSync
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class SettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val keywords: String
) {
    PROFILES_CLOUD(
        title = "Perfis, Nuvem & Backup",
        subtitle = "Perfis/Workspaces, Google Drive, sincronização e backup .zip",
        icon = Icons.Default.CloudSync,
        keywords = "perfil workspace usuario conta google drive sincronizar wifi frequencia backup restaurar zip exportar importar nuvem"
    ),
    APPEARANCE_LIST(
        title = "Aparência & Lista de Notas",
        subtitle = "Tema claro/escuro, paleta de cores, exibição e ordenação",
        icon = Icons.Default.Palette,
        keywords = "aparencia tema escuro dark claro sistema paleta cor azul roxo verde grafite lista exibicao grade ordenar favoritas fixar"
    ),
    NEW_NOTES(
        title = "Notas Novas & Papel",
        subtitle = "Estilo, tamanho, orientação, modelo de papel e pasta padrão",
        icon = Icons.Default.Description,
        keywords = "notas novas estilo folha tamanho a4 orientacao retrato paisagem modelo papel planner pautado pasta padrao"
    ),
    PEN_PDF_MINDMAP(
        title = "Caneta, PDF, Mapa Mental & Links",
        subtitle = "S Pen, riscar para apagar, zoom, leitura de PDF, barra e links",
        icon = Icons.Default.Draw,
        keywords = "caneta ponta fina esferografica caligrafia lapis pincel riscar apagar s pen somente caneta zoom escrita mapa mental pdf horizontal livro vertical tela ligada barra ferramentas salvar automaticamente links navegador previa"
    ),
    PRIVACY_TRASH(
        title = "Privacidade & Lixeira",
        subtitle = "Biometria, senha das notas bloqueadas e limpeza da lixeira",
        icon = Icons.Default.Lock,
        keywords = "privacidade bloquear nota biometria digital rosto senha pin lixeira excluir dias recuperar"
    ),
    LICENSE_ABOUT(
        title = "Licença, Atualizações & Sobre",
        subtitle = "Ativação, verificar atualizações, versão e log de suporte",
        icon = Icons.Default.Info,
        keywords = "licenca ativar codigo versao teste completa atualizacao verificar sobre codigo aberto log erro crash suporte"
    )
}

/** Tela de configurações organizada por temas + busca rápida para acesso imediato sem precisar rolar tudo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: NotesViewModel, onBack: () -> Unit, onTrash: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    BackHandler(enabled = selectedCategory != null) {
        selectedCategory = null
    }

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val auth = Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(res.data)
            val token = auth.accessToken
            if (!token.isNullOrBlank()) {
                scope.launch {
                    val email = auth.toGoogleSignInAccount()?.email ?: DriveSync.fetchEmail(token) ?: "Conta Google conectada"
                    vm.updateSettings { it.copy(googleEmail = email, syncEnabled = true) }
                    vm.syncNow()
                }
            }
        } else {
            vm.syncStatus.value = "Permissão do Google Drive cancelada"
        }
    }

    var exportingZip by remember { mutableStateOf(false) }
    val exportZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exportingZip = true
        scope.launch {
            val count = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val db = NotesDb.get(ctx)
                    val allNotes = db.notes().all()
                    val allFolders = db.folders().all()
                    val rootJson = org.json.JSONObject().apply {
                        put("exportedAt", System.currentTimeMillis())
                        put("folders", org.json.JSONArray().apply {
                            allFolders.forEach { f ->
                                put(org.json.JSONObject().apply {
                                    put("id", f.id); put("name", f.name); put("parentId", f.parentId)
                                    put("color", f.color); put("updatedAt", f.updatedAt); put("deletedAt", f.deletedAt)
                                })
                            }
                        })
                        put("notes", org.json.JSONArray().apply {
                            allNotes.forEach { n ->
                                put(org.json.JSONObject().apply {
                                    put("id", n.id); put("title", n.title); put("content", n.content)
                                    put("plain", n.plain); put("folderId", n.folderId); put("color", n.color)
                                    put("pinned", n.pinned); put("isLocked", n.isLocked)
                                    put("strokes", n.strokes); put("attachments", n.attachments)
                                    put("mindMapData", n.mindMapData); put("docType", n.docType)
                                    put("paper", n.paper); put("cover", n.cover); put("coverImage", n.coverImage)
                                    put("updatedAt", n.updatedAt); put("deletedAt", n.deletedAt)
                                })
                            }
                        })
                    }.toString()
                    ctx.contentResolver.openOutputStream(uri)?.use { out ->
                        java.util.zip.ZipOutputStream(java.io.BufferedOutputStream(out)).use { zos ->
                            zos.putNextEntry(java.util.zip.ZipEntry("dlnotes_backup.json"))
                            zos.write(rootJson.toByteArray(Charsets.UTF_8))
                            zos.closeEntry()
                            val addedPaths = mutableSetOf<String>()
                            val filesDir = ctx.filesDir
                            filesDir.walkTopDown().filter { it.isFile && it.extension.lowercase() in setOf("pdf", "png", "jpg", "jpeg", "m4a", "mp3", "wav", "webp") }.forEach { f ->
                                val rel = f.relativeTo(filesDir).path.replace("\\", "/")
                                if (addedPaths.add(rel)) {
                                    zos.putNextEntry(java.util.zip.ZipEntry("media/$rel"))
                                    f.inputStream().use { inp -> inp.copyTo(zos) }
                                    zos.closeEntry()
                                }
                            }
                        }
                    }
                    allNotes.count { it.deletedAt == null }
                }.getOrDefault(-1)
            }
            exportingZip = false
            val msg = if (count >= 0) "Backup local salvo ($count notas + mídias)!" else "Erro ao exportar backup local."
            android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    var importingZip by remember { mutableStateOf(false) }
    val importZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importingZip = true
        scope.launch {
            val count = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val db = NotesDb.get(ctx)
                    val filesDirCanonical = ctx.filesDir.canonicalPath
                    var backupJsonStr: String? = null
                    ctx.contentResolver.openInputStream(uri)?.use { inp ->
                        java.util.zip.ZipInputStream(java.io.BufferedInputStream(inp)).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                if (!entry.isDirectory) {
                                    if (entry.name == "dlnotes_backup.json") {
                                        backupJsonStr = zis.readBytes().toString(Charsets.UTF_8)
                                    } else if (entry.name.startsWith("media/")) {
                                        val rel = entry.name.removePrefix("media/")
                                        val dest = java.io.File(ctx.filesDir, rel)
                                        if (dest.canonicalPath.startsWith(filesDirCanonical)) {
                                            dest.parentFile?.mkdirs()
                                            java.io.FileOutputStream(dest).use { out -> zis.copyTo(out) }
                                        }
                                    }
                                }
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                    }
                    var restored = 0
                    backupJsonStr?.let { jsonStr ->
                        val root = org.json.JSONObject(jsonStr)
                        val rf = root.optJSONArray("folders") ?: org.json.JSONArray()
                        for (i in 0 until rf.length()) {
                            val o = rf.getJSONObject(i)
                            val f = Folder(
                                id = o.getString("id"),
                                name = o.optString("name", ""),
                                color = o.optInt("color", 0),
                                parentId = if (o.isNull("parentId")) null else o.optString("parentId", "").ifBlank { null },
                                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                                deletedAt = if (o.isNull("deletedAt")) null else o.optLong("deletedAt")
                            )
                            db.folders().upsert(f)
                        }
                        val rn = root.optJSONArray("notes") ?: org.json.JSONArray()
                        for (i in 0 until rn.length()) {
                            val o = rn.getJSONObject(i)
                            val n = Note(
                                id = o.getString("id"),
                                title = o.optString("title", ""),
                                content = o.optString("content", ""),
                                plain = o.optString("plain", ""),
                                paper = o.optString("paper", "BLANK"),
                                strokes = o.optString("strokes", ""),
                                attachments = o.optString("attachments", ""),
                                folderId = if (o.isNull("folderId")) null else o.optString("folderId", "").ifBlank { null },
                                pinned = o.optBoolean("pinned", false),
                                color = o.optInt("color", 0),
                                cover = o.optInt("cover", 0),
                                coverImage = o.optString("coverImage", ""),
                                isLocked = o.optBoolean("isLocked", false),
                                docType = o.optString("docType", "NOTE"),
                                mindMapData = o.optString("mindMapData", ""),
                                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                                deletedAt = if (o.isNull("deletedAt")) null else o.optLong("deletedAt")
                            )
                            db.notes().upsert(n)
                            if (n.deletedAt == null) restored++
                        }
                    }
                    restored
                }.getOrDefault(-1)
            }
            importingZip = false
            val msg = if (count >= 0) "Backup restaurado ($count notas)!" else "Erro ao restaurar arquivo .zip."
            android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    var showNewWorkspaceDialog by remember { mutableStateOf(false) }
    var newWorkspaceName by remember { mutableStateOf("") }

    if (showNewWorkspaceDialog) {
        AlertDialog(
            onDismissRequest = { showNewWorkspaceDialog = false },
            title = { Text("Novo Perfil / Espaço de Trabalho") },
            text = {
                OutlinedTextField(
                    value = newWorkspaceName,
                    onValueChange = { newWorkspaceName = it },
                    label = { Text("Nome do perfil (ex: Medicina, OAB, Família)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newWorkspaceName.isNotBlank()) {
                        vm.addWorkspace(newWorkspaceName)
                        newWorkspaceName = ""
                        showNewWorkspaceDialog = false
                    }
                }) { Text("Criar") }
            },
            dismissButton = {
                TextButton(onClick = { showNewWorkspaceDialog = false }) { Text("Cancelar") }
            }
        )
    }

    fun connectGoogle() = scope.launch {
        val act = ctx as? Activity ?: return@launch
        vm.syncStatus.value = "Conectando ao Google…"
        runCatching {
            when (val out = DriveSync.signInAndAuthorize(act)) {
                is DriveSync.AuthOutcome.Ready -> {
                    vm.updateSettings { it.copy(googleEmail = out.email ?: "Conta Google conectada", syncEnabled = true) }
                    vm.syncNow()
                }
                is DriveSync.AuthOutcome.NeedsConsent -> {
                    consentLauncher.launch(IntentSenderRequest.Builder(out.pendingIntent.intentSender).build())
                }
            }
        }.onFailure { vm.syncStatus.value = "Erro no login: ${it.localizedMessage}" }
    }

    fun set(t: (AppSettings) -> AppSettings) = vm.updateSettings(t)

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(selectedCategory?.title ?: "Configurações do DL Notes") },
            navigationIcon = {
                IconButton(onClick = {
                    if (selectedCategory != null) selectedCategory = null else onBack()
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                }
            }
        )
    }) { pad ->
        if (selectedCategory == null) {
            val q = searchQuery.trim().lowercase()
            val visibleCategories = remember(q) {
                if (q.isBlank()) SettingsCategory.entries
                else SettingsCategory.entries.filter { cat ->
                    cat.title.lowercase().contains(q) ||
                        cat.subtitle.lowercase().contains(q) ||
                        cat.keywords.contains(q)
                }
            }
            Column(
                modifier = Modifier
                    .padding(pad)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar configuração (ex: tema, caneta, backup)...") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, "Limpar busca")
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                )

                if (visibleCategories.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Nenhuma configuração encontrada para \"$searchQuery\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    visibleCategories.forEach { cat ->
                        ElevatedCard(
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { selectedCategory = cat }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        cat.icon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        cat.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        cat.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        } else {
            Column(
                Modifier
                    .padding(pad)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                when (selectedCategory!!) {
                    SettingsCategory.PROFILES_CLOUD -> {
                        Section("Perfis & Workspaces (Múltiplos Usuários)")
                        val wsList = parseWorkspaceList(s.availableWorkspaces)
                        var renameWsTarget by remember { mutableStateOf<String?>(null) }
                        var renameWsInput by remember { mutableStateOf("") }
                        var deleteWsTarget by remember { mutableStateOf<String?>(null) }

                        renameWsTarget?.let { oldWs ->
                            AlertDialog(
                                onDismissRequest = { renameWsTarget = null },
                                title = { Text("Renomear Perfil") },
                                text = {
                                    OutlinedTextField(
                                        value = renameWsInput,
                                        onValueChange = { renameWsInput = it },
                                        label = { Text("Novo nome para \"$oldWs\"") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                },
                                confirmButton = {
                                    Button(onClick = {
                                        val clean = renameWsInput.trim()
                                        if (clean.isNotBlank()) {
                                            vm.renameWorkspace(oldWs, clean)
                                            android.widget.Toast.makeText(ctx, "Perfil renomeado para \"$clean\"", android.widget.Toast.LENGTH_SHORT).show()
                                            renameWsTarget = null
                                        }
                                    }) { Text("Salvar") }
                                },
                                dismissButton = { TextButton(onClick = { renameWsTarget = null }) { Text("Cancelar") } }
                            )
                        }

                        deleteWsTarget?.let { targetWs ->
                            AlertDialog(
                                onDismissRequest = { deleteWsTarget = null },
                                title = { Text("Excluir Perfil \"$targetWs\"?") },
                                text = {
                                    Text("Nenhuma nota será perdida: todas as notas e pastas deste perfil serão movidas automaticamente para o perfil Pessoal.")
                                },
                                confirmButton = {
                                    Button(
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                        onClick = {
                                            vm.deleteWorkspace(targetWs)
                                            android.widget.Toast.makeText(ctx, "Perfil \"$targetWs\" removido (notas movidas para Pessoal)", android.widget.Toast.LENGTH_LONG).show()
                                            deleteWsTarget = null
                                        }
                                    ) { Text("Excluir") }
                                },
                                dismissButton = { TextButton(onClick = { deleteWsTarget = null }) { Text("Cancelar") } }
                            )
                        }

                        Choice(
                            title = "Perfil Ativo",
                            value = s.currentWorkspace,
                            options = wsList,
                            onPick = { idx -> vm.switchWorkspace(wsList[idx]) }
                        )
                        ListItem(
                            headlineContent = { Text("Criar Novo Perfil / Espaço") },
                            supportingContent = { Text("Separe cadernos de Estudos, Trabalho, Pessoal ou outros usuários") },
                            leadingContent = { Icon(Icons.Default.Add, null) },
                            modifier = Modifier.clickable { showNewWorkspaceDialog = true }
                        )
                        wsList.forEach { ws ->
                            val isActive = ws.equals(s.currentWorkspace, ignoreCase = true)
                            val isDefault = ws.equals("Pessoal", ignoreCase = true)
                            ListItem(
                                headlineContent = { Text(ws, fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal) },
                                supportingContent = {
                                    Text(
                                        when {
                                            isActive && isDefault -> "Perfil principal • ativo"
                                            isActive -> "Perfil ativo"
                                            isDefault -> "Perfil principal"
                                            else -> "Toque para ativar"
                                        }
                                    )
                                },
                                leadingContent = {
                                    Icon(
                                        Icons.Default.AccountCircle,
                                        null,
                                        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { renameWsTarget = ws; renameWsInput = ws }) {
                                            Icon(Icons.Default.Edit, "Renomear perfil", Modifier.size(19.dp))
                                        }
                                        if (wsList.size > 1) {
                                            IconButton(onClick = { deleteWsTarget = ws }) {
                                                Icon(Icons.Default.DeleteOutline, "Excluir perfil", Modifier.size(19.dp), tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.clickable { if (!isActive) vm.switchWorkspace(ws) }
                            )
                        }

                        Section("Sincronização (Google Drive)")
                        val syncPct by DriveSync.syncProgress.collectAsStateWithLifecycle()
                        ListItem(
                            headlineContent = { Text(if (s.googleEmail != null) "Conta Google: ${s.googleEmail}" else "Conectar conta Google") },
                            supportingContent = {
                                val progressMsg = syncPct?.let { "Sincronizando • $it%" }
                                val last = s.lastSyncAt?.let { "Última sincronização: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)) }
                                val msg = listOfNotNull(progressMsg ?: syncStatus, last).joinToString(" • ")
                                    .ifBlank { "Necessário para salvar na pasta privada do Google Drive" }
                                Text(msg)
                            },
                            trailingContent = {
                                if (s.googleEmail != null) {
                                    TextButton({ scope.launch { DriveSync.signOut(ctx); set { it.copy(googleEmail = null, syncEnabled = false) }; vm.syncStatus.value = null } }) { Text("Sair") }
                                } else {
                                    TextButton({ connectGoogle() }) { Text("Conectar") }
                                }
                            },
                            modifier = Modifier.clickable { if (s.googleEmail == null) connectGoogle() else vm.syncNow() }
                        )
                        if (s.googleEmail != null) {
                            ListItem(
                                headlineContent = { Text("Sincronizar agora") },
                                supportingContent = { Text("Envia e baixa notas do Drive imediatamente") },
                                modifier = Modifier.clickable { vm.syncNow() }
                            )
                        }
                        Switch("Sincronizar com o Google Drive", "Backup e sincronização automáticos na sua conta Google", s.syncEnabled, enabled = s.googleEmail != null) { v -> set { it.copy(syncEnabled = v) } }
                        Switch("Sincronizar somente via Wi-Fi", null, s.syncWifiOnly, enabled = s.syncEnabled && s.googleEmail != null) { v -> set { it.copy(syncWifiOnly = v) } }
                        val syncIntervals = listOf(0, 5, 10, 20, 30, 60)
                        val syncLabels = listOf("Automática (a cada alteração)", "A cada 5 min", "A cada 10 min", "A cada 20 min", "A cada 30 min", "A cada 1 hora")
                        val curSyncLabel = syncLabels.getOrElse(syncIntervals.indexOf(s.syncIntervalMinutes)) { "A cada ${s.syncIntervalMinutes} min" }
                        Choice("Frequência da sincronização", curSyncLabel, syncLabels) { idx ->
                            set { it.copy(syncIntervalMinutes = syncIntervals[idx]) }
                        }

                        Section("Backup e Restauração")
                        ListItem(
                            headlineContent = { Text("Backup e restauração em nuvem") },
                            supportingContent = {
                                Text(
                                    if (s.googleEmail != null) "Sincronizado com ${s.googleEmail} • Toque para fazer backup e restaurar agora"
                                    else "Conecte sua conta Google acima para ativar o backup em nuvem"
                                )
                            },
                            modifier = Modifier.clickable {
                                if (s.googleEmail == null) connectGoogle() else vm.syncNow()
                            }
                        )
                        ListItem(
                            headlineContent = { Text(if (exportingZip) "Exportando backup local (.zip)..." else "Exportar backup completo (.zip)") },
                            supportingContent = { Text("Salva todas as notas, pastas e anexos em 1 arquivo local no tablet") },
                            modifier = Modifier.clickable(enabled = !exportingZip) {
                                val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.getDefault()).format(Date())
                                exportZipLauncher.launch("DLNotes_Backup_$stamp.zip")
                            }
                        )
                        ListItem(
                            headlineContent = { Text(if (importingZip) "Restaurando backup (.zip)..." else "Restaurar de arquivo .zip") },
                            supportingContent = { Text("Importa notas, pastas e anexos de um backup local .zip") },
                            modifier = Modifier.clickable(enabled = !importingZip) {
                                importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                            }
                        )
                    }

                    SettingsCategory.APPEARANCE_LIST -> {
                        Section("Aparência e Tema")
                        val themeCodes = listOf("SYSTEM", "LIGHT", "DARK")
                        val themeLabels = listOf("Padrão do sistema", "Modo Claro", "Modo Escuro (Dark)")
                        val curThemeLabel = themeLabels.getOrElse(themeCodes.indexOf(s.themeMode)) { "Padrão do sistema" }
                        Choice("Tema do aplicativo", curThemeLabel, themeLabels) { i ->
                            set { it.copy(themeMode = themeCodes[i]) }
                        }
                        val paletteCodes = listOf("BLUE", "PURPLE", "GREEN", "GRAPHITE")
                        val paletteLabels = listOf("Azul Clássico", "Roxo Estudo", "Verde Esmeralda", "Grafite Minimalista")
                        val curPaletteLabel = paletteLabels.getOrElse(paletteCodes.indexOf(s.themePalette)) { "Azul Clássico" }
                        Choice("Paleta de cores do app", curPaletteLabel, paletteLabels) { i ->
                            set { it.copy(themePalette = paletteCodes[i]) }
                        }

                        Section("Lista de notas")
                        Choice("Exibição", s.listLayout.label, ListLayout.entries.map { it.label }) { i -> set { it.copy(listLayout = ListLayout.entries[i]) } }
                        Choice("Ordenar por", s.sortOrder.label, SortOrder.entries.map { it.label }) { i -> set { it.copy(sortOrder = SortOrder.entries[i]) } }
                        Switch("Fixar favoritas no topo", null, s.pinFavoritesTop) { v -> set { it.copy(pinFavoritesTop = v) } }
                    }

                    SettingsCategory.NEW_NOTES -> {
                        Section("Padrões para novas notas")
                        Choice("Estilo padrão da nota", s.pageStyle.label, PageStyle.entries.map { it.label }) { i -> set { it.copy(pageStyle = PageStyle.entries[i]) } }
                        Choice("Tamanho padrão da folha", s.pageSize.label, PageSizePreset.entries.map { it.label }) { i -> set { it.copy(pageSize = PageSizePreset.entries[i]) } }
                        Choice(
                            "Orientação da folha",
                            if (s.pageLandscape) "Paisagem (Horizontal)" else "Retrato (Vertical)",
                            listOf("Retrato (Vertical)", "Paisagem (Horizontal)")
                        ) { i -> set { it.copy(pageLandscape = i == 1) } }
                        var showDefaultTemplatePicker by remember { mutableStateOf(false) }
                        val defaultTemplateLabel = when {
                            s.defaultPaperSpec.startsWith("asset_pdf:") -> com.daniellucas.dlnotes.data.BuiltInPdfPlanners.findBySpec(s.defaultPaperSpec)?.title ?: "Planner PDF"
                            s.defaultPaperSpec.startsWith("custom_img:") -> "Imagem personalizada"
                            s.defaultPaperSpec.startsWith("custom_pdf:") -> "PDF personalizado"
                            else -> s.paper.label
                        }
                        ListItem(
                            headlineContent = { Text("Modelo de papel padrão") },
                            supportingContent = { Text(defaultTemplateLabel, color = MaterialTheme.colorScheme.primary) },
                            modifier = Modifier.clickable { showDefaultTemplatePicker = true }
                        )
                        if (showDefaultTemplatePicker) {
                            TemplatesPickerDialog(
                                selected = s.paper,
                                currentSpec = s.defaultPaperSpec.ifBlank { s.paper.name },
                                onPick = { pickedSpec ->
                                    val tplEnum = runCatching { PaperTemplate.valueOf(pickedSpec) }.getOrNull()
                                    set {
                                        it.copy(
                                            paper = tplEnum ?: it.paper,
                                            defaultPaperSpec = pickedSpec
                                        )
                                    }
                                    showDefaultTemplatePicker = false
                                },
                                onDismiss = { showDefaultTemplatePicker = false }
                            )
                        }
                        Choice(
                            "Adicionar notas novas a",
                            folders.firstOrNull { it.id == s.defaultFolderId }?.name ?: "Todas as notas",
                            listOf("Todas as notas") + folders.map { it.name }
                        ) { i -> set { it.copy(defaultFolderId = if (i == 0) null else folders[i - 1].id) } }
                        HorizontalDivider()
                        Section("Ao abrir nota ou PDF")
                        Switch(
                            "Continuar de onde parou",
                            if (s.reopenAtLastPage) "Abre automaticamente na última página em que você estava editando"
                            else "Abre sempre na 1ª página ao entrar na nota ou PDF",
                            s.reopenAtLastPage
                        ) { v -> set { it.copy(reopenAtLastPage = v) } }
                    }

                    SettingsCategory.PEN_PDF_MINDMAP -> {
                        Section("Caneta & Escrita")
                        Choice(
                            "Estilo padrão da caneta",
                            s.penTipStyle,
                            listOf("Ponta fina", "Esferográfica", "Caligrafia", "Lápis", "Pincel")
                        ) { i ->
                            val picked = listOf("Ponta fina", "Esferográfica", "Caligrafia", "Lápis", "Pincel")[i]
                            set { it.copy(penTipStyle = picked) }
                        }
                        Switch(
                            "Riscar palavra para apagar",
                            "Passar um traço horizontal sobre uma palavra manuscrita apaga os traços riscados automaticamente",
                            s.scribbleToErase
                        ) { v -> set { it.copy(scribbleToErase = v) } }
                        Switch("Somente caneta (S Pen)", "No tablet ativa automaticamente — apenas a S Pen desenha e o dedo rola a página", s.penOnly) { v -> set { it.copy(penOnly = v) } }
                        val zoomOpts = listOf(85, 100, 115, 130, 150)
                        val zoomLabels = zoomOpts.map { "$it%" }
                        Choice(
                            "Zoom da escrita",
                            "${(s.textScale * 100).toInt()}%",
                            zoomLabels
                        ) { i ->
                            val pct = zoomOpts[i]
                            set { it.copy(writingZoomPercent = pct, textScale = pct / 100f) }
                        }

                        Section("PDF, Mapa Mental & Editor")
                        Choice(
                            "Passagem de páginas no PDF",
                            if (s.pdfScrollHorizontal) "Horizontal (livro)" else "Vertical (contínuo)",
                            listOf("Vertical (contínuo)", "Horizontal (livro)")
                        ) { i ->
                            set { it.copy(pdfScrollHorizontal = i == 1) }
                        }
                        Choice(
                            "Modo do Mapa Mental",
                            s.mindMapMode.label,
                            MindMapMode.entries.map { it.label }
                        ) { i -> set { it.copy(mindMapMode = MindMapMode.entries[i]) } }
                        Switch("Manter a tela ligada", null, s.keepScreenOn) { v -> set { it.copy(keepScreenOn = v) } }
                        Switch("Mostrar barra de ferramentas", null, s.showToolbar) { v -> set { it.copy(showToolbar = v) } }
                        Switch("Salvar automaticamente", null, s.autoSave) { v -> set { it.copy(autoSave = v) } }

                        Section("Links")
                        Switch("Abrir links no DL Notes", "Páginas e arquivos HTML abrem no navegador interno, sem sair do app", s.openLinksInApp) { v -> set { it.copy(openLinksInApp = v) } }
                        Switch("Mostrar pré-visualização de links", null, s.showLinkPreviews) { v -> set { it.copy(showLinkPreviews = v) } }
                    }

                    SettingsCategory.PRIVACY_TRASH -> {
                        Section("Privacidade")
                        var hasLockPass by remember { mutableStateOf(hasNoteLockPassword(ctx)) }
                        var showCreateLockPass by remember { mutableStateOf(false) }
                        var showChangeLockPass by remember { mutableStateOf(false) }
                        if (showCreateLockPass) {
                            CreateNotePasswordDialog(
                                onCreated = {
                                    hasLockPass = true
                                    showCreateLockPass = false
                                    android.widget.Toast.makeText(ctx, "Senha das notas criada!", android.widget.Toast.LENGTH_SHORT).show()
                                },
                                onDismiss = { showCreateLockPass = false }
                            )
                        }
                        if (showChangeLockPass) {
                            ChangeOrRecoverNotePasswordDialog(
                                onChanged = {
                                    hasLockPass = true
                                    showChangeLockPass = false
                                    android.widget.Toast.makeText(ctx, "Senha atualizada com sucesso!", android.widget.Toast.LENGTH_SHORT).show()
                                },
                                onDismiss = { showChangeLockPass = false }
                            )
                        }
                        Switch("Bloquear notas com biometria", "Impressão digital, rosto ou senha do aparelho", s.lockWithBiometrics) { v -> set { it.copy(lockWithBiometrics = v) } }
                        ListItem(
                            headlineContent = { Text("Senha das notas bloqueadas") },
                            supportingContent = {
                                Text(
                                    if (hasLockPass) "Configurada • toque para alterar ou recuperar com PIN/biometria"
                                    else "Não configurada • toque para criar uma senha"
                                )
                            },
                            modifier = Modifier.clickable {
                                if (hasLockPass) showChangeLockPass = true else showCreateLockPass = true
                            }
                        )

                        Section("Lixeira")
                        Choice(
                            "Excluir itens da lixeira após",
                            if (s.trashDays == 0) "Nunca (apagar só manualmente)" else "${s.trashDays} dias",
                            listOf("1 dia", "7 dias", "15 dias", "30 dias", "60 dias", "90 dias", "Nunca (apagar só manualmente)")
                        ) { i ->
                            set { it.copy(trashDays = listOf(1, 7, 15, 30, 60, 90, 0)[i]) }
                        }
                        ListItem({ Text("Abrir lixeira") }, modifier = Modifier.clickable(onClick = onTrash))
                    }

                    SettingsCategory.LICENSE_ABOUT -> {
                        Section("Licença & Ativação")
                        var licenseRefreshKey by remember { mutableIntStateOf(0) }
                        val isLimited = remember(licenseRefreshKey) { com.daniellucas.dlnotes.sync.LicenseManager.isLimitedMode(ctx) }
                        val activatedEmail = remember(licenseRefreshKey) { com.daniellucas.dlnotes.sync.LicenseManager.getActivatedEmail(ctx) }
                        var showActivateDialog by remember { mutableStateOf(false) }
                        if (showActivateDialog) {
                            com.daniellucas.dlnotes.sync.ActivateLicenseDialog(
                                initialEmail = s.googleEmail ?: "",
                                onActivated = {
                                    licenseRefreshKey++
                                    showActivateDialog = false
                                    android.widget.Toast.makeText(ctx, "Licença ativada! Todos os recursos liberados.", android.widget.Toast.LENGTH_LONG).show()
                                },
                                onDismiss = { showActivateDialog = false }
                            )
                        }
                        ListItem(
                            headlineContent = {
                                Text(
                                    when {
                                        !BuildConfig.IS_LIMITED_TEST -> "Versão Completa"
                                        !isLimited -> "Ativado"
                                        else -> "Versão de Testes"
                                    }
                                )
                            },
                            supportingContent = {
                                Text(
                                    when {
                                        !BuildConfig.IS_LIMITED_TEST -> "Todos os recursos liberados."
                                        !isLimited -> "Licença ativada para ${activatedEmail ?: "seu e-mail"}. Todos os recursos liberados."
                                        else -> "Toque para ativar com seu e-mail e código individual."
                                    }
                                )
                            },
                            trailingContent = if (BuildConfig.IS_LIMITED_TEST && isLimited) {
                                { TextButton(onClick = { showActivateDialog = true }) { Text("Ativar") } }
                            } else null,
                            modifier = if (BuildConfig.IS_LIMITED_TEST && isLimited) Modifier.clickable { showActivateDialog = true } else Modifier
                        )
                        if (BuildConfig.IS_LIMITED_TEST && isLimited) {
                            com.daniellucas.dlnotes.sync.LicenseContactAndComparisonSection(
                                prefillEmail = s.googleEmail ?: "",
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }

                        Section("Atualizações do App")
                        var checkingUpdate by remember { mutableStateOf(false) }
                        var foundUpdate by remember { mutableStateOf<com.daniellucas.dlnotes.sync.AppUpdateInfo?>(null) }
                        foundUpdate?.let { upd ->
                            com.daniellucas.dlnotes.sync.UpdatePromptDialog(info = upd, onDismiss = { foundUpdate = null })
                        }
                        ListItem(
                            headlineContent = { Text(if (checkingUpdate) "Verificando atualizações..." else "Verificar atualizações") },
                            supportingContent = { Text("Versão atual: ${BuildConfig.VERSION_NAME}") },
                            modifier = Modifier.clickable(enabled = !checkingUpdate) {
                                checkingUpdate = true
                                scope.launch {
                                    val res = com.daniellucas.dlnotes.sync.AppUpdater.checkForUpdate(ctx)
                                    checkingUpdate = false
                                    if (res != null) {
                                        foundUpdate = res
                                    } else {
                                        android.widget.Toast.makeText(ctx, "Você já está na versão mais recente!", android.widget.Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        )

                        Section("Sobre")
                        val aboutStatus = when {
                            !BuildConfig.IS_LIMITED_TEST -> "Versão ${BuildConfig.VERSION_NAME}"
                            !isLimited -> "Versão ${BuildConfig.VERSION_NAME} • Ativado"
                            else -> "Versão ${BuildConfig.VERSION_NAME} • Versão de Testes"
                        }
                        ListItem({ Text("DL Notes") }, supportingContent = { Text(aboutStatus) })
                        ListItem(
                            headlineContent = { Text("Ver guia de boas-vindas") },
                            supportingContent = { Text("Reveja os principais recursos do DL Notes (PDF de Revisão, Mapas Mentais e Perfis)") },
                            leadingContent = { Icon(Icons.Default.AutoAwesome, null) },
                            modifier = Modifier.clickable {
                                setSeenOnboardingPref(ctx, false)
                                set { it.copy(hasSeenOnboarding = false) }
                                onBack()
                            }
                        )
                        ListItem({ Text("Licenças de código aberto") }, supportingContent = { Text("compose-rich-editor (Apache-2.0), AndroidX (Apache-2.0)") })
                        val lastCrash = remember { com.daniellucas.dlnotes.CrashLogger.readLastCrash(ctx) }
                        ListItem(
                            headlineContent = { Text("Log do último erro (Suporte)") },
                            supportingContent = {
                                Text(
                                    if (lastCrash != null) "Erro registrado • toque para copiar e enviar no suporte"
                                    else "Nenhum erro registrado até o momento"
                                )
                            },
                            modifier = Modifier.clickable {
                                val txt = com.daniellucas.dlnotes.CrashLogger.readLastCrash(ctx)
                                if (txt != null) {
                                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("DLNotes Crash Log", txt))
                                    android.widget.Toast.makeText(ctx, "Log copiado! Cole no Telegram/WhatsApp de suporte.", android.widget.Toast.LENGTH_LONG).show()
                                } else {
                                    android.widget.Toast.makeText(ctx, "Nenhum erro registrado.", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable private fun Section(title: String) =
    Text(title, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp))

@Composable private fun Switch(title: String, sub: String?, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    ListItem({ Text(title) }, supportingContent = sub?.let { { Text(it) } },
        trailingContent = { Switch(value, onChange, enabled = enabled) },
        modifier = Modifier.clickable(enabled = enabled) { onChange(!value) })

@Composable private fun Choice(title: String, value: String, options: List<String>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ListItem({ Text(title) }, supportingContent = { Text(value, color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable { open = true })
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                options.forEachIndexed { i, o ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(i); open = false }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = o == value, onClick = { onPick(i); open = false })
                        Text(o, modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text("Cancelar") } }
    )
}
