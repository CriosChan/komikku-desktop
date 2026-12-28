package komikku.desktop.shell

import logcat.LogPriority
import uy.kohesive.injekt.api.get
import tachiyomi.core.common.util.system.logcat
import org.lwjgl.sdl.SDLEvents.SDL_EVENT_GAMEPAD_ADDED
import org.lwjgl.sdl.SDLEvents.SDL_EVENT_GAMEPAD_AXIS_MOTION
import org.lwjgl.sdl.SDLEvents.SDL_EVENT_GAMEPAD_BUTTON_DOWN
import org.lwjgl.sdl.SDLEvents.SDL_EVENT_GAMEPAD_BUTTON_UP
import org.lwjgl.sdl.SDLEvents.SDL_EVENT_GAMEPAD_REMOVED
import org.lwjgl.sdl.SDLEvents.SDL_PollEvent
import org.lwjgl.sdl.SDLEvents.SDL_WaitEventTimeout
import org.lwjgl.sdl.SDLGamepad.SDL_CloseGamepad
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_AXIS_LEFTX
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_AXIS_LEFTY
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_AXIS_LEFT_TRIGGER
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_AXIS_RIGHTY
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_AXIS_RIGHT_TRIGGER
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_BACK
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_DOWN
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_LEFT
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_RIGHT
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_UP
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_EAST
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_LEFT_SHOULDER
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_NORTH
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_SOUTH
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_START
import org.lwjgl.sdl.SDLGamepad.SDL_GAMEPAD_BUTTON_WEST
import org.lwjgl.sdl.SDLGamepad.SDL_GetGamepadName
import org.lwjgl.sdl.SDLGamepad.SDL_OpenGamepad
import org.lwjgl.sdl.SDLHints.SDL_HINT_JOYSTICK_ALLOW_BACKGROUND_EVENTS
import org.lwjgl.sdl.SDLHints.SDL_SetHint
import org.lwjgl.sdl.SDLInit.SDL_INIT_GAMEPAD
import org.lwjgl.sdl.SDLInit.SDL_Init
import org.lwjgl.sdl.SDLInit.SDL_Quit
import org.lwjgl.sdl.SDL_Event
import java.awt.EventQueue
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseWheelEvent
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.sign

/**
 * Native gamepad support (SDL3 through LWJGL), for when no Steam Input keyboard mapping is used.
 *
 * Buttons are turned into the key presses the app already understands, so the gamepad drives the same code as the
 * keyboard ([KeyNav] focus navigation, reader shortcuts):
 * - D-pad / left stick: arrows (repeated while held) — A: Enter — B / Back: Escape — X: Shift+Enter (secondary
 *   action) — Y: B — Start: M (reader menu);
 * - LB / RB: Left / Right arrows (repeated while held: page turns following the reading direction, like the
 *   keyboard) — LT / RT: Page Up / Page Down (previous / next page);
 * - right stick: scrolling (webtoon, lists).
 * Only sent while one of the app's windows has the focus.
 */
object DesktopGamepad {
    /** Settings → Advanced → Gamepad: off when Steam Input (or another tool) already maps the gamepad to keys. */
    val enabled: tachiyomi.core.common.preference.Preference<Boolean> by lazy {
        uy.kohesive.injekt.Injekt.get<tachiyomi.core.common.preference.PreferenceStore>()
            .getBoolean("desktop_native_gamepad", true)
    }

    /** The group SettingsAdvancedScreen.kt.patch adds. */
    fun settingsGroup() = eu.kanade.presentation.more.settings.Preference.PreferenceGroup(
        title = "Gamepad",
        preferenceItems = kotlinx.collections.immutable.persistentListOf(
            eu.kanade.presentation.more.settings.Preference.PreferenceItem.SwitchPreference(
                preference = enabled,
                title = "Native gamepad support",
                subtitle = "Navigate and read with a gamepad. Turn off if Steam Input already maps it to the keyboard.",
            ),
        ),
    )

    @Volatile
    private var thread: Thread? = null

    @Volatile
    private var running = false

    @Synchronized
    fun start(window: Window) {
        // Test instances: don't take the input of the pads plugged in for something else
        if (running || System.getProperty("komikku.desktop.noGamepad") != null) return
        thread?.join(2000) // previous SDL session still shutting down
        running = true
        thread =
            Thread({ runCatching { loop(window) }.onFailure { logcat(LogPriority.WARN, it) { "Gamepad support unavailable" } } }, "gamepad")
                .apply {
                    isDaemon = true
                    start()
                }
    }

    @Synchronized
    fun stop() {
        running = false
    }

    private const val REPEAT_DELAY_MS = 400L
    private const val REPEAT_INTERVAL_MS = 90L
    private const val STICK_PRESS = 0.6f
    private const val STICK_RELEASE = 0.4f
    private const val TRIGGER_PRESS = 0.6f
    private const val SCROLL_DEAD_ZONE = 0.25f

    /** Directions currently held (d-pad or left stick), with the time of their next repeat. */
    private val held = HashMap<Int, Long>()
    private val stickDirs = HashSet<Int>()
    private val triggers = HashSet<Int>()
    private var rightStickY = 0f

    /** Several devices may mirror the same gamepad (e.g. Steam's virtual one): only follow the last one used. */
    private var activeDevice = -1
    private var activeUntil = 0L

    private fun loop(window: Window) {
        SDL_SetHint(SDL_HINT_JOYSTICK_ALLOW_BACKGROUND_EVENTS, "1") // focus is checked on our side (no SDL window)
        check(SDL_Init(SDL_INIT_GAMEPAD)) { "SDL_Init failed" }
        logcat(LogPriority.INFO) { "Gamepad support started (SDL3)" }
        val opened = HashMap<Int, Long>()
        val event = SDL_Event.malloc()
        try {
            while (running) {
                if (SDL_WaitEventTimeout(event, 16)) {
                    do {
                        handle(event, opened)
                    } while (running && SDL_PollEvent(event))
                }
                tick(window)
            }
        } finally {
            event.free()
            opened.values.forEach { SDL_CloseGamepad(it) }
            SDL_Quit()
            held.clear()
            stickDirs.clear()
            triggers.clear()
            rightStickY = 0f
            logcat(LogPriority.INFO) { "Gamepad support stopped" }
        }
    }

    private fun handle(
        event: SDL_Event,
        opened: HashMap<Int, Long>,
    ) {
        when (event.type()) {
            SDL_EVENT_GAMEPAD_ADDED -> {
                val id = event.gdevice().which()
                val pad = SDL_OpenGamepad(id)
                if (pad != 0L) {
                    opened[id] = pad
                    logcat(LogPriority.INFO) { "Gamepad connected: ${SDL_GetGamepadName(pad)}" }
                }
            }
            SDL_EVENT_GAMEPAD_REMOVED -> opened.remove(event.gdevice().which())?.let { SDL_CloseGamepad(it) }
            SDL_EVENT_GAMEPAD_BUTTON_DOWN, SDL_EVENT_GAMEPAD_BUTTON_UP -> {
                val b = event.gbutton()
                if (!accept(b.which(), significant = true)) return
                button(b.button().toInt(), b.down())
            }
            SDL_EVENT_GAMEPAD_AXIS_MOTION -> {
                val a = event.gaxis()
                val value = a.value() / 32767f
                if (!accept(a.which(), significant = abs(value) > STICK_RELEASE)) return
                axis(a.axis().toInt(), value)
            }
        }
    }

    private fun accept(
        device: Int,
        significant: Boolean,
    ): Boolean {
        val now = System.currentTimeMillis()
        if (device != activeDevice && now < activeUntil) return false
        if (significant) {
            activeDevice = device
            activeUntil = now + 500
        }
        return true
    }

    private fun button(
        button: Int,
        down: Boolean,
    ) {
        val direction =
            when (button) {
                SDL_GAMEPAD_BUTTON_DPAD_UP -> KeyEvent.VK_UP
                SDL_GAMEPAD_BUTTON_DPAD_DOWN -> KeyEvent.VK_DOWN
                SDL_GAMEPAD_BUTTON_DPAD_LEFT -> KeyEvent.VK_LEFT
                SDL_GAMEPAD_BUTTON_DPAD_RIGHT -> KeyEvent.VK_RIGHT
                else -> null
            }
        if (direction != null) return direction(direction, down)
        when (button) {
            SDL_GAMEPAD_BUTTON_LEFT_SHOULDER -> return direction(KeyEvent.VK_LEFT, down)
            SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER -> return direction(KeyEvent.VK_RIGHT, down)
        }
        val (key, modifiers) =
            when (button) {
                SDL_GAMEPAD_BUTTON_SOUTH -> KeyEvent.VK_ENTER to 0
                SDL_GAMEPAD_BUTTON_EAST, SDL_GAMEPAD_BUTTON_BACK -> KeyEvent.VK_ESCAPE to 0
                SDL_GAMEPAD_BUTTON_WEST -> KeyEvent.VK_ENTER to InputEvent.SHIFT_DOWN_MASK
                SDL_GAMEPAD_BUTTON_NORTH -> KeyEvent.VK_B to 0
                SDL_GAMEPAD_BUTTON_START -> KeyEvent.VK_M to 0
                else -> return
            }
        postKey(key, modifiers, down)
    }

    private fun axis(
        axis: Int,
        value: Float,
    ) {
        when (axis) {
            SDL_GAMEPAD_AXIS_LEFTX -> stick(value, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT)
            SDL_GAMEPAD_AXIS_LEFTY -> stick(value, KeyEvent.VK_UP, KeyEvent.VK_DOWN)
            SDL_GAMEPAD_AXIS_RIGHTY -> rightStickY = value
            SDL_GAMEPAD_AXIS_LEFT_TRIGGER -> trigger(axis, KeyEvent.VK_PAGE_UP, value)
            SDL_GAMEPAD_AXIS_RIGHT_TRIGGER -> trigger(axis, KeyEvent.VK_PAGE_DOWN, value)
        }
    }

    private fun stick(
        value: Float,
        negative: Int,
        positive: Int,
    ) {
        for ((key, pushed) in listOf(negative to -value, positive to value)) {
            val isDown = key in stickDirs
            if (!isDown && pushed > STICK_PRESS) {
                stickDirs += key
                direction(key, true)
            } else if (isDown && pushed < STICK_RELEASE) {
                stickDirs -= key
                direction(key, false)
            }
        }
    }

    private fun trigger(
        axis: Int,
        key: Int,
        value: Float,
    ) {
        val isDown = axis in triggers
        if (!isDown && value > TRIGGER_PRESS) {
            triggers += axis
            postKey(key, 0, true)
        } else if (isDown && value < TRIGGER_PRESS / 2) {
            triggers -= axis
            postKey(key, 0, false)
        }
    }

    private fun direction(
        key: Int,
        down: Boolean,
    ) {
        if (down) {
            held[key] = System.currentTimeMillis() + REPEAT_DELAY_MS
        } else {
            held.remove(key)
        }
        postKey(key, 0, down)
    }

    /** Key repeat of held directions, and right stick scrolling. */
    private fun tick(window: Window) {
        val now = System.currentTimeMillis()
        for ((key, next) in held) {
            if (now >= next) {
                held[key] = now + REPEAT_INTERVAL_MS
                postKey(key, 0, true)
            }
        }
        val y = rightStickY
        if (abs(y) > SCROLL_DEAD_ZONE) {
            // Quadratic: slow and precise near the center, fast at full tilt.
            val t = ((abs(y) - SCROLL_DEAD_ZONE) / (1 - SCROLL_DEAD_ZONE)).coerceAtMost(1f)
            postScroll(window, sign(y) * 0.3 * t * t)
        }
    }

    private fun focusOwner() = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner

    private fun postKey(
        key: Int,
        modifiers: Int,
        down: Boolean,
    ) = EventQueue.invokeLater {
        val target = focusOwner() ?: return@invokeLater
        val id = if (down) KeyEvent.KEY_PRESSED else KeyEvent.KEY_RELEASED
        // No KEY_TYPED: nothing gets typed into a focused text field.
        Toolkit.getDefaultToolkit().systemEventQueue.postEvent(
            KeyEvent(target, id, System.currentTimeMillis(), modifiers, key, KeyEvent.CHAR_UNDEFINED),
        )
    }

    private fun postScroll(
        window: Window,
        rotation: Double,
    ) = EventQueue.invokeLater {
        if (!window.isFocused) return@invokeLater
        // Scrolls what is in the middle of the window, like a mouse wheel there.
        val x = window.width / 2
        val y = window.height / 2
        // Compose listens to the wheel on a container, not on the canvas under the pointer.
        val target =
            generateSequence(SwingUtilities.getDeepestComponentAt(window, x, y)) { it.parent }
                .firstOrNull { it.mouseWheelListeners.isNotEmpty() } ?: return@invokeLater
        val point = SwingUtilities.convertPoint(window, x, y, target)
        val screen = window.locationOnScreen
        Toolkit.getDefaultToolkit().systemEventQueue.postEvent(
            MouseWheelEvent(
                target,
                MouseWheelEvent.MOUSE_WHEEL,
                System.currentTimeMillis(),
                0,
                point.x,
                point.y,
                screen.x + x,
                screen.y + y,
                0,
                false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL,
                3, // like a real wheel notch: Compose scales the rotation by it
                if (rotation > 0) 1 else -1,
                rotation,
            ),
        )
    }
}
