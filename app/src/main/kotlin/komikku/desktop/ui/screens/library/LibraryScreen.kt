package komikku.desktop.ui.screens.library

import komikku.desktop.ui.components.textFieldNavigation
import komikku.desktop.ui.components.arrowKeyNavigation
import komikku.desktop.ui.components.InitialDialogFocus
import komikku.desktop.ui.components.onSecondaryKey
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import komikku.desktop.AppContainer
import komikku.desktop.data.Category
import komikku.desktop.data.LibraryManga
import komikku.desktop.image.MangaCover
import komikku.desktop.prefs.LibraryDisplayMode
import komikku.desktop.prefs.LibrarySort
import komikku.desktop.prefs.TriState
import komikku.desktop.ui.components.Badge
import komikku.desktop.ui.components.EmptyScreen
import komikku.desktop.ui.components.LoadingScreen
import komikku.desktop.ui.components.MangaCoverImage
import komikku.desktop.ui.components.MangaGridItem
import komikku.desktop.ui.components.TooltipIconButton
import komikku.desktop.ui.components.gridContentPadding
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.nav.Tab as AppTab
import komikku.desktop.ui.nav.rememberScreenModel
import komikku.desktop.ui.screens.manga.ChangeCategoriesDialog

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen() {
    val model = rememberScreenModel { LibraryModel() }
    val state by model.state.collectAsState()
    val prefs = AppContainer.prefs
    val navigator = LocalNavigator.current
    val updateProgress by AppContainer.libraryUpdater.progress.collectAsState()
    val displayMode by prefs.libraryDisplayMode.flow.collectAsState()
    val columns by prefs.libraryColumns.flow.collectAsState()
    val showUnread by prefs.libraryShowUnreadBadge.flow.collectAsState()
    val showDownloaded by prefs.libraryShowDownloadBadge.flow.collectAsState()
    val showTabs by prefs.libraryShowCategoryTabs.flow.collectAsState()
    val showCount by prefs.libraryShowItemCount.flow.collectAsState()

    var showSearch by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }

    Scaffold(
        modifier =
            Modifier.onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    e.isCtrlPressed && e.key == Key.F -> {
                        showSearch = true
                        true
                    }
                    e.isCtrlPressed && e.key == Key.A && state.selection.isNotEmpty() -> {
                        model.selectAllInCurrent()
                        true
                    }
                    e.key == Key.Escape && state.selection.isNotEmpty() -> {
                        model.clearSelection()
                        true
                    }
                    else -> false
                }
            },
        topBar = {
            Column {
                if (state.selection.isNotEmpty()) {
                    TopAppBar(
                        title = { Text("${state.selection.size} sélectionné(s)") },
                        navigationIcon = { TooltipIconButton(Icons.Default.Close, "Annuler") { model.clearSelection() } },
                        actions = {
                            TooltipIconButton(Icons.Default.SelectAll, "Tout sélectionner") { model.selectAllInCurrent() }
                            TooltipIconButton(Icons.AutoMirrored.Filled.Label, "Changer de catégorie") { showCategoryDialog = true }
                            TooltipIconButton(Icons.Default.DoneAll, "Marquer comme lu") { model.markSelection(true) }
                            TooltipIconButton(Icons.Default.RemoveDone, "Marquer comme non lu") { model.markSelection(false) }
                            TooltipIconButton(Icons.Default.Download, "Télécharger les non lus") { model.downloadUnreadSelection() }
                            TooltipIconButton(Icons.Default.Delete, "Retirer de la bibliothèque") { model.removeSelection() }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                } else {
                    TopAppBar(
                        title = {
                            if (showSearch) {
                                OutlinedTextField(
                                    value = state.query,
                                    onValueChange = model::setQuery,
                                    placeholder = { Text("Rechercher dans la bibliothèque…") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus).textFieldNavigation(),
                                    trailingIcon = {
                                        TooltipIconButton(Icons.Default.Close, "Fermer") {
                                            model.setQuery("")
                                            showSearch = false
                                        }
                                    },
                                )
                                androidx.compose.runtime.LaunchedEffect(Unit) { searchFocus.requestFocus() }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Bibliothèque")
                                    if (showCount) {
                                        Spacer8()
                                        Badge(state.totalCount.toString(), MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        },
                        actions = {
                            if (!showSearch) TooltipIconButton(Icons.Default.Search, "Rechercher (Ctrl+F)") { showSearch = true }
                            TooltipIconButton(Icons.Default.FilterList, "Filtrer, trier, affichage") { showSettings = true }
                            TooltipIconButton(Icons.Default.Refresh, "Mettre à jour la bibliothèque") {
                                AppContainer.libraryUpdater.start(null)
                            }
                        },
                    )
                }
                if (updateProgress.running) {
                    LinearProgressIndicator(
                        progress = { if (updateProgress.total == 0) 0f else updateProgress.current / updateProgress.total.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (showTabs && state.tabs.size > 1) {
                    PrimaryScrollableTabRow(selectedTabIndex = state.currentTabIndex, edgePadding = 8.dp) {
                        state.tabs.forEachIndexed { index, tab ->
                            Tab(
                                selected = index == state.currentTabIndex,
                                onClick = { model.selectTab(index) },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(tab.category.name.ifEmpty { "Défaut" })
                                        if (showCount) {
                                            Spacer8()
                                            Badge(
                                                tab.items.size.toString(),
                                                MaterialTheme.colorScheme.surfaceContainerHighest,
                                                MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.loading -> LoadingScreen()
                state.totalCount == 0 && state.query.isEmpty() ->
                    EmptyScreen("Votre bibliothèque est vide.\nAjoutez des séries depuis l'onglet Parcourir.") {
                        TextButton(onClick = { navigator.selectTab(AppTab.Browse) }) { Text("Parcourir") }
                    }
                else -> {
                    val items = state.currentItems
                    if (items.isEmpty()) {
                        EmptyScreen(if (state.query.isNotEmpty()) "Aucun résultat" else "Cette catégorie est vide")
                    } else {
                        val onClick: (LibraryManga, Boolean) -> Unit = { item, multi ->
                            if (state.selection.isNotEmpty() || multi) {
                                model.toggleSelection(item.manga.id)
                            } else {
                                navigator.push(Route.MangaDetails(item.manga.id))
                            }
                        }
                        val itemModifier: @Composable (LibraryManga) -> Modifier = { item ->
                            Modifier
                                .onSecondaryKey { model.toggleSelection(item.manga.id) }
                                .onPointerEvent(PointerEventType.Press) { ev ->
                                    when {
                                        ev.buttons.isSecondaryPressed -> model.toggleSelection(item.manga.id)
                                        ev.button == PointerButton.Tertiary -> model.continueReading(item, navigator)
                                    }
                                }.combinedClickable(
                                    onClick = { onClick(item, false) },
                                    onLongClick = { model.toggleSelection(item.manga.id) },
                                    onDoubleClick = { model.continueReading(item, navigator) },
                                )
                        }
                        if (displayMode == LibraryDisplayMode.List) {
                            LazyColumn(Modifier.fillMaxSize()) {
                                items(items, key = { it.manga.id }) { item ->
                                    Row(
                                        itemModifier(item)
                                            .fillMaxWidth()
                                            .then(
                                                if (item.manga.id in state.selection) {
                                                    Modifier.padding(0.dp).clip(RoundedCornerShape(0.dp))
                                                } else {
                                                    Modifier
                                                },
                                            ).padding(horizontal = 16.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (state.selection.isNotEmpty()) {
                                            Checkbox(item.manga.id in state.selection, onCheckedChange = { model.toggleSelection(item.manga.id) })
                                        }
                                        MangaCoverImage(
                                            MangaCover(item.manga.source, item.manga.thumbnailUrl, item.manga.coverLastModified),
                                            Modifier.size(44.dp, 60.dp).clip(RoundedCornerShape(4.dp)),
                                        )
                                        Text(
                                            item.manga.title,
                                            Modifier.weight(1f).padding(horizontal = 12.dp),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Badges(item, state.downloadCounts[item.manga.id] ?: 0, showUnread, showDownloaded)
                                    }
                                }
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = if (columns > 0) GridCells.Fixed(columns) else GridCells.Adaptive(150.dp),
                                contentPadding = gridContentPadding,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(items, key = { it.manga.id }) { item ->
                                    MangaGridItem(
                                        title = item.manga.title,
                                        cover = MangaCover(item.manga.source, item.manga.thumbnailUrl, item.manga.coverLastModified),
                                        comfortable = displayMode == LibraryDisplayMode.ComfortableGrid,
                                        coverOnly = displayMode == LibraryDisplayMode.CoverOnlyGrid,
                                        selected = item.manga.id in state.selection,
                                        modifier = itemModifier(item),
                                    ) {
                                        Badges(item, state.downloadCounts[item.manga.id] ?: 0, showUnread, showDownloaded)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) LibrarySettingsDialog(state.categories, onDismiss = { showSettings = false })
    if (showCategoryDialog) {
        ChangeCategoriesDialog(
            categories = state.categories.filterNot { it.isSystem },
            initialSelection = model.commonCategoriesOfSelection(),
            onDismiss = { showCategoryDialog = false },
            onConfirm = {
                model.setCategoriesForSelection(it)
                showCategoryDialog = false
            },
        )
    }
}

@Composable
private fun Spacer8() = androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))

@Composable
private fun Badges(
    item: LibraryManga,
    downloaded: Int,
    showUnread: Boolean,
    showDownloaded: Boolean,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (showDownloaded && downloaded > 0) {
            Badge(downloaded.toString(), MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.onTertiary)
        }
        if (showUnread && item.unreadCount > 0) Badge(item.unreadCount.toString())
    }
}

@Composable
private fun LibrarySettingsDialog(
    categories: List<Category>,
    onDismiss: () -> Unit,
) {
    val prefs = AppContainer.prefs
    var tab by remember { mutableStateOf(0) }
    // Drawn inside the main window, not as a separate OS window (those misbehave without a window manager: gamescope).
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        InitialDialogFocus()
        androidx.compose.material3.Surface(
            Modifier.size(460.dp, 620.dp).arrowKeyNavigation(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column {
                androidx.compose.material3.PrimaryTabRow(selectedTabIndex = tab) {
                    listOf("Filtres", "Tri", "Affichage").forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                    }
                }
                LazyColumn(Modifier.fillMaxSize().padding(8.dp)) {
                    when (tab) {
                        0 -> {
                            item { TriStateRow("Téléchargés", prefs.libraryFilterDownloaded) }
                            item { TriStateRow("Non lus", prefs.libraryFilterUnread) }
                            item { TriStateRow("Commencés", prefs.libraryFilterStarted) }
                            item { TriStateRow("Favoris (marque-pages)", prefs.libraryFilterBookmarked) }
                            item { TriStateRow("Terminés", prefs.libraryFilterCompleted) }
                        }
                        1 -> {
                            items(LibrarySort.entries) { sort ->
                                val current by prefs.librarySort.flow.collectAsState()
                                val asc by prefs.librarySortAscending.flow.collectAsState()
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(onClick = {
                                            if (current == sort) prefs.librarySortAscending.set(!asc) else prefs.librarySort.set(sort)
                                        }).padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(if (current == sort) (if (asc) "↑" else "↓") else " ", Modifier.width(24.dp))
                                    Text(sort.label)
                                }
                            }
                        }
                        else -> {
                            item {
                                val mode by prefs.libraryDisplayMode.flow.collectAsState()
                                Column {
                                    LibraryDisplayMode.entries.forEach { m ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            RadioButton(mode == m, onClick = { prefs.libraryDisplayMode.set(m) })
                                            Text(m.label)
                                        }
                                    }
                                }
                            }
                            item {
                                val cols by prefs.libraryColumns.flow.collectAsState()
                                Column(Modifier.padding(8.dp)) {
                                    Text("Colonnes : " + if (cols == 0) "auto" else cols.toString())
                                    Slider(cols.toFloat(), onValueChange = { prefs.libraryColumns.set(it.toInt()) }, valueRange = 0f..12f, steps = 11)
                                }
                            }
                            item { SwitchRow("Badge non lus", prefs.libraryShowUnreadBadge) }
                            item { SwitchRow("Badge téléchargés", prefs.libraryShowDownloadBadge) }
                            item { SwitchRow("Onglets de catégories", prefs.libraryShowCategoryTabs) }
                            item { SwitchRow("Nombre d'éléments", prefs.libraryShowItemCount) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SwitchRow(
    label: String,
    pref: komikku.desktop.prefs.Preference<Boolean>,
    subtitle: String? = null,
) {
    val value by pref.flow.collectAsState()
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = { pref.set(!value) }).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(value, onCheckedChange = { pref.set(it) })
    }
}

@Composable
private fun TriStateRow(
    label: String,
    pref: komikku.desktop.prefs.Preference<TriState>,
) {
    val value by pref.flow.collectAsState()
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        TriState.entries.forEach { s ->
            FilterChip(
                selected = value == s,
                onClick = { pref.set(s) },
                label = {
                    Text(
                        when (s) {
                            TriState.Off -> "—"
                            TriState.Include -> "Oui"
                            TriState.Exclude -> "Non"
                        },
                    )
                },
                leadingIcon = if (value == s) ({ Icon(Icons.Default.Done, null, Modifier.size(16.dp)) }) else null,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}
