package komikku.desktop.track

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import eu.kanade.tachiyomi.network.NetworkHelper
import io.github.oshai.kotlinlogging.KotlinLogging
import komikku.desktop.data.Database
import komikku.desktop.data.Manga_sync
import komikku.desktop.prefs.AppPreferences
import komikku.desktop.ui.components.AppMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Trackers and the tracked entries stored in `manga_sync` (compatible with Komikku backups). */
class TrackerManager(
    private val prefs: AppPreferences,
    network: NetworkHelper,
    private val db: Database,
) {
    private val logger = KotlinLogging.logger {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val myAnimeList = MyAnimeList(prefs, network.client)
    val aniList = Anilist(prefs, network.client)
    val trackers: List<Tracker> = listOf(myAnimeList, aniList)

    init {
        scope.launch { aniList.loadUsername() }
    }

    fun get(id: Long) = trackers.firstOrNull { it.id == id }

    fun loggedIn() = trackers.filter { it.isLoggedIn.value }

    fun tracksFlow(mangaId: Long): Flow<List<Track>> =
        db.manga_syncQueries
            .getByMangaId(mangaId)
            .asFlow()
            .mapToList(Dispatchers.IO)
            .map { list -> list.map { it.toTrack() } }

    suspend fun tracks(mangaId: Long): List<Track> =
        withContext(Dispatchers.IO) { db.manga_syncQueries.getByMangaId(mangaId).executeAsList().map { it.toTrack() } }

    private fun Manga_sync.toTrack() =
        Track(
            mangaId = manga_id,
            trackerId = sync_id,
            remoteId = remote_id,
            libraryId = library_id,
            title = title,
            lastChapterRead = last_chapter_read,
            totalChapters = total_chapters,
            status = status,
            score = score,
            remoteUrl = remote_url,
            startDate = start_date,
            finishDate = finish_date,
            private = private_,
        )

    private suspend fun save(track: Track) =
        withContext(Dispatchers.IO) {
            db.manga_syncQueries.insert(
                mangaId = track.mangaId,
                syncId = track.trackerId,
                remoteId = track.remoteId,
                libraryId = track.libraryId,
                title = track.title,
                lastChapterRead = track.lastChapterRead,
                totalChapters = track.totalChapters,
                status = track.status,
                score = track.score,
                remoteUrl = track.remoteUrl,
                startDate = track.startDate,
                finishDate = track.finishDate,
                private = track.private,
            )
        }

    /** Highest chapter number read locally. */
    private suspend fun localProgress(mangaId: Long): Double =
        withContext(Dispatchers.IO) {
            db.chaptersQueries
                .getByMangaId(mangaId)
                .executeAsList()
                .filter { it.read && it.chapter_number >= 0 }
                .maxOfOrNull { it.chapter_number } ?: 0.0
        }

    /** Links a manga with a tracker entry, then pushes the local progress when it is ahead. */
    suspend fun register(
        mangaId: Long,
        tracker: Tracker,
        result: TrackSearch,
    ): Track {
        val local = localProgress(mangaId)
        val track =
            Track(
                mangaId = mangaId,
                trackerId = tracker.id,
                remoteId = result.remoteId,
                title = result.title,
                totalChapters = result.totalChapters,
                remoteUrl = result.trackingUrl,
            )
        val bound = tracker.bind(track, hasReadChapters = local > 0)
        val final =
            if (local > bound.lastChapterRead) {
                bound.lastChapterRead = local
                tracker.update(bound, didReadChapter = true)
            } else {
                bound
            }
        save(final)
        return final
    }

    /** Sends the modified [track] to its tracker and stores it. */
    suspend fun update(track: Track): Track {
        val tracker = get(track.trackerId) ?: throw TrackerException("Traqueur inconnu")
        val updated = tracker.update(track)
        save(updated)
        return updated
    }

    suspend fun refresh(track: Track): Track {
        val tracker = get(track.trackerId) ?: throw TrackerException("Traqueur inconnu")
        val updated = tracker.refresh(track)
        save(updated)
        return updated
    }

    suspend fun remove(
        track: Track,
        alsoRemote: Boolean,
    ) {
        if (alsoRemote) get(track.trackerId)?.delete(track)
        withContext(Dispatchers.IO) { db.manga_syncQueries.delete(track.mangaId, track.trackerId) }
    }

    /**
     * Called when chapters are marked as read (reader or chapter list): updates the trackers whose progress
     * is behind, like Komikku's "update trackers after reading" setting.
     */
    fun onChaptersRead(
        mangaId: Long,
        chapterNumber: Double,
    ) {
        if (!prefs.trackAutoUpdate.get() || chapterNumber <= 0 || prefs.incognito.get()) return
        scope.launch {
            tracks(mangaId).forEach { track ->
                val tracker = get(track.trackerId) ?: return@forEach
                if (!tracker.isLoggedIn.value || chapterNumber <= track.lastChapterRead) return@forEach
                try {
                    track.lastChapterRead = chapterNumber
                    save(tracker.update(track, didReadChapter = true))
                } catch (e: Throwable) {
                    logger.warn(e) { "Failed to update ${tracker.name}" }
                    AppMessages.show("${tracker.name} : ${e.message}")
                }
            }
        }
    }
}
