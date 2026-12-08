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
            return SourceFetchResult(ImageSource(file.toOkioPath(), FileSystem.SYSTEM), null, DataSource.DISK)
        }
        val source = sourceManager.get(data.sourceId) as? HttpSource
        val client = source?.client ?: network.client
        val headers = source?.headers ?: Headers.headersOf()
        client.newCall(GET(url, headers)).await().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val tmp = File(file.parentFile, file.name + ".tmp")
            response.body.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(file)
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
