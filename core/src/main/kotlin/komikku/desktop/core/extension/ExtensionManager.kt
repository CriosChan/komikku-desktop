package komikku.desktop.core.extension

/*
 * Installs, loads and updates Tachiyomi/Mihon extensions on the JVM.
 *
 * When the store provides a `jarUrl` (index.pb / recent JSON stores such as Keiyoushi), the ready-made
 * JVM jar is downloaded and used as is. Otherwise (legacy index.min.json stores, manually installed APKs)
 * the APK is converted with dex2jar (see PackageTools, from Suwayomi, MPL-2.0).
 * Jars are loaded with a child-first class loader. Android APIs used by extensions are provided
 * by the :android-compat module.
 */

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import io.github.oshai.kotlinlogging.KotlinLogging
import komikku.desktop.core.CoreConfig
import komikku.desktop.core.extension.store.ExtensionStoreService
import komikku.desktop.core.extension.util.AndroidManifestParser
import komikku.desktop.core.extension.util.ChildFirstURLClassLoader
import komikku.desktop.core.extension.util.PackageTools
import komikku.desktop.core.extension.util.ResourceArscIconParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import net.dongliu.apk.parser.ApkFile
import net.dongliu.apk.parser.bean.Icon
import okhttp3.CacheControl
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.net.URL
import java.net.URLClassLoader
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ExtensionManager(
    private val network: NetworkHelper,
    private val sourceManager: SourceManager,
) {
    private val logger = KotlinLogging.logger {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json =
        Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }
    private val storeService = ExtensionStoreService(network)
    private val mutex = Mutex()

    private val root get() = CoreConfig.extensionsRoot
    private val installedFile get() = File(root, "installed.json")
    private val storesFile get() = File(root, "stores.json")
    private val trustedFile get() = File(root, "trusted.json")
    private val availableCacheFile get() = File(root, "available-cache.json")

    private val classLoaders = ConcurrentHashMap<String, URLClassLoader>()

    private val _stores = MutableStateFlow<List<ExtensionStore>>(emptyList())
    val stores: StateFlow<List<ExtensionStore>> = _stores.asStateFlow()

    private val _available = MutableStateFlow<List<AvailableExtension>>(emptyList())
    val available: StateFlow<List<AvailableExtension>> = _available.asStateFlow()

    private val _installed = MutableStateFlow<List<InstalledExtension>>(emptyList())
    val installed: StateFlow<List<InstalledExtension>> = _installed.asStateFlow()

    private val _untrusted = MutableStateFlow<List<InstalledExtensionInfo>>(emptyList())
    val untrusted: StateFlow<List<InstalledExtensionInfo>> = _untrusted.asStateFlow()

    private val _installSteps = MutableStateFlow<Map<String, InstallStep>>(emptyMap())
    val installSteps: StateFlow<Map<String, InstallStep>> = _installSteps.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private var trusted: Set<String> = emptySet()

    // ---------------------------------------------------------------- startup

    /** Loads every installed extension. Safe to call once at startup. */
    suspend fun init() =
        withContext(Dispatchers.IO) {
            root.mkdirs()
            _stores.value = readJson(storesFile) ?: emptyList()
            trusted = readJson<Set<String>>(trustedFile) ?: emptySet()
            _available.value = readJson(availableCacheFile) ?: emptyList()
            val infos = readJson<List<InstalledExtensionInfo>>(installedFile) ?: emptyList()

            val loaded =
                infos
                    .map { info ->
                        async {
                            if (!isTrusted(info)) {
                                null to info
                            } else {
                                loadInstalled(info) to null
                            }
                        }
                    }.awaitAll()
            _installed.value = loaded.mapNotNull { it.first }.withUpdateFlags(_available.value)
            _untrusted.value = loaded.mapNotNull { it.second }
            _ready.value = true
            logger.info { "Loaded ${_installed.value.size} extensions (${sourceManager.catalogueSources.value.size} sources)" }
        }

    private fun loadInstalled(info: InstalledExtensionInfo): InstalledExtension {
        val jar = File(root, info.jarName)
        return try {
            val sources = loadSourcesFromJar(jar, info.classNames)
            sourceManager.register(sources, info.pkgName)
            InstalledExtension(info = info, sources = sources)
        } catch (e: Throwable) {
            logger.error(e) { "Failed to load extension ${info.pkgName}" }
            InstalledExtension(info = info, sources = emptyList(), loadError = e.message ?: e.toString())
        }
    }

    private fun loadSourcesFromJar(
        jar: File,
        classNames: List<String>,
    ): List<Source> {
        val key = jar.absolutePath
        val loader = classLoaders.getOrPut(key) { ChildFirstURLClassLoader(arrayOf<URL>(jar.toURI().toURL())) }
        return classNames.flatMap { className ->
            when (val instance = Class.forName(className, false, loader).getDeclaredConstructor().newInstance()) {
                is Source -> listOf(instance)
                is SourceFactory -> instance.createSources()
                else -> error("Unknown source class type ${instance.javaClass}")
            }
        }
    }

    private fun isTrusted(info: InstalledExtensionInfo): Boolean {
        // Extensions downloaded from a store the user added are trusted by origin.
        if (info.storeIndexUrl != null) return true
        return trustKey(info) in trusted
    }

    private fun trustKey(info: InstalledExtensionInfo) = "${info.pkgName}:${info.versionCode}:${info.signatureHash}"

    fun trust(info: InstalledExtensionInfo) {
        scope.launch {
            mutex.withLock {
                trusted = trusted + trustKey(info)
                writeJson(trustedFile, trusted)
                _untrusted.update { list -> list.filterNot { it.pkgName == info.pkgName } }
                val ext = loadInstalled(info)
                _installed.update { (it.filterNot { e -> e.info.pkgName == info.pkgName } + ext).withUpdateFlags(_available.value) }
            }
        }
    }

    // ---------------------------------------------------------------- stores

    fun addStore(url: String) {
        scope.launch {
            try {
                val store = storeService.fetch(url)
                _stores.update { list -> list.filterNot { it.indexUrl == store.indexUrl || it.signingKey == store.signingKey } + store }
                writeJson(storesFile, _stores.value)
                refreshAvailable()
            } catch (e: Exception) {
                logger.error(e) { "Failed to add store $url" }
                _lastError.value = "Impossible d'ajouter le dépôt : ${e.message}"
            }
        }
    }

    fun removeStore(store: ExtensionStore) {
        _stores.update { list -> list.filterNot { it.indexUrl == store.indexUrl } }
        writeJson(storesFile, _stores.value)
        _available.update { list -> list.filterNot { it.storeIndexUrl == store.indexUrl } }
        _installed.update { it.withUpdateFlags(_available.value) }
    }

    fun clearError() {
        _lastError.value = null
    }

    suspend fun refreshAvailable() =
        withContext(Dispatchers.IO) {
            if (_isRefreshing.value) return@withContext
            _isRefreshing.value = true
            try {
                val results =
                    _stores.value
                        .map { store ->
                            async {
                                runCatching { storeService.getExtensions(store) }
                                    .onFailure { logger.error(it) { "Failed to fetch extensions of ${store.name}" } }
                                    .getOrDefault(emptyList())
                            }
                        }.awaitAll()
                val all =
                    results
                        .flatten()
                        .filter { it.libVersion in LIB_VERSION_MIN..LIB_VERSION_MAX }
                        .distinctBy { it.pkgName }
                _available.value = all
                writeJson(availableCacheFile, all)
                _installed.update { it.withUpdateFlags(all) }
            } finally {
                _isRefreshing.value = false
            }
        }

    private fun List<InstalledExtension>.withUpdateFlags(available: List<AvailableExtension>): List<InstalledExtension> {
        val byPkg = available.associateBy { it.pkgName }
        return map { ext ->
            val avail = byPkg[ext.info.pkgName]
            ext.copy(
                hasUpdate = avail != null && avail.versionCode > ext.info.versionCode,
                isObsolete = available.isNotEmpty() && avail == null && ext.info.storeIndexUrl != null,
            )
        }.sortedBy { it.info.name.lowercase() }
    }

    // ---------------------------------------------------------------- install

    fun install(extension: AvailableExtension) {
        scope.launch { installInternal(extension) }
    }

    fun update(pkgName: String) {
        val avail = _available.value.find { it.pkgName == pkgName } ?: return
        install(avail)
    }

    fun updateAll() {
        _installed.value.filter { it.hasUpdate }.forEach { update(it.info.pkgName) }
    }

    private fun setStep(
        pkg: String,
        step: InstallStep?,
    ) {
        _installSteps.update { if (step == null) it - pkg else it + (pkg to step) }
    }

    private suspend fun installInternal(extension: AvailableExtension) {
        val pkg = extension.pkgName
        setStep(pkg, InstallStep.Pending)
        try {
            val tmpDir = File(CoreConfig.cacheRoot, "ext-download").apply { mkdirs() }
            setStep(pkg, InstallStep.Downloading)
            val useJar = extension.jarUrl != null
            val url = extension.jarUrl ?: extension.apkUrl
            val downloaded = File(tmpDir, "$pkg-${extension.versionCode}" + if (useJar) ".jar" else ".apk")
            download(url, downloaded)
            installPackageFile(downloaded, extension.storeIndexUrl, extension.iconUrl, extension.sources)
            setStep(pkg, InstallStep.Installed)
        } catch (e: Throwable) {
            logger.error(e) { "Failed to install $pkg" }
            _lastError.value = "Échec de l'installation de ${extension.name} : ${e.message}"
            setStep(pkg, InstallStep.Error)
        } finally {
            kotlinx.coroutines.delay(1500)
            setStep(pkg, null)
        }
    }

    /** Installs an APK or JAR the user picked on disk. */
    fun installFromFile(file: File) {
        scope.launch {
            val tmp = File(CoreConfig.cacheRoot, "ext-download").apply { mkdirs() }
            val copy = File(tmp, file.name)
            try {
                file.copyTo(copy, overwrite = true)
                installPackageFile(copy, storeIndexUrl = null, iconUrl = null, storeSources = emptyList())
            } catch (e: Throwable) {
                logger.error(e) { "Failed to install ${file.name}" }
                _lastError.value = "Échec de l'installation de ${file.name} : ${e.message}"
            }
        }
    }

    private suspend fun installPackageFile(
        file: File,
        storeIndexUrl: String?,
        iconUrl: String?,
        storeSources: List<ExtensionSourceInfo>,
    ) = mutex.withLock {
        val isJar = file.name.endsWith(".jar")
        val meta: PackageMeta =
            if (isJar) {
                val manifest =
                    ZipFile.builder().setFile(file).get().use { zip ->
                        zip.getInputStream(zip.getEntry("AndroidManifest.xml")).use { AndroidManifestParser.parse(it) }
                    }
                PackageMeta(
                    pkgName = manifest.packageName,
                    versionName = manifest.versionName!!,
                    versionCode = manifest.versionCode!!.toLong(),
                    features = manifest.usesFeatures.mapNotNull { it.name },
                    metadata = manifest.application!!.metaData.associate { it.name to (it.value ?: "") },
                    label = manifest.application.label,
                    signatureHash = null,
                )
            } else {
                val info = PackageTools.getPackageInfo(file.toPath())
                val bundle = info.applicationInfo.metaData
                PackageMeta(
                    pkgName = info.packageName,
                    versionName = info.versionName,
                    versionCode = info.versionCode.toLong(),
                    features = info.reqFeatures.orEmpty().mapNotNull { it.name },
                    metadata = bundle.keySet().associateWith { bundle.get(it)?.toString() ?: "" },
                    label = info.applicationInfo.nonLocalizedLabel?.toString(),
                    signatureHash = PackageTools.getSignatureHash(info),
                )
            }

        val pkg = meta.pkgName
        require(PackageTools.EXTENSION_FEATURE in meta.features) { "Ce fichier n'est pas une extension Tachiyomi/Mihon" }
        val libVersion = meta.versionName.substringBeforeLast('.').toDoubleOrNull() ?: 0.0
        require(libVersion in LIB_VERSION_MIN..LIB_VERSION_MAX) {
            "Version de lib $libVersion non supportée ($LIB_VERSION_MIN à $LIB_VERSION_MAX)"
        }
        val classNames =
            meta.metadata[PackageTools.METADATA_SOURCE_CLASS]!!
                .split(";")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { if (it.startsWith(".")) pkg + it else it }
        val nsfw =
            (meta.metadata[PackageTools.METADATA_CONTENT_WARNING]?.toIntOrNull() ?: 0) > 0 ||
                meta.metadata[PackageTools.METADATA_NSFW] == "1"
        val name =
            meta.metadata[PackageTools.METADATA_NAME]
                ?: meta.label?.substringAfter("Tachiyomi: ")
                ?: pkg

        setStep(pkg, InstallStep.Converting)
        val jarName = "$pkg-v${meta.versionName}.jar"
        val jarFile = File(root, jarName)

        // unload previous version
        val previous = _installed.value.find { it.info.pkgName == pkg }
        if (previous != null) unload(previous)

        jarFile.delete()
        if (isJar) {
            file.copyTo(jarFile, overwrite = true)
            runCatching {
                ZipFile.builder().setFile(file).get().use { zip ->
                    cacheIcon(pkg, ResourceArscIconParser.extractIcon(zip).readBytes())
                }
            }
        } else {
            PackageTools.dex2jar(file.toPath(), jarFile.toPath())
            extractAssetsFromApk(file, jarFile)
            extractApkIcon(file, pkg)
        }
        file.delete()
        if (iconUrl != null && !iconFile(pkg).exists()) {
            runCatching { download(iconUrl, iconFile(pkg)) }
        }

        setStep(pkg, InstallStep.Loading)
        val sources = loadSourcesFromJar(jarFile, classNames)
        val langs = sources.map { it.lang }.toSet()
        val info =
            InstalledExtensionInfo(
                pkgName = pkg,
                name = name,
                versionName = meta.versionName,
                versionCode = meta.versionCode,
                libVersion = libVersion.toString(),
                lang = if (langs.size == 1) langs.first() else "all",
                isNsfw = nsfw,
                jarName = jarName,
                classNames = classNames,
                signatureHash = meta.signatureHash,
                storeIndexUrl = storeIndexUrl,
                iconUrl = iconUrl,
                sources =
                    sources.map { src ->
                        ExtensionSourceInfo(
                            id = src.id,
                            name = src.name,
                            lang = src.lang,
                            baseUrl = storeSources.find { it.id == src.id }?.baseUrl ?: "",
                        )
                    },
            )
        // remove old jar if name changed
        if (previous != null && previous.info.jarName != jarName) File(root, previous.info.jarName).delete()

        sourceManager.register(sources, pkg)
        val ext = InstalledExtension(info = info, sources = sources)
        _installed.update { (it.filterNot { e -> e.info.pkgName == pkg } + ext).withUpdateFlags(_available.value) }
        persistInstalled()

        if (storeIndexUrl == null && !isTrusted(info)) {
            // Manually installed: ask for trust next start-up only if not explicitly trusted now.
            trusted = trusted + trustKey(info)
            writeJson(trustedFile, trusted)
        }
    }

    fun uninstall(pkgName: String) {
        scope.launch {
            mutex.withLock {
                val ext = _installed.value.find { it.info.pkgName == pkgName }
                if (ext != null) {
                    unload(ext)
                    File(root, ext.info.jarName).delete()
                }
                _untrusted.update { list -> list.filterNot { it.pkgName == pkgName } }
                _installed.update { list -> list.filterNot { it.info.pkgName == pkgName } }
                iconFile(pkgName).delete()
                persistInstalled()
            }
        }
    }

    private fun unload(ext: InstalledExtension) {
        sourceManager.unregisterPackage(ext.info.pkgName)
        classLoaders.remove(File(root, ext.info.jarName).absolutePath)?.close()
    }

    private fun persistInstalled() {
        val infos = _installed.value.map { it.info } + _untrusted.value
        writeJson(installedFile, infos.distinctBy { it.pkgName })
    }

    // ---------------------------------------------------------------- icons

    fun iconFile(pkgName: String) = File(CoreConfig.extensionIconsRoot, "$pkgName.png")

    private fun cacheIcon(
        pkg: String,
        bytes: ByteArray,
    ) {
        iconFile(pkg).apply { parentFile.mkdirs() }.writeBytes(bytes)
    }

    private fun extractApkIcon(
        apk: File,
        pkg: String,
    ) {
        try {
            val data =
                ApkFile(apk).use { parsed ->
                    parsed.allIcons
                        .filterIsInstance<Icon>()
                        .mapNotNull { icon -> icon.data?.let { it to icon.density } }
                        .maxByOrNull { it.second }
                        ?.first
                }
            if (data != null) cacheIcon(pkg, data)
        } catch (e: Exception) {
            logger.warn(e) { "Failed to extract icon of $pkg" }
        }
    }

    // ---------------------------------------------------------------- helpers

    private suspend fun download(
        url: String,
        target: File,
    ) {
        target.parentFile.mkdirs()
        network.client.newCall(GET(url, cache = CacheControl.FORCE_NETWORK)).await().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} pour $url")
            response.body.byteStream().use { input -> target.outputStream().buffered().use { input.copyTo(it) } }
        }
    }

    /** Android extensions may ship assets (e.g. JS files); copy them into the jar so getResource works. */
    private fun extractAssetsFromApk(
        apk: File,
        jar: File,
    ) {
        val assets = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(apk.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name.startsWith("assets/") && !entry.isDirectory) {
                    assets += entry.name to zip.readBytes()
                }
                entry = zip.nextEntry
            }
        }
        val tmp = File(jar.parentFile, jar.nameWithoutExtension + "_tmp.jar")
        ZipInputStream(jar.inputStream().buffered()).use { input ->
            ZipOutputStream(tmp.outputStream().buffered()).use { output ->
                var entry = input.nextEntry
                while (entry != null) {
                    if (!entry.name.startsWith("META-INF/")) {
                        output.putNextEntry(ZipEntry(entry.name))
                        input.copyTo(output)
                        output.closeEntry()
                    }
                    entry = input.nextEntry
                }
                assets.forEach { (name, bytes) ->
                    output.putNextEntry(ZipEntry(name))
                    output.write(bytes)
                    output.closeEntry()
                }
            }
        }
        jar.delete()
        tmp.renameTo(jar)
    }

    private inline fun <reified T> readJson(file: File): T? =
        try {
            if (file.exists()) json.decodeFromString<T>(file.readText()) else null
        } catch (e: Exception) {
            logger.error(e) { "Failed to read ${file.name}" }
            null
        }

    private inline fun <reified T> writeJson(
        file: File,
        value: T,
    ) {
        file.parentFile.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(value))
        tmp.renameTo(file)
    }

    private data class PackageMeta(
        val pkgName: String,
        val versionName: String,
        val versionCode: Long,
        val features: List<String>,
        val metadata: Map<String, String>,
        val label: String?,
        val signatureHash: String?,
    )

    companion object {
        const val LIB_VERSION_MIN = 1.2
        const val LIB_VERSION_MAX = 1.6

        const val DEFAULT_STORE_HINT = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json"
    }
}
