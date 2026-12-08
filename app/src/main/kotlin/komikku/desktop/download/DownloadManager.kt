package komikku.desktop.download

import io.github.oshai.kotlinlogging.KotlinLogging
import komikku.desktop.core.extension.SourceManager
import komikku.desktop.data.Chapter
import komikku.desktop.data.ChapterRepository
import komikku.desktop.data.Manga
import komikku.desktop.data.MangaRepository
import komikku.desktop.prefs.AppPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class DownloadItem(
    val manga: Manga,
    val chapter: Chapter,
    val status: Status = Status.Queued,
    val downloadedPages: Int = 0,
    val totalPages: Int = 0,
    val error: String? = null,
) {
    enum class Status { Queued, Downloading, Downloaded, Error }

    val progress get() = if (totalPages == 0) 0f else downloadedPages / totalPages.toFloat()
}

@Serializable
private data class QueueEntry(
    val mangaId: Long,
    val chapterId: Long,
)

class DownloadManager(
    private val provider: DownloadProvider,
    private val sourceManager: SourceManager,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val prefs: AppPreferences,
    private val queueFile: File,
) {
    private val logger = KotlinLogging.logger {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val _queue = MutableStateFlow<List<DownloadItem>>(emptyList())
    val queue: StateFlow<List<DownloadItem>> = _queue.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    /** Emits the manga id each time a chapter of it is downloaded or deleted. */
    private val _changes = MutableSharedFlow<Long>(extraBufferCapacity = 64)
    val changes: SharedFlow<Long> = _changes

    private var runner: Job? = null
    private val activeJobs = java.util.concurrent.ConcurrentHashMap<Long, Job>()

    suspend fun restoreQueue() {
        val entries = runCatching { json.decodeFromString<List<QueueEntry>>(queueFile.readText()) }.getOrNull() ?: return
        val items =
            entries.mapNotNull { e ->
                val manga = mangaRepository.get(e.mangaId) ?: return@mapNotNull null
                val chapter = chapterRepository.get(e.chapterId) ?: return@mapNotNull null
                DownloadItem(manga, chapter)
            }
        _queue.value = items
        if (items.isNotEmpty()) start()
    }

    private fun persist() {
        val entries = _queue.value.filter { it.status != DownloadItem.Status.Downloaded }.map { QueueEntry(it.manga.id, it.chapter.id) }
        runCatching {
            queueFile.parentFile.mkdirs()
            queueFile.writeText(json.encodeToString(entries))
        }
    }

    fun enqueue(
        manga: Manga,
        chapters: List<Chapter>,
        autoStart: Boolean = true,
    ) {
        val source = sourceManager.getOrStub(manga.source)
        val names = provider.downloadedNames(source, manga)
        val existing = _queue.value.map { it.chapter.id }.toSet()
        val toAdd =
            chapters
                .filter { it.id !in existing && !provider.isDownloaded(it, names) }
                .sortedWith(compareBy({ -it.sourceOrder }))
                .map { DownloadItem(manga, it) }
        if (toAdd.isEmpty()) return
        _queue.update { it + toAdd }
        persist()
        if (autoStart) start()
    }

    fun remove(chapterIds: Collection<Long>) {
        val ids = chapterIds.toSet()
        ids.forEach { activeJobs.remove(it)?.cancel() }
        _queue.update { list -> list.filterNot { it.chapter.id in ids } }
        persist()
    }

    fun clearQueue() {
        pause()
        _queue.value = emptyList()
        persist()
    }

    fun retryFailed() {
        _queue.update { list -> list.map { if (it.status == DownloadItem.Status.Error) it.copy(status = DownloadItem.Status.Queued, error = null) else it } }
        start()
    }

    fun reorder(items: List<DownloadItem>) {
        _queue.value = items
        persist()
    }

    fun start() {
        if (runner?.isActive == true) return
        _running.value = true
        runner =
            scope.launch {
                val parallel = prefs.downloadParallelSources.get().coerceIn(1, 10)
                val busySources = mutableSetOf<Long>()
                val semaphore = Semaphore(parallel)
                while (true) {
                    val next =
                        synchronized(busySources) {
                            _queue.value.firstOrNull {
                                it.status == DownloadItem.Status.Queued && it.manga.source !in busySources && it.chapter.id !in activeJobs.keys
                            }?.also { busySources += it.manga.source }
                        }
                    if (next == null) {
                        if (activeJobs.isEmpty()) break
                        kotlinx.coroutines.delay(300)
                        continue
                    }
                    semaphore.acquire()
                    val job =
                        launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                            try {
                                download(next)
                            } finally {
                                synchronized(busySources) { busySources -= next.manga.source }
                                activeJobs.remove(next.chapter.id)
                                semaphore.release()
                            }
                        }
                    activeJobs[next.chapter.id] = job
                    job.start()
                }
                _running.value = false
                // drop completed items
                _queue.update { list -> list.filterNot { it.status == DownloadItem.Status.Downloaded } }
                persist()
            }
    }

    fun pause() {
        runner?.cancel()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        _running.value = false
        _queue.update { list -> list.map { if (it.status == DownloadItem.Status.Downloading) it.copy(status = DownloadItem.Status.Queued) else it } }
    }

    private fun updateItem(
        chapterId: Long,
        block: (DownloadItem) -> DownloadItem,
    ) {
        _queue.update { list -> list.map { if (it.chapter.id == chapterId) block(it) else it } }
    }

    private suspend fun download(item: DownloadItem) {
        val (manga, chapter) = item
        val source = sourceManager.get(manga.source)
        if (source == null) {
            updateItem(chapter.id) { it.copy(status = DownloadItem.Status.Error, error = "Source non installée") }
            return
        }
        updateItem(chapter.id) { it.copy(status = DownloadItem.Status.Downloading, error = null) }
        val mangaDir = provider.mangaDir(source, manga).apply { mkdirs() }
        val name = provider.chapterDirName(chapter)
        val tmpDir = File(mangaDir, name + "_tmp").apply { mkdirs() }
        try {
            val pages = withContext(Dispatchers.IO) { source.getPageList(chapter.toSChapter()) }
            if (pages.isEmpty()) error("Aucune page")
            updateItem(chapter.id) { it.copy(totalPages = pages.size) }
            val parallelPages = Semaphore(prefs.downloadParallelPages.get().coerceIn(1, 8))
            withContext(Dispatchers.IO) {
                pages
                    .map { page ->
                        async {
                            parallelPages.withPermit {
                                val base = "%03d".format(page.index + 1)
                                val already = tmpDir.listFiles()?.firstOrNull { it.nameWithoutExtension == base && it.length() > 0 }
                                if (already == null) {
                                    val bytes = fetchPageBytes(source, page)
                                    File(tmpDir, "$base.${imageExtension(bytes)}").writeBytes(bytes)
                                }
                                updateItem(chapter.id) { it.copy(downloadedPages = it.downloadedPages + 1) }
                            }
                        }
                    }.awaitAll()
            }
            if (prefs.downloadAsCbz.get()) {
                val cbz = File(mangaDir, "$name.cbz")
                val tmpCbz = File(mangaDir, "$name.cbz.tmp")
                ZipOutputStream(tmpCbz.outputStream().buffered()).use { zip ->
                    zip.setMethod(ZipOutputStream.STORED)
                    tmpDir.listFiles()!!.sortedBy { it.name }.forEach { f ->
                        val bytes = f.readBytes()
                        val crc = CRC32().apply { update(bytes) }
                        val entry =
                            ZipEntry(f.name).apply {
                                size = bytes.size.toLong()
                                compressedSize = bytes.size.toLong()
                                this.crc = crc.value
                            }
                        zip.putNextEntry(entry)
                        zip.write(bytes)
                        zip.closeEntry()
                    }
                }
                tmpCbz.renameTo(cbz)
                tmpDir.deleteRecursively()
            } else {
                val dir = File(mangaDir, name)
                dir.deleteRecursively()
                tmpDir.renameTo(dir)
            }
            updateItem(chapter.id) { it.copy(status = DownloadItem.Status.Downloaded) }
            _changes.tryEmit(manga.id)
            _queue.update { list -> list.filterNot { it.chapter.id == chapter.id } }
            persist()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.error(e) { "Download failed: ${manga.title} - ${chapter.name}" }
            updateItem(chapter.id) { it.copy(status = DownloadItem.Status.Error, error = e.message ?: e.toString()) }
        }
    }

    fun deleteChapters(
        manga: Manga,
        chapters: List<Chapter>,
    ) {
        val source = sourceManager.getOrStub(manga.source)
        remove(chapters.map { it.id })
        scope.launch {
            chapters.forEach { ch ->
                provider.findChapter(source, manga, ch)?.let { if (it.isDirectory) it.deleteRecursively() else it.delete() }
            }
            val mangaDir = provider.mangaDir(source, manga)
            if (mangaDir.listFiles()?.isEmpty() == true) mangaDir.delete()
            _changes.tryEmit(manga.id)
        }
    }

    fun deleteManga(manga: Manga) {
        val source = sourceManager.getOrStub(manga.source)
        _queue.update { list -> list.filterNot { it.manga.id == manga.id } }
        scope.launch {
            provider.mangaDir(source, manga).deleteRecursively()
            _changes.tryEmit(manga.id)
        }
    }

    fun downloadedCount(manga: Manga): Int = provider.downloadedNames(sourceManager.getOrStub(manga.source), manga).size

    companion object {
        fun imageExtension(bytes: ByteArray): String {
            fun at(
                i: Int,
                vararg b: Int,
            ) = b.indices.all { bytes.size > i + it && (bytes[i + it].toInt() and 0xff) == b[it] }
            return when {
                at(0, 0xFF, 0xD8, 0xFF) -> "jpg"
                at(0, 0x89, 0x50, 0x4E, 0x47) -> "png"
                at(0, 0x47, 0x49, 0x46, 0x38) -> "gif"
                at(0, 0x52, 0x49, 0x46, 0x46) && at(8, 0x57, 0x45, 0x42, 0x50) -> "webp"
                at(4, 0x66, 0x74, 0x79, 0x70) && (at(8, 0x61, 0x76, 0x69, 0x66) || at(8, 0x61, 0x76, 0x69, 0x73)) -> "avif"
                at(4, 0x66, 0x74, 0x79, 0x70) -> "heif"
                at(0, 0xFF, 0x0A) || at(0, 0x00, 0x00, 0x00, 0x0C, 0x4A, 0x58, 0x4C) -> "jxl"
                else -> "jpg"
            }
        }
    }
}
