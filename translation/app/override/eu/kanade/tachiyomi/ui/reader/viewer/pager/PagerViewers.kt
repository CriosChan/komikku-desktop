package eu.kanade.tachiyomi.ui.reader.viewer.pager

import androidx.annotation.ColorInt
import eu.kanade.tachiyomi.ui.reader.ReaderActivity

/** Left to right pager. */
class L2RPagerViewer(
    activity: ReaderActivity,
    // KMK -->
    @ColorInt seedColor: Int? = null,
    // KMK <--
) : PagerViewer(activity, seedColor) {
    override val isHorizontal = true
    override val isRtl = false
}

/** Right to left pager. */
class R2LPagerViewer(
    activity: ReaderActivity,
    // KMK -->
    @ColorInt seedColor: Int? = null,
    // KMK <--
) : PagerViewer(activity, seedColor) {
    override val isHorizontal = true
    override val isRtl = true
}

/** Vertical pager. */
class VerticalPagerViewer(
    activity: ReaderActivity,
    // KMK -->
    @ColorInt seedColor: Int? = null,
    // KMK <--
) : PagerViewer(activity, seedColor) {
    override val isHorizontal = false
    override val isRtl = false
}
