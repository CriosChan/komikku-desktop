package xyz.nulldev.androidcompat.webkit

import io.github.oshai.kotlinlogging.KotlinLogging
import org.cef.callback.CefCookieVisitor
import org.cef.misc.BoolRef
import org.cef.network.CefCookie
import org.cef.network.CefCookieManager
import java.net.HttpCookie
import java.net.URI
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private val logger = KotlinLogging.logger {}

/**
 * Keeps Chromium's cookies and the app's (android.webkit.CookieManager, i.e. OkHttp's cookie jar) together. On
 * Android they are one store; here Chromium has its own, so cookies are copied into it before a page loads and back
 * once a page finished loading (a solved Cloudflare challenge, a login).
 */
object CefCookies {
    /** Copies the app's cookies into Chromium. */
    fun pushToCef() {
        val manager = CefCookieManager.getGlobalManager() ?: return
        val store = defaultCookieHandler().cookieStore
        val now = Date()
        store.urIs.forEach { uri ->
            store.get(uri).forEach { cookie ->
                runCatching {
                    val domain = cookie.domain?.takeIf { it.isNotBlank() } ?: uri.host ?: return@runCatching
                    val expires = cookie.maxAge.takeIf { it >= 0 }?.let { Date(now.time + it * 1000) }
                    val cef =
                        CefCookie(
                            cookie.name,
                            cookie.value,
                            domain,
                            cookie.path ?: "/",
                            cookie.secure,
                            cookie.isHttpOnly,
                            now,
                            now,
                            expires != null,
                            expires,
                        )
                    manager.setCookie("https://" + domain.trimStart('.'), cef)
                }.onFailure { logger.debug(it) { "Copying cookie ${cookie.name} to Chromium failed" } }
            }
        }
    }

    /**
     * Copies Chromium's cookies into the app's store, waiting at most [timeoutMs]. Never call it on Chromium's UI
     * thread: the visitor runs there.
     */
    fun pullFromCef(timeoutMs: Long = 500) {
        val manager = CefCookieManager.getGlobalManager() ?: return
        val store = defaultCookieHandler().cookieStore
        val done = CountDownLatch(1)
        val visiting =
            manager.visitAllCookies(
                object : CefCookieVisitor {
                    override fun visit(
                        cookie: CefCookie,
                        count: Int,
                        total: Int,
                        delete: BoolRef,
                    ): Boolean {
                        runCatching {
                            val host = cookie.domain.trimStart('.')
                            val http =
                                HttpCookie(cookie.name, cookie.value).apply {
                                    domain = cookie.domain
                                    path = cookie.path ?: "/"
                                    secure = cookie.secure
                                    isHttpOnly = cookie.httponly
                                    version = 0
                                    maxAge =
                                        if (cookie.hasExpires && cookie.expires != null) {
                                            ((cookie.expires.time - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
                                        } else {
                                            -1
                                        }
                                }
                            store.add(URI("https", host, "/", null), http)
                        }
                        if (count >= total - 1) done.countDown()
                        return true
                    }
                },
            )
        // No cookie at all: the visitor is never called
        if (visiting) done.await(timeoutMs, TimeUnit.MILLISECONDS)
    }
}
