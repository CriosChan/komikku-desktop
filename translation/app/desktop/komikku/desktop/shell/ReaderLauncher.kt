package komikku.desktop.shell

import eu.kanade.tachiyomi.ui.reader.ReaderScreen

/** Opens the reader (ReaderActivity intents) on top of the main navigator. */
object ReaderLauncher {
    fun open(mangaId: Long, chapterId: Long, page: Int?) {
        val navigator = DesktopActivities.navigator ?: return
        if (navigator.lastItem is ReaderScreen) navigator.pop()
        navigator.push(ReaderScreen(mangaId, chapterId, page))
    }
}
