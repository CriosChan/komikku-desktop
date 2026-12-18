package komikku.desktop.shell

import android.content.Intent
import androidx.compose.runtime.Composable
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.crash.CrashScreen
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.crash.GlobalExceptionHandler
import eu.kanade.tachiyomi.ui.home.HomeScreen
import javax.swing.SwingUtilities

/** CrashActivity on desktop: Komikku's crash screen; "restart" goes back to the home screen. */
object CrashLauncher {
    fun open(intent: Intent) {
        val exception = GlobalExceptionHandler.getThrowableFromIntent(intent)
        SwingUtilities.invokeLater {
            val navigator = DesktopActivities.navigator ?: return@invokeLater
            if (navigator.lastItem !is DesktopCrashScreen) navigator.push(DesktopCrashScreen(exception))
        }
    }
}

class DesktopCrashScreen(private val exception: Throwable?) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        CrashScreen(
            exception = exception,
            onRestartClick = {
                DesktopWindowCrash.crash = null
                navigator.replaceAll(HomeScreen)
            },
        )
    }
}
