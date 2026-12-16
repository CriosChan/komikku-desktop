package komikku.desktop.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.chapter.ChapterRecognition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val IO = Dispatchers.IO

class MangaRepository(
    private val db: Database,
) {
    private val q get() = db.mangasQueries

    fun libraryFlow(): Flow<List<LibraryManga>> = q.library().asFlow().mapToList(IO).map { list -> list.map { it.toDomain() } }

    fun mangaFlow(id: Long): Flow<Manga?> = q.getById(id).asFlow().mapToOneOrNull(IO).map { it?.toDomain() }

    /** Set of "sourceId/url" of favorites, to badge browse results already in library. */
    fun favoriteKeysFlow(): Flow<Set<String>> =
        q.getFavorites().asFlow().mapToList(IO).map { list -> list.map { "${it.source}/${it.url}" }.toSet() }

    suspend fun get(id: Long): Manga? = withContext(IO) { q.getById(id).executeAsOneOrNull()?.toDomain() }

    suspend fun getFavorites(): List<Manga> = withContext(IO) { q.getFavorites().executeAsList().map { it.toDomain() } }

    suspend fun getByUrlAndSource(
        url: String,
        source: Long,
    ): Manga? = withContext(IO) { q.getByUrlAndSource(url, source).executeAsOneOrNull()?.toDomain() }

    /** Returns the local manga for a source result, inserting it if needed (like Mihon's networkToLocalManga). */
    suspend fun networkToLocal(
        sourceId: Long,
        sManga: SManga,
    ): Manga =
        withContext(IO) {
            db.transactionWithResult {
                val existing = q.getByUrlAndSource(sManga.url, sourceId).executeAsOneOrNull()
                if (existing != null) {
                    // Refresh title/thumbnail of non-library entries with what the source returned
                    if (!existing.favorite && (existing.title != sManga.title || existing.thumbnail_url != sManga.thumbnail_url)) {
                        q.updateDetails(
                            artist = existing.artist,
                            author = existing.author,
                            description = existing.description,
                            genre = existing.genre,
                            title = sManga.title.ifBlank { existing.title },
                            status = existing.status,
                            thumbnailUrl = sManga.thumbnail_url ?: existing.thumbnail_url,
                            updateStrategy = existing.update_strategy,
                            memo = existing.memo,
                            id = existing._id,
                        )
                    }
                    q.getById(existing._id).executeAsOne().toDomain()
                } else {
                    q.insert(
                        source = sourceId,
                        url = sManga.url,
                        artist = sManga.artist,
                        author = sManga.author,
                        description = sManga.description,
                        genre = sManga.genre,
                        title = sManga.title,
                        status = sManga.status.toLong(),
                        thumbnailUrl = sManga.thumbnail_url,
                        favorite = false,
                        lastUpdate = 0,
                        initialized = false,
                        viewer = 0,
                        chapterFlags = 0,
                        coverLastModified = 0,
                        dateAdded = 0,
                        updateStrategy = sManga.update_strategy.ordinal.toLong(),
                        notes = "",
                        memo = Memo.encode(sManga.memo),
                    )
                    val id = q.lastInsertRowId().executeAsOne()
                    q.getById(id).executeAsOne().toDomain()
                }
            }
        }

    suspend fun updateFromSource(
        manga: Manga,
        remote: SManga,
    ) = withContext(IO) {
        val thumbnailChanged = remote.thumbnail_url != null && remote.thumbnail_url != manga.thumbnailUrl
        q.updateDetails(
            artist = remote.artist ?: manga.artist,
            author = remote.author ?: manga.author,
            description = remote.description ?: manga.description,
            genre = remote.genre ?: manga.genre.joinToString(", ").ifEmpty { null },
            title = remote.title.ifBlank { manga.title },
            status = remote.status.toLong(),
            thumbnailUrl = remote.thumbnail_url ?: manga.thumbnailUrl,
            updateStrategy = remote.update_strategy.ordinal.toLong(),
            // Extensions return their data with the details; an empty memo doesn't erase the known one.
            memo = Memo.encode(remote.memo.ifEmpty { manga.memo }),
            id = manga.id,
        )
        if (thumbnailChanged) q.setCoverLastModified(System.currentTimeMillis(), manga.id)
    }

    suspend fun setFavorite(
        id: Long,
        favorite: Boolean,
    ) = withContext(IO) {
        q.setFavorite(favorite, if (favorite) System.currentTimeMillis() else 0, id)
    }

    suspend fun setLastUpdate(
        id: Long,
        time: Long,
    ) = withContext(IO) { q.setLastUpdate(time, id) }

    suspend fun setViewer(
        id: Long,
        viewer: Int,
    ) = withContext(IO) { q.setViewer(viewer.toLong(), id) }

    suspend fun setChapterFlags(
        id: Long,
        flags: Long,
    ) = withContext(IO) { q.setChapterFlags(flags, id) }

    suspend fun setNotes(
        id: Long,
        notes: String,
    ) = withContext(IO) { q.setNotes(notes, id) }

    suspend fun touchCover(id: Long) = withContext(IO) { q.setCoverLastModified(System.currentTimeMillis(), id) }

    suspend fun migrateSource(
        id: Long,
        source: Long,
        url: String,
    ) = withContext(IO) { q.migrateSource(source, url, id) }

    suspend fun sourceIdsWithMangas(): Map<Long, Long> =
        withContext(IO) { q.getSourceIdsWithMangas().executeAsList().associate { it.source to it.count } }
}

class ChapterRepository(
    private val db: Database,
) {
    private val q get() = db.chaptersQueries

    fun chaptersFlow(mangaId: Long): Flow<List<Chapter>> =
        q.getByMangaId(mangaId).asFlow().mapToList(IO).map { list -> list.map { it.toDomain() } }

    suspend fun getByMangaId(mangaId: Long): List<Chapter> =
        withContext(IO) { q.getByMangaId(mangaId).executeAsList().map { it.toDomain() } }

    suspend fun get(id: Long): Chapter? = withContext(IO) { q.getById(id).executeAsOneOrNull()?.toDomain() }

    suspend fun setRead(
        ids: List<Long>,
        read: Boolean,
    ) = withContext(IO) {
        if (ids.isEmpty()) return@withContext
        db.transaction { ids.chunked(500).forEach { q.setRead(read, 0, System.currentTimeMillis(), it) } }
    }

    suspend fun setBookmark(
        ids: List<Long>,
        bookmark: Boolean,
    ) = withContext(IO) {
        if (ids.isEmpty()) return@withContext
        db.transaction { ids.chunked(500).forEach { q.setBookmark(bookmark, System.currentTimeMillis(), it) } }
    }

    suspend fun setProgress(
        id: Long,
        lastPageRead: Long,
        read: Boolean,
    ) = withContext(IO) { q.setProgress(lastPageRead, read, System.currentTimeMillis(), id) }

    fun updatesFlow(
        after: Long,
        limit: Long = 500,
    ): Flow<List<RecentUpdates>> = q.recentUpdates(after, limit).asFlow().mapToList(IO)

    /**
     * Synchronizes the chapters of [manga] with the list returned by its source.
     * Port of Mihon's SyncChaptersWithSource (simplified).
     * @return the newly inserted chapters.
     */
    suspend fun syncWithSource(
        manga: Manga,
        rawSourceChapters: List<SChapter>,
    ): List<Chapter> =
        withContext(IO) {
            val sourceChapters =
                rawSourceChapters
                    .distinctBy { it.url }
                    .mapIndexed { i, sChapter ->
                        val number =
                            ChapterRecognition.parseChapterNumber(
                                manga.title,
                                sChapter.name,
                                sChapter.chapter_number.toDouble(),
                            )
                        Triple(i.toLong(), sChapter, number)
                    }
            val now = System.currentTimeMillis()
            val inserted = mutableListOf<Long>()
            db.transaction {
                val dbChapters = q.getByMangaId(manga.id).executeAsList()
                val byUrl = dbChapters.associateBy { it.url }
                val sourceUrls = sourceChapters.map { it.second.url }.toSet()

                // Keep read state of removed chapters with the same number (handles url changes)
                val removed = dbChapters.filter { it.url !in sourceUrls }
                val readNumbers = removed.filter { it.read && it.chapter_number >= 0 }.map { it.chapter_number }.toSet()
                val bookmarkedNumbers = removed.filter { it.bookmark && it.chapter_number >= 0 }.map { it.chapter_number }.toSet()

                // Upload date fallback: newest known date, so new chapters without date sort sensibly
                var maxDate = dbChapters.maxOfOrNull { it.date_upload } ?: 0L

                // Insert in reverse so that date_fetch of newest chapters is the highest
                sourceChapters.asReversed().forEachIndexed { reversedIndex, (order, sChapter, number) ->
                    val existing = byUrl[sChapter.url]
                    if (existing == null) {
                        val date = if (sChapter.date_upload > 0) sChapter.date_upload else maxDate.takeIf { it > 0 } ?: now
                        maxDate = maxOf(maxDate, date)
                        q.insert(
                            mangaId = manga.id,
                            url = sChapter.url,
                            name = sChapter.name,
                            scanlator = sChapter.scanlator?.ifBlank { null },
                            read = number >= 0 && number in readNumbers,
                            bookmark = number >= 0 && number in bookmarkedNumbers,
                            lastPageRead = 0,
                            chapterNumber = number,
                            sourceOrder = order,
                            dateFetch = now + reversedIndex,
                            dateUpload = date,
                            lastModifiedAt = now,
                            memo = Memo.encode(sChapter.memo),
                        )
                        inserted += db.mangasQueries.lastInsertRowId().executeAsOne()
                    } else if (
                        existing.name != sChapter.name ||
                        existing.scanlator != sChapter.scanlator?.ifBlank { null } ||
                        existing.chapter_number != number ||
                        existing.source_order != order ||
                        (sChapter.date_upload > 0 && existing.date_upload != sChapter.date_upload) ||
                        Memo.decode(existing.memo) != sChapter.memo
                    ) {
                        q.updateFromSource(
                            name = sChapter.name,
                            scanlator = sChapter.scanlator?.ifBlank { null },
                            chapterNumber = number,
                            sourceOrder = order,
                            dateUpload = if (sChapter.date_upload > 0) sChapter.date_upload else existing.date_upload,
                            memo = Memo.encode(sChapter.memo),
                            id = existing._id,
                        )
                    }
                }
                if (removed.isNotEmpty()) {
                    removed.map { it._id }.chunked(500).forEach { q.deleteByIds(it) }
                }
            }
            if (inserted.isEmpty()) {
                emptyList()
            } else {
                inserted.mapNotNull { q.getById(it).executeAsOneOrNull()?.toDomain() }
            }
        }
}

class CategoryRepository(
    private val db: Database,
) {
    private val q get() = db.categoriesQueries
    private val mc get() = db.mangas_categoriesQueries

    fun categoriesFlow(): Flow<List<Category>> = q.getAll().asFlow().mapToList(IO).map { list -> list.map { it.toDomain() } }

    suspend fun getAll(): List<Category> = withContext(IO) { q.getAll().executeAsList().map { it.toDomain() } }

    suspend fun create(name: String): Long =
        withContext(IO) {
            db.transactionWithResult {
                val max = q.getAll().executeAsList().maxOfOrNull { it.sort } ?: 0
                q.insert(name, max + 1, 0)
                q.lastInsertRowId().executeAsOne()
            }
        }

    suspend fun rename(
        id: Long,
        name: String,
    ) = withContext(IO) { q.rename(name, id) }

    suspend fun delete(id: Long) = withContext(IO) { if (id != Category.UNCATEGORIZED_ID) q.delete(id) }

    suspend fun setHidden(
        id: Long,
        hidden: Boolean,
    ) = withContext(IO) { q.setHidden(hidden, id) }

    suspend fun setFlags(
        id: Long,
        flags: Long,
    ) = withContext(IO) { q.setFlags(flags, id) }

    suspend fun reorder(ordered: List<Category>) =
        withContext(IO) {
            db.transaction { ordered.forEachIndexed { i, c -> if (!c.isSystem) q.setSort(i.toLong(), c.id) } }
        }

    suspend fun getCategoryIds(mangaId: Long): List<Long> = withContext(IO) { mc.getCategoryIdsForManga(mangaId).executeAsList() }

    suspend fun setMangaCategories(
        mangaId: Long,
        categoryIds: List<Long>,
    ) = withContext(IO) {
        db.transaction {
            mc.deleteForManga(mangaId)
            categoryIds.filter { it != Category.UNCATEGORIZED_ID }.distinct().forEach { mc.insert(mangaId, it) }
        }
    }
}

class HistoryRepository(
    private val db: Database,
) {
    private val q get() = db.historyQueries

    fun recentFlow(
        query: String,
        limit: Long = 1000,
    ): Flow<List<Recent>> = q.recent(query, limit).asFlow().mapToList(IO)

    suspend fun upsert(
        chapterId: Long,
        lastRead: Long,
        timeRead: Long,
    ) = withContext(IO) { q.upsert(chapterId, lastRead, timeRead) }

    suspend fun lastReadByChapter(mangaId: Long): Map<Long, Long> =
        withContext(IO) { q.getByMangaId(mangaId).executeAsList().associate { it.chapter_id to it.last_read } }

    fun mangaHistoryFlow(mangaId: Long): Flow<List<History>> = q.getByMangaId(mangaId).asFlow().mapToList(IO)

    suspend fun removeForManga(mangaId: Long) = withContext(IO) { q.resetForManga(mangaId) }

    suspend fun remove(historyId: Long) = withContext(IO) { q.resetById(historyId) }

    suspend fun clear() = withContext(IO) { q.deleteAll() }
}

class SourceRepository(
    private val db: Database,
) {
    private val q get() = db.sourcesQueries

    @Volatile
    private var cache: Map<Long, Sources> = emptyMap()

    fun load() {
        cache = q.getAll().executeAsList().associateBy { it._id }
    }

    fun name(id: Long): String? = cache[id]?.let { if (it.lang.isNotBlank()) "${it.name} (${it.lang.uppercase()})" else it.name }

    fun upsert(
        id: Long,
        lang: String,
        name: String,
    ) {
        if (cache[id]?.let { it.lang == lang && it.name == name } == true) return
        q.upsert(id, lang, name)
        cache = cache + (id to Sources(id, lang, name))
    }
}
