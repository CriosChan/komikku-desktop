package komikku.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.dp
import coil3.compose.setSingletonImageLoaderFactory
import komikku.desktop.AppContainer
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.components.LocalWindowActions
import komikku.desktop.ui.components.WindowActions
import komikku.desktop.ui.nav.LocalNavEntry
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Navigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.nav.Tab
import komikku.desktop.ui.screens.browse.BrowseScreen
import komikku.desktop.ui.screens.browse.BrowseSourceScreen
import komikku.desktop.ui.screens.browse.GlobalSearchScreen
import komikku.desktop.ui.screens.browse.SourcePreferencesScreen
import komikku.desktop.ui.screens.history.HistoryScreen
import komikku.desktop.ui.screens.library.LibraryScreen
import komikku.desktop.ui.screens.manga.MangaScreen
import komikku.desktop.ui.screens.more.AboutScreen
import komikku.desktop.ui.screens.more.CategoriesScreen
import komikku.desktop.ui.screens.more.DownloadsScreen
import komikku.desktop.ui.screens.more.MoreScreen
import komikku.desktop.ui.screens.more.StatisticsScreen
import komikku.desktop.ui.screens.more.WebViewScreen
import komikku.desktop.ui.screens.reader.ReaderScreen
import komikku.desktop.ui.screens.settings.SettingsScreen
import komikku.desktop.ui.screens.updates.UpdatesScreen
import komikku.desktop.ui.theme.KomikkuTheme
import komikku.desktop.ui.components.focusRing
import komikku.desktop.ui.components.KeyNav
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalFocusManager

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AppShell(windowActions: WindowActions) {
    setSingletonImageLoaderFactory { AppContainer.imageLoader }
    val navigator = remember { Navigator() }

    KomikkuTheme(AppContainer.prefs) {
        val focusManager = LocalFocusManager.current
        val rootFocus = remember { FocusRequester() }
        DisposableEffect(navigator, focusManager) {
            KeyNav.unhandled = { e ->
                when {
                    KeyNav.moveFocus(e, focusManager, KeyNav.mainHasFocus, rootFocus) -> true
                    e.type == KeyEventType.KeyDown && e.key == Key.Escape && navigator.canPop -> navigator.pop()
                    else -> false
                }
            }
            onDispose { KeyNav.unhandled = null }
        }
        CompositionLocalProvider(
            LocalNavigator provides navigator,
            LocalWindowActions provides windowActions,
        ) {
            Surface(
                Modifier
                    .fillMaxSize()
                    .onFocusChanged { KeyNav.mainHasFocus = it.hasFocus }
                    .focusRequester(rootFocus)
                    .focusRing()
                    .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { KeyNav.onPointerPress() }
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.isAltPressed && e.key == Key.DirectionLeft) navigator.pop() else false
                    }.onPointerEvent(PointerEventType.Press) { event ->
                        if (event.button == PointerButton.Back) navigator.pop()
                    },
                color = MaterialTheme.colorScheme.background,
            ) {
                val entry = navigator.current
                val isReader = entry.route is Route.Reader
                Row(Modifier.fillMaxSize()) {
                    if (!isReader) AppNavigationRail(navigator)
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        CompositionLocalProvider(LocalNavEntry provides entry) {
                            androidx.compose.runtime.key(entry.id) { RouteContent(entry.route) }
                        }
                        SnackbarHost(AppMessages.host, Modifier.align(Alignment.BottomCenter).padding(16.dp))
                    }
                }
                komikku.desktop.ui.components.FilePickerHost()
            }
        }
    }
}

@Composable
private fun RouteContent(route: Route) {
    when (route) {
        is Route.Root ->
            when (route.tab) {
                Tab.Library -> LibraryScreen()
                Tab.Updates -> UpdatesScreen()
                Tab.History -> HistoryScreen()
                Tab.Browse -> BrowseScreen()
                Tab.More -> MoreScreen()
            }
        is Route.MangaDetails -> MangaScreen(route.mangaId)
        is Route.BrowseSource -> BrowseSourceScreen(route)
        is Route.GlobalSearch -> GlobalSearchScreen(route)
        is Route.Reader -> ReaderScreen(route.mangaId, route.chapterId)
        Route.Downloads -> DownloadsScreen()
        Route.Categories -> CategoriesScreen()
        is Route.Settings -> SettingsScreen(route.section)
        is Route.SourcePreferences -> SourcePreferencesScreen(route.sourceId)
        Route.Statistics -> StatisticsScreen()
        Route.About -> AboutScreen()
        is Route.WebView -> WebViewScreen(route.url, route.sourceId)
        is Route.TrackerLogin -> komikku.desktop.ui.screens.track.TrackerLoginScreen(route.trackerId)
    }
}

@Composable
private fun AppNavigationRail(navigator: Navigator) {
    val updateProgress by AppContainer.libraryUpdater.progress.collectAsState()
    val downloads by AppContainer.downloadManager.queue.collectAsState()
    val extUpdates by AppContainer.extensionManager.installed.collectAsState()
    val extUpdateCount = extUpdates.count { it.hasUpdate }

    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxHeight(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            Tab.entries.forEach { tab ->
                val selected = navigator.currentTab == tab
                val (filled, outlined) = tab.icons()
                val badge: String? =
                    when (tab) {
                        Tab.Updates -> if (updateProgress.running) "…" else null
                        Tab.Browse -> extUpdateCount.takeIf { it > 0 }?.toString()
                        Tab.More -> downloads.size.takeIf { it > 0 }?.toString()
                        else -> null
                    }
                NavigationRailItem(
                    selected = selected,
                    onClick = {
                        if (selected && navigator.canPop) navigator.selectTab(tab) else navigator.selectTab(tab)
                    },
                    icon = {
                        BadgedBox(badge = { if (badge != null) androidx.compose.material3.Badge { Text(badge) } }) {
                            Icon(if (selected) filled else outlined, tab.label, Modifier.size(24.dp))
                        }
                    },
                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                    alwaysShowLabel = true,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
    }
}

private fun Tab.icons(): Pair<ImageVector, ImageVector> =
    when (this) {
        Tab.Library -> Icons.Filled.CollectionsBookmark to Icons.Outlined.CollectionsBookmark
        Tab.Updates -> Icons.Filled.NewReleases to Icons.Outlined.NewReleases
        Tab.History -> Icons.Filled.History to Icons.Outlined.History
        Tab.Browse -> Icons.Filled.Explore to Icons.Outlined.Explore
        Tab.More -> Icons.Filled.MoreHoriz to Icons.Outlined.MoreHoriz
    }
