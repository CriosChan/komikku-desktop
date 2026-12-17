package androidx.compose.ui.viewinterop

import android.content.Context
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewHost

/**
 * Android Views can't be drawn on desktop. Compose-backed views are still rendered (see [ViewHost]); any other view is
 * created and updated (keeping its side effects) but takes no space. Screens that rely on a real View have desktop
 * overrides in translation/app.
 */
@Composable
fun <T : View> AndroidView(
    factory: (Context) -> T,
    modifier: Modifier = Modifier,
    update: (T) -> Unit = NoOpUpdate,
) {
    val context = LocalContext.current
    val view = remember { factory(context) }
    update(view)
    Box(modifier) { ViewHost(view) }
}

@Composable
fun <T : View> AndroidView(
    factory: (Context) -> T,
    modifier: Modifier = Modifier,
    onReset: ((T) -> Unit)?,
    onRelease: (T) -> Unit = NoOpUpdate,
    update: (T) -> Unit = NoOpUpdate,
) = AndroidView(factory, modifier, update)

val NoOpUpdate: View.() -> Unit = {}
