package komikku.desktop.track

import kotlinx.coroutines.flow.StateFlow

/** A tracked entry (row of `manga_sync`), same model as Mihon/Komikku. */
data class Track(
    val mangaId: Long,
    val trackerId: Long,
    var remoteId: Long,
    var libraryId: Long? = null,
    var title: String,
    var lastChapterRead: Double = 0.0,
    var totalChapters: Long = 0,
    var status: Long = 0,
    /** MAL: 0..10, AniList: 0..100 (raw score), as in Komikku. */
    var score: Double = 0.0,
    var remoteUrl: String = "",
    var startDate: Long = 0,
    var finishDate: Long = 0,
    var private: Boolean = false,
) {
    fun copyPersonalFrom(other: Track) {
        lastChapterRead = other.lastChapterRead
        score = other.score
        status = other.status
        startDate = other.startDate
        finishDate = other.finishDate
        private = other.private
    }
}

/** A search result of a tracker. */
data class TrackSearch(
    val remoteId: Long,
    val title: String,
    val coverUrl: String = "",
    val summary: String = "",
    val totalChapters: Long = 0,
    val publishingStatus: String = "",
    val publishingType: String = "",
    val startDate: String = "",
    val trackingUrl: String = "",
    val score: Double = -1.0,
    val authors: List<String> = emptyList(),
)

abstract class Tracker(
    val id: Long,
    val name: String,
) {
    abstract val isLoggedIn: StateFlow<Boolean>
    abstract val username: StateFlow<String>

    /** OAuth page opened in the embedded browser to log in. */
    abstract fun authUrl(): String

    /** Handles the OAuth redirect (komikku://…-auth…). */
    abstract suspend fun handleRedirect(url: String)

    abstract fun logout()

    abstract val statuses: List<Pair<Long, String>>
    abstract val readingStatus: Long
    abstract val completedStatus: Long
    abstract val rereadingStatus: Long
    abstract val planToReadStatus: Long

    fun statusName(status: Long) = statuses.firstOrNull { it.first == status }?.second ?: "?"

    abstract fun scoreList(): List<String>

    abstract fun indexToScore(index: Int): Double

    open fun scoreToIndex(score: Double): Int = scoreList().indices.minByOrNull { kotlin.math.abs(indexToScore(it) - score) } ?: 0

    abstract fun displayScore(track: Track): String

    abstract suspend fun search(query: String): List<TrackSearch>

    /** Links [track] with the user's list: finds the existing list entry or adds it. */
    abstract suspend fun bind(
        track: Track,
        hasReadChapters: Boolean,
    ): Track

    abstract suspend fun update(
        track: Track,
        didReadChapter: Boolean = false,
    ): Track

    abstract suspend fun refresh(track: Track): Track

    abstract suspend fun delete(track: Track)

    /** Status logic shared by MAL and AniList when the progress changes. */
    protected fun applyReadProgress(
        track: Track,
        didReadChapter: Boolean,
    ) {
        if (track.status == completedStatus || !didReadChapter) return
        if (track.lastChapterRead.toLong() == track.totalChapters && track.totalChapters > 0) {
            track.status = completedStatus
            track.finishDate = System.currentTimeMillis()
        } else if (track.status != rereadingStatus) {
            track.status = readingStatus
            if (track.lastChapterRead == 1.0) track.startDate = System.currentTimeMillis()
        }
    }
}

class TrackerException(
    message: String,
) : Exception(message)
