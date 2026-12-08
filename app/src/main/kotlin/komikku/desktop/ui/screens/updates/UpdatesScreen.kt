package komikku.desktop.ui.screens.updates

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.dp
import komikku.desktop.AppContainer
import komikku.desktop.data.RecentUpdates
import komikku.desktop.download.DownloadItem
import komikku.desktop.image.MangaCover
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.components.EmptyScreen
import komikku.desktop.ui.components.MangaCoverImage
import komikku.desktop.ui.components.SectionHeader
import komikku.desktop.ui.components.SmallProgress
import komikku.desktop.ui.components.TooltipIconButton
import komikku.desktop.ui.components.relativeDate
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.nav.ScreenModel
import komikku.desktop.ui.nav.rememberScreenModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class UpdateItem(
    val update: RecentUpdates,
    val downloaded: Boolean,
    val download: DownloadItem?,
)

class UpdatesModel : ScreenModel() {
    val selection = MutableStateFlow<Set<Long>>(emptySet())

    @OptIn(ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<UpdateItem>?> =
        combine(
            AppContainer.chapterRepository.updatesFlow(after = System.currentTimeMillis() - 90L * 24 * 3600 * 1000),
            AppContainer.downloadManager.changes.onStart { emit(0) },
        ) { updates, _ -> updates }
            .map { updates ->
                // Downloaded chapter names, resolved once per manga.
                val names =
                    updates.map { it.mangaId }.distinct().associateWith { id ->
                        val manga = AppContainer.mangaRepository.get(id) ?: return@associateWith emptySet()
                        AppContainer.downloadProvider.downloadedNames(AppContainer.sourceManager.getOrStub(manga.source), manga)
                    }
                updates.map { u ->
                    val chapter = chapterOf(u)
                    UpdateItem(u, AppContainer.downloadProvider.isDownloaded(chapter, names[u.mangaId].orEmpty()), null)
                }
            }.combine(AppContainer.downloadManager.queue) { list, queue ->
                val byChapter = queue.associateBy { it.chapter.id }
                list.map { it.copy(download = byChapter[it.update.chapterId]) }
            }.flowOn(Dispatchers.IO)
            .stateIn(scope, SharingStarted.Eagerly, null)

    private fun chapterOf(u: RecentUpdates) =
        komikku.desktop.data.Chapter(
            id = u.chapterId,
            mangaId = u.mangaId,
            url = "",
            name = u.chapterName,
            scanlator = u.scanlator,
            read = u.read,
            bookmark = u.bookmark,
            lastPageRead = u.last_page_read,
            chapterNumber = -1.0,
            sourceOrder = 0,
            dateFetch = u.date_fetch,
            dateUpload = u.date_upload,
        )

    fun toggle(id: Long) = selection.value.let { selection.value = if (id in it) it - id else it + id }

    fun selectAll() {
        selection.value = items.value.orEmpty().map { it.update.chapterId }.toSet()
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    fun setRead(read: Boolean) =
        scope.launch {
            AppContainer.chapterRepository.setRead(selection.value.toList(), read)
            clearSelection()
        }

    fun setBookmark(bookmark: Boolean) =
        scope.launch {
            AppContainer.chapterRepository.setBookmark(selection.value.toList(), bookmark)
            clearSelection()
        }

    fun download(ids: Collection<Long> = selection.value) =
        scope.launch {
            ids.mapNotNull { AppContainer.chapterRepository.get(it) }.groupBy { it.mangaId }.forEach { (mangaId, chapters) ->
                val manga = AppContainer.mangaRepository.get(mangaId) ?: return@forEach
                AppContainer.downloadManager.enqueue(manga, chapters)
            }
            clearSelection()
        }

    fun delete() =
        scope.launch {
            selection.value.mapNotNull { AppContainer.chapterRepository.get(it) }.groupBy { it.mangaId }.forEach { (mangaId, chapters) ->
                val manga = AppContainer.mangaRepository.get(mangaId) ?: return@forEach
                AppContainer.downloadManager.deleteChapters(manga, chapters)
            }
            clearSelection()
        }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun UpdatesScreen() {
    val model = rememberScreenModel { UpdatesModel() }
    val items by model.items.collectAsState()
    val selection by model.selection.collectAsState()
    val progress by AppContainer.libraryUpdater.progress.collectAsState()
    val relative by AppContainer.prefs.relativeTime.flow.collectAsState()
    val navigator = LocalNavigator.current

    Scaffold(
        topBar = {
            Column {
                if (selection.isEmpty()) {
                    TopAppBar(
                        title = { Text("Mises à jour") },
                        actions = {
                            TooltipIconButton(Icons.Default.Refresh, "Mettre à jour la bibliothèque", enabled = !progress.running) {
                                AppContainer.libraryUpdater.start(null)
                                AppMessages.show("Mise à jour de la bibliothèque lancée")
                            }
                        },
                    )
                } else {
                    TopAppBar(
                        navigationIcon = { TooltipIconButton(Icons.Default.Close, "Annuler la sélection") { model.clearSelection() } },
                        title = { Text("${selection.size} sélectionné(s)") },
                        actions = {
                            TooltipIconButton(Icons.Default.SelectAll, "Tout sélectionner") { model.selectAll() }
                            TooltipIconButton(Icons.Default.DoneAll, "Marquer comme lu") { model.setRead(true) }
                            TooltipIconButton(Icons.Default.RemoveDone, "Marquer comme non lu") { model.setRead(false) }
                            TooltipIconButton(Icons.Default.Bookmark, "Ajouter un marque-page") { model.setBookmark(true) }
                            TooltipIconButton(Icons.Default.BookmarkRemove, "Retirer le marque-page") { model.setBookmark(false) }
                            TooltipIconButton(Icons.Default.Download, "Télécharger") { model.download() }
                            TooltipIconButton(Icons.Default.Delete, "Supprimer les téléchargements") { model.delete() }
                        },
                    )
                }
                if (progress.running) {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            "Mise à jour ${progress.current}/${progress.total}" +
                                progress.currentTitles.firstOrNull()?.let { " – $it" }.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                        )
                        LinearProgressIndicator(
                            progress = { if (progress.total == 0) 0f else progress.current / progress.total.toFloat() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
    ) { padding ->
        val list = items
        when {
            list == null -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { SmallProgress() }
            list.isEmpty() -> EmptyScreen("Aucune mise à jour récente", Modifier.padding(padding).fillMaxSize())
            else -> {
                val grouped = list.groupBy { startOfDay(it.update.date_fetch) }
                LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                    grouped.forEach { (day, entries) ->
                        item(key = "h$day") { SectionHeader(relativeDate(day, relative)) }
                        items(entries, key = { it.update.chapterId }) { item ->
                            val u = item.update
                            val selected = u.chapterId in selection
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                                    .onPointerEvent(PointerEventType.Press) {
                                        if (it.button == PointerButton.Secondary) model.toggle(u.chapterId)
                                    }.combinedClickable(
                                        onClick = {
                                            if (selection.isNotEmpty()) {
                                                model.toggle(u.chapterId)
                                            } else {
                                                navigator.push(Route.Reader(u.mangaId, u.chapterId))
                                            }
                                        },
                                        onLongClick = { model.toggle(u.chapterId) },
                                    ).padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MangaCoverImage(
                                    MangaCover(u.source, u.thumbnail_url, u.cover_last_modified),
                                    Modifier
                                        .size(40.dp, 56.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .combinedClickable(onClick = { navigator.push(Route.MangaDetails(u.mangaId)) }),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f).alpha(if (u.read) 0.5f else 1f)) {
                                    Text(u.mangaTitle, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (u.bookmark) {
                                            Icon(Icons.Default.Bookmark, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(
                                            u.chapterName + if (!u.read && u.last_page_read > 0) " · page ${u.last_page_read + 1}" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                DownloadIndicator(item) { model.download(listOf(u.chapterId)) }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
fun DownloadIndicator(
    item: UpdateItem,
    onDownload: () -> Unit,
) {
    val d = item.download
    when {
        item.downloaded -> Icon(Icons.Default.DownloadDone, "Téléchargé", Modifier.padding(8.dp), tint = MaterialTheme.colorScheme.primary)
        d != null && d.status == DownloadItem.Status.Downloading ->
            androidx.compose.material3.CircularProgressIndicator(progress = { d.progress }, modifier = Modifier.padding(8.dp).size(22.dp), strokeWidth = 2.dp)
        d != null && d.status == DownloadItem.Status.Queued -> Box(Modifier.padding(8.dp)) { SmallProgress() }
        d != null && d.status == DownloadItem.Status.Error ->
            TooltipIconButton(Icons.Default.Download, "Erreur : ${d.error} – réessayer", tint = MaterialTheme.colorScheme.error, onClick = onDownload)
        else -> TooltipIconButton(Icons.Default.Download, "Télécharger", onClick = onDownload)
    }
}

internal fun startOfDay(time: Long): Long =
    Calendar
        .getInstance()
        .apply {
            timeInMillis = time
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

