package eu.kanade.tachiyomi.ui.reader.viewer.webtoon

import androidx.annotation.ColorInt
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.viewer.ComposeViewer
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImage
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderTransitionPage
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation.NavigationRegion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Desktop webtoon / continuous vertical viewer: a Compose lazy column over the same items as Komikku's
 * WebtoonAdapter. [isContinuous] false adds gaps between pages (continuous vertical mode).
 */
@Suppress("LeakingThis")
class WebtoonViewer(
    activity: ReaderActivity,
    val isContinuous: Boolean = true,
    // KMK -->
    @param:ColorInt val seedColor: Int? = null,
    // KMK <--
) : ComposeViewer(activity) {

    override val config = WebtoonConfig(activity.scope)

    private var listState: LazyListState? = null
    private var uiScope: CoroutineScope? = null
    private var viewportHeight = 0

    private fun scrollByScreen(fraction: Float) {
        val state = listState ?: return
        uiScope?.launch { state.animateScrollBy(viewportHeight * fraction, tween(200)) }
    }

    override fun moveToNext() = scrollByScreen(0.75f)

    override fun moveToPrevious() = scrollByScreen(-0.75f)

    /** Smaller steps (arrow keys). */
    fun scrollStep(down: Boolean) = scrollByScreen(if (down) 0.25f else -0.25f)

    private fun onTap(x: Float, y: Float) {
        when (tapAction(x, y)) {
            NavigationRegion.MENU -> activity.toggleMenu()
            NavigationRegion.NEXT, NavigationRegion.RIGHT -> moveToNext()
            NavigationRegion.PREV, NavigationRegion.LEFT -> moveToPrevious()
        }
    }

    @Composable
    override fun Content() {
        val state = rememberLazyListState()
        val scope = rememberCoroutineScope()
        listState = state
        uiScope = scope

        LaunchedEffect(this) {
            scrollRequests.collect {
                if (it.keepPosition) return@collect
                if (it.animate) state.animateScrollToItem(it.index) else state.scrollToItem(it.index)
            }
        }
        // Current item: the one under the middle of the screen
        LaunchedEffect(state) {
            snapshotFlow {
                val info = state.layoutInfo
                val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
                info.visibleItemsInfo.firstOrNull { it.offset <= middle && it.offset + it.size > middle }?.index
                    ?: info.visibleItemsInfo.firstOrNull()?.index
            }
                .distinctUntilChanged()
                .collect { index -> if (index != null) onItemShown(index) }
        }
        // Hide the menu when scrolling, like Komikku
        LaunchedEffect(state) {
            snapshotFlow { state.isScrollInProgress }
                .collect { scrolling -> if (scrolling && !activity.isScrollingThroughPages) activity.hideMenu() }
        }
        // Preload the previous chapter when reaching its transition
        LaunchedEffect(state) {
            snapshotFlow { state.firstVisibleItemIndex }
                .collect { index ->
                    val item = items.getOrNull(index)
                    if (item is ChapterTransition.Prev && item.to != null) activity.requestPreloadChapter(item.to!!)
                }
        }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .pointerInput(this) {
                    detectTapGestures(
                        onTap = { onTap(it.x / size.width, it.y / size.height) },
                        onLongPress = { offset ->
                            if (config.longTapEnabled || activity.viewModel.state.value.menuVisible) {
                                val info = state.layoutInfo.visibleItemsInfo
                                    .firstOrNull { offset.y.toInt() in it.offset until it.offset + it.size }
                                (info?.let { items.getOrNull(it.index) } as? ReaderPage)?.let(activity::onPageLongTap)
                            }
                        },
                    )
                },
        ) {
            val height = maxHeight
            var sidePadding by remember { mutableIntStateOf(config.sidePadding) }
            config.imagePropertyChangedListener = { sidePadding = config.sidePadding }
            viewportHeight = constraints.maxHeight
            val horizontal = maxWidth * (sidePadding / 100f)
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(horizontal = horizontal),
                verticalArrangement = Arrangement.spacedBy(if (isContinuous) 0.dp else 15.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(count = items.size, key = { items.getOrNull(it)?.let(::itemKey) ?: it }) { index ->
                    when (val item = items[index]) {
                        is ReaderPage -> ReaderPageImage(
                            page = item,
                            fillWidth = true,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { content ->
                                androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(height)) { content() }
                            },
                        )
                        is ChapterTransition -> ReaderTransitionPage(
                            transition = item,
                            manga = activity.viewModel.manga,
                            modifier = Modifier.fillMaxWidth().height(height / 2),
                        )
                    }
                }
            }
        }
    }
}
