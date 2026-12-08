package komikku.desktop.core

import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl
import java.io.File

/**
 * Runtime configuration of the core layer. The desktop app owns persistence and pushes
 * values here; the core only reads them.
 */
object CoreConfig {
    // Directories
    lateinit var dataRoot: File
        private set
    val extensionsRoot: File get() = File(dataRoot, "extensions")
    val extensionIconsRoot: File get() = File(extensionsRoot, "icon")
    val cacheRoot: File get() = File(dataRoot, "cache")
    val binRoot: File get() = File(dataRoot, "bin")

    fun init(root: File) {
        dataRoot = root
        listOf(dataRoot, extensionsRoot, extensionIconsRoot, cacheRoot, binRoot).forEach { it.mkdirs() }
    }

    // FlareSolverr (optional external Cloudflare solver)
    val flareSolverrEnabled = MutableStateFlow(false)
    val flareSolverrUrl = MutableStateFlow("http://localhost:8191")
    val flareSolverrTimeout = MutableStateFlow(60)
    val flareSolverrSessionName = MutableStateFlow("komikku")
    val flareSolverrSessionTtl = MutableStateFlow(15)
    val flareSolverrAsResponseFallback = MutableStateFlow(false)

    // Built-in WebView (JCEF) used to solve Cloudflare and by extensions that need a WebView
    val webViewEnabled = MutableStateFlow(true)

    // SOCKS proxy
    val socksProxyEnabled = MutableStateFlow(false)
    val socksProxyVersion = MutableStateFlow(5)
    val socksProxyHost = MutableStateFlow("")
    val socksProxyPort = MutableStateFlow("")

    // DNS over HTTPS provider id (see DohProviders), -1 = disabled
    val dohProvider = MutableStateFlow(-1)

    fun buildSocksProxyUrl(): String? {
        if (!socksProxyEnabled.value) return null
        val scheme =
            when (socksProxyVersion.value) {
                4 -> "socks4"
                else -> "socks5"
            }
        val port = socksProxyPort.value.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val host =
            runCatching {
                HttpUrl.Builder().scheme("http").host(socksProxyHost.value.trim()).build().host
            }.getOrNull() ?: return null
        return "$scheme://$host:$port"
    }

    /** Called when the user agent changes so that cached source instances get rebuilt. */
    @Volatile
    var onUserAgentChanged: () -> Unit = {}
}
