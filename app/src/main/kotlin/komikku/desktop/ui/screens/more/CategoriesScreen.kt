package komikku.desktop.ui.screens.more

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import komikku.desktop.ui.components.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import komikku.desktop.AppContainer
import komikku.desktop.data.Category
import komikku.desktop.ui.components.BackButton
import komikku.desktop.ui.components.EmptyScreen
import komikku.desktop.ui.components.HSpace
import komikku.desktop.ui.components.TooltipIconButton
import komikku.desktop.ui.nav.LocalNavigator
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen() {
    val navigator = LocalNavigator.current
    val repo = AppContainer.categoryRepository
    val all by remember { repo.categoriesFlow() }.collectAsState(emptyList())
    val categories = all.filter { it.id != Category.UNCATEGORIZED_ID }
    val scope = rememberCoroutineScope()
    var edit by remember { mutableStateOf<Category?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Category?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Catégories") }, navigationIcon = { BackButton { navigator.pop() } }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { creating = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Ajouter") })
        },
    ) { padding ->
        if (categories.isEmpty()) {
            EmptyScreen("Aucune catégorie", Modifier.padding(padding).fillMaxSize())
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            itemsIndexed(categories, key = { _, c -> c.id }) { index, c ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.Label, null, tint = MaterialTheme.colorScheme.primary)
                    HSpace(16)
                    Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    TooltipIconButton(Icons.Default.ArrowUpward, "Monter", enabled = index > 0) {
                        scope.launch { repo.reorder(categories.toMutableList().apply { add(index - 1, removeAt(index)) }) }
                    }
                    TooltipIconButton(Icons.Default.ArrowDownward, "Descendre", enabled = index < categories.lastIndex) {
                        scope.launch { repo.reorder(categories.toMutableList().apply { add(index + 1, removeAt(index)) }) }
                    }
                    TooltipIconButton(
                        if (c.hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        if (c.hidden) "Afficher" else "Masquer",
                    ) { scope.launch { repo.setHidden(c.id, !c.hidden) } }
                    TooltipIconButton(Icons.Default.Edit, "Renommer") { edit = c }
                    TooltipIconButton(Icons.Default.Delete, "Supprimer") { deleting = c }
                }
            }
        }
    }

    if (creating || edit != null) {
        var name by remember(edit) { mutableStateOf(edit?.name.orEmpty()) }
        val exists = categories.any { it.name.equals(name.trim(), ignoreCase = true) && it.id != edit?.id }
        AlertDialog(
            onDismissRequest = {
                creating = false
                edit = null
            },
            title = { Text(if (edit != null) "Renommer la catégorie" else "Nouvelle catégorie") },
            text = {
                OutlinedTextField(
                    name,
                    { name = it },
                    singleLine = true,
                    isError = exists,
                    supportingText = { if (exists) Text("Une catégorie porte déjà ce nom") },
                    label = { Text("Nom") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && !exists,
                    onClick = {
                        val target = edit
                        scope.launch { if (target != null) repo.rename(target.id, name.trim()) else repo.create(name.trim()) }
                        creating = false
                        edit = null
                    },
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = {
                    creating = false
                    edit = null
                }) { Text("Annuler") }
            },
        )
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer « ${c.name} » ?") },
            text = { Text("Les séries de cette catégorie ne seront pas retirées de la bibliothèque.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repo.delete(c.id) }
                    deleting = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } },
        )
    }
}
