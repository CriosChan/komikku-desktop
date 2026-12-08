import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.online.HttpSource
import komikku.desktop.core.CoreBootstrap
import komikku.desktop.core.extension.ExtensionManager
import komikku.desktop.core.extension.SourceManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import kotlin.system.exitProcess

/**
 * End-to-end check of the extension runtime, without UI:
 * add a store, install one extension, list popular manga, fetch details, chapters, pages and one image.
 *
 * ./gradlew :core:smoke -PsmokeArgs="/tmp/komikku-smoke eu.kanade.tachiyomi.extension.en.mangadex"
 */
fun main(args: Array<String>): Unit =
    runBlocking {
        val root = File(args.getOrElse(0) { "/tmp/komikku-smoke" })
        val wanted = args.getOrElse(1) { "eu.kanade.tachiyomi.extension.all.mangadex" }
        CoreBootstrap.start(root)
        val em = Injekt.get<ExtensionManager>()
        val sm = Injekt.get<SourceManager>()
        em.init()
        if (em.stores.value.isEmpty()) {
            em.addStore(ExtensionManager.DEFAULT_STORE_HINT)
            repeat(60) { if (em.stores.value.isEmpty() && em.lastError.value == null) delay(500) }
        }
        println("stores=" + em.stores.value.map { it.name + " legacy=" + it.isLegacy })
        println("error=" + em.lastError.value)
        em.refreshAvailable()
        println("available=" + em.available.value.size)
        val target =
            em.available.value.firstOrNull { it.pkgName == wanted }
                ?: em.available.value.first { it.pkgName.contains(wanted) }
        if (em.installed.value.none { it.info.pkgName == target.pkgName }) {
            em.install(target)
            delay(500)
            while (em.installSteps.value.isNotEmpty()) delay(300)
        }
        println("installed=" + em.installed.value.map { it.info.name + " " + it.info.versionName + " err=" + it.loadError })
        println("error=" + em.lastError.value)
        val src = sm.catalogueSources.value.first() as CatalogueSource
        println("source=${src.name} ${src.lang} id=${src.id}")
        val page = src.getPopularManga(1)
        println("popular: " + page.mangas.take(5).map { it.title })
        val manga = page.mangas.first()
        val upd = src.getMangaUpdate(manga, emptyList(), true, true)
        println("details: ${upd.manga.title} author=${upd.manga.author} chapters=${upd.chapters.size}")
        val ch = upd.chapters.first()
        val pages = src.getPageList(ch)
        println("pages=${pages.size} first=${pages.firstOrNull()?.let { it.imageUrl ?: it.url }}")
        if (src is HttpSource && pages.isNotEmpty()) {
            val p = pages.first()
            if (p.imageUrl == null) p.imageUrl = src.getImageUrl(p)
            src.getImage(p).use { println("image: ${it.code} ${it.header("Content-Type")} ${it.body.bytes().size} bytes") }
        }
        exitProcess(0) as Unit
    }
