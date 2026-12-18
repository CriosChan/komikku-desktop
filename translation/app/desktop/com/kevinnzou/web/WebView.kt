@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE", "INVISIBLE_SETTER")

package com.kevinnzou.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import komikku.desktop.shell.webview.CEFManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import xyz.nulldev.androidcompat.webkit.CefHelper
import xyz.nulldev.androidcompat.webkit.KcefWebViewProvider
import xyz.nulldev.androidcompat.webkit.OffscreenSurface
import java.awt.Cursor
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities

/*
 * Desktop replacement of compose-webview's WebView composable (same signatures, so Komikku's screens compile against
 * it unchanged). Android's version hosts the WebView in an AndroidView; here the WebView is backed by Chromium (KCEF)
 * rendering off-screen, so this composable:
 *  - waits for Chromium without blocking the UI (the first use downloads it),
 *  - creates the WebView on the Android main Looper (WebView's thread),
 *  - draws Chromium's frames and forwards mouse and keyboard to it.
 */

private val androidMain = Executor { Handler(Looper.getMainLooper()).post(it) }.asCoroutineDispatcher()

@Composable
fun WebView(
    state: WebViewState,
    modifier: Modifier = Modifier,
    captureBackPresses: Boolean = true,
    navigator: WebViewNavigator = rememberWebViewNavigator(),
    onCreated: (WebView) -> Unit = {},
    onDispose: (WebView) -> Unit = {},
    client: AccompanistWebViewClient = remember { AccompanistWebViewClient() },
    chromeClient: AccompanistWebChromeClient = remember { AccompanistWebChromeClient() },
    factory: ((Context) -> WebView)? = null,
) = DesktopWebView(
    state,
    modifier,
    captureBackPresses,
    navigator,
    onCreated,
    onDispose,
    client,
    chromeClient,
    factory,
)

@Composable
fun WebView(
    state: WebViewState,
    layoutParams: FrameLayout.LayoutParams,
    modifier: Modifier = Modifier,
    captureBackPresses: Boolean = true,
    navigator: WebViewNavigator = rememberWebViewNavigator(),
    onCreated: (WebView) -> Unit = {},
    onDispose: (WebView) -> Unit = {},
    client: AccompanistWebViewClient = remember { AccompanistWebViewClient() },
    chromeClient: AccompanistWebChromeClient = remember { AccompanistWebChromeClient() },
    factory: ((Context) -> WebView)? = null,
) = DesktopWebView(state, modifier, captureBackPresses, navigator, onCreated, onDispose, client, chromeClient, factory)

/** Layout params mean nothing here: the view takes the composable's size. */
@Composable
private fun DesktopWebView(
    state: WebViewState,
    modifier: Modifier,
    captureBackPresses: Boolean,
    navigator: WebViewNavigator,
    onCreated: (WebView) -> Unit,
    onDispose: (WebView) -> Unit,
    client: AccompanistWebViewClient,
    chromeClient: AccompanistWebChromeClient,
    factory: ((Context) -> WebView)?,
) {
    val context = LocalContext.current
    val webView = state.webView

    BackHandler(captureBackPresses && navigator.canGoBack) { webView?.goBack() }

    if (webView != null) {
        LaunchedEffect(webView, navigator) {
            with(navigator) { webView.handleNavigationEvents() }
        }
        LaunchedEffect(webView, state) {
            snapshotFlow { state.content }.collect { content ->
                withContext(androidMain) {
                    when (content) {
                        is WebContent.Url -> webView.loadUrl(content.url, content.additionalHttpHeaders)
                        is WebContent.Data ->
                            webView.loadDataWithBaseURL(
                                content.baseUrl,
                                content.data,
                                content.mimeType,
                                content.encoding,
                                content.historyUrl,
                            )
                        is WebContent.Post -> webView.postUrl(content.url, content.postData)
                        is WebContent.NavigatorOnly -> Unit
                    }
                }
            }
        }
    }

    client.state = state
    client.navigator = navigator
    chromeClient.state = state

    val currentOnDispose by rememberUpdatedState(onDispose)
    var created by remember { mutableStateOf<WebView?>(null) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    LaunchedEffect(Unit) {
        try {
            // The first use downloads and starts Chromium: wait off the UI thread
            withContext(Dispatchers.IO) {
                // A Chromium that failed to start never reports it: give up after a minute, unless it is downloading
                while (withTimeoutOrNull(60_000) { CefHelper.waitForInit().first() } == null) {
                    if (CEFManager.downloadProgress.value < 0) throw CefHelper.CefException("Chromium did not start")
                }
            }
            val view =
                withContext(androidMain) {
                    (factory?.invoke(context) ?: WebView(context)).apply {
                        onCreated(this)
                        webChromeClient = chromeClient
                        webViewClient = client
                    }
                }
            state.webView = view
            created = view
        } catch (e: Throwable) {
            failure = e
        }
    }
    DisposableEffect(Unit) {
        onDispose { created?.let { currentOnDispose(it) } }
    }

    val view = created
    val surface = (view?.webViewProvider as? KcefWebViewProvider)?.surface
    when {
        failure != null -> WebViewUnavailable(state, failure!!, modifier)
        view == null || surface == null -> WebViewStarting(modifier)
        else -> OffscreenWebView(surface, modifier)
    }
}

@Composable
private fun WebViewStarting(modifier: Modifier) {
    val progress by CEFManager.downloadProgress.collectAsState()
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (progress in 0..99) {
                Text("Downloading Chromium (first use): $progress %")
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.width(320.dp))
            } else {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun WebViewUnavailable(
    state: WebViewState,
    error: Throwable,
    modifier: Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val url = state.lastLoadedUrl ?: (state.content as? WebContent.Url)?.url
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("WebView unavailable", style = MaterialTheme.typography.titleMedium)
            Text(error.message ?: error.javaClass.simpleName, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
            if (url != null) {
                Button(onClick = { uriHandler.openUri(url) }) { Text("Open in browser") }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun OffscreenWebView(
    surface: OffscreenSurface,
    modifier: Modifier,
) {
    val density = LocalDensity.current.density
    val focus = remember { FocusRequester() }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var cursor by remember { mutableIntStateOf(Cursor.DEFAULT_CURSOR) }

    DisposableEffect(surface) {
        // Chromium paints far more often than the UI can show: keep one pending update at most
        val pending = AtomicBoolean(false)
        surface.listener =
            OffscreenSurface.Listener {
                if (pending.compareAndSet(false, true)) {
                    SwingUtilities.invokeLater {
                        pending.set(false)
                        surface.frame()?.let { frame = it.toImageBitmap() }
                        cursor = surface.cursorType
                    }
                }
            }
        onDispose { surface.detach() }
    }

    Box(
        modifier
            .onSizeChanged { surface.resize(it.width, it.height, density) }
            .focusRequester(focus)
            .onFocusChanged { surface.setFocus(it.isFocused) }
            .focusable()
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(cursor.coerceIn(0, 13))))
            .onPointerEvent(PointerEventType.Press) { e ->
                runCatching { focus.requestFocus() }
                forwardPointer(surface, e)
            }.onPointerEvent(PointerEventType.Release) { forwardPointer(surface, it) }
            .onPointerEvent(PointerEventType.Move) { forwardPointer(surface, it) }
            .onPointerEvent(PointerEventType.Enter) { forwardPointer(surface, it) }
            .onPointerEvent(PointerEventType.Exit) { forwardPointer(surface, it) }
            .onPointerEvent(PointerEventType.Scroll) { forwardPointer(surface, it) }
            .onKeyEvent { e ->
                // nativeKeyEvent is Compose's own event wrapper now, the AWT event is awtEventOrNull
                val awt = e.awtEventOrNull ?: return@onKeyEvent false
                surface.sendKey(awt)
                true
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(Color.White)
            frame?.let { drawImage(it) }
        }
    }
}

private fun OffscreenSurface.Frame.toImageBitmap(): ImageBitmap {
    // not inside Bitmap().apply: width and height would be the empty bitmap's
    val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
    val pixels = pixels
    return Bitmap()
        .apply {
            allocPixels(info)
            installPixels(pixels)
            setImmutable()
        }.asComposeImageBitmap()
}

private fun forwardPointer(
    surface: OffscreenSurface,
    event: PointerEvent,
) {
    val awt = event.nativeEvent as? MouseEvent ?: return
    val position = event.changes.firstOrNull()?.position ?: return
    surface.sendMouse(awt, position.x, position.y)
}
