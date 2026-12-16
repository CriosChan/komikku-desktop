package komikku.desktop.ui.components

import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import komikku.desktop.LaunchOptions
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/**
 * Keyboard (and therefore Steam Input / gamepad) navigation of the whole UI:
 * - arrows move the focus in 2D when the focused element doesn't use them (text fields, sliders, reader keep theirs);
 * - Enter / Space activate the focused element (Compose's clickable);
 * - Escape goes back;
 * - Menu or Shift+Enter is the "secondary action" (what a right click / long press does).
 * The focused element is only highlighted while the keyboard is in use, not after a mouse click.
 */
object KeyNav {
    /** True after a key press, false after a mouse press. */
    var keyboardMode by mutableStateOf(false)
        internal set

    /** Some element of the main window has the focus (set by AppShell). */
    internal var mainHasFocus = false

    /** Handler of the keys nothing in the main window consumed (set by AppShell, called by the window). */
    internal var unhandled: ((KeyEvent) -> Boolean)? = null

    fun dispatchUnhandled(event: KeyEvent): Boolean = unhandled?.invoke(event) ?: false

    fun onAnyKey() {
        if (!keyboardMode) keyboardMode = true
    }

    fun onPointerPress() {
        if (keyboardMode) keyboardMode = false
    }

    private fun KeyEvent.plain() = !isAltPressed && !isCtrlPressed && !isMetaPressed

    fun direction(event: KeyEvent): FocusDirection? {
        if (event.type != KeyEventType.KeyDown || !event.plain() || event.isShiftPressed) return null
        return when (event.key) {
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            else -> null
        }
    }

    /**
     * Moves the focus for an unconsumed arrow key. When nothing has the focus yet, the first press focuses the
     * first element instead.
     */
    fun moveFocus(
        event: KeyEvent,
        focusManager: FocusManager,
        hasFocus: Boolean,
        root: FocusRequester,
    ): Boolean {
        val direction = direction(event) ?: return false
        // moveFocus() needs a starting point: the root focus group enters its first focusable child.
        if (!hasFocus) return root.requestFocus(FocusDirection.Enter)
        return focusManager.moveFocus(direction)
    }

    /** Menu key or Shift+Enter: secondary action (context menu, selection). */
    fun isSecondaryAction(event: KeyEvent): Boolean =
        event.type == KeyEventType.KeyDown &&
            (event.key == Key.Menu || (event.isShiftPressed && (event.key == Key.Enter || event.key == Key.NumPadEnter)))
}

/**
 * The Menu key / Shift+Enter on the focused element runs [action] (keyboard twin of right click / long press).
 * Preview: it must run before the clickable, which would otherwise take Enter as a click.
 */
fun Modifier.onSecondaryKey(action: () -> Unit): Modifier =
    onPreviewKeyEvent { e ->
        if (KeyNav.isSecondaryAction(e)) {
            action()
            true
        } else {
            false
        }
    }

/**
 * Text fields: Up / Down leave the field (Left / Right keep moving the cursor), and under Steam the first Enter
 * (A on a gamepad) opens Steam's on-screen keyboard; the next ones (typed with it) reach the field as usual.
 */
@Composable
fun Modifier.textFieldNavigation(): Modifier {
    val focusManager = LocalFocusManager.current
    var keyboardShown by remember { mutableStateOf(false) }
    return onFocusChanged { if (!it.isFocused) keyboardShown = false }
        .onPreviewKeyEvent { e ->
            val direction = KeyNav.direction(e)
            when {
                direction == FocusDirection.Up || direction == FocusDirection.Down -> focusManager.moveFocus(direction)
                LaunchOptions.steam && !keyboardShown && e.type == KeyEventType.KeyDown &&
                    (e.key == Key.Enter || e.key == Key.NumPadEnter) && !e.isShiftPressed -> {
                    keyboardShown = true
                    LaunchOptions.openSteamKeyboard()
                    true
                }
                else -> false
            }
        }
}

/** Arrow-key focus moves (and the focus ring) inside a separate focus tree (dialogs). */
@Composable
fun Modifier.arrowKeyNavigation(): Modifier {
    val focusManager = LocalFocusManager.current
    return onKeyEvent { e -> KeyNav.direction(e)?.let { focusManager.moveFocus(it) } ?: false }.focusRing()
}

/**
 * Focus group drawing a ring over its focused element while navigating with the keyboard. Material's own focus
 * state layer is too faint to be seen from a couch, and most Material components bypass LocalIndication, so the
 * ring is drawn once at the root (main window, dialogs) from the focused element's bounds.
 */
@Composable
fun Modifier.focusRing(): Modifier = this then FocusRingElement(MaterialTheme.colorScheme.primary)

private data class FocusRingElement(val color: Color) : ModifierNodeElement<FocusRingNode>() {
    override fun create() = FocusRingNode(color)

    override fun update(node: FocusRingNode) {
        node.color = color
        node.invalidateDraw()
    }
}

private class FocusRingNode(var color: Color) : DelegatingNode(), DrawModifierNode {
    // A focus group (like Modifier.focusGroup()), which can tell where its focused descendant is.
    private val target = delegate(FocusTargetModifierNode(Focusability.Never))
    private var rect: Rect? = null

    override fun onAttach() {
        // Polled: nothing notifies of focus moves inside the group nor of the focused element scrolling. Cheap, and
        // it only redraws when the ring has to move.
        coroutineScope.launch {
            while (true) {
                val r = if (KeyNav.keyboardMode) target.getFocusedRect() else null
                if (r != rect) {
                    rect = r
                    invalidateDraw()
                }
                delay(40)
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val r = rect ?: return
        // Nothing to point at for a screen-sized focus target (reader's key handler).
        if (r.isEmpty || r.width * r.height > size.width * size.height * 0.8f) return
        val stroke = 3.dp.toPx()
        val corner = CornerRadius(10.dp.toPx())
        val ring = r.inflate(stroke / 2)
        drawRoundRect(color.copy(alpha = 0.16f), ring.topLeft, ring.size, corner)
        drawRoundRect(color, ring.topLeft, ring.size, corner, style = Stroke(stroke))
    }
}

/**
 * Material 3 AlertDialog navigable with the arrows. A dialog has its own focus tree: the first element gets the
 * focus when the dialog opens from the keyboard, so that the arrows (and a gamepad) work right away.
 * Same signature as [androidx.compose.material3.AlertDialog]: switching is a matter of imports.
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            InitialDialogFocus()
            confirmButton()
        },
        modifier = modifier.arrowKeyNavigation(),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties,
    )
}

/** Focuses the first element of the enclosing dialog, if the user is navigating with the keyboard. */
@Composable
fun InitialDialogFocus() {
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) {
        if (!KeyNav.keyboardMode) return@LaunchedEffect
        delay(50) // let the dialog's content be laid out
        focusManager.moveFocus(FocusDirection.Next)
    }
}
