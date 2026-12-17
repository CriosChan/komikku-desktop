package coil3.size

import android.view.View

/** Android sizes requests from the target View; desktop views have no size, so load at the original size. */
@Suppress("FunctionName", "UNUSED_PARAMETER")
fun <T : View> ViewSizeResolver(view: T, subtractPadding: Boolean = true): SizeResolver = SizeResolver.ORIGINAL
