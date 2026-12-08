package komikku.desktop.download

import eu.kanade.tachiyomi.source.Source
import komikku.desktop.data.Chapter
import komikku.desktop.data.Manga
import java.io.File
import java.security.MessageDigest

/**
 * Download layout compatible with Mihon/Komikku:
 * `<root>/<Source (LANG)>/<Manga title>/<scanlator_><chapter name>_<urlhash>[.cbz]`
 */
class DownloadProvider(
    private val rootProvider: () -> File,
) {
    val root: File get() = rootProvider().apply { mkdirs() }

    fun sourceDir(source: Source) = File(root, buildValidFilename(source.toString()))

    fun mangaDir(
        source: Source,
        manga: Manga,
    ) = File(sourceDir(source), buildValidFilename(manga.title))

    fun chapterDirName(chapter: Chapter): String {
        var name = sanitizeChapterName(chapter.name)
        if (!chapter.scanlator.isNullOrBlank()) name = chapter.scanlator + "_" + name
        name = buildValidFilename(name, MAX_FILE_NAME_BYTES - 11)
        return name + "_" + md5(chapter.url).take(6)
    }

    private fun legacyChapterDirNames(chapter: Chapter): List<String> {
        var name = sanitizeChapterName(chapter.name)
        if (!chapter.scanlator.isNullOrBlank()) name = chapter.scanlator + "_" + name
        return listOf(buildValidFilename(name), buildValidFilename(name, MAX_FILE_NAME_BYTES - 11))
    }

    /** Returns the downloaded folder or cbz of [chapter], if any. */
    fun findChapter(
        source: Source,
        manga: Manga,
        chapter: Chapter,
    ): File? {
        val mangaDir = mangaDir(source, manga)
        if (!mangaDir.exists()) return null
        val names = listOf(chapterDirName(chapter)) + legacyChapterDirNames(chapter)
        for (n in names.distinct()) {
            val cbz = File(mangaDir, "$n.cbz")
            if (cbz.isFile) return cbz
            val dir = File(mangaDir, n)
            if (dir.isDirectory && dir.listFiles()?.any { isImage(it.name) } == true) return dir
        }
        return null
    }

    /** Names of every downloaded chapter of [manga] (folder or cbz, without extension). */
    fun downloadedNames(
        source: Source,
        manga: Manga,
    ): Set<String> =
        mangaDir(source, manga)
            .listFiles()
            ?.filterNot { it.name.endsWith("_tmp") }
            ?.map { it.name.removeSuffix(".cbz") }
            ?.toSet()
            .orEmpty()

    fun isDownloaded(
        chapter: Chapter,
        names: Set<String>,
    ): Boolean {
        if (names.isEmpty()) return false
        if (chapterDirName(chapter) in names) return true
        return legacyChapterDirNames(chapter).any { it in names }
    }

    companion object {
        const val MAX_FILE_NAME_BYTES = 250

        fun isImage(name: String) =
            name.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "jxl", "heif", "bmp")

        fun sanitizeChapterName(name: String) = name.trim().replace(Regex("[\\r\\n\\t]"), " ")

        fun md5(s: String): String = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        fun buildValidFilename(
            origName: String,
            maxBytes: Int = MAX_FILE_NAME_BYTES,
        ): String {
            val name = origName.trim('.', ' ')
            if (name.isEmpty()) return "(invalid)"
            val sb = StringBuilder(name.length)
            name.forEach { c -> sb.append(if (isValidFatFilenameChar(c)) c else '_') }
            return truncateToLength(sb.toString(), maxBytes)
        }

        private fun isValidFatFilenameChar(c: Char): Boolean {
            if (c.code in 0x00..0x1f) return false
            return when (c) {
                '"', '*', '/', ':', '<', '>', '?', '\\', '|', 0x7f.toChar() -> false
                else -> true
            }
        }

        private fun truncateToLength(
            s: String,
            maxBytes: Int,
        ): String {
            val bytes = s.toByteArray(Charsets.UTF_8)
            if (bytes.size <= maxBytes) return s
            var end = s.length
            while (end > 0 && s.substring(0, end).toByteArray(Charsets.UTF_8).size > maxBytes) end--
            return s.substring(0, end)
        }
    }
}
