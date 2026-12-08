package komikku.desktop.image

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.source.online.HttpSource
import komikku.desktop.core.extension.SourceManager
import okhttp3.Headers
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.security.MessageDigest

/** Cover of a manga, loaded through its source's HTTP client (headers, cookies, interceptors). */
data class MangaCover(
    val sourceId: Long,
    val url: String?,
    val lastModified: Long = 0,
)

/** An image already stored on disk or in memory (reader pages, CBZ entries). */
data class PageImage(
    val key: String,
    val bytes: () -> ByteArray,
)

class CoverCache(
    private val dir: File,
) {
    init {
        dir.mkdirs()
    }

    fun file(url: String): File = File(dir, md5(url))

    fun clear(keep: Set<String>): Int {
        val keepNames = keep.map(::md5).toSet()
        var n = 0
        dir.listFiles()?.forEach { if (it.name !in keepNames && it.delete()) n++ }
        return n
    }

    fun size(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

class MangaCoverFetcher(
    private val data: MangaCover,
    private val options: Options,
    private val sourceManager: SourceManager,
    private val network: NetworkHelper,
    private val coverCache: CoverCache,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val url = data.url ?: return null
        if (url.startsWith("file:") || url.startsWith("/")) {
            val f = File(url.removePrefix("file://").removePrefix("file:"))
            return SourceFetchResult(ImageSource(f.toOkioPath(), FileSystem.SYSTEM), null, DataSource.DISK)
        }
        val file = coverCache.file(url)
        if (file.exists() && file.length() > 0 && file.lastModified() >= data.lastModified) {
            // Older versions could store an antibot page (HTTP 200 + HTML) as a cover: drop it and download again.
            if (isImage(file)) {
                return SourceFetchResult(ImageSource(file.toOkioPath(), FileSystem.SYSTEM), null, DataSource.DISK)
            }
            file.delete()
        }
        val source = sourceManager.get(data.sourceId) as? HttpSource
        val client = source?.client ?: network.client
        val headers = source?.headers ?: Headers.headersOf()
        client.newCall(GET(url, headers)).await().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val tmp = File(file.parentFile, file.name + ".tmp")
            response.body.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
            // Some sites answer 200 with a challenge / error page: never cache it as a cover.
            if (!isImage(tmp)) {
                tmp.delete()
                error("Ce n'est pas une image (${response.header("Content-Type") ?: "type inconnu"}), protection antibot ?")
            }
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
        return SourceFetchResult(ImageSource(file.toOkioPath(), FileSystem.SYSTEM), null, DataSource.NETWORK)
    }

    class Factory(
        private val sourceManager: SourceManager,
        private val network: NetworkHelper,
        private val coverCache: CoverCache,
    ) : Fetcher.Factory<MangaCover> {
        override fun create(
            data: MangaCover,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = MangaCoverFetcher(data, options, sourceManager, network, coverCache)
    }
}

/** Checks the magic number: JPEG, PNG, GIF, WebP, BMP, AVIF/HEIF and JPEG XL. */
internal fun isImage(file: File): Boolean {
    val h = ByteArray(16)
    val n = runCatching { file.inputStream().use { it.readNBytes(h, 0, h.size) } }.getOrDefault(0)
    if (n < 4) return false
    fun at(
        offset: Int,
        vararg bytes: Int,
    ) = n >= offset + bytes.size && bytes.indices.all { h[offset + it] == bytes[it].toByte() }
    return at(0, 0xFF, 0xD8, 0xFF) ||
        at(0, 0x89, 0x50, 0x4E, 0x47) ||
        at(0, 0x47, 0x49, 0x46, 0x38) ||
        (at(0, 0x52, 0x49, 0x46, 0x46) && at(8, 0x57, 0x45, 0x42, 0x50)) ||
        at(0, 0x42, 0x4D) ||
        at(4, 0x66, 0x74, 0x79, 0x70) ||
        at(0, 0xFF, 0x0A) ||
        at(4, 0x4A, 0x58, 0x4C, 0x20)
}

class PageImageFetcher(
    private val data: PageImage,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val buffer = okio.Buffer().write(data.bytes())
        return SourceFetchResult(ImageSource(buffer, FileSystem.SYSTEM), null, DataSource.DISK)
    }

    class Factory : Fetcher.Factory<PageImage> {
        override fun create(
            data: PageImage,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = PageImageFetcher(data)
    }
}

class MangaCoverKeyer : coil3.key.Keyer<MangaCover> {
    override fun key(
        data: MangaCover,
        options: Options,
    ): String = "${data.sourceId}/${data.url}/${data.lastModified}"
}

class PageImageKeyer : coil3.key.Keyer<PageImage> {
    override fun key(
        data: PageImage,
        options: Options,
    ): String = data.key
}
