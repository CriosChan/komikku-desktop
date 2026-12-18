package komikku.desktop.shell

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.DesktopPickers
import eu.kanade.tachiyomi.util.system.toast
import cafe.adriel.voyager.navigator.Navigator
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import eu.kanade.tachiyomi.ui.webview.WebViewScreen
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI
import komikku.desktop.shell.webview.OAuthLogin
import komikku.desktop.shell.webview.OAuthLoginScreen
import javax.swing.SwingUtilities

/**
 * Maps the activities Komikku starts with an Intent to what the desktop shows: screens pushed on the main navigator,
 * the system browser, the clipboard…
 */
object DesktopActivities {
    @Volatile
    var navigator: Navigator? = null

    @Volatile
    var window: java.awt.Window? = null

    fun start(intent: Intent) {
        val component = intent.component?.className
        logcat { "startActivity: ${intent.action} $component ${intent.data}" }
        when {
            intent.action == Intent.ACTION_CHOOSER -> {
                @Suppress("DEPRECATION")
                (intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))?.let(::start)
            }
            component == ReaderActivity::class.java.name -> openReader(intent)
            component == "eu.kanade.tachiyomi.crash.CrashActivity" -> CrashLauncher.open(intent)
            component == WebViewActivity::class.java.name -> openWebView(intent)
            intent.action == Intent.ACTION_VIEW && intent.data != null -> view(intent.data!!)
            intent.action == Intent.ACTION_SEND -> share(intent)
            else -> logcat(LogPriority.WARN) { "No desktop handler for $intent" }
        }
    }

    /** WebViewActivity: the same content as a screen, in the embedded Chromium. */
    private fun openWebView(intent: Intent) {
        val url = intent.getStringExtra("url_key") ?: return
        val sourceId = intent.extras?.get("source_key") as? Long
        val title = intent.getStringExtra("title_key")
        SwingUtilities.invokeLater {
            val navigator = navigator ?: return@invokeLater browse(url)
            navigator.push(WebViewScreen(url, title, sourceId))
        }
    }

    private fun openReader(intent: Intent) {
        val mangaId = intent.getLongExtra("manga", -1).takeIf { it != -1L } ?: return
        val chapterId = intent.getLongExtra("chapter", -1).takeIf { it != -1L } ?: return
        val page = intent.getIntExtra("page", -1).takeIf { it != -1 }
        ReaderLauncher.open(mangaId, chapterId, page)
    }

    /** -Dkomikku.desktop.noExternal: never hand anything to the desktop (tests on a virtual display). */
    val noExternal = System.getProperty("komikku.desktop.noExternal") != null

    /** ACTION_VIEW: local files open in their default application, the rest in the browser. */
    private fun view(uri: Uri) {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: return)
            if (noExternal) {
                logcat { "noExternal: would open $file" }
                return
            }
            runCatching { Desktop.getDesktop().open(file) }
                .onFailure { runCatching { ProcessBuilder("xdg-open", file.path).start() } }
        } else {
            when {
                OAuthLogin.isRedirect(uri) -> OAuthLogin.handleRedirect(uri)
                OAuthLogin.isAuthorizationPage(uri) -> SwingUtilities.invokeLater {
                    navigator?.push(OAuthLoginScreen(uri.toString())) ?: browse(uri.toString())
                }
                else -> browse(uri.toString())
            }
        }
    }

    /**
     * ACTION_SEND: a shared file (crash logs, backup, saved page…) is offered to "save as"; shared text (links…)
     * goes to the clipboard.
     */
    private fun share(intent: Intent) {
        @Suppress("DEPRECATION")
        val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        if (stream != null) {
            SwingUtilities.invokeLater { saveCopy(stream) }
            return
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        copy(text)
        app.toast(MR.strings.copied_to_clipboard_plain)
    }

    private fun saveCopy(uri: Uri) {
        val name = (uri.lastPathSegment ?: "komikku").substringAfterLast('/')
        val target = DesktopPickers.saveAs(name) ?: return
        runCatching {
            val input = if (uri.scheme == "file") File(uri.path!!).inputStream() else app.contentResolver.openInputStream(uri)!!
            input.use { src -> target.outputStream().use { src.copyTo(it) } }
        }.onSuccess {
            app.toast(target.path)
        }.onFailure { logcat(LogPriority.ERROR, it) { "Can't save $uri" } }
    }

    fun browse(url: String) {
        if (noExternal) {
            logcat { "noExternal: would browse $url" }
            return
        }
        runCatching { Desktop.getDesktop().browse(URI(url)) }
            .onFailure { e ->
                // xdg-open fallback (Desktop.browse isn't supported on some Linux desktops)
                runCatching { ProcessBuilder("xdg-open", url).start() }
                    .onFailure { logcat(LogPriority.ERROR, e) { "Can't open $url" } }
            }
    }

    fun copy(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}
