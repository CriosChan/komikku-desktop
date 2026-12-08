package komikku.desktop.library

import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import io.github.oshai.kotlinlogging.KotlinLogging
import komikku.desktop.core.extension.SourceManager
import komikku.desktop.core.extension.StubSource
import komikku.desktop.data.CategoryRepository
import komikku.desktop.data.Chapter
import komikku.desktop.data.ChapterRepository
import komikku.desktop.data.LibraryManga
import komikku.desktop.data.Manga
import komikku.desktop.data.MangaRepository
import komikku.desktop.download.DownloadManager
import komikku.desktop.prefs.AppPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/** Fetches details and chapters of one manga from its source and stores them. */
class RefreshManga(
    private val sourceManager: SourceManager,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
) {
    /** @return newly added chapters */
    suspend operator fun invoke(
        manga: Manga,
        fetchDetails: Boolean = true,
        fetchChapters: Boolean = true,
    ): List<Chapter> =
        withContext(Dispatchers.IO) {
            val source = sourceManager.getOrStub(manga.source)
            val existing = if (fetchChapters) chapterRepository.getByMangaId(manga.id).map { it.toSChapter() } else emptyList()
            val update = source.getMangaUpdate(manga.toSManga(), existing, fetchDetails, fetchChapters)
            if (fetchDetails) mangaRepository.updateFromSource(manga, update.manga)
            if (fetchChapters) {
                if (update.chapters.isEmpty()) throw NoChaptersException()
                val fresh = mangaRepository.get(manga.id) ?: manga
                val inserted = chapterRepository.syncWithSource(fresh, update.chapters)
                mangaRepository.setLastUpdate(manga.id, System.currentTimeMillis())
                inserted
            } else {
                emptyList()
            }
        }

    suspend fun searchManga(
        source: Source,
        sManga: SManga,
    ): Manga = mangaRepository.networkToLocal(source.id, sManga)
}

class NoChaptersException : Exception("Aucun chapitre trouvé")

data class LibraryUpdateProgress(
    val running: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val currentTitles: List<String> = emptyList(),
    val newChapters: Int = 0,
    val errors: List<Pair<String, String>> = emptyList(),
    val finishedAt: Long = 0,
)

class LibraryUpdater(
    private val sourceManager: SourceManager,
    private val mangaRepository: MangaRepository,
    private val categoryRepository: CategoryRepository,
    private val refreshManga: RefreshManga,
    private val downloadManager: DownloadManager,
    private val prefs: AppPreferences,
) {
    private val logger = KotlinLogging.logger {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _progress = MutableStateFlow(LibraryUpdateProgress())
    val progress: StateFlow<LibraryUpdateProgress> = _progress.asStateFlow()

    fun startScheduler() {
        scope.launch {
            while (true) {
                val hours = prefs.libraryUpdateIntervalHours.get()
                if (hours > 0) {
                    val last = prefs.libraryUpdateLastTimestamp.get()
                    if (System.currentTimeMillis() - last >= hours * 3_600_000L) start(categoryId = null)
                }
                delay(15 * 60 * 1000L)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        _progress.value = _progress.value.copy(running = false, currentTitles = emptyList(), finishedAt = System.currentTimeMillis())
    }

    /** Updates the library, or only [categoryId] when given. */
    fun start(categoryId: Long?) {
        if (job?.isActive == true) return
        job =
            scope.launch {
                prefs.libraryUpdateLastTimestamp.set(System.currentTimeMillis())
                val library = mangaRepository.libraryFlow().first()
                val list = selectMangas(library, categoryId)
                _progress.value = LibraryUpdateProgress(running = true, total = list.size)
                val counter = AtomicInteger(0)
                val newChapters = AtomicInteger(0)
                val errors = java.util.concurrent.ConcurrentLinkedQueue<Pair<String, String>>()
                val running = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
                val perSource = list.groupBy { it.manga.source }
                val semaphore = Semaphore(5)
                try {
                    perSource.values
                        .map { mangas ->
                            async {
                                semaphore.withPermit {
                                    for (item in mangas) {
                                        val manga = item.manga
                                        running += manga.title
                                        publish(counter.get(), list.size, running, newChapters.get(), errors)
                                        try {
                                            val inserted =
                                                refreshManga(
                                                    manga,
                                                    fetchDetails = prefs.libraryUpdateRefreshMetadata.get(),
                                                    fetchChapters = true,
                                                )
                                            if (inserted.isNotEmpty()) {
                                                newChapters.addAndGet(inserted.size)
                                                if (prefs.downloadNewChapters.get()) {
                                                    val toDownload = inserted.filter { !it.read }
                                                    if (toDownload.isNotEmpty()) downloadManager.enqueue(manga, toDownload)
                                                }
                                            }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Throwable) {
                                            logger.warn(e) { "Update failed for ${manga.title}" }
                                            errors += manga.title to (e.message ?: e.javaClass.simpleName)
                                        } finally {
                                            running -= manga.title
                                            counter.incrementAndGet()
                                            publish(counter.get(), list.size, running, newChapters.get(), errors)
                                        }
                                    }
                                }
                            }
                        }.awaitAll()
                } finally {
                    _progress.value =
                        _progress.value.copy(
                            running = false,
                            currentTitles = emptyList(),
                            newChapters = newChapters.get(),
                            errors = errors.toList(),
                            finishedAt = System.currentTimeMillis(),
                        )
                }
            }
    }

    private fun publish(
        current: Int,
        total: Int,
        running: Set<String>,
        newChapters: Int,
        errors: Collection<Pair<String, String>>,
    ) {
        _progress.value =
            LibraryUpdateProgress(
                running = true,
                current = current,
                total = total,
                currentTitles = running.toList(),
                newChapters = newChapters,
                errors = errors.toList(),
            )
    }

    private suspend fun selectMangas(
        library: List<LibraryManga>,
        categoryId: Long?,
    ): List<LibraryManga> {
        val included = prefs.libraryUpdateCategoriesIncluded.get().mapNotNull { it.toLongOrNull() }.toSet()
        val excluded = prefs.libraryUpdateCategoriesExcluded.get().mapNotNull { it.toLongOrNull() }.toSet()
        val byManga = library.groupBy { it.manga.id }
        return byManga.values
            .filter { entries ->
                val cats = entries.map { it.category }.toSet()
                when {
                    categoryId != null -> categoryId in cats
                    else -> (included.isEmpty() || cats.any { it in included }) && cats.none { it in excluded }
                }
            }.map { it.first() }
            .filter { item ->
                val m = item.manga
                when {
                    m.updateStrategy != UpdateStrategy.ALWAYS_UPDATE -> false
                    sourceManager.getOrStub(m.source) is StubSource -> false
                    prefs.libraryUpdateOnlyCompleted.get() && m.status == SManga.COMPLETED -> false
                    prefs.libraryUpdateOnlyStarted.get() && item.totalChapters > 0 && !item.hasStarted -> false
                    prefs.libraryUpdateOnlyRead.get() && item.unreadCount > 0 -> false
                    else -> true
                }
            }.sortedBy { it.manga.title.lowercase() }
    }
}
