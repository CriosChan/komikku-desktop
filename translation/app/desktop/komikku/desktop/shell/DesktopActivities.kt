package komikku.desktop.shell

import android.content.Intent
import cafe.adriel.voyager.navigator.Navigator
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI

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
            component == WebViewActivity::class.java.name -> {
                intent.getStringExtra("url_key")?.let(::browse)
            }
            intent.action == Intent.ACTION_VIEW && intent.data != null -> browse(intent.data.toString())
            intent.action == Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getStringExtra(Intent.EXTRA_STREAM)
                if (text != null) copy(text)
            }
            else -> logcat(LogPriority.WARN) { "No desktop handler for $intent" }
        }
    }

    private fun openReader(intent: Intent) {
        val mangaId = intent.getLongExtra("manga", -1).takeIf { it != -1L } ?: return
        val chapterId = intent.getLongExtra("chapter", -1).takeIf { it != -1L } ?: return
        val page = intent.getIntExtra("page", -1).takeIf { it != -1 }
        ReaderLauncher.open(mangaId, chapterId, page)
    }

    fun browse(url: String) {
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
