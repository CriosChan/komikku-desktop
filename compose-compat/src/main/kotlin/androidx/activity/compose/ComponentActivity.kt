package androidx.activity.compose

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.mutableStateOf

/** Content set by an Android activity; the desktop shell composes it with [ActivityContent]. */
private val activityContents = HashMap<ComponentActivity, androidx.compose.runtime.MutableState<(@Composable () -> Unit)?>>()

private fun slot(activity: ComponentActivity) = synchronized(activityContents) {
    activityContents.getOrPut(activity) { mutableStateOf(null) }
}

fun ComponentActivity.setContent(
    parent: CompositionContext? = null,
    content: @Composable () -> Unit,
) {
    slot(this).value = content
}

@Composable
fun ActivityContent(activity: ComponentActivity) {
    slot(activity).value?.invoke()
}

fun releaseActivityContent(activity: ComponentActivity) {
    synchronized(activityContents) { activityContents.remove(activity) }
}
