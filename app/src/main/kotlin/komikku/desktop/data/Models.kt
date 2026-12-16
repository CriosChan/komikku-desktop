package komikku.desktop.data

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Extension data of an entry (SManga.memo / SChapter.memo), stored as JSON text. */
object Memo {
    val EMPTY = JsonObject(emptyMap())

    fun decode(text: String?): JsonObject =
        if (text.isNullOrBlank() || text == "{}") EMPTY else runCatching { Json.parseToJsonElement(text).jsonObject }.getOrDefault(EMPTY)

    fun encode(memo: JsonObject): String = memo.toString()
}

data class Manga(
    val id: Long,
    val source: Long,
    val url: String,
    val title: String,
    val artist: String?,
    val author: String?,
    val description: String?,
    val genre: List<String>,
    val status: Int,
    val thumbnailUrl: String?,
    val favorite: Boolean,
    val lastUpdate: Long,
    val initialized: Boolean,
    val viewer: Int,
    val chapterFlags: Long,
    val coverLastModified: Long,
    val dateAdded: Long,
    val updateStrategy: UpdateStrategy,
    val notes: String,
    val memo: JsonObject = Memo.EMPTY,
) {
    fun toSManga(): SManga =
        SManga.create().also {
            it.url = url
            it.title = title
            it.artist = artist
            it.author = author
            it.description = description
            it.genre = genre.joinToString(", ").ifEmpty { null }
            it.status = status
            it.thumbnail_url = thumbnailUrl
            it.update_strategy = updateStrategy
            it.initialized = initialized
            it.memo = memo
        }

    // Chapter display flags (same bits as Mihon)
    val unreadFilter get() = (chapterFlags and CHAPTER_UNREAD_MASK)
    val downloadedFilter get() = (chapterFlags and CHAPTER_DOWNLOADED_MASK)
    val bookmarkedFilter get() = (chapterFlags and CHAPTER_BOOKMARKED_MASK)
    val sorting get() = (chapterFlags and CHAPTER_SORTING_MASK)
    val sortDescending get() = (chapterFlags and CHAPTER_SORT_DIR_MASK) == CHAPTER_SORT_DESC
    val displayMode get() = (chapterFlags and CHAPTER_DISPLAY_MASK)

    companion object {
        const val CHAPTER_SORT_DESC = 0x00000000L
        const val CHAPTER_SORT_ASC = 0x00000001L
        const val CHAPTER_SORT_DIR_MASK = 0x00000001L

        const val CHAPTER_SHOW_UNREAD = 0x00000002L
        const val CHAPTER_SHOW_READ = 0x00000004L
        const val CHAPTER_UNREAD_MASK = 0x00000006L

        const val CHAPTER_SHOW_DOWNLOADED = 0x00000008L
        const val CHAPTER_SHOW_NOT_DOWNLOADED = 0x00000010L
        const val CHAPTER_DOWNLOADED_MASK = 0x00000018L

        const val CHAPTER_SHOW_BOOKMARKED = 0x00000020L
        const val CHAPTER_SHOW_NOT_BOOKMARKED = 0x00000040L
        const val CHAPTER_BOOKMARKED_MASK = 0x00000060L

        const val CHAPTER_SORTING_SOURCE = 0x00000000L
        const val CHAPTER_SORTING_NUMBER = 0x00000100L
        const val CHAPTER_SORTING_UPLOAD_DATE = 0x00000200L
        const val CHAPTER_SORTING_ALPHABET = 0x00000300L
        const val CHAPTER_SORTING_MASK = 0x00000300L

        const val CHAPTER_DISPLAY_NAME = 0x00000000L
        const val CHAPTER_DISPLAY_NUMBER = 0x00100000L
        const val CHAPTER_DISPLAY_MASK = 0x00100000L

        fun parseGenre(genre: String?): List<String> =
            genre
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                .orEmpty()
    }
}

data class Chapter(
    val id: Long,
    val mangaId: Long,
    val url: String,
    val name: String,
    val scanlator: String?,
    val read: Boolean,
    val bookmark: Boolean,
    val lastPageRead: Long,
    val chapterNumber: Double,
    val sourceOrder: Long,
    val dateFetch: Long,
    val dateUpload: Long,
    val memo: JsonObject = Memo.EMPTY,
) {
    val isRecognizedNumber get() = chapterNumber >= 0.0

    fun toSChapter(): SChapter =
        SChapter.create().also {
            it.url = url
            it.name = name
            it.scanlator = scanlator
            it.chapter_number = chapterNumber.toFloat()
            it.date_upload = dateUpload
            it.memo = memo
        }
}

data class Category(
    val id: Long,
    val name: String,
    val order: Long,
    val flags: Long,
    val hidden: Boolean,
) {
    val isSystem get() = id == UNCATEGORIZED_ID

    companion object {
        const val UNCATEGORIZED_ID = 0L
    }
}

data class LibraryManga(
    val manga: Manga,
    val category: Long,
    val totalChapters: Long,
    val readCount: Long,
    val bookmarkCount: Long,
    val latestUpload: Long,
    val chapterFetchedAt: Long,
    val lastRead: Long,
) {
    val unreadCount get() = totalChapters - readCount
    val hasStarted get() = readCount > 0
}

fun Mangas.toDomain() =
    Manga(
        id = _id,
        source = source,
        url = url,
        title = title,
        artist = artist,
        author = author,
        description = description,
        genre = Manga.parseGenre(genre),
        status = status.toInt(),
        thumbnailUrl = thumbnail_url,
        favorite = favorite,
        lastUpdate = last_update,
        initialized = initialized,
        viewer = viewer.toInt(),
        chapterFlags = chapter_flags,
        coverLastModified = cover_last_modified,
        dateAdded = date_added,
        updateStrategy = UpdateStrategy.entries.getOrElse(update_strategy.toInt()) { UpdateStrategy.ALWAYS_UPDATE },
        notes = notes,
        memo = Memo.decode(memo),
    )

fun Library.toDomain() =
    LibraryManga(
        manga =
            Manga(
                id = _id,
                source = source,
                url = url,
                title = title,
                artist = artist,
                author = author,
                description = description,
                genre = Manga.parseGenre(genre),
                status = status.toInt(),
                thumbnailUrl = thumbnail_url,
                favorite = favorite,
                lastUpdate = last_update,
                initialized = initialized,
                viewer = viewer.toInt(),
                chapterFlags = chapter_flags,
                coverLastModified = cover_last_modified,
                dateAdded = date_added,
                updateStrategy = UpdateStrategy.entries.getOrElse(update_strategy.toInt()) { UpdateStrategy.ALWAYS_UPDATE },
                notes = notes,
                memo = Memo.decode(memo),
            ),
        category = category,
        totalChapters = totalCount,
        readCount = readCount.toLong(),
        bookmarkCount = bookmarkCount.toLong(),
        latestUpload = latestUpload,
        chapterFetchedAt = chapterFetchedAt,
        lastRead = lastRead,
    )

fun Chapters.toDomain() =
    Chapter(
        id = _id,
        mangaId = manga_id,
        url = url,
        name = name,
        scanlator = scanlator,
        read = read,
        bookmark = bookmark,
        lastPageRead = last_page_read,
        chapterNumber = chapter_number,
        sourceOrder = source_order,
        dateFetch = date_fetch,
        dateUpload = date_upload,
        memo = Memo.decode(memo),
    )

fun Categories.toDomain() = Category(_id, name, sort, flags, hidden)
