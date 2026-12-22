package eu.kanade.tachiyomi.ui.reader.viewer

import android.graphics.PointF
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.InsertPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.math.min

/**
 * Desktop base of the reader viewers: the same item list as Komikku's adapters (pages of the previous chapter,
 * transition, current pages, transition, next pages), rendered by Compose in [Content].
 */
abstract class ComposeViewer(val activity: ReaderActivity) : Viewer {

    /** [ReaderPage]s and [ChapterTransition]s, in reading order. */
    var items by mutableStateOf<List<Any>>(emptyList())
        private set

    var currentChapter: ReaderChapter? = null
        private set

    /** Item at the current position (page or transition). */
    var currentItem: Any? = null
        private set

    /** [keepPosition]: the list was rebuilt around the current item (lazy lists with keys keep it by themselves). */
    data class ScrollRequest(val index: Int, val animate: Boolean, val keepPosition: Boolean = false)

    private val _scrollRequests = MutableSharedFlow<ScrollRequest>(replay = 1, extraBufferCapacity = 4)
    val scrollRequests = _scrollRequests.asSharedFlow()

    private var firstLayout = true

    abstract val config: ViewerConfig

    override fun getView(): View = activity.view

    override fun setChapters(chapters: ViewerChapters) {
        val forceTransition = config.alwaysShowChapterTransition || currentItem is ChapterTransition
        val newItems = mutableListOf<Any>()
        val prevHasMissingChapters = calculateChapterGap(chapters.currChapter, chapters.prevChapter) > 0
        val nextHasMissingChapters = calculateChapterGap(chapters.nextChapter, chapters.currChapter) > 0

        chapters.prevChapter?.pages?.let(newItems::addAll)
        if (prevHasMissingChapters || forceTransition || chapters.prevChapter?.state !is ReaderChapter.State.Loaded) {
            newItems.add(ChapterTransition.Prev(chapters.currChapter, chapters.prevChapter))
        }
        chapters.currChapter.pages?.let(newItems::addAll)
        if (nextHasMissingChapters || forceTransition || chapters.nextChapter?.state !is ReaderChapter.State.Loaded) {
            newItems.add(ChapterTransition.Next(chapters.currChapter, chapters.nextChapter))
        }
        chapters.nextChapter?.pages?.let(newItems::addAll)

        currentChapter = chapters.currChapter
        items = newItems

        if (firstLayout) {
            val pages = chapters.currChapter.pages ?: return
            firstLayout = false
            moveToPage(pages[min(chapters.currChapter.requestedPage, pages.lastIndex)], animate = false)
        } else {
            // Keep the reader on the same item when the list around it changes
            val index = newItems.indexOfItem(currentItem)
            if (index >= 0) _scrollRequests.tryEmit(ScrollRequest(index, animate = false, keepPosition = true))
        }
    }

    override fun moveToPage(page: ReaderPage) = moveToPage(page, animate = true)

    fun moveToPage(page: ReaderPage, animate: Boolean) {
        val index = items.indexOfItem(page)
        if (index != -1) {
            _scrollRequests.tryEmit(ScrollRequest(index, animate))
            if (!animate) onItemShown(index)
        } else {
            // The page is in a chapter that isn't in the list yet: make it current, the list follows
            activity.onPageSelected(page)
        }
    }

    fun moveToIndex(index: Int, animate: Boolean = true) {
        if (index in items.indices) _scrollRequests.tryEmit(ScrollRequest(index, animate))
    }

    /** Called by [Content] when the item at [index] becomes the current one. */
    fun onItemShown(index: Int) {
        val item = items.getOrNull(index) ?: return
        if (item === currentItem) return
        currentItem = item
        when (item) {
            is ReaderPage -> onPageSelected(item)
            is ChapterTransition -> {
                val to = item.to
                if (to != null) {
                    activity.requestPreloadChapter(to)
                } else if (item is ChapterTransition.Next) {
                    activity.showMenu()
                }
            }
        }
    }

    /** The current page is shown differently (paired or not anymore): tell the reader again. */
    fun refreshCurrentPage() {
        (currentItem as? ReaderPage)?.let(::onPageSelected)
    }

    /** Page shown next to [item] (double pages), if any. */
    open fun extraPageOf(item: Any): ReaderPage? = null

    private fun onPageSelected(page: ReaderPage) {
        if (page is InsertPage) return
        val pages = page.chapter.pages ?: return
        activity.onPageSelected(page, hasExtraPage = extraPageOf(page) != null)
        // Preload the next chapter within the last 5 pages of the current one
        if (pages.size - page.number < 5 && page.chapter == currentChapter) {
            val last = items.lastOrNull()
            val transitionChapter = (last as? ChapterTransition.Next)?.to ?: (last as? ReaderPage)?.chapter
            if (transitionChapter != null) activity.requestPreloadChapter(transitionChapter)
        }
    }

    /** Action of a tap at ([x], [y]) relative to the viewer size (0..1). */
    fun tapAction(x: Float, y: Float): ViewerNavigation.NavigationRegion = config.navigator.getAction(PointF(x, y))

    /** Stable key of an item for lazy layouts. */
    fun itemKey(item: Any): String = when (item) {
        is ReaderPage -> "p-${item.chapter.chapter.id}-${item.index}-${item is InsertPage}"
        is ChapterTransition.Prev -> "tp-${item.from.chapter.id}"
        is ChapterTransition.Next -> "tn-${item.from.chapter.id}"
        else -> item.hashCode().toString()
    }

    val currentIndex: Int get() = items.indexOfItem(currentItem)

    /**
     * Index of [item] in the list. ChapterTransition.equals ignores the direction (without previous nor next
     * chapter, Prev(chapter, null) == Next(chapter, null)), so the class has to match too: a plain indexOf sent
     * the last page's "next" to the first item.
     */
    protected fun List<Any>.indexOfItem(item: Any?): Int =
        if (item == null) -1 else indexOfFirst { it === item || (it.javaClass == item.javaClass && it == item) }

    open fun moveToNext() = moveToIndex(currentIndex + 1)

    open fun moveToPrevious() = moveToIndex(currentIndex - 1)

    override fun handleKeyEvent(event: KeyEvent): Boolean = false

    override fun handleGenericMotionEvent(event: MotionEvent): Boolean = false

    @Composable
    abstract fun Content()
}
