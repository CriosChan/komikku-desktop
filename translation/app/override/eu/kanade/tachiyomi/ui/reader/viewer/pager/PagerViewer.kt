package eu.kanade.tachiyomi.ui.reader.viewer.pager

import androidx.annotation.ColorInt
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.viewer.ComposeViewer
import eu.kanade.tachiyomi.ui.reader.viewer.DecodedPage
import eu.kanade.tachiyomi.ui.reader.viewer.DefaultPageImage
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImage
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderTransitionPage
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation.NavigationRegion
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Desktop pager viewer: a Compose pager over the same items as Komikku's PagerViewerAdapter. In double-page layout,
 * pages are joined in spreads like the adapter's setJoinedItems (wide pages alone, shifting) and shown side by side.
 */
@Suppress("LeakingThis")
abstract class PagerViewer(
    activity: ReaderActivity,
    // KMK -->
    @param:ColorInt val seedColor: Int? = null,
    // KMK <--
) : ComposeViewer(activity) {

    override val config = PagerConfig(this, activity.scope)

    /** Pages flow horizontally (else vertically). */
    abstract val isHorizontal: Boolean

    /** Right to left. */
    abstract val isRtl: Boolean

    /** Bumped when the spreads must be rebuilt (layout settings, a page found to be wide, shifting). */
    private var layoutVersion by mutableIntStateOf(0)

    private var doublePages by mutableStateOf(config.doublePages)

    /** Window wider than tall: the automatic page layout uses double pages. */
    private var landscape = false

    /** Page the shifting starts from (PagerViewerAdapter.pageToShift). */
    private var pageToShift: ReaderPage? = null

    /** What the pager shows: an item, or two pages side by side. */
    val spreads by derivedStateOf {
        layoutVersion
        if (doublePages) joinPages(items) else items.map { it to null }
    }

    init {
        config.reloadChapterListener = { reloadLayout(it) }
        config.imagePropertyChangedListener = { layoutVersion++ }
        activity.viewModel.setDoublePages(config.doublePages)
    }

    // region Double pages (ReaderActivity.reloadChapters / shiftDoublePages, PagerViewer.updateShifting on Android)

    fun updateShifting(page: ReaderPage? = null) {
        pageToShift = page ?: spreadOf(currentItem)?.first as? ReaderPage
    }

    fun setChaptersInternal(chapters: eu.kanade.tachiyomi.ui.reader.model.ViewerChapters) = setChapters(chapters)

    /** Single/double switch: [double] asked, or the automatic layout re-evaluated unless [force]. */
    fun reloadLayout(double: Boolean, force: Boolean = false) {
        updateShifting()
        config.doublePages = if (!force && config.autoDoublePages) landscape && !config.dualPageSplit else double
        activity.viewModel.setDoublePages(config.doublePages)
        if (config.doublePages) {
            // From single to double, the current page starts a spread
            val page = currentItem as? ReaderPage
            if (page != null) {
                val before = page.chapter.pages?.take(page.index)?.count { it.fullPage || it.isolatedPage } ?: 0
                config.shiftDoublePage = (page.index + before) % 2 != 0
            }
        }
        doublePages = config.doublePages
        layoutVersion++
    }

    fun shiftDoublePages() {
        config.shiftDoublePage = !config.shiftDoublePage
        updateShifting()
        layoutVersion++
    }

    /** A page turned out to be wide: it can't share the screen (PagerPageHolder.mergePages). */
    private fun onPageDecoded(spread: Pair<Any, Any?>, page: ReaderPage, decoded: DecodedPage) {
        if (!doublePages || decoded.width <= decoded.height) return
        val first = spread.first as? ReaderPage ?: return
        val second = spread.second as? ReaderPage ?: return
        when (page) {
            first -> if (!first.fullPage) first.fullPage = true else return
            second -> if (!second.fullPage) {
                second.fullPage = true
                first.isolatedPage = true
            } else {
                return
            }
            else -> return
        }
        layoutVersion++
    }

    /** PagerViewerAdapter.setJoinedItems, steps 1 to 5 (the pager reverses itself for right to left). */
    private fun joinPages(items: List<Any>): List<Pair<Any, Any?>> {
        val pagedItems = mutableListOf<MutableList<ReaderPage?>>(mutableListOf())
        val otherItems = mutableListOf<Any>()
        // Step 1: segment the pages and transition pages
        items.forEach { item ->
            when (item) {
                is ReaderPage -> {
                    val last = pagedItems.last()
                    if (last.isNotEmpty() && last.last()?.chapter?.chapter?.id != item.chapter.chapter.id) {
                        pagedItems.add(mutableListOf())
                    }
                    pagedItems.last().add(item)
                }
                else -> {
                    otherItems.add(item)
                    pagedItems.add(mutableListOf())
                }
            }
        }
        val joined = mutableListOf<Pair<Any, Any?>>()
        pagedItems.forEachIndexed { segment, pages ->
            pages.forEach { it?.shiftedPage = false }
            // Step 3: shifting, on the first page that isn't a full page from the last full page before the shift
            if (config.shiftDoublePage) {
                val index = pages.indexOf(pageToShift)
                val start = (if (index > -1) pages.take(index).indexOfLast { it?.fullPage == true } else -1).coerceAtLeast(0)
                (start until pages.size).firstOrNull { pages[it]?.fullPage == false }?.let { pages[it]?.shiftedPage = true }
            }
            // Step 4: blanks so that chunking leaves full, shifted and isolated pages alone
            var i = 0
            while (i < pages.size) {
                val page = pages[i]
                page?.isolatedPage = false
                if (page?.fullPage == true || page?.shiftedPage == true) {
                    pages.add(i + 1, null)
                    if (page.fullPage && i > 0 && pages[i - 1] != null && (i - 1) % 2 == 0) {
                        pages[i - 1]?.isolatedPage = true
                        pages.add(i, null)
                        i++
                    }
                    i++
                }
                i++
            }
            // Step 5: chunk
            pages.chunked(2).forEach { pair -> pair.first()?.let { joined += it to pair.getOrNull(1) } }
            otherItems.getOrNull(segment)?.let { joined += it to null }
        }
        return joined
    }

    // endregion

    private fun spreadOf(item: Any?): Pair<Any, Any?>? =
        item?.let { spreads.firstOrNull { (first, second) -> first === it || second === it } }

    private fun spreadIndexOf(item: Any?): Int =
        item?.let { spreads.indexOfFirst { (first, second) -> first === it || second === it } } ?: -1

    override fun extraPageOf(item: Any): ReaderPage? = spreadOf(item)?.takeIf { it.first === item }?.second as? ReaderPage

    override fun moveToNext() = moveToSpread(spreadIndexOf(currentItem) + 1)

    override fun moveToPrevious() = moveToSpread(spreadIndexOf(currentItem) - 1)

    private fun moveToSpread(index: Int) {
        val spread = spreads.getOrNull(index) ?: return
        moveToIndex(items.indexOf(spread.first))
    }

    private fun onTap(x: Float, y: Float) {
        when (tapAction(x, y)) {
            NavigationRegion.MENU -> activity.toggleMenu()
            NavigationRegion.NEXT -> moveToNext()
            NavigationRegion.PREV -> moveToPrevious()
            NavigationRegion.RIGHT -> if (isRtl) moveToPrevious() else moveToNext()
            NavigationRegion.LEFT -> if (isRtl) moveToNext() else moveToPrevious()
        }
    }

    @Composable
    override fun Content() {
        val spreads = spreads
        val currentSpreads by rememberUpdatedState(spreads)
        val pagerState = rememberPagerState(initialPage = spreadIndexOf(currentItem).coerceAtLeast(0)) { spreads.size }
        // Item the pager is on or going to: kept when the spreads are rebuilt, to find it again in the new ones
        var anchor by remember { mutableStateOf(currentItem) }
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.targetPage }.collect { anchor = currentSpreads.getOrNull(it)?.first ?: anchor }
        }
        LaunchedEffect(this) {
            scrollRequests.collect { request ->
                val item = items.getOrNull(request.index) ?: return@collect
                anchor = item
                // not in the spreads yet (the list is being built): the rebuild below goes to the anchor
                val index = currentSpreads.indexOfFirst { (first, second) -> first === item || second === item }
                if (index < 0) return@collect
                if (request.animate && !request.keepPosition) pagerState.animateScrollToPage(index) else pagerState.scrollToPage(index)
            }
        }
        // Spreads rebuilt (layout switch, wide page, shift): stay on the same page
        LaunchedEffect(spreads) {
            withFrameNanos { } // after the pager took the new list (its keys changed, it may have moved by itself)
            val target = anchor ?: currentItem
            val index = spreads.indexOfFirst { (first, second) -> first === target || second === target }
            if (index >= 0 && index != pagerState.currentPage) {
                pagerState.scrollToPage(index)
            } else {
                // same spread index but maybe a new pairing (shift): the shown page is the spread's first one
                val first = spreads.getOrNull(pagerState.currentPage)?.first
                if (first != null && first !== currentItem) onItemShown(items.indexOf(first)) else refreshCurrentPage()
            }
        }
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }
                .distinctUntilChanged()
                .collect { page ->
                    val spread = currentSpreads.getOrNull(page) ?: return@collect
                    if (!activity.isScrollingThroughPages) activity.hideMenu()
                    onItemShown(items.indexOf(spread.first))
                }
        }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .pointerInput(this) {
                    detectTapGestures(
                        onTap = { onTap(it.x / size.width, it.y / size.height) },
                        onLongPress = {
                            val spread = currentSpreads.getOrNull(pagerState.currentPage)
                            val page = spread?.first as? ReaderPage
                            if (page != null && (config.longTapEnabled || activity.viewModel.state.value.menuVisible)) {
                                activity.onPageLongTap(page, spread.second as? ReaderPage)
                            }
                        },
                    )
                },
        ) {
            // Automatic page layout: double pages when the window is landscape (the device orientation on Android)
            val isLandscape = maxWidth > maxHeight
            LaunchedEffect(isLandscape) {
                landscape = isLandscape
                if (config.autoDoublePages && config.doublePages != (isLandscape && !config.dualPageSplit)) {
                    reloadLayout(isLandscape)
                }
            }
            val key = { index: Int ->
                spreads.getOrNull(index)?.let { itemKey(it.first) + (it.second?.let { s -> "+" + itemKey(s) } ?: "") } ?: index
            }
            if (isHorizontal) {
                HorizontalPager(
                    state = pagerState,
                    reverseLayout = isRtl,
                    beyondViewportPageCount = 1,
                    key = key,
                    modifier = Modifier.fillMaxSize(),
                ) { index -> SpreadItem(spreads.getOrNull(index)) }
            } else {
                VerticalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    key = key,
                    modifier = Modifier.fillMaxSize(),
                ) { index -> SpreadItem(spreads.getOrNull(index)) }
            }
        }
    }

    @Composable
    private fun SpreadItem(spread: Pair<Any, Any?>?) {
        spread ?: return
        val first = spread.first
        val second = spread.second as? ReaderPage
        when {
            first is ReaderPage && second != null -> DoublePage(spread, first, second)
            first is ReaderPage -> ReaderPageImage(
                page = first,
                modifier = Modifier.fillMaxSize(),
                content = { decoded ->
                    LaunchedEffect(decoded) { onPageDecoded(spread, first, decoded) }
                    ScaledPage(decoded)
                },
            )
            first is ChapterTransition -> ReaderTransitionPage(
                transition = first,
                manga = activity.viewModel.manga,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    /** Two pages side by side, meeting in the middle (PagerPageHolder.mergePages). */
    @Composable
    private fun DoublePage(spread: Pair<Any, Any?>, first: ReaderPage, second: ReaderPage) {
        val leftToRight = !isRtl xor config.invertDoublePages
        val (left, right) = if (leftToRight) first to second else second to first
        val margin = config.centerMarginType and PagerConfig.CenterMarginType.DOUBLE_PAGE_CENTER_MARGIN > 0 &&
            !config.imageCropBorders
        Row(Modifier.fillMaxSize()) {
            HalfPage(spread, left, Alignment.CenterEnd, Modifier.weight(1f))
            if (margin) Spacer(Modifier.width(12.dp))
            HalfPage(spread, right, Alignment.CenterStart, Modifier.weight(1f))
        }
    }

    @Composable
    private fun HalfPage(spread: Pair<Any, Any?>, page: ReaderPage, alignment: Alignment, modifier: Modifier) {
        ReaderPageImage(
            page = page,
            modifier = modifier.fillMaxHeight(),
            content = { decoded ->
                LaunchedEffect(decoded) { onPageDecoded(spread, page, decoded) }
                if (decoded.slices.size > 1) {
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        DefaultPageImage(decoded, fillWidth = true)
                    }
                } else {
                    Image(
                        decoded.slices[0],
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        alignment = alignment,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            },
        )
    }

    /** Image scale types of PagerConfig.imageScaleType (1 fit screen, 2 stretch, 3 fit width, 4 fit height, 5 original, 6 smart fit). */
    @Composable
    private fun ScaledPage(decoded: DecodedPage) {
        val scale = config.imageScaleType
        if (decoded.slices.size > 1 || scale == 3) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                DefaultPageImage(decoded, fillWidth = true)
            }
            return
        }
        val contentScale = when (scale) {
            2 -> ContentScale.FillBounds
            4 -> ContentScale.FillHeight
            5 -> ContentScale.None
            else -> ContentScale.Fit
        }
        Image(
            decoded.slices[0],
            contentDescription = null,
            contentScale = contentScale,
            alignment = Alignment.Center,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
