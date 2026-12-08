package komikku.desktop.core

import android.app.Application
import android.os.Looper
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import io.github.oshai.kotlinlogging.KotlinLogging
import komikku.desktop.core.extension.ExtensionManager
import komikku.desktop.core.extension.SourceManager
import komikku.desktop.core.webview.CEFManager
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import nl.adaptivity.xmlutil.XmlDeclMode
import nl.adaptivity.xmlutil.core.XmlVersion
import nl.adaptivity.xmlutil.serialization.XML
import okhttp3.Cookie
import org.cef.network.CefCookie
import org.cef.network.CefCookieManager
import org.koin.core.context.startKoin
import org.koin.dsl.module
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import xyz.nulldev.androidcompat.AndroidCompat
import xyz.nulldev.androidcompat.AndroidCompatInitializer
import xyz.nulldev.androidcompat.androidCompatModule
import xyz.nulldev.androidcompat.webkit.KcefWebViewProvider
import xyz.nulldev.ts.config.configManagerModule
import java.io.File
import java.util.Date
import java.util.Locale

/** Emulated Android application object handed to extensions. */
class KomikkuApplication : Application()

object CoreBootstrap {
    private val logger = KotlinLogging.logger {}

    @Volatile
    private var started = false

    /**
     * Initializes the Android compatibility layer, dependency injection (Koin, exposed to
     * extensions through Injekt) and the extension runtime.
     */
    @OptIn(DelicateCoroutinesApi::class)
    @Synchronized
    fun start(dataRoot: File) {
        if (started) return
        started = true

        // Must be set before anything resolves the AndroidCompat root dir.
        System.setProperty("komikku.desktop.rootDir", dataRoot.absolutePath)
        CoreConfig.init(dataRoot)

        // Android main looper, some extensions post to Handler(Looper.getMainLooper())
        Thread(
            {
                Looper.prepareMainLooper()
                Looper.loop()
            },
            "android-main-looper",
        ).apply { isDaemon = true }.start()

        val app = KomikkuApplication()
        startKoin {
            modules(
                module {
                    single<Application> { app }
                    single { NetworkHelper(app) }
                    single { JavaScriptEngine(app) }
                    single<Json> {
                        Json {
                            ignoreUnknownKeys = true
                            explicitNulls = false
                        }
                    }
                    single<XML> {
                        XML.v1 {
                            policy {
                                ignoreUnknownChildren()
                                autoPolymorphic = true
                            }
                            xmlDeclMode = XmlDeclMode.Charset
                            xmlVersion = XmlVersion.XML10
                            setIndent(2)
                        }
                    }
                    single<ProtoBuf> { ProtoBuf }
                    single { SourceManager() }
                    single { ExtensionManager(get(), get()) }
                    single<KcefWebViewProvider.InitBrowserHandler> {
                        object : KcefWebViewProvider.InitBrowserHandler {
                            override fun init(provider: KcefWebViewProvider) {
                                syncCookiesToCef()
                            }
                        }
                    }
                },
                androidCompatModule(),
                configManagerModule(),
            )
        }

        AndroidCompatInitializer().init()
        AndroidCompat().startApp(app)

        // Source ids depend on String.lowercase(), keep it stable like Android.
        Locale.setDefault(Locale.ENGLISH)

        Injekt
            .get<NetworkHelper>()
            .userAgentFlow
            .onEach { System.setProperty("http.agent", it) }
            .launchIn(GlobalScope)

        CEFManager.init()
        logger.info { "Core started, data in $dataRoot" }
    }

    /** Copies the OkHttp cookies (extensions) into Chromium. */
    fun syncCookiesToCef() {
        val network = Injekt.get<NetworkHelper>()
        val manager = CefCookieManager.getGlobalManager() ?: return
        network.cookieStore.getStoredCookies().forEach { cookie ->
            runCatching { manager.setCookie("https://" + cookie.domain, cookie.toCefCookie()) }
        }
    }

    private fun Cookie.toCefCookie(): CefCookie =
        CefCookie(
            name,
            value,
            if (hostOnly) domain else ".$domain",
            path,
            secure,
            httpOnly,
            Date(),
            null,
            expiresAt < 253402300799999L,
            Date(expiresAt),
        )
}
