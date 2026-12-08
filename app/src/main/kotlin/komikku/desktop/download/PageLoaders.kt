package komikku.desktop.download

import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import komikku.desktop.data.Chapter
import komikku.desktop.data.Manga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/** A page shown by the reader. Bytes are loaded lazily. */
class ReaderPage(
    val index: Int,
    val key: String,
    val load: suspend () -> ByteArray,
)

/** Fetches the bytes of one page from its source, resolving the image url when needed. */
suspend fun fetchPageBytes(
    source: Source,
    page: Page,
): ByteArray =
    withContext(Dispatchers.IO) {
        val http = source as? HttpSource ?: error("Source ${source.name} cannot load pages")
        if (page.imageUrl.isNullOrBlank()) page.imageUrl = http.getImageUrl(page)
        var lastError: Throwable? = null
        repeat(3) { attempt ->
            try {
                http.getImage(page).use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    return@withContext response.body.bytes()
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                lastError = e
                kotlinx.coroutines.delay(500L * (attempt + 1))
            }
        }
        throw lastError ?: IllegalStateException("Unknown error")
    }

/** Disk cache for online chapter pages so going back and forth doesn't re-download. */
class ChapterCache(
    private val dir: File,
    private val maxBytes: Long = 300L * 1024 * 1024,
) {
    init {
        dir.mkdirs()
    }

    private fun file(key: String) = File(dir, md5(key))

    fun get(key: String): ByteArray? = file(key).takeIf { it.exists() }?.also { it.setLastModified(System.currentTimeMillis()) }?.readBytes()

    fun put(
        key: String,
        bytes: ByteArray,
    ) {
        file(key).writeBytes(bytes)
        trim()
    }

    fun size(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private var lastTrim = 0L

    @Synchronized
    private fun trim() {
        val now = System.currentTimeMillis()
        if (now - lastTrim < 10_000) return
        lastTrim = now
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= maxBytes) break
            total -= f.length()
            f.delete()
        }
    }

    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

object PageLoaders {
    private val naturalOrder =
        Comparator<String> { a, b ->
            val ra = Regex("\\d+|\\D+").findAll(a.lowercase()).map { it.value }.toList()
            val rb = Regex("\\d+|\\D+").findAll(b.lowercase()).map { it.value }.toList()
            for (i in 0 until minOf(ra.size, rb.size)) {
                val x = ra[i]
                val y = rb[i]
                val c =
                    if (x[0].isDigit() && y[0].isDigit()) {
                        x.toBigInteger().compareTo(y.toBigInteger())
                    } else {
                        x.compareTo(y)
                    }
                if (c != 0) return@Comparator c
            }
            ra.size - rb.size
        }

    fun fromDirectory(dir: File): List<ReaderPage> =
        dir
            .listFiles()
            .orEmpty()
            .filter { it.isFile && DownloadProvider.isImage(it.name) }
            .sortedWith(compareBy(naturalOrder) { it.name })
            .mapIndexed { i, f -> ReaderPage(i, f.absolutePath) { withContext(Dispatchers.IO) { f.readBytes() } } }

    fun fromArchive(file: File): List<ReaderPage> {
        val names =
            ZipFile(file).use { zip ->
                zip
                    .entries()
                    .asSequence()
                    .filter { !it.isDirectory && DownloadProvider.isImage(it.name) }
                    .map { it.name }
                    .sortedWith(naturalOrder)
                    .toList()
            }
        return names.mapIndexed { i, name ->
            ReaderPage(i, "${file.absolutePath}!$name") {
                withContext(Dispatchers.IO) {
                    ZipFile(file).use { zip -> zip.getInputStream(zip.getEntry(name)).readBytes() }
                }
            }
        }
    }

    suspend fun fromSource(
        source: Source,
        chapter: Chapter,
        cache: ChapterCache,
    ): List<ReaderPage> {
        val pages = withContext(Dispatchers.IO) { source.getPageList(chapter.toSChapter()) }
        return pages.mapIndexed { i, page ->
            val key = "${source.id}/${chapter.url}/$i"
            ReaderPage(i, key) {
                cache.get(key) ?: fetchPageBytes(source, page).also { cache.put(key, it) }
            }
        }
    }

    /** Pages of [chapter], from downloads when available, otherwise from the network. */
    suspend fun load(
        source: Source,
        manga: Manga,
        chapter: Chapter,
        provider: DownloadProvider,
        cache: ChapterCache,
    ): List<ReaderPage> {
        val local = withContext(Dispatchers.IO) { provider.findChapter(source, manga, chapter) }
        return when {
            local == null -> fromSource(source, chapter, cache)
            local.isDirectory -> fromDirectory(local)
            else -> fromArchive(local)
        }
    }
}
