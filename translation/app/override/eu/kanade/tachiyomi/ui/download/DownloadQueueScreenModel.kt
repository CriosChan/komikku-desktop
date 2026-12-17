package eu.kanade.tachiyomi.ui.download

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.Navigator
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Downloads of one source in the queue. */
data class DownloadQueueGroup(val id: Long, val name: String, val downloads: List<Download>)

// Desktop version: the queue is a plain list of groups rendered with Compose (Komikku drives a FlexibleAdapter).
class DownloadQueueScreenModel(
    private val downloadManager: DownloadManager = Injekt.get(),
    // KMK -->
    private val navigator: Navigator? = null,
    // KMK <--
) : ScreenModel {

    private val _state = MutableStateFlow(emptyList<DownloadQueueGroup>())
    val state = _state.asStateFlow()

    init {
        screenModelScope.launch {
            downloadManager.queueState
                .map { downloads ->
                    downloads
                        .groupBy { it.source }
                        .map { (source, list) -> DownloadQueueGroup(source.id, source.name, list) }
                }
                .collect { newList -> _state.update { newList } }
        }
    }

    val isDownloaderRunning = downloadManager.isDownloaderRunning
        .stateIn(screenModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun startDownloads() {
        downloadManager.startDownloads()
    }

    fun pauseDownloads() {
        downloadManager.pauseDownloads()
    }

    fun clearQueue() {
        downloadManager.clearQueue()
    }

    fun reorder(downloads: List<Download>) {
        downloadManager.reorderQueue(downloads)
    }

    fun cancel(downloads: List<Download>) {
        downloadManager.cancelQueuedDownloads(downloads)
    }

    // KMK -->
    fun showManga(mangaId: Long) {
        navigator?.push(MangaScreen(mangaId))
    }
    // KMK <--

    fun <R : Comparable<R>> reorderQueue(selector: (Download) -> R, reverse: Boolean = false) {
        reorder(
            state.value.flatMap { group ->
                group.downloads.sortedBy(selector).let { if (reverse) it.reversed() else it }
            },
        )
    }

    private fun all() = state.value.flatMap { it.downloads }

    fun moveToTop(download: Download) {
        reorder(
            state.value.flatMap { group ->
                if (download in group.downloads) listOf(download) + (group.downloads - download) else group.downloads
            },
        )
    }

    fun moveToBottom(download: Download) {
        reorder(
            state.value.flatMap { group ->
                if (download in group.downloads) (group.downloads - download) + download else group.downloads
            },
        )
    }

    fun moveSeries(download: Download, toTop: Boolean) {
        val (series, others) = all().partition { it.manga.id == download.manga.id }
        reorder(if (toTop) series + others else others + series)
    }

    fun cancelSeries(download: Download) {
        cancel(all().filter { it.manga.id == download.manga.id })
    }
}
