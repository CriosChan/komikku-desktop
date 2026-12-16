package komikku.desktop.ui.screens.manga

import komikku.desktop.ui.components.onSecondaryKey
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FlipToBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.DownloadForOffline
import komikku.desktop.ui.components.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import komikku.desktop.AppContainer
import komikku.desktop.data.Category
import komikku.desktop.data.Manga
import komikku.desktop.download.DownloadItem
import komikku.desktop.image.MangaCover
import komikku.desktop.ui.components.BackButton
import komikku.desktop.ui.components.ErrorScreen
import komikku.desktop.ui.components.LoadingScreen
import komikku.desktop.ui.components.LocalWindowActions
import komikku.desktop.ui.components.MangaCoverImage
import komikku.desktop.ui.components.TooltipIconButton
import komikku.desktop.ui.components.formatChapterNumber
import komikku.desktop.ui.components.relativeDate
import komikku.desktop.ui.components.statusLabel
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.nav.rememberScreenModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun MangaScreen(mangaId: Long) {
    val model = rememberScreenModel(key = "manga-$mangaId") { MangaModel(mangaId) }
    val state by model.state.collectAsState()
    val navigator = LocalNavigator.current
    val window = LocalWindowActions.current
    var showCategories by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var showTracking by remember { mutableStateOf(false) }
    val manga = state.manga

    if (manga == null) {
        LoadingScreen()
        return
    }

    Scaffold(
        modifier =
            Modifier.onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    e.key == Key.Escape && state.selection.isNotEmpty() -> {
                        model.clearSelection()
                        true
                    }
                    e.isCtrlPressed && e.key == Key.A -> {
                        model.selectAll()
                        true
                    }
                    e.key == Key.F5 -> {
                        model.refresh()
                        true
                    }
                    else -> false
                }
            },
        topBar = {
            if (state.selection.isNotEmpty()) {
                TopAppBar(
                    title = { Text("${state.selection.size} sélectionné(s)") },
                    navigationIcon = { TooltipIconButton(Icons.Default.Close, "Annuler") { model.clearSelection() } },
                    actions = {
                        TooltipIconButton(Icons.Default.SelectAll, "Tout sélectionner") { model.selectAll() }
                        TooltipIconButton(Icons.Default.FlipToBack, "Inverser la sélection") { model.invertSelection() }
                        TooltipIconButton(Icons.Default.Bookmark, "Marquer") { model.bookmark(true) }
                        TooltipIconButton(Icons.Default.BookmarkBorder, "Retirer le marque-page") { model.bookmark(false) }
                        TooltipIconButton(Icons.Default.DoneAll, "Marquer comme lu") { model.markRead(true) }
                        TooltipIconButton(Icons.Default.RemoveDone, "Marquer comme non lu") { model.markRead(false) }
                        TooltipIconButton(Icons.Default.Download, "Télécharger") { model.download() }
                        TooltipIconButton(Icons.Default.Delete, "Supprimer les téléchargements") { model.deleteDownloads() }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            } else {
                TopAppBar(
                    title = { Text(manga.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { BackButton { navigator.pop() } },
                    actions = {
                        TooltipIconButton(Icons.Default.Refresh, "Actualiser (F5)", enabled = !state.refreshing) { model.refresh() }
                        TooltipIconButton(Icons.Default.FilterList, "Filtres et tri des chapitres") { showFilters = true }
                        TooltipIconButton(Icons.Default.Sync, "Suivi (MyAnimeList, AniList)") { showTracking = true }
                        Box {
                            TooltipIconButton(Icons.Default.Download, "Télécharger") { showMenu = true }
                            DropdownMenu(showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(text = { Text("Chapitre suivant") }, onClick = {
                                    model.downloadNext(1)
                                    showMenu = false
                                })
                                DropdownMenuItem(text = { Text("5 prochains chapitres") }, onClick = {
                                    model.downloadNext(5)
                                    showMenu = false
                                })
                                DropdownMenuItem(text = { Text("10 prochains chapitres") }, onClick = {
                                    model.downloadNext(10)
                                    showMenu = false
                                })
                                DropdownMenuItem(text = { Text("Non lus") }, onClick = {
                                    model.downloadUnread()
                                    showMenu = false
                                })
                                DropdownMenuItem(text = { Text("Tous") }, onClick = {
                                    model.downloadAll()
                                    showMenu = false
                                })
                            }
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            val next = state.nextChapter
            if (next != null && state.selection.isEmpty()) {
                val started = state.allChapters.any { it.read || it.lastPageRead > 0 }
                ExtendedFloatingActionButton(
                    onClick = { navigator.push(Route.Reader(manga.id, next.id)) },
                    icon = { Icon(Icons.Default.PlayArrow, null) },
                    text = { Text(if (started) "Continuer" else "Commencer") },
                )
            }
        },
    ) { padding ->
        Row(Modifier.padding(padding).fillMaxSize()) {
            // ---------------- left pane: details
            Column(
                Modifier
                    .widthIn(min = 320.dp, max = 460.dp)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
            ) {
                MangaHeader(manga, state.sourceName)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    ActionButton(
                        if (manga.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        if (manga.favorite) "Dans la bibliothèque" else "Ajouter",
                        highlighted = manga.favorite,
                    ) {
                        if (!manga.favorite && state.categories.isNotEmpty() && AppContainer.prefs.defaultCategory.get() < 0) {
                            showCategories = true
                        } else {
                            model.toggleFavorite()
                        }
                    }
                    if (manga.favorite) {
                        ActionButton(Icons.AutoMirrored.Filled.Label, "Catégories") { showCategories = true }
                    }
                    ActionButton(Icons.Default.SwapHoriz, "Migrer") {
                        navigator.push(Route.GlobalSearch(manga.title, migrateFromMangaId = manga.id))
                    }
                    ActionButton(Icons.Default.Public, "WebView") {
                        model.webUrl()?.let { navigator.push(Route.WebView(it, manga.source)) }
                    }
                    ActionButton(Icons.Default.OpenInBrowser, "Navigateur") {
                        model.webUrl()?.let { window.openInBrowser(it) }
                    }
                }
                if (state.error != null) {
                    Text(
                        state.error!!,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                MangaDescription(manga)
                if (manga.notes.isNotBlank() || manga.favorite) {
                    TextButton(onClick = { showNotes = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(if (manga.notes.isBlank()) "Ajouter une note" else "Note : ${manga.notes}", maxLines = 3)
                    }
                }
            }
            // ---------------- right pane: chapters
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (state.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${state.allChapters.size} chapitres" + if (state.chapters.size != state.allChapters.size) " (${state.chapters.size} affichés)" else "",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (!state.sourceInstalled) {
                        Text("Source non installée", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                    }
                }
                HorizontalDivider()
                if (state.chapters.isEmpty() && state.refreshing) {
                    LoadingScreen()
                } else if (state.chapters.isEmpty()) {
                    ErrorScreen(if (state.allChapters.isEmpty()) "Aucun chapitre" else "Aucun chapitre ne correspond aux filtres", onRetry = { model.refresh() })
                } else {
                    val listState = rememberLazyListState()
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        items(state.chapters, key = { it.chapter.id }) { item ->
                            ChapterRow(
                                item = item,
                                manga = manga,
                                selected = item.chapter.id in state.selection,
                                selectionMode = state.selection.isNotEmpty(),
                                onOpen = { navigator.push(Route.Reader(manga.id, item.chapter.id)) },
                                model = model,
                            )
                        }
                        item { Spacer(Modifier.height(88.dp)) }
                    }
                }
            }
        }
    }

    if (showCategories) {
        ChangeCategoriesDialog(
            categories = state.categories,
            initialSelection = state.mangaCategoryIds.toSet(),
            onDismiss = { showCategories = false },
            onConfirm = { ids ->
                if (manga.favorite) model.setCategories(ids) else model.toggleFavorite(ids.toList())
                showCategories = false
            },
        )
    }
    if (showFilters) ChapterSettingsDialog(manga, onDismiss = { showFilters = false }, onSet = model::setChapterFlags)
    if (showTracking) {
        komikku.desktop.ui.screens.track.TrackDialog(manga.id, manga.title) { showTracking = false }
    }
    if (showNotes) {
        var text by remember { mutableStateOf(manga.notes) }
        AlertDialog(
            onDismissRequest = { showNotes = false },
            title = { Text("Notes") },
            text = { OutlinedTextField(text, { text = it }, minLines = 4, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    model.setNotes(text)
                    showNotes = false
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { showNotes = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun MangaHeader(
    manga: Manga,
    sourceName: String,
) {
    Box(Modifier.fillMaxWidth()) {
        MangaCoverImage(
            MangaCover(manga.source, manga.thumbnailUrl, manga.coverLastModified),
            Modifier.matchParentSize().blur(16.dp).alpha(0.25f),
        )
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))),
        )
        Row(Modifier.padding(16.dp)) {
            MangaCoverImage(
                MangaCover(manga.source, manga.thumbnailUrl, manga.coverLastModified),
                Modifier.width(130.dp).height(195.dp).clip(RoundedCornerShape(8.dp)),
            )
            Column(Modifier.padding(start = 16.dp)) {
                SelectionContainer {
                    Text(manga.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                val author = listOfNotNull(manga.author, manga.artist?.takeIf { it != manga.author }).joinToString(", ")
                if (author.isNotBlank()) Text(author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text(statusLabel(manga.status), style = MaterialTheme.typography.bodySmall)
                Text(sourceName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MangaDescription(manga: Manga) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        val desc = manga.description?.trim().orEmpty()
        if (desc.isNotEmpty()) {
            SelectionContainer {
                Text(
                    desc,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (expanded) Int.MAX_VALUE else 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { expanded = !expanded },
                )
            }
            if (!expanded && desc.length > 300) {
                TextButton(onClick = { expanded = true }) { Text("Plus…") }
            }
        }
        if (manga.genre.isNotEmpty()) {
            val navigator = LocalNavigator.current
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                manga.genre.forEach { g ->
                    AssistChip(
                        onClick = { navigator.push(Route.BrowseSource(manga.source, Route.BrowseSource.Listing.Search, g)) },
                        label = { Text(g, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        Icon(icon, label, tint = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ChapterRow(
    item: ChapterItem,
    manga: Manga,
    selected: Boolean,
    selectionMode: Boolean,
    onOpen: () -> Unit,
    model: MangaModel,
) {
    val ch = item.chapter
    var menu by remember { mutableStateOf(false) }
    var shift by remember { mutableStateOf(false) }
    var ctrl by remember { mutableStateOf(false) }
    val relative by AppContainer.prefs.relativeTime.flow.collectAsState()
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .onSecondaryKey { menu = true }
                .onPointerEvent(PointerEventType.Press) { ev ->
                    if (ev.buttons.isSecondaryPressed) menu = true
                    shift = ev.keyboardModifiers.isShiftPressed
                    ctrl = ev.keyboardModifiers.isCtrlPressed
                }.onPreviewKeyEvent {
                    // A key press activates the row: forget the modifiers of the last mouse press.
                    shift = false
                    ctrl = false
                    false
                }.clickable {
                    when {
                        shift -> model.selectRange(ch.id)
                        ctrl || selectionMode -> model.toggleSelection(ch.id)
                        else -> onOpen()
                    }
                }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) Checkbox(selected, onCheckedChange = { model.toggleSelection(ch.id) })
            Column(Modifier.weight(1f).alpha(if (ch.read) 0.45f else 1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ch.bookmark) {
                        Icon(Icons.Default.Bookmark, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                    }
                    val title =
                        if (manga.displayMode == Manga.CHAPTER_DISPLAY_NUMBER && ch.isRecognizedNumber) {
                            "Chapitre ${formatChapterNumber(ch.chapterNumber)}"
                        } else {
                            ch.name
                        }
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (ch.bookmark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val sub =
                    listOfNotNull(
                        relativeDate(ch.dateUpload, relative).takeIf { it.isNotEmpty() },
                        if (!ch.read && ch.lastPageRead > 0) "Page ${ch.lastPageRead + 1}" else null,
                        ch.scanlator,
                    ).joinToString(" • ")
                if (sub.isNotEmpty()) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            DownloadIndicator(item, onDownload = { model.download(listOf(ch.id)) }, onDelete = { model.deleteDownloads(listOf(ch.id)) }, onCancel = {
                model.cancelDownload(ch.id)
            })
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(if (ch.read) "Marquer comme non lu" else "Marquer comme lu") }, onClick = {
                model.markRead(!ch.read, listOf(ch.id))
                menu = false
            })
            DropdownMenuItem(text = { Text("Marquer les précédents comme lus") }, onClick = {
                model.markPreviousRead(ch)
                menu = false
            })
            DropdownMenuItem(text = { Text(if (ch.bookmark) "Retirer le marque-page" else "Ajouter un marque-page") }, onClick = {
                model.bookmark(!ch.bookmark, listOf(ch.id))
                menu = false
            })
            DropdownMenuItem(text = { Text("Sélectionner") }, onClick = {
                model.toggleSelection(ch.id)
                menu = false
            })
            val window = LocalWindowActions.current
            DropdownMenuItem(text = { Text("Ouvrir dans le navigateur") }, onClick = {
                model.chapterUrl(ch)?.let { window.openInBrowser(it) }
                menu = false
            })
        }
    }
}

@Composable
private fun DownloadIndicator(
    item: ChapterItem,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    val d = item.download
    when {
        item.downloaded ->
            TooltipIconButton(Icons.Default.CheckCircle, "Téléchargé (cliquer pour supprimer)", tint = MaterialTheme.colorScheme.primary) { onDelete() }
        d != null && d.status == DownloadItem.Status.Error ->
            TooltipIconButton(Icons.Default.ErrorOutline, d.error ?: "Erreur", tint = MaterialTheme.colorScheme.error) { onDownload() }
        d != null -> {
            IconButton(onClick = onCancel) {
                if (d.status == DownloadItem.Status.Downloading && d.totalPages > 0) {
                    CircularProgressIndicator(progress = { d.progress }, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            }
        }
        else -> TooltipIconButton(Icons.Outlined.DownloadForOffline, "Télécharger") { onDownload() }
    }
}

@Composable
fun ChangeCategoriesDialog(
    categories: List<Category>,
    initialSelection: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (Set<Long>) -> Unit,
) {
    var selection by remember { mutableStateOf(initialSelection) }
    val navigator = LocalNavigator.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Catégories") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (categories.isEmpty()) {
                    Text("Aucune catégorie. Vous pouvez en créer dans Plus → Catégories.")
                }
                categories.forEach { cat ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            selection = if (cat.id in selection) selection - cat.id else selection + cat.id
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(cat.id in selection, onCheckedChange = {
                            selection = if (it) selection + cat.id else selection - cat.id
                        })
                        Text(cat.name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selection) }) { Text("OK") } },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    onDismiss()
                    navigator.push(Route.Categories)
                }) { Text("Modifier") }
                TextButton(onClick = onDismiss) { Text("Annuler") }
            }
        },
    )
}

@Composable
private fun ChapterSettingsDialog(
    manga: Manga,
    onDismiss: () -> Unit,
    onSet: (Long, Long) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        title = { Text("Chapitres") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Filtres", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FilterLine(
                    "Non lus",
                    manga.unreadFilter,
                    Manga.CHAPTER_SHOW_UNREAD,
                    Manga.CHAPTER_SHOW_READ,
                ) { onSet(Manga.CHAPTER_UNREAD_MASK, it) }
                FilterLine(
                    "Téléchargés",
                    manga.downloadedFilter,
                    Manga.CHAPTER_SHOW_DOWNLOADED,
                    Manga.CHAPTER_SHOW_NOT_DOWNLOADED,
                ) { onSet(Manga.CHAPTER_DOWNLOADED_MASK, it) }
                FilterLine(
                    "Marque-pages",
                    manga.bookmarkedFilter,
                    Manga.CHAPTER_SHOW_BOOKMARKED,
                    Manga.CHAPTER_SHOW_NOT_BOOKMARKED,
                ) { onSet(Manga.CHAPTER_BOOKMARKED_MASK, it) }
                Spacer(Modifier.height(12.dp))
                Text("Tri", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                listOf(
                    Manga.CHAPTER_SORTING_SOURCE to "Par source",
                    Manga.CHAPTER_SORTING_NUMBER to "Par numéro",
                    Manga.CHAPTER_SORTING_UPLOAD_DATE to "Par date de mise en ligne",
                    Manga.CHAPTER_SORTING_ALPHABET to "Alphabétique",
                ).forEach { (flag, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(manga.sorting == flag, onClick = { onSet(Manga.CHAPTER_SORTING_MASK, flag) })
                        Text(label, Modifier.weight(1f))
                        if (manga.sorting == flag) {
                            TextButton(onClick = {
                                onSet(Manga.CHAPTER_SORT_DIR_MASK, if (manga.sortDescending) Manga.CHAPTER_SORT_ASC else Manga.CHAPTER_SORT_DESC)
                            }) { Text(if (manga.sortDescending) "↓ décroissant" else "↑ croissant") }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Affichage", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(manga.displayMode == Manga.CHAPTER_DISPLAY_NAME, onClick = { onSet(Manga.CHAPTER_DISPLAY_MASK, Manga.CHAPTER_DISPLAY_NAME) })
                    Text("Titre de la source")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(manga.displayMode == Manga.CHAPTER_DISPLAY_NUMBER, onClick = { onSet(Manga.CHAPTER_DISPLAY_MASK, Manga.CHAPTER_DISPLAY_NUMBER) })
                    Text("Numéro de chapitre")
                }
            }
        },
    )
}

@Composable
private fun FilterLine(
    label: String,
    current: Long,
    include: Long,
    exclude: Long,
    onSet: (Long) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f))
        listOf(0L to "—", include to "Oui", exclude to "Non").forEach { (v, t) ->
            if (current == v) FilledTonalButton(onClick = { onSet(v) }, modifier = Modifier.padding(start = 4.dp)) { Text(t) }
            else OutlinedButton(onClick = { onSet(v) }, modifier = Modifier.padding(start = 4.dp)) { Text(t) }
        }
    }
}
