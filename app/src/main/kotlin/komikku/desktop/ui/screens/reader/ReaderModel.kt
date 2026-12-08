package komikku.desktop.ui.screens.reader

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import komikku.desktop.AppContainer
import komikku.desktop.data.Chapter
import komikku.desktop.data.Manga
import komikku.desktop.download.PageLoaders
import komikku.desktop.download.ReaderPage
import komikku.desktop.prefs.ReadingMode
import komikku.desktop.ui.nav.ScreenModel
import kotlinx.coroutines.CancellationException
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
import java.util.concurrent.ConcurrentHashMap

sealed interface PageState {
    data object Loading : PageState

    data class Ready(
        val image: ImageBitmap,
    ) : PageState {
        val isWide get() = image.width > image.height
    }

    data class Error(
        val message: String,
    ) : PageState
}

data class ReaderState(
    val manga: Manga? = null,
    val chapter: Chapter? = null,
    val pages: List<ReaderPage> = emptyList(),
    val currentPage: Int = 0,
    val loading: Boolean = true,
    val error: String? = null,
    val previousChapter: Chapter? = null,
    val nextChapter: Chapter? = null,
    /** -1 = transition before the first page, pages.size = transition after the last page. */
    val transition: Int? = null,
    val mode: ReadingMode = ReadingMode.RightToLeft,
)

class ReaderModel(
    private val mangaId: Long,
    initialChapterId: Long,
) : ScreenModel() {
    private val prefs = AppContainer.prefs
    private val _state = MutableStateFlow(ReaderState())
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    /** Decoded pages, keyed by page key. Only pages around the current one are kept. */
    private val images = ConcurrentHashMap<String, MutableStateFlow<PageState>>()
    private val loadJobs = ConcurrentHashMap<String, Job>()
    private val decodeLimit = Semaphore(3)
    private var chapters: List<Chapter> = emptyList()
    private var chapterStart = System.currentTimeMillis()
    private var readSomething = false

    init {
        scope.launch {
            val manga = AppContainer.mangaRepository.get(mangaId)
            if (manga == null) {
                _state.update { it.copy(loading = false, error = "Manga introuvable") }
                return@launch
            }
            val mode =
                if (manga.viewer in 1..ReadingMode.entries.size) ReadingMode.entries[manga.viewer - 1] else prefs.readingMode.get()
            _state.update { it.copy(manga = manga, mode = mode) }
            openChapter(initialChapterId, fromEnd = false)
        }
    }

    private suspend fun readingOrder(): List<Chapter> {
        val all = AppContainer.chapterRepository.getByMangaId(mangaId)
        // Source order 0 = most recent chapter: reading order is the reverse.
        return all.sortedByDescending { it.sourceOrder }
    }

    fun openChapter(
        chapterId: Long,
        fromEnd: Boolean,
    ) {
        scope.launch {
            saveTime()
            _state.update { it.copy(loading = true, error = null, transition = null) }
            chapters = readingOrder()
            val idx = chapters.indexOfFirst { it.id == chapterId }
            val chapter = chapters.getOrNull(idx)
            val manga = _state.value.manga
            if (chapter == null || manga == null) {
                _state.update { it.copy(loading = false, error = "Chapitre introuvable") }
                return@launch
            }
            clearImages()
            try {
                val source = AppContainer.sourceManager.getOrStub(manga.source)
                val pages = PageLoaders.load(source, manga, chapter, AppContainer.downloadProvider, AppContainer.chapterCache)
                if (pages.isEmpty()) error("Aucune page trouvée")
                val start =
                    when {
                        fromEnd -> pages.lastIndex
                        !chapter.read && chapter.lastPageRead in 1 until pages.size -> chapter.lastPageRead.toInt()
                        else -> 0
                    }
                _state.update {
                    it.copy(
                        chapter = chapter,
                        pages = pages,
                        currentPage = start,
                        loading = false,
                        previousChapter = neighbour(idx, -1),
                        nextChapter = neighbour(idx, +1),
                    )
                }
                chapterStart = System.currentTimeMillis()
                onPageChanged(start)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        chapter = chapter,
                        loading = false,
                        error = e.message ?: e.javaClass.simpleName,
                        previousChapter = neighbour(idx, -1),
                        nextChapter = neighbour(idx, +1),
                    )
                }
            }
        }
    }

    /** Next/previous chapter, optionally skipping read, duplicate or filtered entries like Komikku does. */
    private fun neighbour(
        idx: Int,
        dir: Int,
    ): Chapter? {
        val current = chapters.getOrNull(idx) ?: return null
        var i = idx + dir
        while (i in chapters.indices) {
            val c = chapters[i]
            val skipRead = prefs.readerSkipRead.get() && c.read
            val skipDupe = prefs.readerSkipDuplicate.get() && c.isRecognizedNumber && c.chapterNumber == current.chapterNumber
            if (!skipRead && !skipDupe) return c
            i += dir
        }
        return null
    }

    fun setMode(mode: ReadingMode) {
        _state.update { it.copy(mode = mode) }
        scope.launch { AppContainer.mangaRepository.setViewer(mangaId, mode.ordinal + 1) }
    }

    fun resetModeToDefault() {
        _state.update { it.copy(mode = prefs.readingMode.get()) }
        scope.launch { AppContainer.mangaRepository.setViewer(mangaId, 0) }
    }

    fun goTo(page: Int) {
        val s = _state.value
        if (s.pages.isEmpty()) return
        when {
            page < 0 -> _state.update { it.copy(transition = -1) }
            page > s.pages.lastIndex -> _state.update { it.copy(transition = s.pages.size) }
            else -> {
                _state.update { it.copy(currentPage = page, transition = null) }
                onPageChanged(page)
            }
        }
    }

    /** Moves by [delta] pages; at the chapter edges shows the transition, then switches chapter. */
    fun move(delta: Int) {
        val s = _state.value
        if (s.loading) return
        val t = s.transition
        when {
            t != null && t < 0 && delta < 0 -> s.previousChapter?.let { openChapter(it.id, fromEnd = true) }
            t != null && t < 0 && delta > 0 -> goTo(0)
            t != null && t >= s.pages.size && delta > 0 -> s.nextChapter?.let { openChapter(it.id, fromEnd = false) }
            t != null && t >= s.pages.size && delta < 0 -> goTo(s.pages.lastIndex)
            s.error != null && delta > 0 -> s.nextChapter?.let { openChapter(it.id, fromEnd = false) }
            s.error != null && delta < 0 -> s.previousChapter?.let { openChapter(it.id, fromEnd = true) }
            else -> {
                val target = s.currentPage + delta
                if (target in s.pages.indices) {
                    goTo(target)
                } else if (!prefs.readerAlwaysShowChapterTransition.get()) {
                    if (target > s.pages.lastIndex) {
                        s.nextChapter?.let { openChapter(it.id, false) } ?: goTo(target)
                    } else {
                        s.previousChapter?.let { openChapter(it.id, true) } ?: goTo(target)
                    }
                } else {
                    goTo(target)
                }
            }
        }
    }

    /** Called by the webtoon viewer when the first visible page changes. */
    fun onScrolledTo(page: Int) {
        if (page == _state.value.currentPage) return
        _state.update { it.copy(currentPage = page) }
        onPageChanged(page)
    }

    private fun onPageChanged(page: Int) {
        val s = _state.value
        val chapter = s.chapter ?: return
        preload(page)
        val isLast = page >= s.pages.lastIndex
        val incognito = prefs.incognito.get()
        scope.launch {
            if (!incognito) {
                val read = chapter.read || isLast
                AppContainer.chapterRepository.setProgress(chapter.id, page.toLong(), read)
                AppContainer.historyRepository.upsert(chapter.id, System.currentTimeMillis(), 0)
            }
            if (isLast && !chapter.read) {
                val updated = chapter.copy(read = !incognito, lastPageRead = page.toLong())
                _state.update { if (it.chapter?.id == chapter.id) it.copy(chapter = updated) else it }
                if (!incognito) onChapterRead(chapter)
            }
        }
    }

    private suspend fun onChapterRead(chapter: Chapter) {
        val manga = _state.value.manga ?: return
        readSomething = true
        if (chapter.isRecognizedNumber) AppContainer.trackerManager.onChaptersRead(mangaId, chapter.chapterNumber)
        if (prefs.removeAfterRead.get() && (!chapter.bookmark || prefs.removeBookmarkedChapters.get())) {
            withContext(Dispatchers.IO) { AppContainer.downloadManager.deleteChapters(manga, listOf(chapter)) }
        }
        val ahead = prefs.autoDownloadWhileReading.get()
        if (ahead > 0 && manga.favorite) {
            val idx = chapters.indexOfFirst { it.id == chapter.id }
            val next = chapters.drop(idx + 1).filter { !it.read }.take(ahead)
            if (next.isNotEmpty() && AppContainer.downloadProvider.findChapter(AppContainer.sourceManager.getOrStub(manga.source), manga, chapter) != null) {
                AppContainer.downloadManager.enqueue(manga, next)
            }
        }
    }

    private fun saveTime() {
        val chapter = _state.value.chapter ?: return
        if (prefs.incognito.get()) return
        val spent = System.currentTimeMillis() - chapterStart
        AppContainer.appScope.launch { AppContainer.historyRepository.upsert(chapter.id, System.currentTimeMillis(), spent) }
    }

    fun pageState(page: ReaderPage): StateFlow<PageState> {
        val flow = images.getOrPut(page.key) { MutableStateFlow(PageState.Loading) }
        if (flow.value !is PageState.Ready && loadJobs[page.key]?.isActive != true) load(page, flow)
        return flow
    }

    fun retry(page: ReaderPage) {
        val flow = images.getOrPut(page.key) { MutableStateFlow(PageState.Loading) }
        flow.value = PageState.Loading
        load(page, flow)
    }

    private fun load(
        page: ReaderPage,
        flow: MutableStateFlow<PageState>,
    ) {
        loadJobs[page.key] =
            scope.launch {
                flow.value = PageState.Loading
                flow.value =
                    try {
                        val bytes = page.load()
                        val bitmap =
                            decodeLimit.withPermit {
                                withContext(Dispatchers.Default) { org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap() }
                            }
                        PageState.Ready(bitmap)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        PageState.Error(e.message ?: e.javaClass.simpleName)
                    }
            }
    }

    private fun preload(page: Int) {
        val pages = _state.value.pages
        val ahead = prefs.readerPreloadPages.get().coerceIn(1, 20)
        val keep = (page - 2..page + ahead).mapNotNull { pages.getOrNull(it) }
        keep.forEach { pageState(it) }
        // Release bitmaps far from the current page to bound memory usage.
        val keepKeys = (page - 6..page + ahead + 6).mapNotNull { pages.getOrNull(it)?.key }.toSet()
        images.keys.filter { it !in keepKeys }.forEach { key ->
            loadJobs.remove(key)?.cancel()
            images.remove(key)
        }
    }

    private fun clearImages() {
        loadJobs.values.forEach { it.cancel() }
        loadJobs.clear()
        images.clear()
    }

    fun toggleBookmark() {
        val chapter = _state.value.chapter ?: return
        scope.launch {
            AppContainer.chapterRepository.setBookmark(listOf(chapter.id), !chapter.bookmark)
            _state.update { it.copy(chapter = chapter.copy(bookmark = !chapter.bookmark)) }
        }
    }

    override fun onDispose() {
        // Sync when leaving the reader rather than after every chapter.
        if (readSomething && prefs.syncAfterReading.get()) AppContainer.syncManager.syncInBackground()
        saveTime()
        clearImages()
        super.onDispose()
    }
}
