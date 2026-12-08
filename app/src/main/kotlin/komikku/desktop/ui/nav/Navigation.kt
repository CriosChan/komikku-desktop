package komikku.desktop.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.concurrent.atomic.AtomicInteger

enum class Tab(
    val label: String,
) {
    Library("Bibliothèque"),
    Updates("Mises à jour"),
    History("Historique"),
    Browse("Parcourir"),
    More("Plus"),
}

sealed interface Route {
    data class Root(
        val tab: Tab,
    ) : Route

    data class MangaDetails(
        val mangaId: Long,
    ) : Route

    data class BrowseSource(
        val sourceId: Long,
        val listing: Listing = Listing.Popular,
        val query: String = "",
    ) : Route {
        enum class Listing { Popular, Latest, Search }
    }

    data class GlobalSearch(
        val query: String,
        val migrateFromMangaId: Long? = null,
    ) : Route

    data class Reader(
        val mangaId: Long,
        val chapterId: Long,
    ) : Route

    data object Downloads : Route

    data object Categories : Route

    data class Settings(
        val section: SettingsSection? = null,
    ) : Route

    data class SourcePreferences(
        val sourceId: Long,
    ) : Route

    data object Statistics : Route

    data object About : Route

    data class TrackerLogin(
        val trackerId: Long,
    ) : Route

    data class WebView(
        val url: String,
        val sourceId: Long? = null,
    ) : Route
}

enum class SettingsSection(
    val label: String,
) {
    Appearance("Apparence"),
    Library("Bibliothèque"),
    Reader("Lecteur"),
    Downloads("Téléchargements"),
    Browse("Parcourir"),
    Network("Réseau"),
    Tracking("Suivi"),
    Sync("Synchronisation"),
    Backup("Sauvegarde et restauration"),
    Data("Données et stockage"),
}

abstract class ScreenModel {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    open fun onDispose() {
        scope.cancel()
    }
}

class NavEntry(
    val route: Route,
) {
    val id: Int = counter.incrementAndGet()
    val models = mutableMapOf<String, ScreenModel>()

    fun dispose() {
        models.values.forEach { it.onDispose() }
        models.clear()
    }

    private companion object {
        val counter = AtomicInteger()
    }
}

class Navigator {
    private val tabEntries = Tab.entries.associateWith { NavEntry(Route.Root(it)) }
    var currentTab by mutableStateOf(Tab.Library)
        private set
    val stack = mutableStateListOf(tabEntries.getValue(Tab.Library))

    val current: NavEntry get() = stack.last()

    fun selectTab(tab: Tab) {
        while (stack.size > 1) stack.removeAt(stack.lastIndex).dispose()
        currentTab = tab
        stack[0] = tabEntries.getValue(tab)
    }

    fun push(route: Route) {
        stack.add(NavEntry(route))
    }

    fun replace(route: Route) {
        if (stack.size > 1) stack.removeAt(stack.lastIndex).dispose()
        stack.add(NavEntry(route))
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex).dispose()
        return true
    }

    val canPop get() = stack.size > 1
}

val LocalNavigator = compositionLocalOf<Navigator> { error("No navigator") }
val LocalNavEntry = compositionLocalOf<NavEntry> { error("No nav entry") }

@Composable
inline fun <reified T : ScreenModel> rememberScreenModel(
    key: String = T::class.qualifiedName!!,
    crossinline factory: () -> T,
): T {
    val entry = LocalNavEntry.current
    return remember(entry.id, key) {
        @Suppress("UNCHECKED_CAST")
        entry.models.getOrPut(key) { factory() } as T
    }
}
