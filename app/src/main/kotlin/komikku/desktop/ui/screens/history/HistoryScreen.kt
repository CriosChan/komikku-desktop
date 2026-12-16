package komikku.desktop.ui.screens.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import komikku.desktop.ui.components.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import komikku.desktop.AppContainer
import komikku.desktop.data.Recent
import komikku.desktop.image.MangaCover
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.components.EmptyScreen
import komikku.desktop.ui.components.MangaCoverImage
import komikku.desktop.ui.components.SectionHeader
import komikku.desktop.ui.components.SmallProgress
import komikku.desktop.ui.components.TooltipIconButton
import komikku.desktop.ui.components.formatChapterNumber
import komikku.desktop.ui.components.relativeDate
import komikku.desktop.ui.components.timeOfDay
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.nav.ScreenModel
import komikku.desktop.ui.nav.rememberScreenModel
import komikku.desktop.ui.screens.updates.startOfDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryModel : ScreenModel() {
    val query = MutableStateFlow("")

    @OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
    val items: StateFlow<List<Recent>?> =
        combine(query.debounce(200), AppContainer.prefs.historyHideFavoritesOnly.flow) { q, favOnly -> q to favOnly }
            .flatMapLatest { (q, favOnly) ->
                AppContainer.historyRepository.recentFlow(q).let { flow ->
                    if (favOnly) {
                        kotlinx.coroutines.flow.flow { flow.collect { list -> emit(list.filter { it.favorite }) } }
                    } else {
                        flow
                    }
                }
            }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Opens the next chapter to read after [item], or the same one when it isn't finished. */
    fun resume(
        item: Recent,
        open: (Long, Long) -> Unit,
    ) {
        scope.launch {
            if (!item.read) {
                open(item.mangaId, item.chapterId)
                return@launch
            }
            val chapters = AppContainer.chapterRepository.getByMangaId(item.mangaId).sortedByDescending { it.sourceOrder }
            val idx = chapters.indexOfFirst { it.id == item.chapterId }
            val next = chapters.drop(idx + 1).firstOrNull { !it.read }
            if (next != null) open(item.mangaId, next.id) else AppMessages.show("Aucun chapitre suivant")
        }
    }

    fun remove(
        item: Recent,
        all: Boolean,
    ) = scope.launch {
        if (all) AppContainer.historyRepository.removeForManga(item.mangaId) else AppContainer.historyRepository.remove(item.historyId)
    }

    fun clearAll() = scope.launch { AppContainer.historyRepository.clear() }

    fun toggleFavorite(item: Recent) = scope.launch { AppContainer.mangaRepository.setFavorite(item.mangaId, !item.favorite) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen() {
    val model = rememberScreenModel { HistoryModel() }
    val items by model.items.collectAsState()
    val query by model.query.collectAsState()
    val relative by AppContainer.prefs.relativeTime.flow.collectAsState()
    val navigator = LocalNavigator.current
    var removeTarget by remember { mutableStateOf<Recent?>(null) }
    var clearDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Historique") },
                actions = {
                    OutlinedTextField(
                        query,
                        { model.query.value = it },
                        singleLine = true,
                        placeholder = { Text("Rechercher…") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        modifier = Modifier.width(280.dp).padding(end = 8.dp),
                    )
                    TooltipIconButton(Icons.Default.DeleteSweep, "Effacer tout l'historique") { clearDialog = true }
                },
            )
        },
    ) { padding ->
        val list = items
        when {
            list == null -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { SmallProgress() }
            list.isEmpty() -> EmptyScreen("Rien lu récemment", Modifier.padding(padding).fillMaxSize())
            else ->
                LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                    list.groupBy { startOfDay(it.last_read) }.forEach { (day, entries) ->
                        item(key = "h$day") { SectionHeader(relativeDate(day, relative)) }
                        items(entries, key = { it.historyId }) { item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { navigator.push(Route.MangaDetails(item.mangaId)) }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MangaCoverImage(
                                    MangaCover(item.source, item.thumbnail_url, item.cover_last_modified),
                                    Modifier.size(48.dp, 68.dp).clip(RoundedCornerShape(4.dp)),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.mangaTitle, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                                    val chapterLabel =
                                        if (item.chapter_number >= 0) "Chapitre ${formatChapterNumber(item.chapter_number)}" else item.chapterName
                                    Text(
                                        "$chapterLabel · ${timeOfDay(item.last_read)}" +
                                            if (item.time_read > 60_000) " · ${item.time_read / 60_000} min" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TooltipIconButton(
                                    if (item.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    if (item.favorite) "Retirer de la bibliothèque" else "Ajouter à la bibliothèque",
                                ) { model.toggleFavorite(item) }
                                TooltipIconButton(Icons.Default.Delete, "Supprimer de l'historique") { removeTarget = item }
                                TooltipIconButton(Icons.Default.PlayArrow, "Reprendre") {
                                    model.resume(item) { m, c -> navigator.push(Route.Reader(m, c)) }
                                }
                            }
                        }
                    }
                }
        }
    }

    removeTarget?.let { target ->
        var all by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Supprimer") },
            text = {
                Column {
                    Text("La date de lecture de ce chapitre sera effacée.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(all, { all = it })
                        Text("Effacer tout l'historique de cette série")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    model.remove(target, all)
                    removeTarget = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text("Annuler") } },
        )
    }
    if (clearDialog) {
        AlertDialog(
            onDismissRequest = { clearDialog = false },
            title = { Text("Effacer l'historique ?") },
            text = { Text("Tout l'historique de lecture sera supprimé. Cette action est irréversible.") },
            confirmButton = {
                TextButton(onClick = {
                    model.clearAll()
                    clearDialog = false
                }) { Text("Effacer") }
            },
            dismissButton = { TextButton(onClick = { clearDialog = false }) { Text("Annuler") } },
        )
    }
}
