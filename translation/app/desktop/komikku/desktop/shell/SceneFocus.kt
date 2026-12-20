package komikku.desktop.shell

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.scene.ComposeSceneFocusManager
import logcat.LogPriority
import logcat.logcat
import java.util.Collections
import java.util.WeakHashMap

/**
 * Focus of the window's layers: the main content and the dialogs / popups shown over it. Each is its own focus owner
 * and Compose sends the keys to the focused one (the top dialog). Not public in Compose: read through its private
 * fields, and everything falls back to the main content's behaviour when that fails (another Compose version).
 */
@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
internal object SceneFocus {
    private var failed = false

    /** Focus ring color (the theme's primary), set by [KeyNavigationRoot]. */
    var ringColor = Color(0xFF1F6BFF)

    /** Layers that already have a focus ring. */
    private val ringed = Collections.newSetFromMap(WeakHashMap<Any, Boolean>())

    private fun window() = DesktopActivities.window as? ComposeWindow

    private fun scene(window: ComposeWindow): ComposeScene? {
        if (failed) return null
        return runCatching {
            val panel = field(window, ComposeWindow::class.java, "composePanel")!!
            val container = field(panel, panel.javaClass, "_composeContainer")!!
            val mediator = field(container, container.javaClass, "mediator")!!
            mediator.javaClass.getMethod("access\$getScene", mediator.javaClass).invoke(null, mediator) as ComposeScene
        }.onFailure {
            failed = true
            logcat(LogPriority.WARN) { "No access to the Compose scene's focus: $it" }
        }.getOrNull()
    }

    private fun field(obj: Any, type: Class<*>, name: String): Any? =
        type.getDeclaredField(name).apply { isAccessible = true }.get(obj)

    private fun call(obj: Any, name: String): Any? =
        obj.javaClass.getMethod(name).apply { isAccessible = true }.invoke(obj)

    /** The dialog / popup layer with the keyboard focus, null for the main content. */
    private fun focusedLayer(scene: Any): Any? = runCatching { field(scene, scene.javaClass, "focusedLayer") }.getOrNull()

    private var skiaLayer: java.lang.ref.WeakReference<org.jetbrains.skiko.SkiaLayer>? = null

    /**
     * Renders a frame: a dialog layer that changed by itself (its focus ring moved) isn't always redrawn before
     * something else asks for a frame.
     */
    fun requestRedraw() {
        val layer = skiaLayer?.get() ?: window()?.let { findSkiaLayer(it) }?.also { skiaLayer = java.lang.ref.WeakReference(it) }
        layer?.needRedraw()
    }

    private fun findSkiaLayer(component: java.awt.Component): org.jetbrains.skiko.SkiaLayer? {
        if (component is org.jetbrains.skiko.SkiaLayer) return component
        if (component is java.awt.Container) component.components.forEach { child -> findSkiaLayer(child)?.let { return it } }
        return null
    }

    /** Whether the main content has the keyboard focus (no dialog over it). */
    fun isMainFocused(): Boolean {
        val scene = window()?.let(::scene) ?: return true
        return focusedLayer(scene) == null
    }

    /** Moves the focus of the focused layer, entering its first element when nothing has the focus. Null: unknown. */
    fun move(window: ComposeWindow, direction: FocusDirection): Boolean? {
        val sceneFocus: ComposeSceneFocusManager = scene(window)?.focusManager ?: return null
        if (!sceneFocus.hasFocus) return sceneFocus.takeFocus(FocusDirection.Next)
        return runCatching {
            @Suppress("UNCHECKED_CAST")
            val owner = field(sceneFocus, sceneFocus.javaClass, "focusOwner") as () -> Any
            (owner() as FocusManager).moveFocus(direction)
        }.getOrNull()
    }

    /**
     * Gives the dialogs / popups the main content's focus ring (Material's focus indication is too faint to be seen):
     * appended to the modifier of each layer's root node, drawn only while that layer has the focus.
     */
    fun ringLayers() {
        val scene = window()?.let(::scene) ?: return
        runCatching {
            val layers = (field(scene, scene.javaClass, "layers") as List<*>).filterNotNull()
            val getRoot = Class.forName("androidx.compose.ui.node.Owner").getMethod("getRoot")
            for (layer in layers) {
                if (layer in ringed) continue
                val rootNodeOwner = call(layer, "getOwner")!!
                val owner = call(rootNodeOwner, "getOwner")!!
                val root = getRoot.invoke(owner)
                val modifier = call(root, "getModifier") as Modifier
                val ring = Modifier.focusRing(ringColor) { focusedLayer(scene) === layer }
                root.javaClass.getMethod("setModifier", Modifier::class.java)
                    .apply { isAccessible = true }
                    .invoke(root, modifier.then(ring))
                ringed += layer
            }
        }.onFailure { logcat(LogPriority.WARN) { "No focus ring in dialogs: $it" } }
    }
}
