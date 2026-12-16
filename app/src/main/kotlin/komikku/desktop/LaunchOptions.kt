package komikku.desktop

import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit

/**
 * How the app was started: under gamescope (Steam Deck / Steam Frame / Big Picture) there is no window manager,
 * so the window must cover the screen by itself and every dialog has to be drawn inside it.
 */
object LaunchOptions {
    /** Running inside gamescope (Steam Deck, Steam Frame, Steam Big Picture). */
    val gamescope: Boolean =
        System.getenv("GAMESCOPE_WAYLAND_DISPLAY") != null ||
            System.getenv("SteamDeck") == "1" ||
            System.getenv("SteamGamepadUI") == "1"

    /** Started by Steam (gamescope, or a non-Steam game shortcut): its on-screen keyboard is available. */
    val steam: Boolean = gamescope || System.getenv("SteamGameId") != null || System.getenv("SteamAppId") != null

    /** Shows Steam's on-screen keyboard (gamepad text input), when running under Steam. */
    fun openSteamKeyboard() {
        if (!steam) return
        runCatching { ProcessBuilder("xdg-open", "steam://open/keyboard").redirectErrorStream(true).start() }
    }

    /** Borderless window covering the whole screen, ignoring the saved size. */
    var fullscreen: Boolean = false
        private set

    /** Dialogs and file pickers drawn inside the main window instead of separate (native) windows. */
    var inWindowDialogs: Boolean = false
        private set

    fun parse(args: Array<String>) {
        val env = System.getenv("KOMIKKU_FULLSCREEN")
        fullscreen =
            when {
                "--windowed" in args || env == "0" -> false
                "--fullscreen" in args || env == "1" -> true
                else -> gamescope
            }
        inWindowDialogs = gamescope || fullscreen
    }

    /** Bounds of the default screen, in the same (scaled) units as Compose's dp for a window. */
    fun screenBounds(): Rectangle =
        runCatching { GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds }
            .getOrElse { Rectangle(0, 0, 1280, 800) }

    /** UI scale used until the user picks one: larger under gamescope, where the screen is seen from afar. */
    fun defaultUiScale(): Float {
        if (!gamescope) return 1f
        return if (screenBounds().height >= 1200) 1.5f else 1.25f
    }

    /**
     * Stable X11 WM_CLASS ("komikku-desktop", same as StartupWMClass in the .desktop file) instead of the one AWT
     * derives from the main class. Steam and desktops identify the window (and its controller config) with it.
     */
    fun setWmClass(name: String = "komikku-desktop") {
        runCatching {
            val toolkit = Toolkit.getDefaultToolkit()
            val field = toolkit.javaClass.getDeclaredField("awtAppClassName")
            field.isAccessible = true
            field.set(toolkit, name)
        }
    }
}
