package komikku.desktop.ui.screens.more

import eu.kanade.tachiyomi.source.online.HttpSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import komikku.desktop.AppContainer
import komikku.desktop.core.webview.CEFManager
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.components.BackButton
import komikku.desktop.ui.components.LocalWindowActions
import komikku.desktop.ui.components.TooltipIconButton
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.webview.BrowserView
import komikku.desktop.ui.webview.OffscreenBrowser
import kotlinx.coroutines.withTimeout

/**
 * Embedded Chromium, rendered off-screen inside the window. Mostly used to pass Cloudflare or log in to a site:
 * cookies are copied to the extensions' HTTP client when leaving the screen.
 */
@Composable
fun WebViewScreen(
    url: String,
    sourceId: Long?,
) {
    var browser by remember { mutableStateOf<OffscreenBrowser?>(null) }
    // The browser must be destroyed with the screen, even if it was created after the first composition.
    val holder = remember { arrayOfNulls<OffscreenBrowser>(1) }
    DisposableEffect(Unit) {
        onDispose {
            holder[0]?.let {
                OffscreenBrowser.copyCookiesToHttpClient()
                it.dispose()
                AppMessages.show("Cookies de la WebView enregistrés")
            }
        }
    }
    WebViewContent(
        initialUrl = url,
        browser = browser,
        create = {
            // Like Mihon: the WebView of a source uses the User-Agent the source sends, so cookies match its requests.
            val sourceUa =
                sourceId?.let { id ->
                    runCatching { (AppContainer.sourceManager.get(id) as? HttpSource)?.headers?.get("User-Agent") }.getOrNull()
                }
            OffscreenBrowser.create(url, userAgent = sourceUa).also {
                holder[0] = it
                browser = it
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebViewContent(
    initialUrl: String,
    browser: OffscreenBrowser?,
    create: suspend () -> OffscreenBrowser,
    titleOverride: String? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val navigator = LocalNavigator.current
    val window = LocalWindowActions.current
    var error by remember { mutableStateOf<String?>(null) }
    val downloadProgress by CEFManager.downloadProgress.collectAsState()
    val webViewEnabled by AppContainer.prefs.webViewEnabled.flow.collectAsState()

    LaunchedEffect(initialUrl, webViewEnabled) {
        if (!webViewEnabled) {
            error = "La WebView intégrée est désactivée dans les paramètres réseau."
            return@LaunchedEffect
        }
        if (browser != null) return@LaunchedEffect
        try {
            // The first use downloads Chromium (~250 MB).
            withTimeout(15 * 60_000) { create() }
        } catch (e: Throwable) {
            error = e.message ?: e.javaClass.simpleName
        }
    }

    val currentUrl = browser?.url ?: initialUrl
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = { BackButton { navigator.pop() } },
                    title = {
                        Column {
                            Text(titleOverride ?: browser?.title ?: initialUrl, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(currentUrl, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    },
                    actions = {
                        TooltipIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Page précédente", enabled = browser?.canGoBack == true) {
                            browser?.goBack()
                        }
                        TooltipIconButton(Icons.AutoMirrored.Filled.ArrowForward, "Page suivante", enabled = browser?.canGoForward == true) {
                            browser?.goForward()
                        }
                        TooltipIconButton(Icons.Default.Refresh, "Recharger") { browser?.reload() }
                        TooltipIconButton(Icons.AutoMirrored.Filled.OpenInNew, "Ouvrir dans le navigateur") { window.openInBrowser(currentUrl) }
                    },
                )
                if (browser?.loading == true) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            footer?.invoke()
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val b = browser
                when {
                    error != null ->
                        Column(Modifier.width(520.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("WebView indisponible", style = MaterialTheme.typography.titleMedium)
                            Text(error!!, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
                            Button(onClick = { window.openInBrowser(currentUrl) }) { Text("Ouvrir dans le navigateur système") }
                        }
                    b == null ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (downloadProgress in 0..99) {
                                Text("Téléchargement de Chromium (première utilisation) : $downloadProgress %")
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(progress = { downloadProgress / 100f }, modifier = Modifier.width(320.dp))
                            } else {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(8.dp))
                                Text("Démarrage de la WebView…")
                            }
                        }
                    else -> BrowserView(b, Modifier.fillMaxSize())
                }
            }
        }
    }
}
