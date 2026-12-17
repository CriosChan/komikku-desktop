package androidx.compose.ui.platform

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.mutableStateOf

/**
 * Desktop stand-in for Android's View-hosted compositions. Views are never laid out on desktop: the content is kept so
 * that a desktop host can render it with [Content] (see `ViewHost`), but nothing is shown on its own.
 */
abstract class AbstractComposeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ViewGroup(context, attrs, defStyleAttr) {
    @Composable
    abstract fun Content()

    open val shouldCreateCompositionOnAttachedToWindow: Boolean get() = true

    var showLayoutBounds: Boolean = false

    val hasComposition: Boolean get() = false

    fun setViewCompositionStrategy(strategy: ViewCompositionStrategy) = Unit

    fun setParentCompositionContext(parent: CompositionContext?) = Unit

    fun createComposition() = Unit

    fun disposeComposition() = Unit

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit
}

class ComposeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AbstractComposeView(context, attrs, defStyleAttr) {
    private val content = mutableStateOf<(@Composable () -> Unit)?>(null)

    @Composable
    override fun Content() {
        content.value?.invoke()
    }

    fun setContent(content: @Composable () -> Unit) {
        this.content.value = content
    }
}

fun interface ViewCompositionStrategy {
    fun installFor(view: AbstractComposeView): () -> Unit

    companion object {
        val Default: ViewCompositionStrategy get() = DisposeOnDetachedFromWindowOrReleasedFromPool
    }

    object DisposeOnDetachedFromWindowOrReleasedFromPool : ViewCompositionStrategy {
        override fun installFor(view: AbstractComposeView): () -> Unit = {}
    }

    object DisposeOnDetachedFromWindow : ViewCompositionStrategy {
        override fun installFor(view: AbstractComposeView): () -> Unit = {}
    }

    class DisposeOnLifecycleDestroyed(lifecycle: Any) : ViewCompositionStrategy {
        override fun installFor(view: AbstractComposeView): () -> Unit = {}
    }

    object DisposeOnViewTreeLifecycleDestroyed : ViewCompositionStrategy {
        override fun installFor(view: AbstractComposeView): () -> Unit = {}
    }
}

/** Host for a legacy [View] inside a desktop composition: composes it when it is a [AbstractComposeView]. */
@Composable
fun ViewHost(view: View) {
    if (view is AbstractComposeView) view.Content()
}
