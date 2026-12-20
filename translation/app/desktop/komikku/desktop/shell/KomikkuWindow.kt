package komikku.desktop.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.LocalSystemTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.SystemTheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.desktopConfiguration
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.rememberWindowState
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.NavigatorDisposeBehavior
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.ThemeMode
import eu.kanade.presentation.components.AppStateBanners
import eu.kanade.presentation.theme.TachiyomiTheme
import eu.kanade.presentation.util.DefaultNavigatorScreenTransition
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.more.OnboardingScreen
import tachiyomi.presentation.core.components.material.DesktopRefreshShortcut
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.util.collectAsState
import androidx.compose.runtime.collectAsState as collectAsStateCompose
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import uy.kohesive.injekt.Injekt
import javax.swing.SwingUtilities
import uy.kohesive.injekt.api.get

/** The Android locals Komikku's screens read (an Activity provides them on Android). */
// LocalSystemTheme is Compose-internal: fine, the app ships the exact Compose version it is built with
@OptIn(InternalComposeUiApi::class)
@Composable
fun ProvideAndroidLocals(content: @Composable () -> Unit) {
    val view = remember { android.view.View(app) }
    // Light/dark setting (AppCompatDelegate's night mode on Android): what isSystemInDarkTheme() answers
    val uiPreferences = remember { Injekt.get<UiPreferences>() }
    val themeMode by uiPreferences.themeMode.collectAsState()
    val systemTheme = when (themeMode) {
        ThemeMode.LIGHT -> SystemTheme.Light
        ThemeMode.DARK -> SystemTheme.Dark
        else -> LocalSystemTheme.current
    }
    CompositionLocalProvider(LocalSystemTheme provides systemTheme) {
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
}

/** TachiyomiTheme following the theme settings live (Android recreates the activity when they change). */
@Composable
private fun DesktopTheme(content: @Composable () -> Unit) {
    val uiPreferences = remember { Injekt.get<UiPreferences>() }
    val appTheme by uiPreferences.appTheme.collectAsState()
    val amoled by uiPreferences.themeDarkAmoled.collectAsState()
    TachiyomiTheme(appTheme = appTheme, amoled = amoled, content = content)
}

/**
 * Error caught while composing/laying out/drawing the window. Like Android relaunching into CrashActivity, the window
 * is recreated (its scene can't be trusted after that) and opens on Komikku's crash screen.
 */
object DesktopWindowCrash {
    var crash by mutableStateOf<Throwable?>(null)
    var generation by mutableIntStateOf(0)

    private val recent = ArrayDeque<Long>()

    fun report(throwable: Throwable) {
        logcat(LogPriority.ERROR, throwable) { "Uncaught error in the window" }
        val now = System.currentTimeMillis()
        synchronized(recent) {
            recent.addLast(now)
            while (recent.isNotEmpty() && now - recent.first() > 5_000) recent.removeFirst()
            if (recent.size > 3) {
                // Even the crash screen fails: don't loop
                System.err.println("Komikku keeps crashing, exiting")
                throwable.printStackTrace()
                kotlin.system.exitProcess(1)
            }
        }
        SwingUtilities.invokeLater {
            crash = throwable
            generation++
        }
    }
}

@Composable
fun ApplicationScope.KomikkuWindow(onCloseRequest: () -> Unit) {
    val kiosk = LaunchOptions.fullscreen
    val screen = remember { LaunchOptions.screenBounds() }
    val windowState =
        if (kiosk) {
            // gamescope: covers the screen at (0,0), nothing else would place or size it
            rememberWindowState(
                size = DpSize(screen.width.dp, screen.height.dp),
                position = androidx.compose.ui.window.WindowPosition(screen.x.dp, screen.y.dp),
            )
        } else {
            rememberWindowState(size = initialWindowSize())
        }
    CompositionLocalProvider(
        LocalWindowExceptionHandlerFactory provides WindowExceptionHandlerFactory {
            WindowExceptionHandler(DesktopWindowCrash::report)
        },
    ) {
        key(DesktopWindowCrash.generation) {
            Window(
                onCloseRequest = onCloseRequest,
                title = "Komikku",
                icon = androidx.compose.ui.res.painterResource("icon.png"),
                state = windowState,
                undecorated = kiosk,
                resizable = !kiosk,
                // F5: refresh the current screen (what pull-to-refresh does on a touch screen)
                onPreviewKeyEvent = { event ->
                    event.type == KeyEventType.KeyDown && event.key == Key.F5 && DesktopRefreshShortcut.refresh()
                },
                onKeyEvent = KeyNav::onUnconsumedKey,
            ) {
                DesktopActivities.window = window
                val gamepad by remember { DesktopGamepad.enabled.changes() }.collectAsStateCompose(DesktopGamepad.enabled.get())
                DisposableEffect(window, gamepad) {
                    if (gamepad) DesktopGamepad.start(window)
                    onDispose { DesktopGamepad.stop() }
                }
                ProvideAndroidLocals {
                    DesktopTheme {
                        KeyNavigationRoot { MainContent(crash = DesktopWindowCrash.crash) }
                    }
                }
            }
        }
    }
}

/** 1280×860, shrunk to fit the screen's usable area (small laptop screens, handhelds). */
private fun initialWindowSize(): DpSize {
    val bounds = runCatching {
        val env = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
        val scale = env.defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX.toFloat()
        env.maximumWindowBounds.let { DpSize((it.width / scale).dp, (it.height / scale).dp) }
    }.getOrNull()
    val width = bounds?.width?.let { minOf(1280.dp, it * 0.95f) } ?: 1280.dp
    val height = bounds?.height?.let { minOf(860.dp, it * 0.95f) } ?: 860.dp
    return DpSize(width, height)
}

/** What MainActivity composes: banners, then the Voyager navigator starting at HomeScreen. */
@Composable
private fun MainContent(crash: Throwable?) {
    val preferences = remember { Injekt.get<BasePreferences>() }
    val downloadCache = remember { Injekt.get<DownloadCache>() }
    val downloadOnly by preferences.downloadedOnly.collectAsState()
    val incognito by preferences.incognitoMode.collectAsState()
    val indexing by downloadCache.isInitializing.collectAsStateCompose()

    Navigator(
        screen = crash?.let(::DesktopCrashScreen) ?: HomeScreen,
        disposeBehavior = NavigatorDisposeBehavior(disposeNestedNavigators = false, disposeSteps = true),
    ) { navigator ->
        LaunchedEffect(navigator) {
            DesktopActivities.navigator = navigator
            // Reset Incognito Mode on relaunch
            preferences.incognitoMode.set(false)
            if (crash == null && !preferences.shownOnboardingFlow.get() && navigator.lastItem !is OnboardingScreen) {
                navigator.push(OnboardingScreen())
            }
        }
        // Back (Esc, gamepad B): Voyager only handles it on Android. Registered before the screens' own handlers,
        // which therefore get it first (selection mode, search…).
        androidx.activity.compose.BackHandler(enabled = navigator.canPop) { navigator.pop() }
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
                DesktopNotificationsOverlay()
            }
        }
        // Data of the first desktop app, offered once onboarding is done
        if (crash == null && navigator.lastItem !is OnboardingScreen) LegacyImportDialog()
    }
}
