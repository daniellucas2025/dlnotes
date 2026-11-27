package com.daniellucas.dlnotes.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(vm: NotesViewModel, onBack: () -> Unit) {
    val trash by vm.trash.collectAsStateWithLifecycle()
    val trashedFolders by vm.trashedFolders.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var confirmEmpty by remember { mutableStateOf(false) }
    var filterMode by remember { mutableIntStateOf(0) } // 0=Todos, 1=Notas, 2=Pastas, 3=Últimos 7 dias
    var selectMode by remember { mutableStateOf(false) }
    var selectedNoteIds by remember { mutableStateOf(setOf<String>()) }
    var selectedFolderIds by remember { mutableStateOf(setOf<String>()) }
    val sevenDaysAgo = remember { System.currentTimeMillis() - 7L * 24L * 3600L * 1000L }

    val filteredFolders = remember(trashedFolders, filterMode) {
        when (filterMode) {
            1 -> emptyList()
            3 -> trashedFolders.filter { (it.deletedAt ?: 0L) >= sevenDaysAgo }
            else -> trashedFolders
        }
    }
    val filteredNotes = remember(trash, filterMode) {
        when (filterMode) {
            2 -> emptyList()
            3 -> trash.filter { (it.deletedAt ?: 0L) >= sevenDaysAgo }
            else -> trash
        }
    }
    val isEmpty = trash.isEmpty() && trashedFolders.isEmpty()
    val selectedCount = selectedNoteIds.size + selectedFolderIds.size

    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } },
            title = { Text(if (selectMode) "$selectedCount selecionado(s)" else "Lixeira") },
            actions = {
                if (!isEmpty) {
                    if (selectMode && selectedCount > 0) {
                        IconButton(onClick = {
                            trashedFolders.filter { it.id in selectedFolderIds }.forEach { vm.restoreFolder(it) }
                            trash.filter { it.id in selectedNoteIds }.forEach { vm.restore(it) }
                            selectedNoteIds = emptySet(); selectedFolderIds = emptySet(); selectMode = false
                        }) { Icon(Icons.Default.Restore, "Restaurar selecionados") }
                        IconButton(onClick = {
                            trashedFolders.filter { it.id in selectedFolderIds }.forEach { vm.deleteFolderForever(it) }
                            trash.filter { it.id in selectedNoteIds }.forEach { vm.deleteForever(it) }
                            selectedNoteIds = emptySet(); selectedFolderIds = emptySet(); selectMode = false
                        }) { Icon(Icons.Default.DeleteForever, "Apagar selecionados", tint = MaterialTheme.colorScheme.error) }
                    } else {
                        TextButton({ selectMode = !selectMode; selectedNoteIds = emptySet(); selectedFolderIds = emptySet() }) {
                            Text(if (selectMode) "Cancelar" else "Selecionar")
                        }
                        TextButton({ confirmEmpty = true }) { Text("Esvaziar") }
                    }
                }
            })
    }) { pad ->
        if (isEmpty) Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { Text("Lixeira vazia") }
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                val info = if (settings.trashDays == 0) "Exclusão automática desativada nas Configurações."
                else "Itens são apagados definitivamente após ${settings.trashDays} dias."
                Text(info, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Todos", "Notas", "Pastas", "Últimos 7 dias").forEachIndexed { idx, lbl ->
                        FilterChip(
                            selected = filterMode == idx,
                            onClick = { filterMode = idx },
                            label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
            if (filteredFolders.isNotEmpty()) {
                item { Text("Pastas (${filteredFolders.size})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                items(filteredFolders, key = { "f_" + it.id }) { f ->
                    val fc = FolderColors.getOrElse(f.color) { Color.Unspecified }
                    val checked = f.id in selectedFolderIds
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (selectMode) {
                                    Checkbox(checked = checked, onCheckedChange = {
                                        selectedFolderIds = if (checked) selectedFolderIds - f.id else selectedFolderIds + f.id
                                    })
                                }
                                Icon(Icons.Default.Folder, null, tint = if (fc != Color.Unspecified) fc else LocalContentColor.current)
                                Spacer(Modifier.width(8.dp))
                                Text(f.name, style = MaterialTheme.typography.titleMedium)
                            }
                            if (!selectMode) {
                                Row {
                                    TextButton({ vm.restoreFolder(f) }) { Icon(Icons.Default.Restore, null); Text(" Restaurar pasta") }
                                    TextButton({ vm.deleteFolderForever(f) }) { Icon(Icons.Default.DeleteForever, null); Text(" Apagar") }
                                }
                            }
                        }
                    }
                }
            }
            if (filteredNotes.isNotEmpty()) {
                item { Text("Notas (${filteredNotes.size})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                items(filteredNotes, key = { "n_" + it.id }) { n ->
                    val checked = n.id in selectedNoteIds
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selectMode) {
                                Checkbox(checked = checked, onCheckedChange = {
                                    selectedNoteIds = if (checked) selectedNoteIds - n.id else selectedNoteIds + n.id
                                })
                            }
                            Box(Modifier.weight(1f)) { NoteCard(n) }
                        }
                        if (!selectMode) {
                            Row {
                                TextButton({ vm.restore(n) }) { Icon(Icons.Default.Restore, null); Text(" Restaurar") }
                                TextButton({ vm.deleteForever(n) }) { Icon(Icons.Default.DeleteForever, null); Text(" Apagar") }
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmEmpty) AlertDialog(onDismissRequest = { confirmEmpty = false },
        title = { Text("Esvaziar lixeira?") }, text = { Text("Todas as pastas e notas na lixeira serão apagadas definitivamente.") },
        confirmButton = { TextButton({ vm.emptyTrash(); confirmEmpty = false }) { Text("Esvaziar") } },
        dismissButton = { TextButton({ confirmEmpty = false }) { Text("Cancelar") } })
}
