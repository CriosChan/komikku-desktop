package komikku.desktop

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
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import komikku.desktop.ui.AppShell
import komikku.desktop.ui.components.WindowActions
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI
import javax.swing.JFileChooser
import kotlin.system.exitProcess

fun main() {
    // Smoother scaling of manga pages and hardware rendering where available
    System.setProperty("skiko.renderApi", System.getProperty("skiko.renderApi") ?: "OPENGL")
    System.setProperty("sun.java2d.uiScale.enabled", "true")

    AppContainer.init()
    val prefs = AppContainer.prefs

    application {
        val windowState =
            rememberWindowState(
                size = DpSize(prefs.windowWidth.get().dp, prefs.windowHeight.get().dp),
                placement = if (prefs.windowMaximized.get()) WindowPlacement.Maximized else WindowPlacement.Floating,
            )
        var previousPlacement by remember { mutableStateOf(windowState.placement) }
        val fullscreen = windowState.placement == WindowPlacement.Fullscreen

        Window(
            onCloseRequest = {
                prefs.windowMaximized.set(windowState.placement == WindowPlacement.Maximized)
                if (windowState.placement == WindowPlacement.Floating) {
                    prefs.windowWidth.set(windowState.size.width.value.toInt())
                    prefs.windowHeight.set(windowState.size.height.value.toInt())
                }
                exitApplication()
                exitProcess(0)
            },
            state = windowState,
            title = "Komikku",
            icon = painterResource("icon.png"),
            onPreviewKeyEvent = { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.F11) {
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
        ) {
            val actions =
                remember(window) {
                    object : WindowActions {
                        override val isFullscreen: Boolean get() = windowState.placement == WindowPlacement.Fullscreen

                        override fun toggleFullscreen() {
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
                        ): File? {
                            val dialog = FileDialog(window as Frame, title, FileDialog.LOAD)
                            if (extensions.isNotEmpty()) {
                                dialog.setFilenameFilter { _, name -> extensions.any { name.endsWith(".$it", ignoreCase = true) } }
                            }
                            dialog.isVisible = true
                            return dialog.file?.let { File(dialog.directory, it) }
                        }

                        override fun pickDirectory(title: String): File? {
                            val chooser =
                                JFileChooser().apply {
                                    dialogTitle = title
                                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                                }
                            return if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
                        }

                        override fun saveFile(
                            title: String,
                            defaultName: String,
                        ): File? {
                            val dialog = FileDialog(window as Frame, title, FileDialog.SAVE)
                            dialog.file = defaultName
                            dialog.isVisible = true
                            return dialog.file?.let { File(dialog.directory, it) }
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
