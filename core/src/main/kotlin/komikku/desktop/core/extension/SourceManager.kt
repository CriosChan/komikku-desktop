package komikku.desktop.core.extension

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/** Registry of every source currently loaded (extensions + built-in). */
class SourceManager {
    private val sources = ConcurrentHashMap<Long, Source>()
    private val sourcePackages = ConcurrentHashMap<Long, String>()
    private val stubs = ConcurrentHashMap<Long, StubSource>()

    private val _catalogueSources = MutableStateFlow<List<CatalogueSource>>(emptyList())
    val catalogueSources: StateFlow<List<CatalogueSource>> = _catalogueSources.asStateFlow()

    /** Names of sources known from the database, used for stubs when the extension is missing. */
    var knownSourceNames: (Long) -> String? = { null }

    fun register(
        list: List<Source>,
        pkgName: String?,
    ) {
        list.forEach {
            sources[it.id] = it
            if (pkgName != null) sourcePackages[it.id] = pkgName
            stubs.remove(it.id)
        }
        publish()
    }

    fun unregisterPackage(pkgName: String) {
        sourcePackages.filterValues { it == pkgName }.keys.forEach {
            sources.remove(it)
            sourcePackages.remove(it)
        }
        publish()
    }

    private fun publish() {
        _catalogueSources.value =
            sources.values
                .filterIsInstance<CatalogueSource>()
                .sortedWith(compareBy({ it.lang }, { it.name.lowercase() }))
    }

    fun get(id: Long): Source? = sources[id]

    fun packageOf(id: Long): String? = sourcePackages[id]

    fun getOrStub(id: Long): Source = sources[id] ?: stubs.getOrPut(id) { StubSource(id, knownSourceNames(id)) }

    fun isInstalled(id: Long) = sources.containsKey(id)
}

class SourceNotInstalledException(
    val sourceName: String,
) : Exception("Source non installée : $sourceName")

class StubSource(
    override val id: Long,
    private val knownName: String?,
) : Source {
    override val name: String get() = knownName ?: id.toString()
    override val lang: String = ""
    override val supportsLatest: Boolean = false

    private fun notInstalled(): Nothing = throw SourceNotInstalledException(name)

    override fun getFilterList(): FilterList = FilterList()

    override suspend fun getPopularManga(page: Int): MangasPage = notInstalled()

    override suspend fun getLatestUpdates(page: Int): MangasPage = notInstalled()

    override suspend fun getSearchManga(
        page: Int,
        query: String,
        filters: FilterList,
    ): MangasPage = notInstalled()

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = notInstalled()

    override suspend fun getPageList(chapter: SChapter): List<Page> = notInstalled()

    override fun toString(): String = name
}
