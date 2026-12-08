package komikku.desktop.ui.screens.library

import eu.kanade.tachiyomi.source.model.SManga
import komikku.desktop.AppContainer
import komikku.desktop.data.Category
import komikku.desktop.data.LibraryManga
import komikku.desktop.prefs.LibrarySort
import komikku.desktop.prefs.TriState
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.nav.Navigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.nav.ScreenModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibraryTab(
    val category: Category,
    val items: List<LibraryManga>,
)

data class LibraryState(
    val loading: Boolean = true,
    val categories: List<Category> = emptyList(),
    val tabs: List<LibraryTab> = emptyList(),
    val currentTabIndex: Int = 0,
    val query: String = "",
    val selection: Set<Long> = emptySet(),
    val downloadCounts: Map<Long, Int> = emptyMap(),
    val totalCount: Int = 0,
) {
    val currentItems: List<LibraryManga> get() = tabs.getOrNull(currentTabIndex)?.items.orEmpty()
}

class LibraryModel : ScreenModel() {
    private val prefs = AppContainer.prefs
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    private val query = MutableStateFlow("")
    private var rawLibrary: List<LibraryManga> = emptyList()

    init {
        val filters =
            combine(
                prefs.libraryFilterDownloaded.flow,
                prefs.libraryFilterUnread.flow,
                prefs.libraryFilterStarted.flow,
                prefs.libraryFilterBookmarked.flow,
                prefs.libraryFilterCompleted.flow,
            ) { a, b, c, d, e -> listOf(a, b, c, d, e) }
        val sort = combine(prefs.librarySort.flow, prefs.librarySortAscending.flow) { s, a -> s to a }

        combine(
            AppContainer.mangaRepository.libraryFlow(),
            AppContainer.categoryRepository.categoriesFlow(),
            query.debounce(150),
            filters,
            sort,
        ) { library, categories, q, f, s ->
            rawLibrary = library
            buildTabs(library, categories, q, f, s)
        }.onEach { (categories, tabs) ->
            _state.update { st ->
                val lastCategory = prefs.lastUsedCategory.get()
                val index =
                    if (st.loading) {
                        tabs.indexOfFirst { it.category.id == lastCategory }.coerceAtLeast(0)
                    } else {
                        st.currentTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
                    }
                st.copy(
                    loading = false,
                    categories = categories,
                    tabs = tabs,
                    currentTabIndex = index,
                    totalCount = rawLibrary.distinctBy { it.manga.id }.size,
                )
            }
            refreshDownloadCounts()
        }.launchIn(scope)

        AppContainer.downloadManager.changes
            .onStart { emit(-1) }
            .debounce(500)
            .onEach { refreshDownloadCounts() }
            .launchIn(scope)
    }

    private fun refreshDownloadCounts() {
        val items = rawLibrary.distinctBy { it.manga.id }
        scope.launch {
            val counts =
                withContext(Dispatchers.IO) {
                    items.associate { it.manga.id to AppContainer.downloadManager.downloadedCount(it.manga) }
                }
            _state.update { it.copy(downloadCounts = counts) }
            if (prefs.libraryFilterDownloaded.get() != TriState.Off) {
                // re-apply the downloaded filter with fresh counts
                val filters =
                    listOf(
                        prefs.libraryFilterDownloaded.get(),
                        prefs.libraryFilterUnread.get(),
                        prefs.libraryFilterStarted.get(),
                        prefs.libraryFilterBookmarked.get(),
                        prefs.libraryFilterCompleted.get(),
                    )
                val tabs =
                    buildTabs(
                        rawLibrary,
                        _state.value.categories,
                        query.value,
                        filters,
                        prefs.librarySort.get() to prefs.librarySortAscending.get(),
                    ).second
                _state.update { it.copy(tabs = tabs) }
            }
        }
    }

    private fun buildTabs(
        library: List<LibraryManga>,
        categories: List<Category>,
        q: String,
        filters: List<TriState>,
        sortPair: Pair<LibrarySort, Boolean>,
    ): Pair<List<Category>, List<LibraryTab>> {
        val (fDownloaded, fUnread, fStarted, fBookmarked, fCompleted) = filters
        val counts = _state.value.downloadCounts
        fun TriState.test(value: Boolean) =
            when (this) {
                TriState.Off -> true
                TriState.Include -> value
                TriState.Exclude -> !value
            }
        val filtered =
            library.filter { item ->
                val m = item.manga
                (q.isBlank() || m.title.contains(q, true) || m.author?.contains(q, true) == true || m.genre.any { it.equals(q, true) }) &&
                    fDownloaded.test((counts[m.id] ?: 0) > 0) &&
                    fUnread.test(item.unreadCount > 0) &&
                    fStarted.test(item.hasStarted) &&
                    fBookmarked.test(item.bookmarkCount > 0) &&
                    fCompleted.test(m.status == SManga.COMPLETED)
            }
        val (sort, asc) = sortPair
        val comparator: Comparator<LibraryManga> =
            when (sort) {
                LibrarySort.Alphabetical -> compareBy { it.manga.title.lowercase() }
                LibrarySort.LastRead -> compareBy { it.lastRead }
                LibrarySort.LastUpdate -> compareBy { it.manga.lastUpdate }
                LibrarySort.UnreadCount -> compareBy { it.unreadCount }
                LibrarySort.TotalChapters -> compareBy { it.totalChapters }
                LibrarySort.LatestChapter -> compareBy { it.latestUpload }
                LibrarySort.ChapterFetchDate -> compareBy { it.chapterFetchedAt }
                LibrarySort.DateAdded -> compareBy { it.manga.dateAdded }
            }
        val sorted = filtered.sortedWith(if (asc) comparator else comparator.reversed())
        val byCategory = sorted.groupBy { it.category }
        val tabs =
            categories
                .filter { !it.hidden }
                .mapNotNull { cat ->
                    val items = byCategory[cat.id].orEmpty()
                    if (cat.isSystem && items.isEmpty() && categories.size > 1) null else LibraryTab(cat, items)
                }
        return categories to tabs
    }

    fun setQuery(q: String) {
        _state.update { it.copy(query = q) }
        query.value = q
    }

    fun selectTab(index: Int) {
        _state.update { it.copy(currentTabIndex = index) }
        _state.value.tabs.getOrNull(index)?.let { prefs.lastUsedCategory.set(it.category.id) }
    }

    fun toggleSelection(id: Long) = _state.update { it.copy(selection = if (id in it.selection) it.selection - id else it.selection + id) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    fun selectAllInCurrent() = _state.update { st -> st.copy(selection = st.selection + st.currentItems.map { it.manga.id }) }

    private fun selectedMangas() = rawLibrary.filter { it.manga.id in _state.value.selection }.distinctBy { it.manga.id }

    fun commonCategoriesOfSelection(): Set<Long> {
        val sel = _state.value.selection
        val perManga = rawLibrary.filter { it.manga.id in sel }.groupBy({ it.manga.id }, { it.category })
        return perManga.values.map { it.toSet() }.reduceOrNull { a, b -> a intersect b }.orEmpty()
    }

    fun setCategoriesForSelection(ids: Set<Long>) {
        val mangas = selectedMangas()
        scope.launch {
            mangas.forEach { AppContainer.categoryRepository.setMangaCategories(it.manga.id, ids.toList()) }
            clearSelection()
        }
    }

    fun markSelection(read: Boolean) {
        val mangas = selectedMangas()
        scope.launch {
            mangas.forEach { item ->
                val ids = AppContainer.chapterRepository.getByMangaId(item.manga.id).map { it.id }
                AppContainer.chapterRepository.setRead(ids, read)
            }
            clearSelection()
        }
    }

    fun downloadUnreadSelection() {
        val mangas = selectedMangas()
        scope.launch {
            mangas.forEach { item ->
                val unread = AppContainer.chapterRepository.getByMangaId(item.manga.id).filter { !it.read }
                AppContainer.downloadManager.enqueue(item.manga, unread)
            }
            AppMessages.show("Téléchargements ajoutés à la file")
            clearSelection()
        }
    }

    fun removeSelection() {
        val mangas = selectedMangas()
        scope.launch {
            mangas.forEach { AppContainer.mangaRepository.setFavorite(it.manga.id, false) }
            clearSelection()
            AppMessages.show("${mangas.size} série(s) retirée(s) de la bibliothèque")
        }
    }

    /** Opens the reader on the first unread chapter (or the one in progress). */
    fun continueReading(
        item: LibraryManga,
        navigator: Navigator,
    ) {
        scope.launch {
            val chapters = AppContainer.chapterRepository.getByMangaId(item.manga.id).sortedByDescending { it.sourceOrder }
            val next = chapters.firstOrNull { !it.read } ?: chapters.lastOrNull()
            if (next == null) {
                navigator.push(Route.MangaDetails(item.manga.id))
            } else {
                navigator.push(Route.Reader(item.manga.id, next.id))
            }
        }
    }
}
