package komikku.desktop.sync

import io.github.oshai.kotlinlogging.KotlinLogging
import komikku.desktop.backup.Backup
import komikku.desktop.backup.BackupCategory
import komikku.desktop.backup.BackupChapter
import komikku.desktop.backup.BackupManager
import komikku.desktop.backup.BackupManga
import komikku.desktop.backup.BackupPreference
import komikku.desktop.backup.BackupSavedSearch
import komikku.desktop.backup.BackupSource
import komikku.desktop.backup.BackupSourcePreferences
import komikku.desktop.prefs.AppPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

data class SyncState(
    val running: Boolean = false,
    val message: String = "",
    val error: String? = null,
)

/**
 * Synchronization with a SyncYomi server, compatible with Komikku/Mihon/TachiyomiSY on Android.
 *
 * The local library is exported as a backup, merged with the remote one (port of Komikku's SyncService:
 * entries and chapters are compared with their version counters, the library state with its last change
 * time), uploaded with an ETag lock, then the merged data is applied locally.
 */
class SyncManager(
    private val prefs: AppPreferences,
    private val backupManager: BackupManager,
) {
    private val logger = KotlinLogging.logger {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val client =
        OkHttpClient
            .Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.MINUTES)
            .writeTimeout(2, TimeUnit.MINUTES)
            .build()

    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state.asStateFlow()

    val isConfigured get() = prefs.syncEnabled.get() && prefs.syncApiKey.get().isNotBlank() && prefs.syncHost.get().isNotBlank()

    private val host get() = prefs.syncHost.get().trim().trimEnd('/')

    fun startScheduler() {
        scope.launch {
            if (prefs.syncOnStart.get()) {
                delay(5_000)
                sync()
            }
            while (true) {
                delay(60_000)
                val minutes = prefs.syncIntervalMinutes.get()
                if (minutes > 0 && System.currentTimeMillis() - prefs.syncLastTimestamp.get() >= minutes * 60_000L) sync()
            }
        }
    }

    /** Starts a sync in the background (no-op when not configured or already running). */
    fun syncInBackground() {
        scope.launch { sync() }
    }

    suspend fun sync(): Boolean {
        if (!isConfigured) return false
        if (mutex.isLocked) return false
        return mutex.withLock {
            _state.value = SyncState(running = true, message = "Synchronisation…")
            report("SYNC_STARTED")
            try {
                val local = withContext(Dispatchers.IO) { backupManager.buildBackup(forSync = true) }
                val (remote, etag) = pull()
                val merged = if (remote != null) merge(local, remote) else local
                if (!push(merged, etag)) {
                    report("SYNC_FAILED", "Failed to push sync data")
                    _state.value = SyncState(error = "Les données distantes ont été modifiées pendant la synchronisation, réessayez.")
                    return@withLock false
                }
                if (remote != null) {
                    _state.value = SyncState(running = true, message = "Application des données synchronisées…")
                    backupManager.restoreBackup(merged, sync = true)
                    // From the other device's own data: the merged categories may carry this device's ids.
                    backupManager.applyKomikkuPreferences(remote)
                }
                prefs.syncLastTimestamp.set(System.currentTimeMillis())
                report("SYNC_SUCCESS")
                _state.value = SyncState(message = "Synchronisation terminée (${merged.backupManga.count { it.favorite }} entrées)")
                true
            } catch (e: CancellationException) {
                report("SYNC_CANCELLED", e.message)
                throw e
            } catch (e: Throwable) {
                logger.error(e) { "Sync failed" }
                report("SYNC_ERROR", e.message)
                _state.value = SyncState(error = "Échec de la synchronisation : ${e.message}")
                false
            }
        }
    }

    /** Forgets the last ETag, so the next sync downloads the full remote data. */
    fun resetSyncState() {
        prefs.syncLastEtag.set("")
        prefs.syncLastTimestamp.set(0)
    }

    // ------------------------------------------------------------------ SyncYomi protocol

    private fun headers(): Headers.Builder = Headers.Builder().add("X-API-Token", prefs.syncApiKey.get().trim())

    private suspend fun pull(): Pair<Backup?, String> =
        withContext(Dispatchers.IO) {
            val lastEtag = prefs.syncLastEtag.get()
            val h = headers()
            if (lastEtag.isNotEmpty()) h.add("If-None-Match", lastEtag)
            val request =
                Request
                    .Builder()
                    .url("$host/api/sync/content")
                    .headers(h.build())
                    .get()
                    .build()
            client.newCall(request).execute().use { response ->
                when {
                    response.code == 304 -> null to lastEtag
                    response.code == 404 -> null to ""
                    response.isSuccessful -> {
                        val etag = response.header("ETag")?.takeIf { it.isNotEmpty() } ?: error("ETag manquant dans la réponse du serveur")
                        val bytes = response.body.bytes()
                        try {
                            backupManager.decode(bytes) to etag
                        } catch (e: Exception) {
                            logger.warn(e) { "Invalid remote sync data, it will be overwritten" }
                            null to ""
                        }
                    }
                    else -> error("Téléchargement impossible (HTTP ${response.code}) : ${response.body.string().take(300)}")
                }
            }
        }

    /** @return false when another device updated the remote data meanwhile (HTTP 412). */
    private suspend fun push(
        backup: Backup,
        etag: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val bytes = backupManager.encode(backup)
            check(bytes.isNotEmpty()) { "Sauvegarde vide" }
            val h = headers()
            if (etag.isNotEmpty()) h.add("If-Match", etag)
            val request =
                Request
                    .Builder()
                    .url("$host/api/sync/content")
                    .headers(h.build())
                    .put(bytes.toRequestBody("application/octet-stream".toMediaType()))
                    .build()
            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val newEtag = response.header("ETag")?.takeIf { it.isNotEmpty() } ?: error("ETag manquant dans la réponse du serveur")
                        prefs.syncLastEtag.set(newEtag)
                        true
                    }
                    response.code == 412 -> false
                    else -> error("Envoi impossible (HTTP ${response.code}) : ${response.body.string().take(300)}")
                }
            }
        }

    private suspend fun report(
        event: String,
        message: String? = null,
    ) {
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                val body =
                    buildJsonObject {
                        put("event", event)
                        put("device_name", deviceName())
                        if (message != null) put("message", message)
                    }.toString()
                val request =
                    Request
                        .Builder()
                        .url("$host/api/sync/event")
                        .headers(headers().build())
                        .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                client.newCall(request).execute().close()
            }.onFailure { logger.debug { "Failed to report sync event: ${it.message}" } }
        }
    }

    private fun deviceName(): String =
        runCatching { "Komikku Desktop (${java.net.InetAddress.getLocalHost().hostName})" }.getOrDefault("Komikku Desktop")

    fun deviceId(): String =
        prefs.syncDeviceId.get().ifBlank { UUID.randomUUID().toString().also { prefs.syncDeviceId.set(it) } }

    // ------------------------------------------------------------------ merge (port of Komikku's SyncService)

    internal fun merge(
        local: Backup,
        remote: Backup,
    ): Backup {
        val mergedCategories = mergeCategories(local.backupCategories, remote.backupCategories)
        return Backup(
            backupManga = mergeMangas(local.backupManga, remote.backupManga, local.backupCategories, remote.backupCategories, mergedCategories),
            backupCategories = mergedCategories,
            backupSources = mergeSources(local.backupSources, remote.backupSources),
            backupPreferences = mergePreferences(local.backupPreferences, remote.backupPreferences),
            backupSourcePreferences = mergeSourcePreferences(local.backupSourcePreferences, remote.backupSourcePreferences),
            // Komikku doesn't merge stores; keep both sides' so no device loses its repositories.
            backupExtensionStores = (remote.backupExtensionStores + local.backupExtensionStores).distinctBy { it.indexUrl },
            backupSavedSearches = mergeSavedSearches(local.backupSavedSearches, remote.backupSavedSearches),
            backupFeeds = remote.backupFeeds,
        )
    }

    private fun mergeMangas(
        localList: List<BackupManga>,
        remoteList: List<BackupManga>,
        localCategories: List<BackupCategory>,
        remoteCategories: List<BackupCategory>,
        mergedCategories: List<BackupCategory>,
    ): List<BackupManga> {
        val localMap = localList.associateBy { it.key }
        val remoteMap = remoteList.associateBy { it.key }
        val localCatByOrder = localCategories.associateBy { it.order }
        val remoteCatByOrder = remoteCategories.associateBy { it.order }
        val mergedCatByName = mergedCategories.associateBy { it.name }

        fun updateCategories(
            manga: BackupManga,
            byOrder: Map<Long, BackupCategory>,
        ) {
            manga.categories = manga.categories.mapNotNull { order -> byOrder[order]?.let { mergedCatByName[it.name]?.order } }
        }

        return (localMap.keys + remoteMap.keys).distinct().mapNotNull { key ->
            val local = localMap[key]
            val remote = remoteMap[key]
            when {
                local != null && remote == null -> local.also { updateCategories(it, localCatByOrder) }
                local == null && remote != null -> remote.also { updateCategories(it, remoteCatByOrder) }
                local != null && remote != null -> {
                    val merged =
                        if (local.version >= remote.version) {
                            local.chapters = mergeChapters(local.chapters, remote.chapters)
                            updateCategories(local, localCatByOrder)
                            local
                        } else {
                            remote.chapters = mergeChapters(local.chapters, remote.chapters)
                            updateCategories(remote, remoteCatByOrder)
                            remote
                        }
                    val (other, otherCatByOrder) = if (merged === local) remote to remoteCatByOrder else local to localCatByOrder
                    // The library state comes from the side that changed it last.
                    if ((other.favoriteModifiedAt ?: 0L) > (merged.favoriteModifiedAt ?: 0L)) {
                        merged.favorite = other.favorite
                        merged.favoriteModifiedAt = other.favoriteModifiedAt
                        merged.dateAdded = other.dateAdded
                        updateCategories(other, otherCatByOrder)
                        merged.categories = other.categories
                    }
                    merged
                }
                else -> null
            }
        }
    }

    private fun mergeChapters(
        localChapters: List<BackupChapter>,
        remoteChapters: List<BackupChapter>,
    ): List<BackupChapter> {
        val localMap = localChapters.associateBy { it.url }
        val remoteMap = remoteChapters.associateBy { it.url }
        return (localMap.keys + remoteMap.keys).distinct().mapNotNull { url ->
            val local = localMap[url]
            val remote = remoteMap[url]
            when {
                local != null && remote == null -> local
                local == null && remote != null -> remote
                local != null && remote != null ->
                    if (local.version >= remote.version) {
                        if (localChapters.size < remoteChapters.size) local.sourceOrder = remote.sourceOrder
                        local
                    } else {
                        remote
                    }
                else -> null
            }
        }
    }

    private fun mergeCategories(
        local: List<BackupCategory>,
        remote: List<BackupCategory>,
    ): List<BackupCategory> {
        val localMap = local.associateBy { it.name }
        val remoteMap = remote.associateBy { it.name }
        val merged = linkedMapOf<String, BackupCategory>()
        localMap.forEach { (name, l) ->
            val r = remoteMap[name]
            merged[name] = if (r != null && r.order >= l.order) r else l
        }
        remoteMap.forEach { (name, r) -> merged.putIfAbsent(name, r) }
        return merged.values.toList()
    }

    private fun mergeSources(
        local: List<BackupSource>,
        remote: List<BackupSource>,
    ): List<BackupSource> = (local + remote).distinctBy { it.sourceId }

    private fun mergePreferences(
        local: List<BackupPreference>,
        remote: List<BackupPreference>,
    ): List<BackupPreference> {
        // Desktop preferences are not synced: the remote ones are kept untouched.
        val remoteKeys = remote.map { it.key }.toSet()
        return remote + local.filter { it.key !in remoteKeys }
    }

    private fun mergeSourcePreferences(
        local: List<BackupSourcePreferences>,
        remote: List<BackupSourcePreferences>,
    ): List<BackupSourcePreferences> {
        val localMap = local.associateBy { it.sourceKey }
        val remoteMap = remote.associateBy { it.sourceKey }
        return (localMap.keys + remoteMap.keys).distinct().mapNotNull { key ->
            val l = localMap[key]
            val r = remoteMap[key]
            when {
                l != null && r != null -> BackupSourcePreferences(key, (l.prefs + r.prefs).associateBy { it.key }.values.toList())
                else -> l ?: r
            }
        }
    }

    private fun mergeSavedSearches(
        local: List<BackupSavedSearch>,
        remote: List<BackupSavedSearch>,
    ): List<BackupSavedSearch> = (local + remote).distinctBy { "${it.name}|${it.source}" }
}
