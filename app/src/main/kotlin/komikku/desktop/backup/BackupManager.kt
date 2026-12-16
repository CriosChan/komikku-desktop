package komikku.desktop.backup

import io.github.oshai.kotlinlogging.KotlinLogging
import komikku.desktop.core.extension.ExtensionManager
import komikku.desktop.core.extension.SourceManager
import komikku.desktop.data.Category
import komikku.desktop.data.Chapters
import komikku.desktop.data.Database
import komikku.desktop.data.Mangas
import komikku.desktop.data.Memo
import komikku.desktop.data.SourceRepository
import komikku.desktop.prefs.AppPreferences
import komikku.desktop.prefs.Preference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class BackupProgress(
    val running: Boolean = false,
    val message: String = "",
    val current: Int = 0,
    val total: Int = 0,
    val errors: List<String> = emptyList(),
)

/**
 * Creates and restores Komikku-compatible backups (.tachibk), and applies merged SyncYomi data.
 *
 * Fields the desktop app doesn't use (SY custom info, metadata, memos…) are kept in [extrasFile] when a
 * backup is restored or synced, and written back in the next backups, so nothing is lost on a round trip.
 */
@OptIn(ExperimentalSerializationApi::class)
class BackupManager(
    private val db: Database,
    private val sourceRepository: SourceRepository,
    private val sourceManager: SourceManager,
    private val extensionManager: ExtensionManager,
    private val extrasFile: File,
    private val prefs: AppPreferences,
) {
    private val logger = KotlinLogging.logger {}
    private val proto = ProtoBuf

    private val _progress = MutableStateFlow(BackupProgress())
    val progress: StateFlow<BackupProgress> = _progress.asStateFlow()

    // ------------------------------------------------------------------ extras

    private var extras: Map<String, BackupManga> =
        runCatching { proto.decodeFromByteArray(Backup.serializer(), extrasFile.readBytes()).backupManga.associateBy { it.key } }
            .getOrDefault(emptyMap())

    private fun BackupManga.hasExtras(): Boolean =
        !memo.contentEquals(JsonObjectEmptyBytes) || mergedMangaReferences.isNotEmpty() || flatMetadata != null ||
            customStatus != 0 || customThumbnailUrl != null || customTitle != null || customArtist != null ||
            customAuthor != null || customDescription != null || customGenre != null || excludedScanlators.isNotEmpty() ||
            chapters.any { !it.memo.contentEquals(JsonObjectEmptyBytes) }

    /** Remembers the fields of [mangas] that aren't stored in the database. */
    private fun rememberExtras(mangas: List<BackupManga>) {
        val updated = extras.toMutableMap()
        mangas.forEach { bm ->
            if (!bm.hasExtras()) return@forEach
            updated[bm.key] =
                BackupManga(
                    source = bm.source,
                    url = bm.url,
                    memo = bm.memo,
                    mergedMangaReferences = bm.mergedMangaReferences,
                    flatMetadata = bm.flatMetadata,
                    customStatus = bm.customStatus,
                    customThumbnailUrl = bm.customThumbnailUrl,
                    customTitle = bm.customTitle,
                    customArtist = bm.customArtist,
                    customAuthor = bm.customAuthor,
                    customDescription = bm.customDescription,
                    customGenre = bm.customGenre,
                    excludedScanlators = bm.excludedScanlators,
                    chapters =
                        bm.chapters
                            .filter { !it.memo.contentEquals(JsonObjectEmptyBytes) }
                            .map { BackupChapter(url = it.url, name = "", memo = it.memo) },
                )
        }
        extras = updated
        runCatching {
            extrasFile.writeBytes(proto.encodeToByteArray(Backup.serializer(), Backup(backupManga = updated.values.toList())))
        }.onFailure { logger.warn(it) { "Failed to save backup extras" } }
    }

    private fun BackupManga.applyExtras(): BackupManga {
        val e = extras[key] ?: return this
        // Memos are in the database now; the extras only fill entries saved before that.
        if (memo.contentEquals(JsonObjectEmptyBytes)) memo = e.memo
        mergedMangaReferences = e.mergedMangaReferences
        flatMetadata = e.flatMetadata
        customStatus = e.customStatus
        customThumbnailUrl = e.customThumbnailUrl
        customTitle = e.customTitle
        customArtist = e.customArtist
        customAuthor = e.customAuthor
        customDescription = e.customDescription
        customGenre = e.customGenre
        excludedScanlators = e.excludedScanlators
        val memos = e.chapters.associate { it.url to it.memo }
        if (memos.isNotEmpty()) {
            chapters.forEach { c -> if (c.memo.contentEquals(JsonObjectEmptyBytes)) memos[c.url]?.let { c.memo = it } }
        }
        return this
    }

    // ------------------------------------------------------------------ create

    /**
     * Builds a backup of the database.
     * @param forSync also includes entries removed from the library, so the removal is synced too.
     */
    fun buildBackup(forSync: Boolean): Backup {
        val categories = db.categoriesQueries.getAll().executeAsList().filter { it._id != Category.UNCATEGORIZED_ID }
        val mangas =
            if (forSync) db.mangasQueries.getMangasForSync().executeAsList() else db.mangasQueries.getFavorites().executeAsList()
        val backupMangas = mangas.map { m -> backupManga(m, categories).applyExtras() }
        val sources =
            backupMangas.map { it.source }.distinct().map { id ->
                BackupSource(name = sourceManager.get(id)?.name ?: sourceRepository.name(id) ?: id.toString(), sourceId = id)
            }
        val stores =
            extensionManager.stores.value.map {
                BackupExtensionStore(
                    indexUrl = it.indexUrl,
                    name = it.name,
                    badgeLabel = it.badgeLabel,
                    signingKey = it.signingKey,
                    contactWebsite = it.website,
                    isLegacy = it.isLegacy,
                    extensionListUrl = it.extensionListUrl,
                )
            }
        return Backup(
            backupManga = backupMangas,
            backupCategories =
                categories.map { BackupCategory(name = it.name, order = it.sort, id = it._id, flags = it.flags, hidden = it.hidden) },
            backupSources = sources,
            backupExtensionStores = stores,
        )
    }

    private fun backupManga(
        m: Mangas,
        categories: List<komikku.desktop.data.Categories>,
    ): BackupManga {
        val chapters = db.chaptersQueries.getByMangaId(m._id).executeAsList()
        val history = db.historyQueries.getByMangaId(m._id).executeAsList()
        val chapterById = chapters.associateBy { it._id }
        val categoryOrders =
            db.mangas_categoriesQueries
                .getCategoryIdsForManga(m._id)
                .executeAsList()
                .mapNotNull { id -> categories.find { it._id == id }?.sort }
        val tracks = db.manga_syncQueries.getByMangaId(m._id).executeAsList()
        return BackupManga(
            source = m.source,
            url = m.url,
            title = m.title,
            artist = m.artist,
            author = m.author,
            description = m.description,
            genre = komikku.desktop.data.Manga.parseGenre(m.genre),
            status = m.status.toInt(),
            thumbnailUrl = m.thumbnail_url,
            dateAdded = m.date_added,
            viewer = (m.viewer and 0xFF).toInt(),
            viewerFlags = m.viewer.toInt(),
            chapters = chapters.map { it.toBackup() },
            categories = categoryOrders,
            tracking =
                tracks.map {
                    BackupTracking(
                        syncId = it.sync_id.toInt(),
                        libraryId = it.library_id ?: 0,
                        trackingUrl = it.remote_url,
                        title = it.title,
                        lastChapterRead = it.last_chapter_read.toFloat(),
                        totalChapters = it.total_chapters.toInt(),
                        score = it.score.toFloat(),
                        status = it.status.toInt(),
                        startedReadingDate = it.start_date,
                        finishedReadingDate = it.finish_date,
                        private = it.private_,
                        mediaId = it.remote_id,
                    )
                },
            favorite = m.favorite,
            chapterFlags = m.chapter_flags.toInt(),
            history =
                history.mapNotNull { h ->
                    chapterById[h.chapter_id]?.let { BackupHistory(it.url, h.last_read, h.time_read) }
                },
            updateStrategy =
                eu.kanade.tachiyomi.source.model.UpdateStrategy.entries
                    .getOrElse(m.update_strategy.toInt()) { eu.kanade.tachiyomi.source.model.UpdateStrategy.ALWAYS_UPDATE },
            favoriteModifiedAt = m.favorite_modified_at,
            version = m.version,
            notes = m.notes,
            initialized = m.initialized,
            memo = m.memo.encodeToByteArray(),
        )
    }

    private fun Chapters.toBackup() =
        BackupChapter(
            url = url,
            name = name,
            scanlator = scanlator,
            read = read,
            bookmark = bookmark,
            lastPageRead = last_page_read,
            dateFetch = date_fetch,
            dateUpload = date_upload,
            chapterNumber = chapter_number.toFloat(),
            sourceOrder = source_order,
            lastModifiedAt = last_modified_at,
            version = version,
            memo = memo.encodeToByteArray(),
        )

    suspend fun create(target: File): File =
        withContext(Dispatchers.IO) {
            _progress.value = BackupProgress(running = true, message = "Création de la sauvegarde…")
            try {
                val backup = buildBackup(forSync = false)
                val bytes = proto.encodeToByteArray(Backup.serializer(), backup)
                val file =
                    if (target.isDirectory) {
                        File(target, "app.komikku_${SimpleDateFormat("yyyy-MM-dd_HH-mm").format(Date())}.tachibk")
                    } else {
                        target
                    }
                GZIPOutputStream(file.outputStream().buffered()).use { it.write(bytes) }
                _progress.value = BackupProgress(message = "Sauvegarde créée : ${file.name} (${backup.backupManga.size} entrées)")
                file
            } catch (e: Throwable) {
                logger.error(e) { "Backup failed" }
                _progress.value = BackupProgress(message = "Échec de la sauvegarde : ${e.message}")
                throw e
            }
        }

    /** Keeps only the [max] newest automatic backups in [dir]. */
    fun rotate(
        dir: File,
        max: Int,
    ) {
        dir
            .listFiles { f -> f.name.endsWith(".tachibk") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(max)
            ?.forEach { it.delete() }
    }

    // ------------------------------------------------------------------ restore

    fun decode(raw: ByteArray): Backup {
        val bytes =
            if (raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) {
                GZIPInputStream(raw.inputStream()).readBytes()
            } else {
                raw
            }
        return proto.decodeFromByteArray(Backup.serializer(), bytes)
    }

    fun encode(backup: Backup): ByteArray = proto.encodeToByteArray(Backup.serializer(), backup)

    fun read(file: File): Backup = decode(file.readBytes())

    suspend fun restore(file: File) {
        val backup = read(file)
        restoreBackup(backup, sync = false)
        applyKomikkuPreferences(backup)
    }

    /**
     * Applies the Komikku preferences of [backup] that also exist here: categories included / excluded from the
     * library update. They are stored as category ids of the device that made [backup], so they are translated
     * through its categories' names (the categories must already be restored).
     */
    fun applyKomikkuPreferences(backup: Backup) {
        val byKey = backup.backupPreferences.associateBy { it.key }
        val nameById = backup.backupCategories.filter { it.id != 0L }.associate { it.id to it.name }
        val local = db.categoriesQueries.getAll().executeAsList()

        fun translate(ids: Set<String>): Set<String> =
            ids.mapNotNull { raw ->
                val id = raw.toLongOrNull() ?: return@mapNotNull null
                if (id == Category.UNCATEGORIZED_ID) return@mapNotNull raw
                val name = nameById[id] ?: return@mapNotNull null
                local.find { it._id != Category.UNCATEGORIZED_ID && it.name.equals(name, ignoreCase = true) }?._id?.toString()
            }.toSet()

        fun apply(
            key: String,
            target: Preference<Set<String>>,
        ) {
            val ids = (byKey[key]?.value as? StringSetPreferenceValue)?.value ?: return
            // Ids that can't be translated (backup without category ids) would silently update everything.
            if (ids.any { it != "0" } && nameById.isEmpty()) return
            target.set(translate(ids))
        }
        apply("library_update_categories", prefs.libraryUpdateCategoriesIncluded)
        apply("library_update_categories_exclude", prefs.libraryUpdateCategoriesExcluded)
    }

    /**
     * Restores [backup]. With [sync], [backup] is the result of a sync merge: it is authoritative for the
     * library state, read progress and bookmarks (versions are kept so the next merge works), otherwise
     * it is merged with the local data without ever losing progress.
     */
    suspend fun restoreBackup(
        backup: Backup,
        sync: Boolean,
    ) = withContext(Dispatchers.IO) {
        val errors = mutableListOf<String>()
        val label = if (sync) "Synchronisation" else "Restauration"
        try {
            _progress.value = BackupProgress(running = true, message = "$label…")

            // Extension stores
            backup.backupExtensionStores.forEach { store ->
                val url = store.indexUrl
                if (extensionManager.stores.value.none { it.indexUrl == url || it.signingKey == store.signingKey }) {
                    val index =
                        if (url.endsWith(".json") || url.endsWith(".pb") || url.contains("index")) url else "${url.trimEnd('/')}/index.min.json"
                    extensionManager.addStore(index)
                }
            }

            // Sources names, for entries whose extension is not installed
            backup.backupSources.forEach { s ->
                val name = s.name.substringBeforeLast(" (").ifBlank { s.name }
                val lang = s.name.substringAfterLast(" (", "").removeSuffix(")").lowercase()
                sourceRepository.upsert(s.sourceId, lang, name)
            }

            // Categories, mapped by name
            val categoryIdByOrder = mutableMapOf<Long, Long>()
            db.transaction {
                val existing = db.categoriesQueries.getAll().executeAsList()
                var nextSort = (existing.maxOfOrNull { it.sort } ?: 0) + 1
                backup.backupCategories.sortedBy { it.order }.forEach { bc ->
                    val found = existing.find { it.name.equals(bc.name, ignoreCase = true) && it._id != 0L }
                    val id =
                        found?._id ?: run {
                            db.categoriesQueries.insert(bc.name, nextSort++, bc.flags)
                            db.categoriesQueries.lastInsertRowId().executeAsOne()
                        }
                    categoryIdByOrder[bc.order] = id
                }
            }

            val total = backup.backupManga.size
            backup.backupManga.forEachIndexed { index, bm ->
                _progress.value = BackupProgress(true, "$label : ${bm.customTitle ?: bm.title}", index + 1, total, errors.toList())
                try {
                    if (sync) syncManga(bm, categoryIdByOrder) else restoreManga(bm, categoryIdByOrder)
                } catch (e: Throwable) {
                    logger.error(e) { "Failed to restore ${bm.title}" }
                    errors += "${bm.title}: ${e.message}"
                }
            }
            if (sync) {
                db.mangasQueries.resetIsSyncing()
                db.chaptersQueries.resetIsSyncing()
            }
            rememberExtras(backup.backupManga)
            _progress.value =
                BackupProgress(
                    running = false,
                    message = "$label terminée : $total entrées" + if (errors.isNotEmpty()) ", ${errors.size} erreurs" else "",
                    current = total,
                    total = total,
                    errors = errors,
                )
        } catch (e: Throwable) {
            logger.error(e) { "$label failed" }
            _progress.value = BackupProgress(running = false, message = "Échec : ${e.message}", errors = errors)
            throw e
        }
    }

    private fun insertManga(bm: BackupManga): Long {
        val mq = db.mangasQueries
        mq.insert(
            source = bm.source,
            url = bm.url,
            artist = bm.customArtist ?: bm.artist,
            author = bm.customAuthor ?: bm.author,
            description = bm.customDescription ?: bm.description,
            genre = (bm.customGenre ?: bm.genre).joinToString(", ").ifEmpty { null },
            title = bm.customTitle ?: bm.title,
            status = bm.status.toLong(),
            thumbnailUrl = bm.customThumbnailUrl ?: bm.thumbnailUrl,
            favorite = bm.favorite,
            lastUpdate = 0,
            initialized = bm.initialized,
            viewer = (bm.viewerFlags ?: bm.viewer).toLong(),
            chapterFlags = bm.chapterFlags.toLong(),
            coverLastModified = 0,
            dateAdded = bm.dateAdded,
            updateStrategy = bm.updateStrategy.ordinal.toLong(),
            notes = bm.notes,
            memo = Memo.encode(Memo.decode(bm.memo.decodeToString())),
        )
        val id = mq.lastInsertRowId().executeAsOne()
        mq.setFavoriteModifiedAt(bm.favoriteModifiedAt ?: if (bm.favorite) System.currentTimeMillis() / 1000 else null, id)
        return id
    }

    private fun restoreManga(
        bm: BackupManga,
        categoryIdByOrder: Map<Long, Long>,
    ) = db.transaction {
        val mq = db.mangasQueries
        val existing = mq.getByUrlAndSource(bm.url, bm.source).executeAsOneOrNull()
        val mangaId =
            if (existing == null) {
                insertManga(bm)
            } else {
                if (bm.favorite && !existing.favorite) mq.setFavorite(true, bm.dateAdded, existing._id)
                mq.setChapterFlags(bm.chapterFlags.toLong(), existing._id)
                if (bm.notes.isNotBlank()) mq.setNotes(bm.notes, existing._id)
                existing._id
            }

        if (bm.categories.isNotEmpty()) {
            val current = db.mangas_categoriesQueries.getCategoryIdsForManga(mangaId).executeAsList().toSet()
            bm.categories.mapNotNull { categoryIdByOrder[it] }.filter { it !in current }.forEach {
                db.mangas_categoriesQueries.insert(mangaId, it)
            }
        }

        val cq = db.chaptersQueries
        val dbChapters = cq.getByMangaId(mangaId).executeAsList().associateBy { it.url }
        bm.chapters.forEach { bc ->
            val local = dbChapters[bc.url]
            if (local == null) {
                insertChapter(mangaId, bc)
            } else {
                val read = local.read || bc.read
                val lastPage = if (read) 0 else maxOf(local.last_page_read, bc.lastPageRead)
                if (read != local.read || lastPage != local.last_page_read) {
                    cq.setProgress(lastPage, read, System.currentTimeMillis(), local._id)
                }
                if (bc.bookmark && !local.bookmark) cq.setBookmark(true, System.currentTimeMillis(), listOf(local._id))
            }
        }
        restoreHistoryAndTracks(mangaId, bm)
    }

    private fun insertChapter(
        mangaId: Long,
        bc: BackupChapter,
    ) = db.chaptersQueries.insertSynced(
        mangaId = mangaId,
        url = bc.url,
        name = bc.name,
        scanlator = bc.scanlator,
        read = bc.read,
        bookmark = bc.bookmark,
        lastPageRead = bc.lastPageRead,
        chapterNumber = bc.chapterNumber.toDouble(),
        sourceOrder = bc.sourceOrder,
        dateFetch = bc.dateFetch,
        dateUpload = bc.dateUpload,
        lastModifiedAt = bc.lastModifiedAt,
        version = bc.version,
        memo = Memo.encode(Memo.decode(bc.memo.decodeToString())),
    )

    /** Applies one entry of merged sync data (port of Komikku's MangaRestorer in sync mode). */
    private fun syncManga(
        bm: BackupManga,
        categoryIdByOrder: Map<Long, Long>,
    ) = db.transaction {
        val mq = db.mangasQueries
        val existing = mq.getByUrlAndSource(bm.url, bm.source).executeAsOneOrNull()
        if (existing == null && !bm.favorite) return@transaction
        val mangaId = existing?._id ?: insertManga(bm)

        if (existing != null) {
            val newer = bm.version > existing.version
            if (newer || bm.favorite != existing.favorite) {
                mq.syncUpdate(
                    favorite = bm.favorite,
                    dateAdded = if (bm.favorite) bm.dateAdded.takeIf { it > 0 } ?: existing.date_added else existing.date_added,
                    chapterFlags = if (newer) bm.chapterFlags.toLong() else existing.chapter_flags,
                    viewer = if (newer) (bm.viewerFlags ?: bm.viewer).toLong() else existing.viewer,
                    notes = if (newer) bm.notes else existing.notes,
                    version = maxOf(bm.version, existing.version),
                    id = mangaId,
                )
            }
            // Keep the synced time, so the next sync doesn't take this copy as the latest library change.
            bm.favoriteModifiedAt?.let { mq.setFavoriteModifiedAt(it, mangaId) }
        }

        if (bm.favorite) {
            val ids = bm.categories.mapNotNull { categoryIdByOrder[it] }.distinct()
            db.mangas_categoriesQueries.deleteForManga(mangaId)
            ids.forEach { db.mangas_categoriesQueries.insert(mangaId, it) }
        }

        val cq = db.chaptersQueries
        val dbChapters = cq.getByMangaId(mangaId).executeAsList().associateBy { it.url }
        bm.chapters.forEach { bc ->
            val local = dbChapters[bc.url]
            when {
                local == null -> insertChapter(mangaId, bc)
                local.read != bc.read || local.last_page_read != bc.lastPageRead ||
                    (bc.bookmark && !local.bookmark) || local.version != bc.version ->
                    cq.syncUpdate(
                        read = bc.read,
                        bookmark = bc.bookmark || local.bookmark,
                        lastPageRead = bc.lastPageRead,
                        version = bc.version,
                        id = local._id,
                    )
            }
        }
        restoreHistoryAndTracks(mangaId, bm)
    }

    private fun restoreHistoryAndTracks(
        mangaId: Long,
        bm: BackupManga,
    ) {
        if (bm.history.isNotEmpty()) {
            val current = db.historyQueries.getByMangaId(mangaId).executeAsList().associateBy { it.chapter_id }
            val byUrl = db.chaptersQueries.getByMangaId(mangaId).executeAsList().associateBy { it.url }
            bm.history.forEach { h ->
                val ch = byUrl[h.url] ?: return@forEach
                val old = current[ch._id]
                if (old == null || h.lastRead > old.last_read) {
                    // time_read is cumulative in the upsert: only add the missing part.
                    db.historyQueries.upsert(ch._id, h.lastRead, maxOf(0, h.readDuration - (old?.time_read ?: 0)))
                }
            }
        }
        bm.tracking.forEach { t ->
            db.manga_syncQueries.insert(
                mangaId = mangaId,
                syncId = t.syncId.toLong(),
                remoteId = if (t.mediaId != 0L) t.mediaId else t.mediaIdInt.toLong(),
                libraryId = t.libraryId,
                title = t.title,
                lastChapterRead = t.lastChapterRead.toDouble(),
                totalChapters = t.totalChapters.toLong(),
                status = t.status.toLong(),
                score = t.score.toDouble(),
                remoteUrl = t.trackingUrl,
                startDate = t.startedReadingDate,
                finishDate = t.finishedReadingDate,
                private = t.private,
            )
        }
    }
}
