package komikku.desktop.track

import komikku.desktop.prefs.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale

/** Port of Komikku's MyAnimeList tracker (API v2, OAuth with PKCE). */
class MyAnimeList(
    private val prefs: AppPreferences,
    baseClient: OkHttpClient,
) : Tracker(ID, "MyAnimeList") {
    companion object {
        const val ID = 1L
        const val READING = 1L
        const val COMPLETED = 2L
        const val ON_HOLD = 3L
        const val DROPPED = 4L
        const val PLAN_TO_READ = 6L
        const val REREADING = 7L

        // Registered by Komikku (KMK), redirect: komikku://myanimelist-auth
        private const val CLIENT_ID = "2be14959235191ece14eebdc2eea0466"
        private const val BASE_OAUTH_URL = "https://myanimelist.net/v1/oauth2"
        private const val BASE_API_URL = "https://api.myanimelist.net/v2"
        private const val SEARCH_FIELDS =
            "id,title,synopsis,num_chapters,mean,main_picture,status,media_type,start_date,authors{first_name,last_name}"
    }

    @Serializable
    data class OAuth(
        @SerialName("token_type") val tokenType: String = "Bearer",
        @SerialName("refresh_token") val refreshToken: String,
        @SerialName("access_token") val accessToken: String,
        @SerialName("expires_in") val expiresIn: Long,
        @SerialName("created_at") val createdAt: Long = System.currentTimeMillis() / 1000,
    ) {
        fun isExpired() = createdAt + expiresIn - 60 < System.currentTimeMillis() / 1000
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val plainClient = baseClient
    private val _loggedIn = MutableStateFlow(prefs.malOAuth.get().isNotBlank())
    override val isLoggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()
    override val username: StateFlow<String> = prefs.malUsername.flow

    private var oauth: OAuth? = runCatching { json.decodeFromString<OAuth>(prefs.malOAuth.get()) }.getOrNull()

    private val authClient =
        baseClient
            .newBuilder()
            .addInterceptor(
                Interceptor { chain ->
                    val current = oauth ?: throw IOException("MAL : non connecté")
                    val valid = if (current.isExpired()) refreshToken(current) else current
                    chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer ${valid.accessToken}").build())
                },
            ).build()

    @Synchronized
    private fun refreshToken(old: OAuth): OAuth {
        oauth?.takeUnless { it.isExpired() }?.let { return it }
        val body =
            FormBody
                .Builder()
                .add("client_id", CLIENT_ID)
                .add("refresh_token", old.refreshToken)
                .add("grant_type", "refresh_token")
                .build()
        val request =
            Request
                .Builder()
                .url("$BASE_OAUTH_URL/token")
                .header("Authorization", "Bearer ${old.accessToken}")
                .post(body)
                .build()
        plainClient.newCall(request).execute().use { response ->
            if (response.code == 401) {
                logout()
                throw IOException("MAL : la connexion a expiré, reconnectez-vous")
            }
            if (!response.isSuccessful) throw IOException("MAL : impossible de rafraîchir le jeton (HTTP ${response.code})")
            val fresh = json.decodeFromString<OAuth>(response.body.string())
            saveOAuth(fresh)
            return fresh
        }
    }

    private fun saveOAuth(value: OAuth?) {
        oauth = value
        prefs.malOAuth.set(value?.let { json.encodeToString(OAuth.serializer(), it) } ?: "")
        _loggedIn.value = value != null
    }

    override fun authUrl(): String {
        // MAL only supports the "plain" PKCE method: the challenge is the verifier itself.
        val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        prefs.malCodeVerifier.set(verifier)
        return "$BASE_OAUTH_URL/authorize"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("client_id", CLIENT_ID)
            .addQueryParameter("code_challenge", verifier)
            .addQueryParameter("response_type", "code")
            .build()
            .toString()
    }

    override suspend fun handleRedirect(url: String) {
        val code =
            url.replace("komikku://", "https://x/").replace("mihon://", "https://x/").toHttpUrl().queryParameter("code")
                ?: throw TrackerException("Code d'autorisation absent de l'URL")
        withContext(Dispatchers.IO) {
            val body =
                FormBody
                    .Builder()
                    .add("client_id", CLIENT_ID)
                    .add("code", code)
                    .add("code_verifier", prefs.malCodeVerifier.get())
                    .add("grant_type", "authorization_code")
                    .build()
            val token =
                plainClient.newCall(Request.Builder().url("$BASE_OAUTH_URL/token").post(body).build()).execute().use {
                    if (!it.isSuccessful) throw TrackerException("Échec de la connexion à MAL (HTTP ${it.code}) : ${it.body.string().take(200)}")
                    json.decodeFromString<OAuth>(it.body.string())
                }
            saveOAuth(token)
            try {
                val name = getJson("$BASE_API_URL/users/@me")["name"]!!.jsonPrimitive.content
                prefs.malUsername.set(name)
            } catch (e: Throwable) {
                logout()
                throw e
            }
        }
    }

    override fun logout() {
        saveOAuth(null)
        prefs.malUsername.set("")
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

    override fun scoreList() = (0..10).map { it.toString() }

    override fun indexToScore(index: Int) = index.toDouble()

    override fun displayScore(track: Track) = track.score.toInt().toString()

    // ------------------------------------------------------------------ API

    private fun getJson(url: String): JsonObject =
        authClient.newCall(Request.Builder().url(url).get().build()).execute().use { it.parse() }

    private fun Response.parse(): JsonObject {
        val text = body.string()
        if (!isSuccessful) throw IOException("MAL : HTTP $code ${text.take(200)}")
        return json.parseToJsonElement(text).jsonObject
    }

    override suspend fun search(query: String): List<TrackSearch> =
        withContext(Dispatchers.IO) {
            if (query.startsWith("id:")) {
                query.removePrefix("id:").trim().toLongOrNull()?.let { id ->
                    return@withContext listOf(parseManga(getJson("$BASE_API_URL/manga/$id?fields=$SEARCH_FIELDS")))
                }
            }
            val url =
                "$BASE_API_URL/manga"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", query.take(64))
                    .addQueryParameter("nsfw", "true")
                    .addQueryParameter("fields", SEARCH_FIELDS)
                    .build()
                    .toString()
            getJson(url)["data"]!!
                .jsonArray
                .map { it.jsonObject["node"]!!.jsonObject }
                .filter { !(it["media_type"]?.jsonPrimitive?.content ?: "").contains("novel") }
                .map { parseManga(it) }
        }

    private fun parseManga(node: JsonObject): TrackSearch {
        val id = node["id"]!!.jsonPrimitive.longOrNull ?: 0
        val picture = node["main_picture"] as? JsonObject
        val authors =
            (node["authors"]?.jsonArray ?: emptyList()).mapNotNull { a ->
                val n = a.jsonObject["node"]?.jsonObject ?: return@mapNotNull null
                "${n["first_name"]?.jsonPrimitive?.content.orEmpty()} ${n["last_name"]?.jsonPrimitive?.content.orEmpty()}".trim().ifBlank { null }
            }
        return TrackSearch(
            remoteId = id,
            title = node["title"]?.jsonPrimitive?.content.orEmpty(),
            coverUrl = (picture?.get("large") ?: picture?.get("medium"))?.jsonPrimitive?.content.orEmpty(),
            summary = node["synopsis"]?.jsonPrimitive?.content.orEmpty(),
            totalChapters = node["num_chapters"]?.jsonPrimitive?.longOrNull ?: 0,
            publishingStatus = node["status"]?.jsonPrimitive?.content.orEmpty().replace("_", " "),
            publishingType = node["media_type"]?.jsonPrimitive?.content.orEmpty().replace("_", " "),
            startDate = node["start_date"]?.jsonPrimitive?.content.orEmpty(),
            trackingUrl = "https://myanimelist.net/manga/$id",
            score = node["mean"]?.jsonPrimitive?.doubleOrNull ?: -1.0,
            authors = authors,
        )
    }

    private fun statusToApi(status: Long) =
        when (status) {
            READING, REREADING -> "reading"
            COMPLETED -> "completed"
            ON_HOLD -> "on_hold"
            DROPPED -> "dropped"
            PLAN_TO_READ -> "plan_to_read"
            else -> "reading"
        }

    private fun apiToStatus(status: String?) =
        when (status) {
            "completed" -> COMPLETED
            "on_hold" -> ON_HOLD
            "dropped" -> DROPPED
            "plan_to_read" -> PLAN_TO_READ
            else -> READING
        }

    private fun parseListStatus(
        s: JsonObject,
        track: Track,
    ): Track =
        track.apply {
            val rereading = s["is_rereading"]?.jsonPrimitive?.booleanOrNull == true
            status = if (rereading) REREADING else apiToStatus(s["status"]?.jsonPrimitive?.content)
            lastChapterRead = s["num_chapters_read"]?.jsonPrimitive?.doubleOrNull ?: 0.0
            score = s["score"]?.jsonPrimitive?.doubleOrNull ?: 0.0
            s["start_date"]?.jsonPrimitive?.content?.let { startDate = parseDate(it) }
            s["finish_date"]?.jsonPrimitive?.content?.let { finishDate = parseDate(it) }
        }

    private fun parseDate(iso: String): Long {
        val pattern =
            when (iso.length) {
                10 -> "yyyy-MM-dd"
                7 -> "yyyy-MM"
                4 -> "yyyy"
                else -> return 0
            }
        return runCatching { SimpleDateFormat(pattern, Locale.US).parse(iso)?.time ?: 0L }.getOrDefault(0L)
    }

    private fun isoDate(epoch: Long): String = if (epoch == 0L) "" else SimpleDateFormat("yyyy-MM-dd", Locale.US).format(epoch)

    private suspend fun updateItem(track: Track): Track =
        withContext(Dispatchers.IO) {
            val body =
                FormBody
                    .Builder()
                    .add("status", statusToApi(track.status))
                    .add("is_rereading", (track.status == REREADING).toString())
                    .add("score", track.score.toInt().toString())
                    .add("num_chapters_read", track.lastChapterRead.toInt().toString())
                    .add("start_date", isoDate(track.startDate))
                    .add("finish_date", isoDate(track.finishDate))
                    .build()
            val request = Request.Builder().url("$BASE_API_URL/manga/${track.remoteId}/my_list_status").put(body).build()
            authClient.newCall(request).execute().use { response ->
                val text = response.body.string()
                if (!response.isSuccessful) {
                    if (text.contains("invalid_content")) throw TrackerException("MAL : ce titre est en attente de validation et ne peut pas être ajouté.")
                    throw IOException("MAL : HTTP ${response.code}")
                }
                parseListStatus(json.parseToJsonElement(text).jsonObject, track)
            }
        }

    private suspend fun findListItem(track: Track): Track? =
        withContext(Dispatchers.IO) {
            val item = getJson("$BASE_API_URL/manga/${track.remoteId}?fields=num_chapters,my_list_status{start_date,finish_date}")
            track.totalChapters = item["num_chapters"]?.jsonPrimitive?.longOrNull ?: track.totalChapters
            (item["my_list_status"] as? JsonObject)?.let { parseListStatus(it, track) }
        }

    override suspend fun bind(
        track: Track,
        hasReadChapters: Boolean,
    ): Track {
        val remote = findListItem(track.copy())
        return if (remote != null) {
            track.copyPersonalFrom(remote)
            track.totalChapters = remote.totalChapters
            if (track.status != COMPLETED && track.status != REREADING && hasReadChapters) track.status = READING
            update(track)
        } else {
            track.status = if (hasReadChapters) READING else PLAN_TO_READ
            track.score = 0.0
            updateItem(track)
        }
    }

    override suspend fun update(
        track: Track,
        didReadChapter: Boolean,
    ): Track {
        applyReadProgress(track, didReadChapter)
        return updateItem(track)
    }

    override suspend fun refresh(track: Track): Track = findListItem(track) ?: updateItem(track)

    override suspend fun delete(track: Track) {
        withContext(Dispatchers.IO) {
            authClient.newCall(Request.Builder().url("$BASE_API_URL/manga/${track.remoteId}/my_list_status").delete().build()).execute().close()
        }
    }
}
