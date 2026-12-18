package komikku.desktop.shell.webview

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.kevinnzou.web.AccompanistWebViewClient
import com.kevinnzou.web.WebView
import com.kevinnzou.web.rememberWebViewState
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import eu.kanade.tachiyomi.util.system.toast
import exh.md.utils.MdUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.presentation.core.components.material.Scaffold
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import komikku.desktop.shell.app
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities

/**
 * OAuth logins (MyAnimeList, AniList, Shikimori, Bangumi, MangaDex): Komikku opens the authorization page in the
 * browser and Android sends the komikku://…-auth redirect back to an activity. A desktop browser can't hand that
 * redirect to the app, so the page opens in the embedded Chromium and the redirect is caught there.
 */
object OAuthLogin {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val redirectSchemes = setOf("komikku", "mihon", "tachiyomisy")

    /** Trackers whose authorization URL doesn't name its redirect (registered with the app's client id). */
    private val trackerHosts = setOf("anilist.co", "myanimelist.net", "shikimori.one", "shikimori.io", "bgm.tv")

    /** Authorization pages whose redirect only the app understands. */
    fun isAuthorizationPage(uri: Uri): Boolean {
        if (uri.scheme != "https") return false
        val redirect = uri.getQueryParameter("redirect_uri")
        if (redirect != null) return redirect.substringBefore(':') in redirectSchemes
        return uri.host in trackerHosts && uri.path.orEmpty().substringAfterLast('/') == "authorize"
    }

    fun isRedirect(uri: Uri) = uri.scheme in redirectSchemes && uri.host.orEmpty().endsWith("-auth")

    /** Same as TrackLoginActivity / MangaDexLoginActivity. */
    fun handleRedirect(uri: Uri) {
        val data = (uri.encodedQuery?.takeIf { it.isNotBlank() } ?: uri.encodedFragment.orEmpty())
            .split("&")
            .filter { it.isNotBlank() }
            .associate {
                val parts = it.split("=", limit = 2).map(Uri::decode)
                parts[0] to parts.getOrNull(1)
            }
        scope.launch {
            runCatching {
                val trackers = Injekt.get<TrackerManager>()
                when (uri.host) {
                    "anilist-auth" -> data["access_token"]?.let { trackers.aniList.login(it) } ?: trackers.aniList.logout()
                    "bangumi-auth" -> data["code"]?.let { trackers.bangumi.login(it) } ?: trackers.bangumi.logout()
                    "myanimelist-auth" -> data["code"]?.let { trackers.myAnimeList.login(it) } ?: trackers.myAnimeList.logout()
                    "shikimori-auth" -> data["code"]?.let { trackers.shikimori.login(it) } ?: trackers.shikimori.logout()
                    "mangadex-auth" -> {
                        val sourceManager = Injekt.get<SourceManager>()
                        sourceManager.isInitialized.first { it }
                        val mangadex = MdUtil.getEnabledMangaDex(sourceManager = sourceManager)
                        data["code"]?.let { mangadex?.login(it) } ?: mangadex?.logout()
                    }
                    else -> logcat(LogPriority.WARN) { "Unknown OAuth redirect ${uri.host}" }
                }
            }.onFailure { e ->
                logcat(LogPriority.ERROR, e) { "OAuth login failed (${uri.host})" }
                app.toast(e.message)
            }
        }
    }
}

class OAuthLoginScreen(private val url: String) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val state = rememberWebViewState(url)
        val client = remember {
            val done = AtomicBoolean(false)
            object : AccompanistWebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    if (!OAuthLogin.isRedirect(uri)) return false
                    if (done.compareAndSet(false, true)) {
                        OAuthLogin.handleRedirect(uri)
                        SwingUtilities.invokeLater { if (navigator.lastItem === this@OAuthLoginScreen) navigator.pop() }
                    }
                    return true
                }
            }
        }
        Scaffold(
            topBar = {
                AppBar(
                    title = state.pageTitle ?: Uri.parse(url).host,
                    subtitle = state.lastLoadedUrl ?: url,
                    navigateUp = { navigator.pop() },
                    navigationIcon = Icons.Outlined.Close,
                )
            },
        ) { contentPadding ->
            Box(Modifier.padding(contentPadding)) {
                WebView(
                    state = state,
                    modifier = Modifier.fillMaxSize(),
                    client = client,
                    onCreated = { it.setDefaultSettings() },
                    onDispose = { it.destroy() },
                )
            }
        }
    }
}
