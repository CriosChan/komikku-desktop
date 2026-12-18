package eu.kanade.presentation.util

import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.w3c.dom.Element
import xyz.nulldev.androidcompat.res.ResourceTable
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ceil

// Desktop: no android Drawable/Bitmap to draw into, so the drawable is rendered with Compose
// (vector, bitmap, or a layer-list of colors and drawables with insets, like cover_error).

/**
 * Create a BitmapPainter from a drawable resource.
 * Use this only if [androidx.compose.ui.res.painterResource] doesn't work.
 *
 * @param id the resource identifier
 *
 * @return the bitmap associated with the resource
 */
@Composable
fun rememberResourceBitmapPainter(
    @DrawableRes id: Int,
    // KMK -->
    @ColorInt tint: Int? = null,
    // KMK <--
): BitmapPainter {
    val density = LocalDensity.current
    val layers = remember(id) { DrawableRenderer.layersOf(id) }
    val painters = layers.map { (it as? DrawableRenderer.Layer.Image)?.let { image -> painterResource(image.id) } }
    return remember(layers, tint, density) {
        BitmapPainter(DrawableRenderer.render(layers, painters, density, tint?.let { Color(it) }))
    }
}

private object DrawableRenderer {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    sealed interface Layer {
        data class Fill(val color: Color) : Layer
        data class Image(val id: Int, val insets: FloatArray) : Layer // left, top, right, bottom (dp)
    }

    fun render(layers: List<Layer>, painters: List<Painter?>, density: Density, tint: Color?): ImageBitmap {
        // size: the largest drawable plus its insets (colors stretch)
        var widthDp = 0f
        var heightDp = 0f
        layers.forEachIndexed { index, layer ->
            if (layer !is Layer.Image) return@forEachIndexed
            val painter = painters[index]!!
            val size = painter.intrinsicSize.takeIf { it != Size.Unspecified && it.width > 0 } ?: Size(48f, 48f)
            widthDp = maxOf(widthDp, size.width / density.density + layer.insets[0] + layer.insets[2])
            heightDp = maxOf(heightDp, size.height / density.density + layer.insets[1] + layer.insets[3])
        }
        val width = ceil(maxOf(widthDp, 1f) * density.density).toInt()
        val height = ceil(maxOf(heightDp, 1f) * density.density).toInt()

        val bitmap = ImageBitmap(width, height)
        val filter = tint?.let { ColorFilter.tint(it) }
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(width.toFloat(), height.toFloat())) {
            layers.forEachIndexed { index, layer ->
                when (layer) {
                    is Layer.Fill -> drawRect(layer.color, colorFilter = filter)
                    is Layer.Image -> {
                        val painter = painters[index]!!
                        val px = layer.insets.map { it * density.density }
                        translate(px[0], px[1]) {
                            with(painter) {
                                draw(Size(width - px[0] - px[2], height - px[1] - px[3]), colorFilter = filter)
                            }
                        }
                    }
                }
            }
        }
        return bitmap
    }

    fun layersOf(id: Int): List<Layer> {
        val path = ResourceTable.filePath(id)
        if (path == null || !path.endsWith(".xml")) return listOf(Layer.Image(id, FloatArray(4)))
        val root = ResourceTable.open(id).use {
            DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(it).documentElement
        }
        if (root.tagName != "layer-list") return listOf(Layer.Image(id, FloatArray(4)))
        return root.elements("item").mapNotNull { item ->
            val drawable = item.attr("drawable")
            val color = item.elements("color").firstOrNull()?.attr("color") ?: item.takeIf { drawable == null }?.attr("color")
            when {
                drawable != null -> reference(drawable, "drawable")?.let { ref ->
                    Layer.Image(ref, floatArrayOf(item.dp("left"), item.dp("top"), item.dp("right"), item.dp("bottom")))
                }
                color != null -> Layer.Fill(Color(colorOf(color)))
                else -> null
            }
        }
    }

    private fun colorOf(value: String): Int = when {
        value.startsWith("@") -> reference(value, "color")?.let { ResourceTable.getColor(it) } ?: 0
        else -> ResourceTable.parseColor(value)
    }

    private fun reference(value: String, type: String): Int? {
        val name = value.removePrefix("@").substringAfter("/")
        return ResourceTable.identifier(type, name).takeIf { it != 0 }
    }

    private fun Element.attr(name: String): String? = getAttributeNS(ANDROID_NS, name).takeIf { it.isNotEmpty() }

    private fun Element.dp(name: String): Float =
        attr(name)?.removeSuffix("dip")?.removeSuffix("dp")?.toFloatOrNull() ?: 0f

    private fun Element.elements(tag: String): List<Element> {
        val nodes = childNodes
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.filter { it.tagName == tag }
    }
}
