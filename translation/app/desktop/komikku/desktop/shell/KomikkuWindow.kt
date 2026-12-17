package komikku.desktop.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.desktopConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.NavigatorDisposeBehavior
import eu.kanade.domain.base.BasePreferences
import eu.kanade.presentation.components.AppStateBanners
import eu.kanade.presentation.theme.TachiyomiTheme
import eu.kanade.presentation.util.DefaultNavigatorScreenTransition
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.more.OnboardingScreen
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.util.collectAsState
import androidx.compose.runtime.collectAsState as collectAsStateCompose
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** The Android locals Komikku's screens read (an Activity provides them on Android). */
@Composable
fun ProvideAndroidLocals(content: @Composable () -> Unit) {
    val view = remember { android.view.View(app) }
    BoxWithConstraints {
        val configuration = desktopConfiguration(maxWidth.value.toInt(), maxHeight.value.toInt(), isSystemInDarkTheme())
        CompositionLocalProvider(
            LocalContext provides app,
            LocalView provides view,
            LocalConfiguration provides configuration,
            content = content,
        )
    }
}

@Composable
fun ApplicationScope.KomikkuWindow(onCloseRequest: () -> Unit) {
    Window(
        onCloseRequest = onCloseRequest,
        title = "Komikku",
        state = rememberWindowState(width = 1280.dp, height = 860.dp),
    ) {
        DesktopActivities.window = window
        ProvideAndroidLocals {
            TachiyomiTheme {
                MainContent()
            }
        }
    }
}

/** What MainActivity composes: banners, then the Voyager navigator starting at HomeScreen. */
@Composable
private fun MainContent() {
    val preferences = remember { Injekt.get<BasePreferences>() }
    val downloadCache = remember { Injekt.get<DownloadCache>() }
    val downloadOnly by preferences.downloadedOnly.collectAsState()
    val incognito by preferences.incognitoMode.collectAsState()
    val indexing by downloadCache.isInitializing.collectAsStateCompose()

    Navigator(
        screen = HomeScreen,
        disposeBehavior = NavigatorDisposeBehavior(disposeNestedNavigators = false, disposeSteps = true),
    ) { navigator ->
        LaunchedEffect(navigator) {
            DesktopActivities.navigator = navigator
            // Reset Incognito Mode on relaunch
            preferences.incognitoMode.set(false)
            if (!preferences.shownOnboardingFlow.get() && navigator.lastItem !is OnboardingScreen) {
                navigator.push(OnboardingScreen())
            }
        }
        Scaffold(
            topBar = {
                AppStateBanners(
                    downloadedOnlyMode = downloadOnly,
                    incognitoMode = incognito,
                    indexing = indexing,
                    restoring = false,
                    syncing = false,
                    updating = false,
                )
            },
        ) { contentPadding ->
            Box {
                DefaultNavigatorScreenTransition(
                    navigator = navigator,
                    modifier = Modifier
                        .padding(contentPadding)
                        .consumeWindowInsets(contentPadding),
                )
            }
        }
    }
}
