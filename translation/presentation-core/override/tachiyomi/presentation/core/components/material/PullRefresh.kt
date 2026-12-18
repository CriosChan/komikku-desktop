package tachiyomi.presentation.core.components.material

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * Desktop PullRefresh: a mouse can't pull a list, so besides the gesture a refresh is also started by
 * scrolling up (wheel / touchpad) while the content is already at its top, and by F5 ([DesktopRefreshShortcut]).
 *
 * @param refreshing Whether the layout is currently refreshing
 * @param onRefresh Lambda which is invoked when a swipe to refresh gesture is completed.
 * @param enabled Whether the the layout should react to swipe gestures or not.
 * @param indicatorPadding Content padding for the indicator, to inset the indicator in if required.
 * @param content The content containing a vertically scrollable composable.
 */
@Composable
fun PullRefresh(
    refreshing: Boolean,
    enabled: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable () -> Unit,
) {
    val state = rememberPullToRefreshState()
    val currentRefreshing by rememberUpdatedState(refreshing)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnRefresh by rememberUpdatedState(onRefresh)
    val refresh = remember {
        {
            if (currentEnabled && !currentRefreshing) currentOnRefresh()
        }
    }

    DisposableEffect(refresh) {
        DesktopRefreshShortcut.register(refresh)
        onDispose { DesktopRefreshShortcut.unregister(refresh) }
    }

    Box(
        modifier = modifier
            .pullToRefresh(
                isRefreshing = refreshing,
                state = state,
                enabled = enabled,
                onRefresh = onRefresh,
            )
            .wheelOverscrollRefresh(threshold = 3, refresh = refresh),
    ) {
        content()

        PullToRefreshDefaults.Indicator(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(indicatorPadding),
            isRefreshing = refreshing,
            state = state,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Wheel / touchpad scrolling up that the content left unconsumed (it's already at its top): past [threshold]
 * notches within a short burst, refresh.
 */
private fun Modifier.wheelOverscrollRefresh(threshold: Int, refresh: () -> Unit): Modifier = pointerInput(refresh) {
    var pulled = 0f
    var lastTime = 0L
    var triggered = false
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            if (event.type != PointerEventType.Scroll) continue
            val change = event.changes.firstOrNull() ?: continue
            val now = System.currentTimeMillis()
            if (now - lastTime > BURST_GAP_MS) {
                pulled = 0f
                triggered = false
            }
            lastTime = now
            val dy = change.scrollDelta.y
            if (change.isConsumed || dy >= 0f) {
                pulled = 0f
                continue
            }
            pulled -= dy
            if (!triggered && pulled >= threshold) {
                triggered = true
                refresh()
            }
        }
    }
}

private const val BURST_GAP_MS = 500L

/** F5 → the refresh of the PullRefresh shown last (the current screen's). Called by the desktop window. */
object DesktopRefreshShortcut {
    private val handlers = mutableListOf<() -> Unit>()

    @Synchronized
    fun register(handler: () -> Unit) {
        handlers.add(handler)
    }

    @Synchronized
    fun unregister(handler: () -> Unit) {
        handlers.remove(handler)
    }

    /** @return whether a refreshable screen took it */
    fun refresh(): Boolean {
        val handler = synchronized(this) { handlers.lastOrNull() } ?: return false
        handler()
        return true
    }
}
