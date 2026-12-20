package komikku.desktop.shell

import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit

/**
 * How the app was started. Under gamescope (Steam Deck / Steam Frame / Big Picture) there is no window manager:
 * nothing places nor resizes the window, and gamescope scales it to the screen keeping its aspect ratio (black bars
 * on the sides for a 1280×860 window on a 16:9 screen). So there the window covers the screen by itself.
 */
object LaunchOptions {
    val gamescope: Boolean =
        System.getenv("GAMESCOPE_WAYLAND_DISPLAY") != null ||
            System.getenv("SteamDeck") == "1" ||
            System.getenv("SteamGamepadUI") == "1"

    /** Borderless window covering the whole screen. `--fullscreen` / `--windowed` or KOMIKKU_FULLSCREEN=1/0. */
    var fullscreen: Boolean = gamescope
        private set

    fun parse(args: Array<String>) {
        val env = System.getenv("KOMIKKU_FULLSCREEN")
        fullscreen = when {
            "--windowed" in args || env == "0" -> false
            "--fullscreen" in args || env == "1" -> true
            else -> gamescope
        }
    }

    /** Bounds of the default screen, in the window's (scaled) units. */
    fun screenBounds(): Rectangle = runCatching {
        val config = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        val scale = config.defaultTransform.scaleX
        config.bounds.let { Rectangle((it.x / scale).toInt(), (it.y / scale).toInt(), (it.width / scale).toInt(), (it.height / scale).toInt()) }
    }.getOrElse { Rectangle(0, 0, 1280, 800) }

    /**
     * Stable X11 WM_CLASS ("komikku-desktop", StartupWMClass of the .desktop file) instead of the one AWT derives from
     * the main class: Steam and the desktops identify the window (and its controller config) with it.
     */
    fun setWmClass(name: String = "komikku-desktop") {
        runCatching {
            val toolkit = Toolkit.getDefaultToolkit()
            toolkit.javaClass.getDeclaredField("awtAppClassName").apply { isAccessible = true }.set(toolkit, name)
        }
    }
}
