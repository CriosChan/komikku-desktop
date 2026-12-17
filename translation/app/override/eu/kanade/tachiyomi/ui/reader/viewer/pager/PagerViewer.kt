package eu.kanade.tachiyomi.ui.reader.viewer.pager

import androidx.annotation.ColorInt
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
 * Desktop pager viewer: a Compose pager over the same items as Komikku's PagerViewerAdapter. One page per screen
 * (double pages aren't supported yet).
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

    // Double-page layout hooks used by the reader (single page on the desktop for now)
    fun updateShifting(page: ReaderPage? = null) = Unit

    fun setChaptersInternal(chapters: eu.kanade.tachiyomi.ui.reader.model.ViewerChapters) = setChapters(chapters)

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
        val pagerState = rememberPagerState { items.size }
        LaunchedEffect(this) {
            scrollRequests.collect {
                if (it.animate && !it.keepPosition) pagerState.animateScrollToPage(it.index) else pagerState.scrollToPage(it.index)
            }
        }
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }
                .distinctUntilChanged()
                .collect {
                    if (!activity.isScrollingThroughPages) activity.hideMenu()
                    onItemShown(it)
                }
        }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(this) {
                    detectTapGestures(
                        onTap = { onTap(it.x / size.width, it.y / size.height) },
                        onLongPress = {
                            val page = items.getOrNull(pagerState.currentPage) as? ReaderPage
                            if (page != null && (config.longTapEnabled || activity.viewModel.state.value.menuVisible)) {
                                activity.onPageLongTap(page)
                            }
                        },
                    )
                },
        ) {
            if (isHorizontal) {
                HorizontalPager(
                    state = pagerState,
                    reverseLayout = isRtl,
                    beyondViewportPageCount = 1,
                    key = { index -> items.getOrNull(index)?.let(::itemKey) ?: index },
                    modifier = Modifier.fillMaxSize(),
                ) { index -> PageItem(index) }
            } else {
                VerticalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    key = { index -> items.getOrNull(index)?.let(::itemKey) ?: index },
                    modifier = Modifier.fillMaxSize(),
                ) { index -> PageItem(index) }
            }
        }
    }

    @Composable
    private fun PageItem(index: Int) {
        when (val item = items.getOrNull(index)) {
            is ReaderPage -> ReaderPageImage(
                page = item,
                modifier = Modifier.fillMaxSize(),
                content = { decoded -> ScaledPage(decoded) },
            )
            is ChapterTransition -> ReaderTransitionPage(
                transition = item,
                manga = activity.viewModel.manga,
                modifier = Modifier.fillMaxSize(),
            )
        }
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
