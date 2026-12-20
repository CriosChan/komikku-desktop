package komikku.desktop.shell

import uy.kohesive.injekt.api.get
import android.app.Application
import android.os.Looper
import androidx.compose.ui.window.application
import ca.gosyer.appdirs.AppDirs
import dev.icerock.moko.resources.MokoResources
import eu.kanade.tachiyomi.App
import androidx.arch.core.executor.ArchTaskExecutor
import androidx.arch.core.executor.DefaultTaskExecutor
import androidx.arch.core.executor.TaskExecutor
import javax.swing.SwingUtilities
import org.koin.core.context.startKoin
import org.koin.dsl.module
import xyz.nulldev.androidcompat.AndroidCompat
import xyz.nulldev.androidcompat.AndroidCompatInitializer
import xyz.nulldev.androidcompat.IntentRouter
import xyz.nulldev.androidcompat.androidCompatModule
import xyz.nulldev.ts.config.configManagerModule
import java.io.File

/** Komikku's Application, created by [bootstrap]. */
lateinit var app: App
    private set

/**
 * Starts the Android layer the way the Android framework would: main looper, android-compat services (Koin), then
 * Komikku's own Application (Injekt modules, logging, Coil, migrations).
 */
fun bootstrap(dataRoot: File) {
    dataRoot.mkdirs()
    // Must be set before anything resolves android-compat's root dir.
    System.setProperty("komikku.desktop.rootDir", dataRoot.absolutePath)

    // Android main looper: Komikku and extensions post to Handler(Looper.getMainLooper())
    val looperReady = java.util.concurrent.CountDownLatch(1)
    Thread(
        {
            Looper.prepareMainLooper()
            looperReady.countDown()
            Looper.loop()
        },
        "android-main-looper",
    ).apply { isDaemon = true }.start()
    looperReady.await()

    // Komikku's GlobalExceptionHandler chains to the platform's default handler
    if (Thread.getDefaultUncaughtExceptionHandler() == null) {
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            System.err.println("Uncaught exception in ${thread.name}")
            e.printStackTrace()
        }
    }

    xyz.nulldev.androidcompat.androidimpl.CustomContext.packageName = eu.kanade.tachiyomi.BuildConfig.APPLICATION_ID
    DesktopNotifications.install()
    xyz.nulldev.androidcompat.service.ServiceSupport.mainThread = java.util.concurrent.Executor { SwingUtilities.invokeLater(it) }
    // Architecture components' "main thread" (LiveData…) is the UI thread: Swing's, where Compose and Dispatchers.Main run
    ArchTaskExecutor.getInstance().setDelegate(object : TaskExecutor() {
        private val io = DefaultTaskExecutor()
        override fun executeOnDiskIO(runnable: Runnable) = io.executeOnDiskIO(runnable)
        override fun postToMainThread(runnable: Runnable) = SwingUtilities.invokeLater(runnable)
        // the android main Looper counts too (Handler(Looper.getMainLooper()) users, e.g. LifecycleService)
        override fun isMainThread(): Boolean =
            SwingUtilities.isEventDispatchThread() || android.os.Looper.getMainLooper()?.isCurrentThread == true
    })
    app = App()
    // Coil only asks the Application for its ImageLoader.Factory on Android: register Komikku's (cover fetchers…)
    coil3.SingletonImageLoader.setSafe { app.newImageLoader(app) }
    startKoin {
        modules(
            module { single<Application> { app } },
            androidCompatModule(),
            configManagerModule(),
        )
    }
    AndroidCompatInitializer().init()
    // Chromium for the WebViews (Cloudflare, logins): downloaded and started the first time one needs it
    komikku.desktop.shell.webview.CEFManager.init(dataRoot)
    MokoResources.installInResourceTable()
    IntentRouter.activityStarter = java.util.function.Consumer { DesktopActivities.start(it) }
    // Like Android, Application.onCreate runs on the main looper, before anything it posts there
    val started = java.util.concurrent.CompletableFuture<Unit>()
    android.os.Handler(Looper.getMainLooper()).post {
        try {
            AndroidCompat().startApp(app)
            started.complete(Unit)
        } catch (e: Throwable) {
            started.completeExceptionally(e)
        }
    }
    started.get()
    // No Google Drive sync on the desktop (see SettingsDataScreen.kt.patch): a choice restored from an Android
    // backup falls back to off
    val syncPreferences: eu.kanade.domain.sync.SyncPreferences = uy.kohesive.injekt.Injekt.get()
    if (syncPreferences.syncService.get() == eu.kanade.tachiyomi.data.sync.SyncManager.SyncService.GOOGLE_DRIVE.value) {
        syncPreferences.syncService.set(eu.kanade.tachiyomi.data.sync.SyncManager.SyncService.NONE.value)
    }
}

fun main(args: Array<String>) {
    LaunchOptions.parse(args)
    LaunchOptions.setWmClass()
    val dataRoot = File(System.getProperty("komikku.desktop.rootDir") ?: AppDirs { appName = "Komikku" }.getUserDataDir())
    // Before anything logs: logback writes <data>/logs/komikku.log
    if (System.getProperty("komikku.desktop.logDir") == null) {
        System.setProperty("komikku.desktop.logDir", File(dataRoot, "logs").path)
    }
    bootstrap(dataRoot)
    application {
        KomikkuWindow(onCloseRequest = ::exitApplication)
    }
}
