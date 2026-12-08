package komikku.desktop.ui.webview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import eu.kanade.tachiyomi.network.NetworkHelper
import io.github.oshai.kotlinlogging.KotlinLogging
import komikku.desktop.AppContainer
import komikku.desktop.core.CoreBootstrap
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.browser.CefRendering
import org.cef.handler.CefDisplayHandlerAdapter
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefLoadHandler
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefRenderHandlerAdapter
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefScreenInfo
import org.cef.network.CefCookie
import org.cef.network.CefCookieManager
import org.cef.network.CefRequest
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import xyz.nulldev.androidcompat.webkit.CefHelper
import xyz.nulldev.androidcompat.webkit.dispose
import java.awt.Cursor
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import komikku.desktop.core.webview.Platform
import kotlin.math.roundToInt
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.swing.JPanel

/**
 * A Chromium browser rendered off-screen (no native window): CEF paints into a buffer that is drawn by Compose,
 * and mouse/keyboard events are forwarded to it. It is therefore really embedded in the UI.
 *
 * [interceptUrl] is called for every navigation; returning true cancels it (used for OAuth redirects).
 */
class OffscreenBrowser private constructor(
    private val client: CefClient,
    private val initialUrl: String,
    private val interceptUrl: ((String) -> Boolean)?,
    private val userAgent: String?,
) {
    var frame by mutableStateOf<ImageBitmap?>(null)
        private set
    var title by mutableStateOf(initialUrl)
        private set
    var url by mutableStateOf(initialUrl)
        private set
    var loading by mutableStateOf(true)
        private set
    var canGoBack by mutableStateOf(false)
        private set
    var canGoForward by mutableStateOf(false)
        private set
    var cursorType by mutableIntStateOf(Cursor.DEFAULT_CURSOR)
        private set

    /** Event source for the synthesized AWT events. */
    private val component = JPanel()

    @Volatile private var widthDip = 800

    @Volatile private var heightDip = 600

    @Volatile private var scale = 1.0

    @Volatile private var disposed = false
    private var browserReady = false

    // Pixels of the page and of the popup widget (e.g. <select> dropdowns), BGRA premultiplied.
    private val lock = Any()
    private var mainPixels = ByteArray(0)
    private var mainWidth = 0
    private var mainHeight = 0
    private var popupPixels = ByteArray(0)
    private var popupWidth = 0
    private var popupHeight = 0
    private var popupRect: Rectangle? = null
    private var popupVisible = false

    private val renderHandler =
        object : CefRenderHandlerAdapter() {
            override fun getViewRect(browser: CefBrowser): Rectangle = Rectangle(0, 0, widthDip, heightDip)

            override fun getScreenInfo(
                browser: CefBrowser,
                screenInfo: CefScreenInfo,
            ): Boolean {
                val rect = Rectangle(0, 0, widthDip, heightDip)
                screenInfo.Set(scale, 32, 8, false, rect, rect)
                return true
            }

            override fun getDeviceScaleFactor(browser: CefBrowser): Double = scale

            override fun getScreenPoint(
                browser: CefBrowser,
                viewPoint: Point,
            ): Point = Point(viewPoint)

            override fun onPopupShow(
                browser: CefBrowser,
                show: Boolean,
            ) {
                synchronized(lock) {
                    popupVisible = show
                    if (!show) popupRect = null
                }
                publish()
            }

            override fun onPopupSize(
                browser: CefBrowser,
                size: Rectangle,
            ) {
                synchronized(lock) { popupRect = Rectangle(size) }
            }

            override fun onPaint(
                browser: CefBrowser,
                popup: Boolean,
                dirtyRects: Array<out Rectangle>?,
                buffer: ByteBuffer,
                width: Int,
                height: Int,
            ) {
                if (width <= 0 || height <= 0 || disposed) return
                synchronized(lock) {
                    val size = width * height * 4
                    val target =
                        if (popup) {
                            if (popupPixels.size != size) popupPixels = ByteArray(size)
                            popupWidth = width
                            popupHeight = height
                            popupPixels
                        } else {
                            if (mainPixels.size != size) mainPixels = ByteArray(size)
                            mainWidth = width
                            mainHeight = height
                            mainPixels
                        }
                    buffer.order(ByteOrder.LITTLE_ENDIAN).position(0)
                    buffer.get(target, 0, size)
                }
                publish()
            }

            override fun onCursorChange(
                browser: CefBrowser,
                cursorType: Int,
            ): Boolean {
                this@OffscreenBrowser.cursorType = cursorType
                return true
            }
        }

    private val browser: CefBrowser

    init {
        client.addDisplayHandler(
            object : CefDisplayHandlerAdapter() {
                override fun onTitleChange(
                    b: CefBrowser?,
                    t: String?,
                ) {
                    if (!t.isNullOrBlank()) title = t
                }

                override fun onAddressChange(
                    b: CefBrowser?,
                    frame: CefFrame?,
                    u: String?,
                ) {
                    if (u == null || u == "about:blank") return
                    url = u
                    interceptUrl?.invoke(u)
                }
            },
        )
        client.addLoadHandler(
            object : CefLoadHandlerAdapter() {
                override fun onLoadingStateChange(
                    b: CefBrowser?,
                    isLoading: Boolean,
                    back: Boolean,
                    forward: Boolean,
                ) {
                    loading = isLoading
                    canGoBack = back
                    canGoForward = forward
                    // A solved challenge (cf_clearance…) is usable by the extensions right away, without leaving.
                    if (!isLoading) copyCookiesToHttpClient()
                }

                override fun onLoadError(
                    b: CefBrowser?,
                    frame: CefFrame?,
                    errorCode: CefLoadHandler.ErrorCode?,
                    errorText: String?,
                    failedUrl: String?,
                ) {
                    // Custom schemes (komikku://…) end up here when not caught by onBeforeBrowse.
                    if (failedUrl != null) interceptUrl?.invoke(failedUrl)
                }
            },
        )
        client.addRequestHandler(
            object : CefRequestHandlerAdapter() {
                override fun onBeforeBrowse(
                    b: CefBrowser?,
                    frame: CefFrame?,
                    request: CefRequest?,
                    userGesture: Boolean,
                    isRedirect: Boolean,
                ): Boolean {
                    val u = request?.url ?: return false
                    return interceptUrl?.invoke(u) == true
                }
            },
        )
        client.addLifeSpanHandler(
            object : CefLifeSpanHandlerAdapter() {
                override fun onAfterCreated(b: CefBrowser) {
                    // Same user agent as the HTTP client (or the source), so that Cloudflare cookies stay valid
                    // for the extensions. By default it is Chromium's own UA: no override, so the client hints and
                    // the iframes (Turnstile) see exactly the same browser.
                    val ua = userAgent ?: AppContainer.network.defaultUserAgentProvider()
                    if (ua == Platform.chromiumUserAgent) {
                        browserReady = true
                        b.loadURL(initialUrl)
                        return
                    }
                    logger.info { "WebView with an overridden user agent, Cloudflare challenges may fail: $ua" }
                    val args = """{"userAgent": ${JsonPrimitive(ua)}}"""
                    b.devToolsClient.executeDevToolsMethod("Emulation.setUserAgentOverride", args).whenComplete { _, ex ->
                        if (ex != null) logger.warn(ex) { "Failed to set the user agent" }
                        browserReady = true
                        b.loadURL(initialUrl)
                    }
                }

                // Links opening a new window are loaded in the same view.
                override fun onBeforePopup(
                    b: CefBrowser?,
                    frame: CefFrame?,
                    targetUrl: String?,
                    targetFrameName: String?,
                ): Boolean {
                    if (targetUrl != null && interceptUrl?.invoke(targetUrl) != true) b?.loadURL(targetUrl)
                    return true
                }
            },
        )
        browser = client.createBrowser("about:blank", CefRendering.CefRenderingWithHandler(renderHandler, component), false)
        browser.createImmediately()
    }

    private fun publish() {
        if (disposed) return
        val bitmap =
            synchronized(lock) {
                if (mainWidth == 0) return
                val pixels =
                    if (popupVisible && popupRect != null && popupWidth > 0) {
                        mainPixels.copyOf().also { overlayPopup(it) }
                    } else {
                        mainPixels.copyOf()
                    }
                Bitmap().apply {
                    allocPixels(ImageInfo(mainWidth, mainHeight, ColorType.BGRA_8888, ColorAlphaType.PREMUL))
                    installPixels(pixels)
                    setImmutable()
                }
            }
        frame = bitmap.asComposeImageBitmap()
    }

    /** Draws the popup widget over the page (called with [lock] held). */
    private fun overlayPopup(target: ByteArray) {
        val rect = popupRect ?: return
        val x0 = (rect.x * scale).toInt()
        val y0 = (rect.y * scale).toInt()
        for (row in 0 until popupHeight) {
            val y = y0 + row
            if (y !in 0 until mainHeight) continue
            val startX = maxOf(0, x0)
            val endX = minOf(mainWidth, x0 + popupWidth)
            if (endX <= startX) continue
            val src = (row * popupWidth + (startX - x0)) * 4
            val dst = (y * mainWidth + startX) * 4
            System.arraycopy(popupPixels, src, target, dst, (endX - startX) * 4)
        }
    }

    fun resize(
        widthPx: Int,
        heightPx: Int,
        density: Float,
    ) {
        if (widthPx <= 0 || heightPx <= 0) return
        val scaleChanged = density.toDouble() != scale
        scale = density.toDouble()
        widthDip = (widthPx / density).toInt().coerceAtLeast(1)
        heightDip = (heightPx / density).toInt().coerceAtLeast(1)
        if (scaleChanged) browser.notifyScreenInfoChanged()
        browser.wasResized(widthDip, heightDip)
    }

    fun sendMouse(
        awt: MouseEvent,
        xPx: Float,
        yPx: Float,
    ) {
        if (disposed) return
        val x = (xPx / scale).toInt()
        val y = (yPx / scale).toInt()
        if (awt is MouseWheelEvent) {
            // CEF takes the rotation as a pixel delta, positive = up; AWT gives notches, positive = down.
            // One notch scrolls "scrollAmount" lines (3 by default) of ~40 px, like Chromium's native wheel.
            val pixels = -awt.preciseWheelRotation * awt.scrollAmount.coerceAtLeast(1) * WHEEL_LINE_PX
            val rotation = pixels.roundToInt().takeIf { it != 0 } ?: if (pixels > 0) 1 else -1
            browser.sendMouseWheelEvent(
                MouseWheelEvent(
                    component, awt.id, awt.`when`, awt.modifiersEx, x, y, x, y, awt.clickCount, false,
                    MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, rotation, pixels,
                ),
            )
        } else {
            browser.sendMouseEvent(
                MouseEvent(component, awt.id, awt.`when`, awt.modifiersEx, x, y, awt.clickCount, awt.isPopupTrigger, awt.button),
            )
        }
    }

    fun sendKey(awt: KeyEvent) {
        if (disposed) return
        browser.sendKeyEvent(KeyEvent(component, awt.id, awt.`when`, awt.modifiersEx, awt.keyCode, awt.keyChar, awt.keyLocation))
    }

    fun setFocus(focused: Boolean) {
        if (!disposed) browser.setFocus(focused)
    }

    fun goBack() = browser.goBack()

    fun goForward() = browser.goForward()

    fun reload() = browser.reload()

    fun load(url: String) = browser.loadURL(url)

    fun dispose() {
        if (disposed) return
        disposed = true
        runCatching { browser.dispose() }
        runCatching { client.dispose() }
        frame = null
    }

    companion object {
        private const val WHEEL_LINE_PX = 40.0

        private val logger = KotlinLogging.logger {}

        /** Starts CEF if needed (downloading it the first time) and creates a browser. */
        suspend fun create(
            url: String,
            interceptUrl: ((String) -> Boolean)? = null,
            userAgent: String? = null,
        ): OffscreenBrowser {
            val client = CefHelper.createClient()
            CoreBootstrap.syncCookiesToCef()
            return OffscreenBrowser(client, url, interceptUrl, userAgent)
        }

        /** Copies every Chromium cookie into the OkHttp cookie store used by the extensions. */
        fun copyCookiesToHttpClient(network: NetworkHelper = AppContainer.network) {
            val manager = CefCookieManager.getGlobalManager() ?: return
            val store = network.cookieStore
            manager.visitAllCookies { cookie: CefCookie, _, _, _ ->
                runCatching {
                    val domain = cookie.domain.trimStart('.')
                    val url = "https://$domain${cookie.path ?: "/"}".toHttpUrlOrNull() ?: return@runCatching
                    val builder =
                        Cookie
                            .Builder()
                            .name(cookie.name)
                            .value(cookie.value)
                            .path(cookie.path ?: "/")
                    if (cookie.domain.startsWith(".")) builder.domain(domain) else builder.hostOnlyDomain(domain)
                    if (cookie.secure) builder.secure()
                    if (cookie.httponly) builder.httpOnly()
                    if (cookie.hasExpires && cookie.expires != null) builder.expiresAt(cookie.expires.time)
                    store.addAll(url, listOf(builder.build()))
                }
                true
            }
        }
    }
}

/** Displays an [OffscreenBrowser] and forwards input to it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BrowserView(
    browser: OffscreenBrowser,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val focus = remember { FocusRequester() }
    val frame = browser.frame
    Box(
        modifier
            .onSizeChanged { browser.resize(it.width, it.height, density) }
            .focusRequester(focus)
            .onFocusChanged { browser.setFocus(it.isFocused) }
            .focusable()
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(browser.cursorType.coerceIn(0, 13))))
            .onPointerEvent(PointerEventType.Press) { e ->
                runCatching { focus.requestFocus() }
                forwardPointer(browser, e)
            }.onPointerEvent(PointerEventType.Release) { forwardPointer(browser, it) }
            .onPointerEvent(PointerEventType.Move) { forwardPointer(browser, it) }
            .onPointerEvent(PointerEventType.Enter) { forwardPointer(browser, it) }
            .onPointerEvent(PointerEventType.Exit) { forwardPointer(browser, it) }
            .onPointerEvent(PointerEventType.Scroll) { forwardPointer(browser, it) }
            .onKeyEvent { e ->
                val awt = e.nativeKeyEvent as? KeyEvent ?: return@onKeyEvent false
                browser.sendKey(awt)
                true
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(Color.White)
            if (frame != null) drawImage(frame)
        }
    }
}

private fun forwardPointer(
    browser: OffscreenBrowser,
    event: androidx.compose.ui.input.pointer.PointerEvent,
) {
    val awt = event.nativeEvent as? MouseEvent ?: return
    val position = event.changes.firstOrNull()?.position ?: return
    browser.sendMouse(awt, position.x, position.y)
}
