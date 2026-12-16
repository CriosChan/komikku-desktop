package komikku.desktop.ui.screens.browse

import komikku.desktop.ui.components.textFieldNavigation
import komikku.desktop.ui.components.onSecondaryKey
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DisabledByDefault
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import komikku.desktop.AppContainer
import komikku.desktop.image.MangaCover
import komikku.desktop.prefs.LibraryDisplayMode
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.components.Badge
import komikku.desktop.ui.components.BackButton
import komikku.desktop.ui.components.EmptyScreen
import komikku.desktop.ui.components.ErrorScreen
import komikku.desktop.ui.components.LoadingScreen
import komikku.desktop.ui.components.MangaGridItem
import komikku.desktop.ui.components.SmallProgress
import komikku.desktop.ui.components.TooltipIconButton
import komikku.desktop.ui.components.gridContentPadding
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
import kotlinx.coroutines.withContext

data class BrowseState(
    val listing: Route.BrowseSource.Listing,
    val query: String,
    val items: List<SManga> = emptyList(),
    val page: Int = 0,
    val hasNextPage: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null,
    val filterVersion: Int = 0,
)

class BrowseSourceModel(
    route: Route.BrowseSource,
) : ScreenModel() {
    val source = AppContainer.sourceManager.get(route.sourceId) as? CatalogueSource
    var filters: FilterList = runCatching { source?.getFilterList() }.getOrNull() ?: FilterList()
        private set

    private val _state = MutableStateFlow(BrowseState(route.listing, route.query))
    val state: StateFlow<BrowseState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        loadNextPage()
    }

    fun setListing(
        listing: Route.BrowseSource.Listing,
        query: String = _state.value.query,
    ) {
        job?.cancel()
        _state.value = BrowseState(listing, query, filterVersion = _state.value.filterVersion)
        loadNextPage()
    }

    fun search(query: String) = setListing(Route.BrowseSource.Listing.Search, query)

    fun resetFilters() {
        filters = runCatching { source?.getFilterList() }.getOrNull() ?: FilterList()
        _state.update { it.copy(filterVersion = it.filterVersion + 1) }
    }

    fun filtersChanged() = _state.update { it.copy(filterVersion = it.filterVersion + 1) }

    fun loadNextPage() {
        val src = source ?: return
        val st = _state.value
        if (st.loading || !st.hasNextPage) return
        _state.update { it.copy(loading = true, error = null) }
        job =
            scope.launch {
                try {
                    val page = st.page + 1
                    val result =
                        withContext(Dispatchers.IO) {
                            when (st.listing) {
                                Route.BrowseSource.Listing.Popular -> src.getPopularManga(page)
                                Route.BrowseSource.Listing.Latest -> src.getLatestUpdates(page)
                                Route.BrowseSource.Listing.Search -> src.getSearchManga(page, st.query, filters)
                            }
                        }
                    _state.update {
                        it.copy(
                            items = (it.items + result.mangas).distinctBy { m -> m.url },
                            page = page,
                            hasNextPage = result.hasNextPage && result.mangas.isNotEmpty(),
                            loading = false,
                        )
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
                }
            }
    }

    fun retry() {
        _state.update { it.copy(error = null) }
        loadNextPage()
    }

    fun open(
        sManga: SManga,
        onOpened: (Long) -> Unit,
    ) {
        val src = source ?: return
        scope.launch { onOpened(AppContainer.mangaRepository.networkToLocal(src.id, sManga).id) }
    }

    fun toggleLibrary(sManga: SManga) {
        val src = source ?: return
        scope.launch {
            val manga = AppContainer.mangaRepository.networkToLocal(src.id, sManga)
            AppContainer.mangaRepository.setFavorite(manga.id, !manga.favorite)
            if (!manga.favorite) {
                val def = AppContainer.prefs.defaultCategory.get()
                if (def > 0) AppContainer.categoryRepository.setMangaCategories(manga.id, listOf(def))
                AppMessages.show("« ${manga.title} » ajouté à la bibliothèque")
                launch {
                    runCatching { AppContainer.refreshManga(manga, fetchDetails = true, fetchChapters = true) }
                }
            } else {
                AppMessages.show("« ${manga.title} » retiré de la bibliothèque")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun BrowseSourceScreen(route: Route.BrowseSource) {
    val model = rememberScreenModel(key = "browse-${route.sourceId}") { BrowseSourceModel(route) }
    val state by model.state.collectAsState()
    val navigator = LocalNavigator.current
    val source = model.source
    val favorites by remember { AppContainer.mangaRepository.favoriteKeysFlow() }.collectAsState(emptySet())
    val displayMode by AppContainer.prefs.browseDisplayMode.flow.collectAsState()
    var searchText by remember { mutableStateOf(state.query) }
    var showFilters by remember { mutableStateOf(false) }

    if (source == null) {
        Scaffold(topBar = { TopAppBar(title = { Text("Source") }, navigationIcon = { BackButton { navigator.pop() } }) }) {
            EmptyScreen("Source non installée ou indisponible.")
        }
        return
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        OutlinedTextField(
                            value = searchText,
                            onValueChange = { searchText = it },
                            placeholder = { Text("Rechercher dans ${source.name}…") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = {
                                if (searchText.isNotEmpty()) {
                                    TooltipIconButton(Icons.Default.Close, "Effacer") {
                                        searchText = ""
                                        model.setListing(Route.BrowseSource.Listing.Popular, "")
                                    }
                                }
                            },
                            modifier =
                                Modifier.fillMaxWidth().textFieldNavigation().onKeyEvent {
                                    if (it.key == Key.Enter) {
                                        model.search(searchText.trim())
                                        true
                                    } else {
                                        false
                                    }
                                },
                        )
                    },
                    navigationIcon = { BackButton { navigator.pop() } },
                    actions = {
                        if (source is HttpSource) {
                            TooltipIconButton(Icons.Default.Public, "WebView") { navigator.push(Route.WebView(source.baseUrl, source.id)) }
                        }
                        if (source is ConfigurableSource) {
                            TooltipIconButton(Icons.Default.Settings, "Paramètres de la source") { navigator.push(Route.SourcePreferences(source.id)) }
                        }
                    },
                )
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = state.listing == Route.BrowseSource.Listing.Popular,
                        onClick = { model.setListing(Route.BrowseSource.Listing.Popular) },
                        label = { Text("Populaire") },
                        leadingIcon = { Icon(Icons.Default.Whatshot, null, Modifier.size(18.dp)) },
                    )
                    Spacer(Modifier.width(8.dp))
                    if (source.supportsLatest) {
                        FilterChip(
                            selected = state.listing == Route.BrowseSource.Listing.Latest,
                            onClick = { model.setListing(Route.BrowseSource.Listing.Latest) },
                            label = { Text("Récents") },
                            leadingIcon = { Icon(Icons.Default.NewReleases, null, Modifier.size(18.dp)) },
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    if (model.filters.isNotEmpty()) {
                        FilterChip(
                            selected = state.listing == Route.BrowseSource.Listing.Search || showFilters,
                            onClick = { showFilters = !showFilters },
                            label = { Text("Filtres") },
                            leadingIcon = { Icon(Icons.Default.FilterList, null, Modifier.size(18.dp)) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    var modeMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { modeMenu = true }) { Text(displayMode.label) }
                        DropdownMenu(modeMenu, { modeMenu = false }) {
                            LibraryDisplayMode.entries.forEach { m ->
                                DropdownMenuItem(text = { Text(m.label) }, onClick = {
                                    AppContainer.prefs.browseDisplayMode.set(m)
                                    modeMenu = false
                                })
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Row(Modifier.padding(padding).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when {
                    state.items.isEmpty() && state.loading -> LoadingScreen()
                    state.items.isEmpty() && state.error != null ->
                        ErrorScreen(state.error!!, onRetry = model::retry) {
                            if (source is HttpSource) {
                                OutlinedButton(onClick = { navigator.push(Route.WebView(source.baseUrl, source.id)) }) { Text("Ouvrir la WebView") }
                            }
                        }
                    state.items.isEmpty() && !state.loading -> EmptyScreen("Aucun résultat")
                    else -> {
                        val gridState = rememberLazyGridState()
                        LaunchedEffect(gridState, state.items.size) {
                            snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
                                if (last >= state.items.size - 12) model.loadNextPage()
                            }
                        }
                        val list = displayMode == LibraryDisplayMode.List
                        LazyVerticalGrid(
                            state = gridState,
                            columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(140.dp),
                            contentPadding = gridContentPadding,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(state.items, key = { _, m -> m.url }) { _, m ->
                                val inLibrary = "${source.id}/${m.url}" in favorites
                                val mod =
                                    Modifier
                                        .onSecondaryKey { model.toggleLibrary(m) }
                                        .onPointerEvent(PointerEventType.Press) { if (it.buttons.isSecondaryPressed) model.toggleLibrary(m) }
                                        .combinedClickable(
                                            onClick = { model.open(m) { id -> navigator.push(Route.MangaDetails(id)) } },
                                            onLongClick = { model.toggleLibrary(m) },
                                        )
                                if (list) {
                                    Row(mod.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        komikku.desktop.ui.components.MangaCoverImage(
                                            MangaCover(source.id, m.thumbnail_url),
                                            Modifier.size(44.dp, 60.dp),
                                        )
                                        Text(m.title, Modifier.weight(1f).padding(horizontal = 12.dp))
                                        if (inLibrary) Badge("Dans la bibliothèque")
                                    }
                                } else {
                                    MangaGridItem(
                                        title = m.title,
                                        cover = MangaCover(source.id, m.thumbnail_url),
                                        comfortable = displayMode == LibraryDisplayMode.ComfortableGrid,
                                        coverOnly = displayMode == LibraryDisplayMode.CoverOnlyGrid,
                                        dimmed = inLibrary,
                                        modifier = mod,
                                    ) { if (inLibrary) Badge("Dans la bibliothèque") }
                                }
                            }
                            if (state.loading || state.error != null) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                        if (state.loading) {
                                            SmallProgress()
                                        } else {
                                            TextButton(onClick = model::retry) { Text("Erreur : ${state.error} — réessayer") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (showFilters && model.filters.isNotEmpty()) {
                Surface(tonalElevation = 2.dp, modifier = Modifier.width(340.dp).fillMaxHeight()) {
                    FiltersPanel(
                        filters = model.filters,
                        version = state.filterVersion,
                        onChanged = model::filtersChanged,
                        onReset = model::resetFilters,
                        onApply = { model.search(searchText.trim()) },
                    )
                }
            }
        }
    }
}

@Composable
fun FiltersPanel(
    filters: FilterList,
    version: Int,
    onChanged: () -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onReset) { Text("Réinitialiser") }
            Spacer(Modifier.weight(1f))
            Button(onClick = onApply) { Text("Filtrer") }
        }
        HorizontalDivider()
        // version is read so the panel recomposes when a filter's mutable state changes
        androidx.compose.runtime.key(version) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(filters.toList()) { filter -> FilterItem(filter, onChanged) }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
@Composable
private fun FilterItem(
    filter: Filter<*>,
    onChanged: () -> Unit,
) {
    when (filter) {
        is Filter.Header -> Text(filter.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(12.dp))
        is Filter.Separator -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
        is Filter.CheckBox ->
            Row(
                Modifier.fillMaxWidth().clickable {
                    filter.state = !filter.state
                    onChanged()
                }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (filter.state) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(filter.name)
            }
        is Filter.TriState ->
            Row(
                Modifier.fillMaxWidth().clickable {
                    filter.state = (filter.state + 1) % 3
                    onChanged()
                }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    when {
                        filter.isIncluded() -> Icons.Default.CheckBox
                        filter.isExcluded() -> Icons.Default.DisabledByDefault
                        else -> Icons.Default.CheckBoxOutlineBlank
                    },
                    null,
                    tint = if (filter.isExcluded()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(filter.name)
            }
        is Filter.Text -> {
            var text by remember(filter) { mutableStateOf(filter.state) }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    filter.state = it
                },
                label = { Text(filter.name) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        is Filter.Select<*> -> {
            var open by remember { mutableStateOf(false) }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Text(filter.name, style = MaterialTheme.typography.labelMedium)
                Box {
                    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(filter.displayValues.getOrNull(filter.state) ?: "—")
                    }
                    DropdownMenu(open, { open = false }) {
                        filter.displayValues.forEachIndexed { i, v ->
                            DropdownMenuItem(text = { Text(v) }, onClick = {
                                filter.state = i
                                open = false
                                onChanged()
                            })
                        }
                    }
                }
            }
        }
        is Filter.Sort -> {
            var expanded by remember { mutableStateOf(true) }
            Column {
                Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(filter.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
                if (expanded) {
                    filter.values.forEachIndexed { i, v ->
                        val sel = filter.state?.index == i
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                filter.state = Filter.Sort.Selection(i, if (sel) !(filter.state?.ascending ?: false) else false)
                                onChanged()
                            }.padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (sel) {
                                Icon(if (filter.state!!.ascending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, null, Modifier.size(18.dp))
                            } else {
                                Spacer(Modifier.width(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(v)
                        }
                    }
                }
            }
        }
        is Filter.Group<*> -> {
            var expanded by remember { mutableStateOf(false) }
            Column {
                Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(filter.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
                if (expanded) {
                    Column(Modifier.padding(start = 12.dp)) {
                        filter.state.forEach { child -> if (child is Filter<*>) FilterItem(child, onChanged) }
                    }
                }
            }
        }
        else -> Text(filter.name, Modifier.padding(12.dp))
    }
}
