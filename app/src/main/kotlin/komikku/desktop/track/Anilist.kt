package komikku.desktop.track

import komikku.desktop.prefs.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Port of Komikku's AniList tracker (GraphQL API, implicit OAuth grant). */
class Anilist(
    private val prefs: AppPreferences,
    baseClient: OkHttpClient,
) : Tracker(ID, "AniList") {
    companion object {
        const val ID = 2L
        const val READING = 1L
        const val COMPLETED = 2L
        const val ON_HOLD = 3L
        const val DROPPED = 4L
        const val PLAN_TO_READ = 5L
        const val REREADING = 6L

        // Registered by Komikku (KMK), redirect: komikku://anilist-auth
        private const val CLIENT_ID = "16801"
        private const val API_URL = "https://graphql.anilist.co/"

        private const val MEDIA_FIELDS = """
            id
            title { userPreferred }
            coverImage { large }
            format
            status
            chapters
            description
            startDate { year month day }
            averageScore
            staff { edges { role node { name { userPreferred } } } }
        """
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val _loggedIn = MutableStateFlow(prefs.anilistToken.get().isNotBlank())
    override val isLoggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()
    private val _username = MutableStateFlow("")
    override val username: StateFlow<String> = _username.asStateFlow()

    private val client =
        baseClient
            .newBuilder()
            .addInterceptor(
                Interceptor { chain ->
                    val token = prefs.anilistToken.get().ifBlank { throw IOException("AniList : non connecté") }
                    chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $token").build())
                },
            ).build()

    override fun authUrl() = "https://anilist.co/api/v2/oauth/authorize?client_id=$CLIENT_ID&response_type=token"

    override suspend fun handleRedirect(url: String) {
        // komikku://anilist-auth#access_token=…&token_type=Bearer&expires_in=…
        val params = url.substringAfter('#', url.substringAfter('?', "")).split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        val token = params["access_token"]?.takeIf { it.isNotBlank() } ?: throw TrackerException("Jeton absent de l'URL")
        prefs.anilistToken.set(token)
        try {
            val viewer = query("query User { Viewer { id name mediaListOptions { scoreFormat } } }")["Viewer"]!!.jsonObject
            prefs.anilistUserId.set(viewer["id"]!!.jsonPrimitive.content)
            prefs.anilistScoreType.set(viewer["mediaListOptions"]!!.jsonObject["scoreFormat"]!!.jsonPrimitive.content)
            _username.value = viewer["name"]?.jsonPrimitive?.content.orEmpty()
            _loggedIn.value = true
        } catch (e: Throwable) {
            logout()
            throw e
        }
    }

    override fun logout() {
        prefs.anilistToken.set("")
        prefs.anilistUserId.set("")
        _username.value = ""
        _loggedIn.value = false
    }

    /** Loads the user name (not stored, AniList only stores the user id like Komikku). */
    suspend fun loadUsername() {
        if (!_loggedIn.value || _username.value.isNotEmpty()) return
        runCatching {
            val viewer = query("query User { Viewer { id name mediaListOptions { scoreFormat } } }")["Viewer"]!!.jsonObject
            _username.value = viewer["name"]?.jsonPrimitive?.content.orEmpty()
            prefs.anilistScoreType.set(viewer["mediaListOptions"]!!.jsonObject["scoreFormat"]!!.jsonPrimitive.content)
        }
    }

    override val statuses =
        listOf(
            READING to "En cours",
            COMPLETED to "Terminé",
            ON_HOLD to "En pause",
            DROPPED to "Abandonné",
            PLAN_TO_READ to "À lire",
            REREADING to "Relecture",
        )
    override val readingStatus = READING
    override val completedStatus = COMPLETED
    override val rereadingStatus = REREADING
    override val planToReadStatus = PLAN_TO_READ

    private val scoreType get() = prefs.anilistScoreType.get()

    override fun scoreList(): List<String> =
        when (scoreType) {
            "POINT_100" -> (0..100).map { it.toString() }
            "POINT_5" -> (0..5).map { "$it ★" }
            "POINT_3" -> listOf("-", "😦", "😐", "😊")
            "POINT_10_DECIMAL" -> (0..100).map { (it / 10f).toString() }
            else -> (0..10).map { it.toString() }
        }

    // Scores are stored in the 100 point format.
    override fun indexToScore(index: Int): Double =
        when (scoreType) {
            "POINT_100", "POINT_10_DECIMAL" -> index.toDouble()
            "POINT_5" -> if (index == 0) 0.0 else index * 20.0 - 10.0
            "POINT_3" -> if (index == 0) 0.0 else index * 25.0 + 10.0
            else -> index * 10.0
        }

    override fun displayScore(track: Track): String {
        val score = track.score
        return when (scoreType) {
            "POINT_5" -> if (score == 0.0) "0 ★" else "${((score + 10) / 20).toInt()} ★"
            "POINT_3" ->
                when {
                    score == 0.0 -> "0"
                    score <= 35 -> "😦"
                    score <= 60 -> "😐"
                    else -> "😊"
                }
            "POINT_100" -> score.toInt().toString()
            "POINT_10_DECIMAL" -> (score / 10).toString()
            else -> (score.toInt() / 10).toString()
        }
    }

    // ------------------------------------------------------------------ API

    private suspend fun query(
        query: String,
        variables: JsonObject = JsonObject(emptyMap()),
    ): JsonObject =
        withContext(Dispatchers.IO) {
            val payload =
                buildJsonObject {
                    put("query", query)
                    put("variables", variables)
                }
            val request =
                Request
                    .Builder()
                    .url(API_URL)
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            client.newCall(request).execute().use { response ->
                val root = runCatching { json.parseToJsonElement(response.body.string()).jsonObject }.getOrNull()
                val error = (root?.get("errors") as? kotlinx.serialization.json.JsonArray)?.firstOrNull()?.jsonObject
                if (error != null) {
                    val message = error["message"]?.jsonPrimitive?.content.orEmpty()
                    if (message.contains("Invalid token") || error["status"]?.jsonPrimitive?.intOrNull == 401) {
                        throw TrackerException("Le jeton AniList a expiré, reconnectez-vous")
                    }
                    throw TrackerException("AniList : $message")
                }
                if (!response.isSuccessful || root == null) throw IOException("AniList : HTTP ${response.code}")
                root["data"]!!.jsonObject
            }
        }

    private fun parseMedia(media: JsonObject): TrackSearch {
        val id = media["id"]!!.jsonPrimitive.longOrNull ?: 0
        val start = media["startDate"] as? JsonObject
        val year = start?.get("year")?.jsonPrimitive?.intOrNull
        val authors =
            (media["staff"] as? JsonObject)?.get("edges")?.jsonArray.orEmpty().mapNotNull { e ->
                val o = e.jsonObject
                if (o["role"]?.jsonPrimitive?.content?.contains("Story") != true) return@mapNotNull null
                o["node"]?.jsonObject?.get("name")?.jsonObject?.get("userPreferred")?.jsonPrimitive?.content
            }
        return TrackSearch(
            remoteId = id,
            title = media["title"]?.jsonObject?.get("userPreferred")?.jsonPrimitive?.content.orEmpty(),
            coverUrl = media["coverImage"]?.jsonObject?.get("large")?.jsonPrimitive?.content.orEmpty(),
            summary = media["description"].stringOrEmpty().replace(Regex("<[^>]*>"), ""),
            totalChapters = media["chapters"]?.jsonPrimitive?.longOrNull ?: 0,
            publishingStatus = media["status"].stringOrEmpty().lowercase().replace("_", " "),
            publishingType = media["format"].stringOrEmpty().lowercase().replace("_", " "),
            startDate = year?.toString().orEmpty(),
            trackingUrl = "https://anilist.co/manga/$id",
            score = media["averageScore"]?.jsonPrimitive?.intOrNull?.toDouble() ?: -1.0,
            authors = authors,
        )
    }

    private fun JsonElement?.stringOrEmpty(): String = if (this == null || this is JsonNull) "" else jsonPrimitive.content

    override suspend fun search(query: String): List<TrackSearch> {
        val data =
            query(
                "query Search(\$query: String) { Page(perPage: 50) { media(search: \$query, type: MANGA, format_not_in: [NOVEL]) { $MEDIA_FIELDS } } }",
                buildJsonObject { put("query", query) },
            )
        return data["Page"]!!.jsonObject["media"]!!.jsonArray.map { parseMedia(it.jsonObject) }
    }

    private fun statusToApi(status: Long) =
        when (status) {
            COMPLETED -> "COMPLETED"
            ON_HOLD -> "PAUSED"
            DROPPED -> "DROPPED"
            PLAN_TO_READ -> "PLANNING"
            REREADING -> "REPEATING"
            else -> "CURRENT"
        }

    private fun apiToStatus(status: String?) =
        when (status) {
            "COMPLETED" -> COMPLETED
            "PAUSED" -> ON_HOLD
            "DROPPED" -> DROPPED
            "PLANNING" -> PLAN_TO_READ
            "REPEATING" -> REREADING
            else -> READING
        }

    private fun fuzzyToEpoch(date: JsonObject?): Long =
        runCatching {
            LocalDate
                .of(
                    date!!["year"]!!.jsonPrimitive.intOrNull!!,
                    date["month"]!!.jsonPrimitive.intOrNull!!,
                    date["day"]!!.jsonPrimitive.intOrNull!!,
                ).atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        }.getOrDefault(0L)

    private fun epochToFuzzy(epoch: Long): JsonObject =
        if (epoch == 0L) {
            buildJsonObject {
                put("year", JsonNull)
                put("month", JsonNull)
                put("day", JsonNull)
            }
        } else {
            val d = Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).toLocalDate()
            buildJsonObject {
                put("year", d.year)
                put("month", d.monthValue)
                put("day", d.dayOfMonth)
            }
        }

    private suspend fun findLibManga(track: Track): Track? {
        val userId = prefs.anilistUserId.get().toIntOrNull() ?: throw TrackerException("AniList : non connecté")
        val data =
            query(
                """
                query (${'$'}id: Int!, ${'$'}manga_id: Int!) {
                  Page { mediaList(userId: ${'$'}id, type: MANGA, mediaId: ${'$'}manga_id) {
                    id status scoreRaw: score(format: POINT_100) progress private
                    startedAt { year month day } completedAt { year month day }
                    media { $MEDIA_FIELDS }
                  } }
                }
                """.trimIndent(),
                buildJsonObject {
                    put("id", userId)
                    put("manga_id", track.remoteId)
                },
            )
        val item = data["Page"]!!.jsonObject["mediaList"]!!.jsonArray.firstOrNull()?.jsonObject ?: return null
        val media = parseMedia(item["media"]!!.jsonObject)
        return track.copy(
            libraryId = item["id"]!!.jsonPrimitive.longOrNull,
            title = media.title,
            totalChapters = media.totalChapters,
            status = apiToStatus(item["status"]?.jsonPrimitive?.content),
            score = item["scoreRaw"]?.jsonPrimitive?.intOrNull?.toDouble() ?: 0.0,
            lastChapterRead = item["progress"]?.jsonPrimitive?.intOrNull?.toDouble() ?: 0.0,
            startDate = fuzzyToEpoch(item["startedAt"] as? JsonObject),
            finishDate = fuzzyToEpoch(item["completedAt"] as? JsonObject),
            private = item["private"]?.jsonPrimitive?.booleanOrNull ?: false,
        )
    }

    private suspend fun add(track: Track): Track {
        val data =
            query(
                """
                mutation AddManga(${'$'}mangaId: Int, ${'$'}progress: Int, ${'$'}status: MediaListStatus, ${'$'}private: Boolean) {
                  SaveMediaListEntry(mediaId: ${'$'}mangaId, progress: ${'$'}progress, status: ${'$'}status, private: ${'$'}private) { id status }
                }
                """.trimIndent(),
                buildJsonObject {
                    put("mangaId", track.remoteId)
                    put("progress", track.lastChapterRead.toInt())
                    put("status", statusToApi(track.status))
                    put("private", track.private)
                },
            )
        track.libraryId = data["SaveMediaListEntry"]!!.jsonObject["id"]!!.jsonPrimitive.longOrNull
        return track
    }

    private suspend fun updateLib(track: Track): Track {
        query(
            """
            mutation UpdateManga(
              ${'$'}listId: Int, ${'$'}progress: Int, ${'$'}status: MediaListStatus, ${'$'}private: Boolean,
              ${'$'}score: Int, ${'$'}startedAt: FuzzyDateInput, ${'$'}completedAt: FuzzyDateInput
            ) {
              SaveMediaListEntry(id: ${'$'}listId, progress: ${'$'}progress, status: ${'$'}status, private: ${'$'}private,
                scoreRaw: ${'$'}score, startedAt: ${'$'}startedAt, completedAt: ${'$'}completedAt) { id status progress }
            }
            """.trimIndent(),
            buildJsonObject {
                put("listId", track.libraryId)
                put("progress", track.lastChapterRead.toInt())
                put("status", statusToApi(track.status))
                put("score", track.score.toInt())
                put("startedAt", epochToFuzzy(track.startDate))
                put("completedAt", epochToFuzzy(track.finishDate))
                put("private", track.private)
            },
        )
        return track
    }

    override suspend fun bind(
        track: Track,
        hasReadChapters: Boolean,
    ): Track {
        val remote = findLibManga(track)
        return if (remote != null) {
            track.copyPersonalFrom(remote)
            track.libraryId = remote.libraryId
            track.totalChapters = remote.totalChapters
            if (track.status != COMPLETED && track.status != REREADING && hasReadChapters) track.status = READING
            update(track)
        } else {
            track.status = if (hasReadChapters) READING else PLAN_TO_READ
            track.score = 0.0
            add(track)
        }
    }

    override suspend fun update(
        track: Track,
        didReadChapter: Boolean,
    ): Track {
        if (track.libraryId == null || track.libraryId == 0L) {
            track.libraryId = (findLibManga(track) ?: throw TrackerException("Entrée introuvable dans la liste AniList")).libraryId
        }
        applyReadProgress(track, didReadChapter)
        return updateLib(track)
    }

    override suspend fun refresh(track: Track): Track {
        val remote = findLibManga(track) ?: throw TrackerException("Entrée introuvable dans la liste AniList")
        track.copyPersonalFrom(remote)
        track.title = remote.title
        track.totalChapters = remote.totalChapters
        track.libraryId = remote.libraryId
        return track
    }

    override suspend fun delete(track: Track) {
        val listId = track.libraryId?.takeIf { it != 0L } ?: findLibManga(track)?.libraryId ?: return
        query(
            "mutation DeleteManga(\$listId: Int) { DeleteMediaListEntry(id: \$listId) { deleted } }",
            buildJsonObject { put("listId", listId) },
        )
    }
}
