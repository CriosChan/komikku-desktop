package komikku.desktop.ui.screens.browse

import komikku.desktop.ui.components.textFieldNavigation
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Search
import komikku.desktop.ui.components.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import komikku.desktop.AppContainer
import komikku.desktop.data.Manga
import komikku.desktop.image.MangaCover
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.components.Badge
import komikku.desktop.ui.components.BackButton
import komikku.desktop.ui.components.MangaGridItem
import komikku.desktop.ui.components.SmallProgress
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.nav.ScreenModel
import komikku.desktop.ui.nav.rememberScreenModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

sealed interface SearchResult {
    data object Loading : SearchResult

    data class Success(
        val mangas: List<SManga>,
    ) : SearchResult

    data class Error(
        val message: String,
    ) : SearchResult
}

data class GlobalSearchState(
    val query: String,
    val results: Map<CatalogueSource, SearchResult> = emptyMap(),
    val onlyWithResults: Boolean = false,
    val pinnedOnly: Boolean = false,
)

class GlobalSearchModel(
    query: String,
    val migrateFrom: Manga?,
) : ScreenModel() {
    private val _state = MutableStateFlow(GlobalSearchState(query, pinnedOnly = AppContainer.prefs.searchPinnedSourcesOnly.get()))
    val state: StateFlow<GlobalSearchState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        search(query)
    }

    private fun sources(): List<CatalogueSource> {
        val prefs = AppContainer.prefs
        val langs = prefs.enabledLanguages.get()
        val pinned = prefs.pinnedSources.get()
        val disabled = prefs.disabledSources.get()
        return AppContainer.sourceManager.catalogueSources.value
            .filter { it.lang in langs && it.id.toString() !in disabled }
            .filter { !_state.value.pinnedOnly || it.id.toString() in pinned }
            .sortedWith(compareBy({ it.id.toString() !in pinned }, { it.name.lowercase() }))
    }

    fun search(query: String) {
        job?.cancel()
        val sources = sources()
        _state.update { it.copy(query = query, results = sources.associateWith { SearchResult.Loading }) }
        if (query.isBlank()) return
        val semaphore = Semaphore(5)
        job =
            scope.launch {
                sources.forEach { source ->
                    launch {
                        semaphore.withPermit {
                            val result =
                                try {
                                    val page = withContext(Dispatchers.IO) { source.getSearchManga(1, query, source.getFilterList()) }
                                    SearchResult.Success(page.mangas)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    SearchResult.Error(e.message ?: e.javaClass.simpleName)
                                }
                            _state.update { it.copy(results = it.results + (source to result)) }
                        }
                    }
                }
            }
    }

    fun setOnlyWithResults(v: Boolean) = _state.update { it.copy(onlyWithResults = v) }

    fun setPinnedOnly(v: Boolean) {
        AppContainer.prefs.searchPinnedSourcesOnly.set(v)
        _state.update { it.copy(pinnedOnly = v) }
        search(_state.value.query)
    }

    fun open(
        source: CatalogueSource,
        sManga: SManga,
        onOpened: (Long) -> Unit,
    ) {
        scope.launch { onOpened(AppContainer.mangaRepository.networkToLocal(source.id, sManga).id) }
    }

    /** Moves (or copies) [migrateFrom] to the selected entry, carrying over read progress and categories. */
    fun migrate(
        source: CatalogueSource,
        sManga: SManga,
        replace: Boolean,
        onDone: (Long) -> Unit,
    ) {
        val old = migrateFrom ?: return
        scope.launch {
            try {
                val target = AppContainer.mangaRepository.networkToLocal(source.id, sManga)
                AppContainer.refreshManga(target)
                val oldChapters = AppContainer.chapterRepository.getByMangaId(old.id)
                val maxRead = oldChapters.filter { it.read && it.chapterNumber >= 0 }.maxOfOrNull { it.chapterNumber } ?: -1.0
                val bookmarked = oldChapters.filter { it.bookmark && it.chapterNumber >= 0 }.map { it.chapterNumber }.toSet()
                val newChapters = AppContainer.chapterRepository.getByMangaId(target.id)
                AppContainer.chapterRepository.setRead(newChapters.filter { it.chapterNumber in 0.0..maxRead }.map { it.id }, true)
                AppContainer.chapterRepository.setBookmark(newChapters.filter { it.chapterNumber in bookmarked }.map { it.id }, true)
                val categories = AppContainer.categoryRepository.getCategoryIds(old.id)
                AppContainer.mangaRepository.setFavorite(target.id, true)
                AppContainer.categoryRepository.setMangaCategories(target.id, categories)
                if (replace) AppContainer.mangaRepository.setFavorite(old.id, false)
                AppMessages.show("Migration terminée")
                onDone(target.id)
            } catch (e: Throwable) {
                AppMessages.show("Échec de la migration : ${e.message}")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchScreen(route: Route.GlobalSearch) {
    val migrateFrom = remember(route) { mutableStateOf<Manga?>(null) }
    if (route.migrateFromMangaId != null && migrateFrom.value == null) {
        androidx.compose.runtime.LaunchedEffect(route) { migrateFrom.value = AppContainer.mangaRepository.get(route.migrateFromMangaId) }
        if (migrateFrom.value == null) return
    }
    val model = rememberScreenModel { GlobalSearchModel(route.query, migrateFrom.value) }
    val state by model.state.collectAsState()
    val navigator = LocalNavigator.current
    val favorites by remember { AppContainer.mangaRepository.favoriteKeysFlow() }.collectAsState(emptySet())
    var text by remember { mutableStateOf(route.query) }
    var migrateTarget by remember { mutableStateOf<Pair<CatalogueSource, SManga>?>(null) }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = { BackButton { navigator.pop() } },
                    title = {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            placeholder = { Text(if (model.migrateFrom != null) "Migrer « ${model.migrateFrom.title} »" else "Recherche globale") },
                            modifier =
                                Modifier.fillMaxWidth().textFieldNavigation().onKeyEvent {
                                    if (it.key == Key.Enter) {
                                        model.search(text.trim())
                                        true
                                    } else {
                                        false
                                    }
                                },
                        )
                    },
                )
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(state.pinnedOnly, onClick = { model.setPinnedOnly(!state.pinnedOnly) }, label = { Text("Sources épinglées") })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(state.onlyWithResults, onClick = { model.setOnlyWithResults(!state.onlyWithResults) }, label = { Text("Avec résultats") })
                }
                val done = state.results.values.count { it !is SearchResult.Loading }
                if (done < state.results.size) {
                    LinearProgressIndicator(progress = { done / state.results.size.coerceAtLeast(1).toFloat() }, modifier = Modifier.fillMaxWidth())
                }
            }
        },
    ) { padding ->
        val entries =
            state.results.entries
                .filter { (_, r) -> !state.onlyWithResults || (r is SearchResult.Success && r.mangas.isNotEmpty()) }
                .sortedBy { (_, r) ->
                    when (r) {
                        is SearchResult.Success -> if (r.mangas.isEmpty()) 2 else 0
                        SearchResult.Loading -> 1
                        is SearchResult.Error -> 3
                    }
                }
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            items(entries, key = { it.key.id }) { (source, result) ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { navigator.push(Route.BrowseSource(source.id, Route.BrowseSource.Listing.Search, state.query)) }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(source.name, style = MaterialTheme.typography.titleSmall)
                            Text(languageName(source.lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
                    }
                    when (result) {
                        SearchResult.Loading -> Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) { SmallProgress() }
                        is SearchResult.Error ->
                            Text(result.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp), maxLines = 2)
                        is SearchResult.Success ->
                            if (result.mangas.isEmpty()) {
                                Text("Aucun résultat", modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                LazyRow(Modifier.padding(horizontal = 8.dp)) {
                                    items(result.mangas, key = { it.url }) { m ->
                                        val inLib = "${source.id}/${m.url}" in favorites
                                        MangaGridItem(
                                            title = m.title,
                                            cover = MangaCover(source.id, m.thumbnail_url),
                                            dimmed = inLib,
                                            modifier =
                                                Modifier.width(120.dp).clickable {
                                                    if (model.migrateFrom != null) {
                                                        migrateTarget = source to m
                                                    } else {
                                                        model.open(source, m) { navigator.push(Route.MangaDetails(it)) }
                                                    }
                                                },
                                        ) { if (inLib) Badge("Bibliothèque") }
                                    }
                                }
                            }
                    }
                }
            }
        }
    }

    migrateTarget?.let { (source, m) ->
        var replace by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { migrateTarget = null },
            title = { Text("Migrer vers ${source.name} ?") },
            text = {
                Column {
                    Text("« ${m.title} » remplacera « ${model.migrateFrom?.title} ». La progression de lecture, les marque-pages et les catégories seront copiés.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(replace, onCheckedChange = { replace = it })
                        Text("Retirer l'ancienne entrée de la bibliothèque")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    migrateTarget = null
                    model.migrate(source, m, replace) { id ->
                        navigator.pop()
                        navigator.replace(Route.MangaDetails(id))
                    }
                }) { Text("Migrer") }
            },
            dismissButton = { TextButton(onClick = { migrateTarget = null }) { Text("Annuler") } },
        )
    }
}
