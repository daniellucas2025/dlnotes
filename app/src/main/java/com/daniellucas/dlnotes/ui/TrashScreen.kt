package com.daniellucas.dlnotes.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
    val isEmpty = trash.isEmpty() && trashedFolders.isEmpty()

    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } },
            title = { Text("Lixeira") },
            actions = { if (!isEmpty) TextButton({ confirmEmpty = true }) { Text("Esvaziar") } })
    }) { pad ->
        if (isEmpty) Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { Text("Lixeira vazia") }
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                val info = if (settings.trashDays == 0) "Exclusão automática desativada nas Configurações."
                else "Itens são apagados definitivamente após ${settings.trashDays} dias."
                Text(info, style = MaterialTheme.typography.labelMedium)
            }
            if (trashedFolders.isNotEmpty()) {
                item { Text("Pastas", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                items(trashedFolders, key = { "f_" + it.id }) { f ->
                    val fc = FolderColors.getOrElse(f.color) { Color.Unspecified }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Folder, null, tint = if (fc != Color.Unspecified) fc else LocalContentColor.current)
                                Spacer(Modifier.width(8.dp))
                                Text(f.name, style = MaterialTheme.typography.titleMedium)
                            }
                            Row {
                                TextButton({ vm.restoreFolder(f) }) { Icon(Icons.Default.Restore, null); Text(" Restaurar pasta") }
                                TextButton({ vm.deleteFolderForever(f) }) { Icon(Icons.Default.DeleteForever, null); Text(" Apagar") }
                            }
                        }
                    }
                }
            }
            if (trash.isNotEmpty()) {
                item { Text("Notas", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                items(trash, key = { "n_" + it.id }) { n ->
                    Column {
                        NoteCard(n)
                        Row {
                            TextButton({ vm.restore(n) }) { Icon(Icons.Default.Restore, null); Text(" Restaurar") }
                            TextButton({ vm.deleteForever(n) }) { Icon(Icons.Default.DeleteForever, null); Text(" Apagar") }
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
