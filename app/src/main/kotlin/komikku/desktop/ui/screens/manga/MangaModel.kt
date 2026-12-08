package komikku.desktop.ui.screens.manga

import eu.kanade.tachiyomi.source.online.HttpSource
import komikku.desktop.AppContainer
import komikku.desktop.core.extension.SourceNotInstalledException
import komikku.desktop.data.Category
import komikku.desktop.data.Chapter
import komikku.desktop.data.Manga
import komikku.desktop.download.DownloadItem
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.nav.ScreenModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChapterItem(
    val chapter: Chapter,
    val downloaded: Boolean,
    val download: DownloadItem?,
)

data class MangaState(
    val manga: Manga? = null,
    val sourceName: String = "",
    val sourceInstalled: Boolean = true,
    val chapters: List<ChapterItem> = emptyList(),
    val allChapters: List<Chapter> = emptyList(),
    val refreshing: Boolean = false,
    val error: String? = null,
    val selection: Set<Long> = emptySet(),
    val categories: List<Category> = emptyList(),
    val mangaCategoryIds: List<Long> = emptyList(),
    val scanlators: List<String> = emptyList(),
    val nextChapter: Chapter? = null,
)

class MangaModel(
    private val mangaId: Long,
) : ScreenModel() {
    private val _state = MutableStateFlow(MangaState())
    val state: StateFlow<MangaState> = _state.asStateFlow()

    private val downloadedNames = MutableStateFlow<Set<String>>(emptySet())

    init {
        combine(
            AppContainer.mangaRepository.mangaFlow(mangaId),
            AppContainer.chapterRepository.chaptersFlow(mangaId),
            downloadedNames,
            AppContainer.downloadManager.queue,
            AppContainer.categoryRepository.categoriesFlow(),
        ) { manga, chapters, names, queue, categories ->
            if (manga == null) return@combine null
            val queueById = queue.filter { it.manga.id == mangaId }.associateBy { it.chapter.id }
            val items =
                applyFilterAndSort(manga, chapters, names).map { ch ->
                    ChapterItem(ch, AppContainer.downloadProvider.isDownloaded(ch, names), queueById[ch.id])
                }
            val source = AppContainer.sourceManager.getOrStub(manga.source)
            val byOrder = chapters.sortedByDescending { it.sourceOrder }
            MangaState(
                manga = manga,
                sourceName = source.toString(),
                sourceInstalled = AppContainer.sourceManager.isInstalled(manga.source),
                chapters = items,
                allChapters = chapters,
                categories = categories.filterNot { it.isSystem },
                scanlators = chapters.mapNotNull { it.scanlator }.distinct(),
                nextChapter = byOrder.firstOrNull { !it.read } ?: byOrder.lastOrNull(),
            )
        }.onEach { new ->
            if (new == null) return@onEach
            _state.update {
                new.copy(
                    refreshing = it.refreshing,
                    error = it.error,
                    selection = it.selection.intersect(new.allChapters.map { c -> c.id }.toSet()),
                    mangaCategoryIds = it.mangaCategoryIds,
                )
            }
        }.launchIn(scope)

        AppContainer.downloadManager.changes
            .filter { it == mangaId }
            .onEach { refreshDownloaded() }
            .launchIn(scope)

        scope.launch {
            val manga = AppContainer.mangaRepository.mangaFlow(mangaId).first() ?: return@launch
            refreshDownloaded()
            _state.update { it.copy(mangaCategoryIds = AppContainer.categoryRepository.getCategoryIds(mangaId)) }
            val chapters = AppContainer.chapterRepository.getByMangaId(mangaId)
            if (!manga.initialized || chapters.isEmpty()) refresh(fetchDetails = !manga.initialized || !manga.favorite)
        }
    }

    private suspend fun refreshDownloaded() {
        val manga = AppContainer.mangaRepository.get(mangaId) ?: return
        downloadedNames.value =
            withContext(Dispatchers.IO) {
                AppContainer.downloadProvider.downloadedNames(AppContainer.sourceManager.getOrStub(manga.source), manga)
            }
    }

    private fun applyFilterAndSort(
        manga: Manga,
        chapters: List<Chapter>,
        names: Set<String>,
    ): List<Chapter> {
        val filtered =
            chapters.filter { ch ->
                val unreadOk =
                    when (manga.unreadFilter) {
                        Manga.CHAPTER_SHOW_UNREAD -> !ch.read
                        Manga.CHAPTER_SHOW_READ -> ch.read
                        else -> true
                    }
                val bookmarkOk =
                    when (manga.bookmarkedFilter) {
                        Manga.CHAPTER_SHOW_BOOKMARKED -> ch.bookmark
                        Manga.CHAPTER_SHOW_NOT_BOOKMARKED -> !ch.bookmark
                        else -> true
                    }
                val downloadedOk =
                    when (manga.downloadedFilter) {
                        Manga.CHAPTER_SHOW_DOWNLOADED -> AppContainer.downloadProvider.isDownloaded(ch, names)
                        Manga.CHAPTER_SHOW_NOT_DOWNLOADED -> !AppContainer.downloadProvider.isDownloaded(ch, names)
                        else -> true
                    }
                unreadOk && bookmarkOk && downloadedOk
            }
        val comparator: Comparator<Chapter> =
            when (manga.sorting) {
                Manga.CHAPTER_SORTING_NUMBER -> compareBy { it.chapterNumber }
                Manga.CHAPTER_SORTING_UPLOAD_DATE -> compareBy { it.dateUpload }
                Manga.CHAPTER_SORTING_ALPHABET -> compareBy { it.name.lowercase() }
                else -> compareByDescending { it.sourceOrder }
            }
        return filtered.sortedWith(if (manga.sortDescending) comparator.reversed() else comparator)
    }

    fun refresh(
        fetchDetails: Boolean = true,
        fetchChapters: Boolean = true,
    ) {
        val manga = _state.value.manga ?: return
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true, error = null) }
        scope.launch {
            try {
                val fresh = AppContainer.mangaRepository.get(mangaId) ?: manga
                AppContainer.refreshManga(fresh, fetchDetails, fetchChapters)
            } catch (e: SourceNotInstalledException) {
                _state.update { it.copy(error = "L'extension de la source « ${e.sourceName} » n'est pas installée") }
            } catch (e: Throwable) {
                _state.update { it.copy(error = e.message ?: e.javaClass.simpleName) }
            } finally {
                _state.update { it.copy(refreshing = false) }
            }
        }
    }

    fun toggleFavorite(categoryIds: List<Long>? = null) {
        val manga = _state.value.manga ?: return
        scope.launch {
            if (manga.favorite) {
                AppContainer.mangaRepository.setFavorite(mangaId, false)
                AppMessages.show("Retiré de la bibliothèque")
            } else {
                AppContainer.mangaRepository.setFavorite(mangaId, true)
                val cats =
                    categoryIds
                        ?: AppContainer.prefs.defaultCategory
                            .get()
                            .takeIf { it > 0 && _state.value.categories.any { c -> c.id == it } }
                            ?.let { listOf(it) }
                        ?: emptyList()
                AppContainer.categoryRepository.setMangaCategories(mangaId, cats)
                _state.update { it.copy(mangaCategoryIds = cats) }
                AppMessages.show("Ajouté à la bibliothèque")
            }
        }
    }

    fun setCategories(ids: Set<Long>) {
        scope.launch {
            AppContainer.categoryRepository.setMangaCategories(mangaId, ids.toList())
            _state.update { it.copy(mangaCategoryIds = ids.toList()) }
        }
    }

    fun setChapterFlags(
        mask: Long,
        value: Long,
    ) {
        val manga = _state.value.manga ?: return
        scope.launch { AppContainer.mangaRepository.setChapterFlags(mangaId, (manga.chapterFlags and mask.inv()) or value) }
    }

    fun setNotes(notes: String) {
        scope.launch { AppContainer.mangaRepository.setNotes(mangaId, notes) }
    }

    // ---- selection & chapter actions

    fun toggleSelection(id: Long) = _state.update { it.copy(selection = if (id in it.selection) it.selection - id else it.selection + id) }

    fun selectRange(id: Long) {
        val ids = _state.value.chapters.map { it.chapter.id }
        val last = _state.value.selection.lastOrNull() ?: return toggleSelection(id)
        val a = ids.indexOf(last)
        val b = ids.indexOf(id)
        if (a < 0 || b < 0) return
        _state.update { it.copy(selection = it.selection + ids.subList(minOf(a, b), maxOf(a, b) + 1)) }
    }

    fun selectAll() = _state.update { st -> st.copy(selection = st.chapters.map { it.chapter.id }.toSet()) }

    fun invertSelection() = _state.update { st -> st.copy(selection = st.chapters.map { it.chapter.id }.toSet() - st.selection) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    private fun selected(ids: Collection<Long>? = null): List<Chapter> {
        val sel = ids?.toSet() ?: _state.value.selection
        return _state.value.allChapters.filter { it.id in sel }
    }

    fun markRead(
        read: Boolean,
        ids: Collection<Long>? = null,
    ) {
        val chapters = selected(ids)
        scope.launch {
            AppContainer.chapterRepository.setRead(chapters.map { it.id }, read)
            if (read) {
                chapters.filter { it.isRecognizedNumber }.maxOfOrNull { it.chapterNumber }?.let {
                    AppContainer.trackerManager.onChaptersRead(mangaId, it)
                }
            }
            if (read && AppContainer.prefs.removeAfterRead.get()) {
                _state.value.manga?.let { m ->
                    val toDelete = if (AppContainer.prefs.removeBookmarkedChapters.get()) chapters else chapters.filterNot { it.bookmark }
                    AppContainer.downloadManager.deleteChapters(m, toDelete)
                }
            }
            clearSelection()
        }
    }

    fun markPreviousRead(chapter: Chapter) {
        val previous = _state.value.allChapters.filter { it.sourceOrder > chapter.sourceOrder && !it.read }
        markRead(true, previous.map { it.id })
    }

    fun bookmark(
        value: Boolean,
        ids: Collection<Long>? = null,
    ) {
        val chapters = selected(ids)
        scope.launch {
            AppContainer.chapterRepository.setBookmark(chapters.map { it.id }, value)
            clearSelection()
        }
    }

    fun download(ids: Collection<Long>? = null) {
        val manga = _state.value.manga ?: return
        AppContainer.downloadManager.enqueue(manga, selected(ids))
        clearSelection()
    }

    fun downloadNext(count: Int) {
        val manga = _state.value.manga ?: return
        val chapters = _state.value.allChapters.filter { !it.read }.sortedByDescending { it.sourceOrder }.take(count)
        AppContainer.downloadManager.enqueue(manga, chapters)
    }

    fun downloadUnread() {
        val manga = _state.value.manga ?: return
        AppContainer.downloadManager.enqueue(manga, _state.value.allChapters.filter { !it.read })
    }

    fun downloadAll() {
        val manga = _state.value.manga ?: return
        AppContainer.downloadManager.enqueue(manga, _state.value.allChapters)
    }

    fun deleteDownloads(ids: Collection<Long>? = null) {
        val manga = _state.value.manga ?: return
        AppContainer.downloadManager.deleteChapters(manga, selected(ids))
        clearSelection()
    }

    fun cancelDownload(chapterId: Long) = AppContainer.downloadManager.remove(listOf(chapterId))

    fun webUrl(): String? {
        val manga = _state.value.manga ?: return null
        val source = AppContainer.sourceManager.get(manga.source) as? HttpSource ?: return null
        return runCatching { source.getMangaUrl(manga.toSManga()) }.getOrNull()
    }

    fun chapterUrl(chapter: Chapter): String? {
        val manga = _state.value.manga ?: return null
        val source = AppContainer.sourceManager.get(manga.source) as? HttpSource ?: return null
        return runCatching { source.getChapterUrl(chapter.toSChapter()) }.getOrNull()
    }
}
