package komikku.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import komikku.desktop.input.Gamepad
import komikku.desktop.ui.AppShell
import komikku.desktop.ui.components.FilePicker
import komikku.desktop.ui.components.KeyNav
import komikku.desktop.ui.components.WindowActions
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI
import javax.swing.JFileChooser
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    // Smoother scaling of manga pages and hardware rendering where available
    System.setProperty("skiko.renderApi", System.getProperty("skiko.renderApi") ?: "OPENGL")
    System.setProperty("sun.java2d.uiScale.enabled", "true")
    LaunchOptions.parse(args)
    LaunchOptions.setWmClass()

    AppContainer.init()
    val prefs = AppContainer.prefs
    // Without a window manager (gamescope) nothing places nor resizes the window: it has to cover the screen
    // by itself, borderless at (0,0). The saved size is ignored and not overwritten.
    val kiosk = LaunchOptions.fullscreen
    val screen = LaunchOptions.screenBounds()

    application {
        val windowState =
            rememberWindowState(
                size =
                    if (kiosk) {
                        DpSize(screen.width.dp, screen.height.dp)
                    } else {
                        DpSize(prefs.windowWidth.get().dp, prefs.windowHeight.get().dp)
                    },
                position = if (kiosk) WindowPosition(screen.x.dp, screen.y.dp) else WindowPosition.PlatformDefault,
                placement = if (!kiosk && prefs.windowMaximized.get()) WindowPlacement.Maximized else WindowPlacement.Floating,
            )
        var previousPlacement by remember { mutableStateOf(windowState.placement) }
        val fullscreen = windowState.placement == WindowPlacement.Fullscreen

        Window(
            onCloseRequest = {
                if (!kiosk) prefs.windowMaximized.set(windowState.placement == WindowPlacement.Maximized)
                if (!kiosk && windowState.placement == WindowPlacement.Floating) {
                    prefs.windowWidth.set(windowState.size.width.value.toInt())
                    prefs.windowHeight.set(windowState.size.height.value.toInt())
                }
                exitApplication()
                exitProcess(0)
            },
            state = windowState,
            title = "Komikku",
            icon = painterResource("icon.png"),
            undecorated = kiosk,
            resizable = !kiosk,
            onPreviewKeyEvent = { event ->
                KeyNav.onAnyKey()
                if (!kiosk && event.type == KeyEventType.KeyDown && event.key == Key.F11) {
                    if (fullscreen) {
                        windowState.placement = previousPlacement
                    } else {
                        previousPlacement = windowState.placement
                        windowState.placement = WindowPlacement.Fullscreen
                    }
                    true
                } else {
                    false
                }
            },
            // Arrows / Escape nothing consumed: focus moves and "back".
            onKeyEvent = { event -> KeyNav.dispatchUnhandled(event) },
        ) {
            val gamepad by prefs.nativeGamepad.flow.collectAsState()
            DisposableEffect(window, gamepad) {
                if (gamepad) Gamepad.start(window)
                onDispose { Gamepad.stop() }
            }
            val actions =
                remember(window) {
                    object : WindowActions {
                        override val isFullscreen: Boolean get() = kiosk || windowState.placement == WindowPlacement.Fullscreen

                        override fun toggleFullscreen() {
                            if (kiosk) return
                            if (isFullscreen) {
                                windowState.placement = previousPlacement
                            } else {
                                previousPlacement = windowState.placement
                                windowState.placement = WindowPlacement.Fullscreen
                            }
                        }

                        override fun pickFile(
                            title: String,
                            extensions: List<String>,
                            onPicked: (File) -> Unit,
                        ) {
                            if (LaunchOptions.inWindowDialogs) return FilePicker.pickFile(title, extensions, onPicked)
                            val dialog = FileDialog(window as Frame, title, FileDialog.LOAD)
                            if (extensions.isNotEmpty()) {
                                dialog.setFilenameFilter { _, name -> extensions.any { name.endsWith(".$it", ignoreCase = true) } }
                            }
                            dialog.isVisible = true
                            dialog.file?.let { onPicked(File(dialog.directory, it)) }
                        }

                        override fun pickDirectory(
                            title: String,
                            onPicked: (File) -> Unit,
                        ) {
                            if (LaunchOptions.inWindowDialogs) return FilePicker.pickDirectory(title, onPicked)
                            val chooser =
                                JFileChooser().apply {
                                    dialogTitle = title
                                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                                }
                            if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) onPicked(chooser.selectedFile)
                        }

                        override fun openInBrowser(url: String) {
                            runCatching {
                                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                                    Desktop.getDesktop().browse(URI(url))
                                } else {
                                    ProcessBuilder("xdg-open", url).start()
                                }
                            }
                        }
                    }
                }
            AppShell(actions)
        }
    }
}
