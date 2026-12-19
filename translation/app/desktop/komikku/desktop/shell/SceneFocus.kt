package komikku.desktop.shell

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.scene.ComposeSceneFocusManager
import logcat.LogPriority
import logcat.logcat

/**
 * Focus of the window's focused layer: the main content, or the dialog / popup shown over it (each is its own
 * focus owner, and Compose sends the keys to the top one). Not public in Compose: read through its private fields,
 * null when that fails (another Compose version).
 */
@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
internal object SceneFocus {
    private var failed = false

    private fun focusManager(window: ComposeWindow): ComposeSceneFocusManager? {
        if (failed) return null
        return runCatching {
            val panel = field(window, ComposeWindow::class.java, "composePanel")
            val container = field(panel, panel.javaClass, "_composeContainer")
            val mediator = field(container, container.javaClass, "mediator")
            val scene = mediator.javaClass.getMethod("access\$getScene", mediator.javaClass).invoke(null, mediator)
            (scene as ComposeScene).focusManager
        }.onFailure {
            failed = true
            logcat(LogPriority.WARN) { "No access to the Compose scene's focus: $it" }
        }.getOrNull()
    }

    private fun field(obj: Any, type: Class<*>, name: String): Any =
        type.getDeclaredField(name).apply { isAccessible = true }.get(obj)!!

    /** Moves the focus of the focused layer, entering its first element when nothing has the focus. Null: unknown. */
    fun move(window: ComposeWindow, direction: FocusDirection): Boolean? {
        val sceneFocus = focusManager(window) ?: return null
        if (!sceneFocus.hasFocus) return sceneFocus.takeFocus(FocusDirection.Next)
        return runCatching {
            @Suppress("UNCHECKED_CAST")
            val owner = field(sceneFocus, sceneFocus.javaClass, "focusOwner") as () -> Any
            (owner() as FocusManager).moveFocus(direction)
        }.getOrNull()
    }
}
