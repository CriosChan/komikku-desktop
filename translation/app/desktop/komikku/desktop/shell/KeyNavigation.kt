package komikku.desktop.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keyboard (and gamepad, see [DesktopGamepad]) navigation of Komikku's screens, which are made for touch:
 * - the arrows move the focus in 2D when the focused element doesn't use them (text fields, reader keep theirs);
 * - Enter / Space activate the focused element (Compose's clickable), Esc goes back (the window's BackHandler);
 * - a ring shows the focused element while the keyboard is in use, not after a mouse click.
 */
object KeyNav {
    /** True after a key press, false after a pointer press. */
    var keyboardMode by mutableStateOf(false)
        internal set

    /**
     * Keys of the full-screen view shown (the reader), for when nothing has the focus: a clicked button that left
     * the composition takes the focus with it, and the view's own key handler (on its focused node) is no longer
     * reached.
     */
    var screenKeys: ((KeyEvent) -> Boolean)? = null

    internal var moveFocus: ((FocusDirection) -> Boolean)? = null

    /** The window's onKeyEvent: keys nothing focused consumed, including when nothing has the focus. */
    fun onUnconsumedKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        SceneFocus.ringLayers()
        screenKeys?.let { if (event.key != Key.Escape && it(event)) return true }
        val direction = direction(event) ?: return false
        keyboardMode = true
        // In the focused layer: a dialog's own elements, not the content behind it
        (DesktopActivities.window as? androidx.compose.ui.awt.ComposeWindow)
            ?.let { SceneFocus.move(it, direction) }
            ?.let { return it }
        return moveFocus?.invoke(direction) == true
    }

    fun direction(event: KeyEvent): FocusDirection? {
        if (event.type != KeyEventType.KeyDown || event.isAltPressed || event.isCtrlPressed || event.isMetaPressed ||
            event.isShiftPressed
        ) {
            return null
        }
        return when (event.key) {
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            else -> null
        }
    }
}

/** Arrow-key focus moves and the focus ring over [content] (the main window). */
@Composable
fun KeyNavigationRoot(content: @Composable () -> Unit) {
    val focusManager = LocalFocusManager.current
    val root = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    SceneFocus.ringColor = MaterialTheme.colorScheme.primary
    // moveFocus() needs a starting point: when nothing has the focus, enter the first focusable element
    KeyNav.moveFocus = { direction -> if (!hasFocus) root.requestFocus(FocusDirection.Enter) else focusManager.moveFocus(direction) }
    Box(
        Modifier
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) KeyNav.keyboardMode = false
                    }
                }
            }
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key != Key.Escape) KeyNav.keyboardMode = true
                false
            }
            .focusRequester(root)
            .onFocusChanged { hasFocus = it.hasFocus }
            .focusRing(MaterialTheme.colorScheme.primary) { SceneFocus.isMainFocused() },
    ) {
        content()
    }
}

/**
 * Focus group drawing a ring over its focused element while navigating with the keyboard: Material's own focus
 * state layer is too faint to be seen from a couch.
 */
/** [active]: whether this group's layer (main content, dialog, popup) is the one that has the keyboard focus. */
internal fun Modifier.focusRing(color: Color, active: () -> Boolean): Modifier = this then FocusRingElement(color, active)

internal data class FocusRingElement(val color: Color, val active: () -> Boolean) : ModifierNodeElement<FocusRingNode>() {
    override fun create() = FocusRingNode(color, active)

    override fun update(node: FocusRingNode) {
        node.color = color
        node.active = active
        node.invalidateDraw()
    }
}

internal class FocusRingNode(var color: Color, var active: () -> Boolean) : DelegatingNode(), DrawModifierNode {
    // A focus group (like Modifier.focusGroup()), which can tell where its focused descendant is
    private val target = delegate(FocusTargetModifierNode(Focusability.Never))
    // State read in draw(): writing it schedules the redraw
    private var rect by mutableStateOf<Rect?>(null)

    override fun onAttach() {
        // Polled: nothing notifies of focus moves inside the group nor of the focused element scrolling. Cheap, and
        // it only redraws when the ring has to move. On the Swing thread: the node's own dispatcher only runs during a
        // frame of its layer, and a dialog layer doesn't render any by itself (the ring lagged one key press behind).
        coroutineScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            while (true) {
                val r = if (KeyNav.keyboardMode && active()) target.getFocusedRect() else null
                if (r != rect) {
                    rect = r
                    invalidateDraw()
                    SceneFocus.requestRedraw()
                }
                delay(40)
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val r = rect ?: return
        // Nothing to point at for a screen-sized focus target (the reader's key handler)
        if (r.isEmpty || r.width * r.height > size.width * size.height * 0.8f) return
        val stroke = 3.dp.toPx()
        val corner = CornerRadius(10.dp.toPx())
        val ring = r.inflate(stroke / 2)
        drawRoundRect(color.copy(alpha = 0.16f), ring.topLeft, ring.size, corner)
        drawRoundRect(color, ring.topLeft, ring.size, corner, style = Stroke(stroke))
    }
}
