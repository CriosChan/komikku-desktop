package xyz.nulldev.androidcompat.webkit

import org.cef.browser.CefBrowser
import org.cef.handler.CefRenderHandlerAdapter
import org.cef.handler.CefScreenInfo
import java.awt.Cursor
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.swing.JPanel
import kotlin.math.roundToInt

/**
 * Where a KCEF WebView paints. Headless (Cloudflare, extensions), it only reports a fixed view size and drops the
 * frames. Once something displays it ([listener] set, sized with [resize]), Chromium's frames are kept, with the
 * popup widget (<select> dropdowns) drawn over the page, and mouse/keyboard events can be forwarded.
 */
class OffscreenSurface(
    private val defaultWidth: Int,
    private val defaultHeight: Int,
) : CefRenderHandlerAdapter() {
    class Frame(
        /** BGRA, premultiplied */
        val pixels: ByteArray,
        val width: Int,
        val height: Int,
    )

    fun interface Listener {
        fun onFrame()
    }

    @Volatile
    var browser: CefBrowser? = null

    /** Called from Chromium's thread after each paint, and when the cursor changes. */
    @Volatile
    var listener: Listener? = null
        set(value) {
            field = value
            if (value == null) {
                synchronized(lock) {
                    mainPixels = ByteArray(0)
                    popupPixels = ByteArray(0)
                    mainWidth = 0
                }
            }
        }

    @Volatile
    var cursorType = Cursor.DEFAULT_CURSOR
        private set

    /** Source of the synthesized AWT events. */
    private val component = JPanel()

    @Volatile private var widthDip = defaultWidth

    @Volatile private var heightDip = defaultHeight

    @Volatile private var scale = 1.0

    private val lock = Any()
    private var mainPixels = ByteArray(0)
    private var mainWidth = 0
    private var mainHeight = 0
    private var popupPixels = ByteArray(0)
    private var popupWidth = 0
    private var popupHeight = 0
    private var popupRect: Rectangle? = null
    private var popupVisible = false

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
        listener?.onFrame()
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
        val listener = listener ?: return
        if (width <= 0 || height <= 0) return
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
        listener.onFrame()
    }

    override fun onCursorChange(
        browser: CefBrowser,
        cursorType: Int,
    ): Boolean {
        this.cursorType = cursorType
        listener?.onFrame()
        return true
    }

    /** The last frame, popup included, or null before the first paint. */
    fun frame(): Frame? =
        synchronized(lock) {
            if (mainWidth == 0) return null
            val pixels = mainPixels.copyOf()
            if (popupVisible && popupRect != null && popupWidth > 0) overlayPopup(pixels)
            Frame(pixels, mainWidth, mainHeight)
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
        val browser = browser ?: return
        val scaleChanged = density.toDouble() != scale
        scale = density.toDouble()
        widthDip = (widthPx / density).toInt().coerceAtLeast(1)
        heightDip = (heightPx / density).toInt().coerceAtLeast(1)
        if (scaleChanged) browser.notifyScreenInfoChanged()
        browser.wasResized(widthDip, heightDip)
    }

    /** Back to the headless size once nothing displays the view. */
    fun detach() {
        listener = null
        val browser = browser ?: return
        widthDip = defaultWidth
        heightDip = defaultHeight
        if (scale != 1.0) {
            scale = 1.0
            browser.notifyScreenInfoChanged()
        }
        browser.wasResized(widthDip, heightDip)
    }

    fun sendMouse(
        awt: MouseEvent,
        xPx: Float,
        yPx: Float,
    ) {
        val browser = browser ?: return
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

    /** The window's own AWT event, untouched: JCEF reads its native key code (rawCode) on Linux. */
    fun sendKey(awt: KeyEvent) {
        browser?.sendKeyEvent(awt)
    }

    fun setFocus(focused: Boolean) {
        browser?.setFocus(focused)
    }

    private companion object {
        const val WHEEL_LINE_PX = 40.0
    }
}
