package komikku.desktop

import ca.gosyer.appdirs.AppDirs
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import eu.kanade.tachiyomi.network.NetworkHelper
import komikku.desktop.backup.BackupManager
import komikku.desktop.core.CoreBootstrap
import komikku.desktop.core.CoreConfig
import komikku.desktop.core.extension.ExtensionManager
import komikku.desktop.core.extension.SourceManager
import komikku.desktop.data.CategoryRepository
import komikku.desktop.data.ChapterRepository
import komikku.desktop.data.Database
import komikku.desktop.data.DatabaseFactory
import komikku.desktop.data.HistoryRepository
import komikku.desktop.data.MangaRepository
import komikku.desktop.data.SourceRepository
import komikku.desktop.download.ChapterCache
import komikku.desktop.download.DownloadManager
import komikku.desktop.download.DownloadProvider
import komikku.desktop.image.CoverCache
import komikku.desktop.image.MangaCoverFetcher
import komikku.desktop.image.MangaCoverKeyer
import komikku.desktop.image.PageImageFetcher
import komikku.desktop.image.PageImageKeyer
import komikku.desktop.library.LibraryUpdater
import komikku.desktop.library.RefreshManga
import komikku.desktop.prefs.AppPreferences
import komikku.desktop.prefs.PreferenceStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File

/** Manual dependency container of the desktop app. */
object AppContainer {
    lateinit var dataDir: File
        private set
    lateinit var prefs: AppPreferences
        private set
    lateinit var db: Database
        private set
    lateinit var network: NetworkHelper
        private set
    lateinit var sourceManager: SourceManager
        private set
    lateinit var extensionManager: ExtensionManager
        private set
    lateinit var mangaRepository: MangaRepository
        private set
    lateinit var chapterRepository: ChapterRepository
        private set
    lateinit var categoryRepository: CategoryRepository
        private set
    lateinit var historyRepository: HistoryRepository
        private set
    lateinit var sourceRepository: SourceRepository
        private set
    lateinit var downloadProvider: DownloadProvider
        private set
    lateinit var downloadManager: DownloadManager
        private set
    lateinit var chapterCache: ChapterCache
        private set
    lateinit var coverCache: CoverCache
        private set
    lateinit var refreshManga: RefreshManga
        private set
    lateinit var libraryUpdater: LibraryUpdater
        private set
    lateinit var backupManager: BackupManager
        private set
    lateinit var syncManager: komikku.desktop.sync.SyncManager
        private set
    lateinit var trackerManager: komikku.desktop.track.TrackerManager
        private set
    lateinit var imageLoader: ImageLoader
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val defaultDownloadsDir: File get() = File(dataDir, "downloads")
    val backupsDir: File get() = File(dataDir, "backups").apply { mkdirs() }

    fun downloadsDir(): File = prefs.downloadsDirectory.get().takeIf { it.isNotBlank() }?.let(::File) ?: defaultDownloadsDir

    fun init() {
        dataDir =
            File(
                System.getProperty("komikku.desktop.rootDir")
                    ?: System.getenv("KOMIKKU_DATA_DIR")
                    ?: AppDirs { appName = "KomikkuDesktop" }.getUserDataDir(),
            ).apply { mkdirs() }

        prefs = AppPreferences(PreferenceStore(File(dataDir, "preferences.json")))

        applyNetworkPrefs()
        CoreBootstrap.start(dataDir)

        db = DatabaseFactory.create(File(dataDir, "komikku.db"))
        network = Injekt.get()
        network.setUserAgent(prefs.userAgent.get())
        sourceManager = Injekt.get()
        extensionManager = Injekt.get()

        mangaRepository = MangaRepository(db)
        chapterRepository = ChapterRepository(db)
        categoryRepository = CategoryRepository(db)
        historyRepository = HistoryRepository(db)
        sourceRepository = SourceRepository(db).apply { load() }
        sourceManager.knownSourceNames = { sourceRepository.name(it) }

        chapterCache = ChapterCache(File(CoreConfig.cacheRoot, "chapter_disk_cache"))
        coverCache = CoverCache(File(dataDir, "covers"))
        downloadProvider = DownloadProvider { downloadsDir() }
        downloadManager =
            DownloadManager(downloadProvider, sourceManager, mangaRepository, chapterRepository, prefs, File(dataDir, "download_queue.json"))
        refreshManga = RefreshManga(sourceManager, mangaRepository, chapterRepository)
        libraryUpdater = LibraryUpdater(sourceManager, mangaRepository, categoryRepository, refreshManga, downloadManager, prefs)
        backupManager = BackupManager(db, sourceRepository, sourceManager, extensionManager, File(dataDir, "backup_extras.pb"), prefs)
        syncManager = komikku.desktop.sync.SyncManager(prefs, backupManager)
        trackerManager = komikku.desktop.track.TrackerManager(prefs, network, db)

        imageLoader =
            ImageLoader
                .Builder(PlatformContext.INSTANCE)
                .components {
                    add(MangaCoverKeyer())
                    add(PageImageKeyer())
                    add(MangaCoverFetcher.Factory(sourceManager, network, coverCache))
                    add(PageImageFetcher.Factory())
                    add(OkHttpNetworkFetcherFactory(callFactory = { network.client }))
                }.memoryCache {
                    MemoryCache
                        .Builder()
                        .maxSizeBytes(160L * 1024 * 1024)
                        .build()
                }.diskCache {
                    DiskCache
                        .Builder()
                        .directory(File(CoreConfig.cacheRoot, "image_cache").toOkioPath())
                        .maxSizeBytes(200L * 1024 * 1024)
                        .build()
                }.crossfade(true)
                .build()

        appScope.launch {
            extensionManager.init()
            // Remember source names so library entries keep a readable name if an extension is removed.
            extensionManager.installed.onEach { list ->
                list.flatMap { it.sources }.forEach { runCatching { sourceRepository.upsert(it.id, it.lang, it.name) } }
            }.launchIn(appScope)
            if (extensionManager.stores.value.isNotEmpty()) {
                runCatching { extensionManager.refreshAvailable() }
            }
            downloadManager.restoreQueue()
            libraryUpdater.startScheduler()
            syncManager.startScheduler()
            autoBackupLoop()
        }
    }

    fun applyNetworkPrefs() {
        CoreConfig.flareSolverrEnabled.value = prefs.flareSolverrEnabled.get()
        CoreConfig.flareSolverrUrl.value = prefs.flareSolverrUrl.get()
        CoreConfig.webViewEnabled.value = prefs.webViewEnabled.get()
        CoreConfig.dohProvider.value = prefs.dohProvider.get()
        CoreConfig.socksProxyEnabled.value = prefs.socksProxyEnabled.get()
        CoreConfig.socksProxyVersion.value = prefs.socksProxyVersion.get()
        CoreConfig.socksProxyHost.value = prefs.socksProxyHost.get()
        CoreConfig.socksProxyPort.value = prefs.socksProxyPort.get()
        if (::network.isInitialized) network.setUserAgent(prefs.userAgent.get())
    }

    private suspend fun autoBackupLoop() {
        while (true) {
            val hours = prefs.backupIntervalHours.get()
            if (hours > 0 && System.currentTimeMillis() - prefs.backupLastTimestamp.get() > hours * 3_600_000L) {
                runCatching {
                    val dir = File(backupsDir, "auto").apply { mkdirs() }
                    backupManager.create(dir)
                    backupManager.rotate(dir, prefs.backupMaxFiles.get())
                    prefs.backupLastTimestamp.set(System.currentTimeMillis())
                }
            }
            kotlinx.coroutines.delay(60 * 60 * 1000L)
        }
    }
}
