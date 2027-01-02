package komikku.desktop.shell

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import coil3.size.Precision
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import kotlin.math.roundToInt

/**
 * Shrinks images so they look like an area average. A single bilinear or cubic draw only reads a few source pixels
 * around each target one, so text and screentones get jagged, as if pixelated, once shrunk past ~0.7; Coil's own
 * desktop decoder even shrinks with nearest-neighbour sampling.
 */
object ImageResampler {
    /** [image] at [width]×[height]: halved with bilinear steps (a box filter, like mipmaps), then one cubic step. */
    fun resample(image: Image, width: Int, height: Int): Image {
        var current = image
        while (current.width / 2 >= width && current.height / 2 >= height) {
            val half = draw(current, current.width / 2, current.height / 2, FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE))
            if (current !== image) current.close()
            current = half
        }
        return draw(current, width, height, CubicResampler(1 / 3f, 1 / 3f)).also { if (current !== image) current.close() }
    }

    private fun draw(image: Image, width: Int, height: Int, sampling: SamplingMode): Image {
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.drawImageRect(
            image,
            Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
            Rect.makeWH(width.toFloat(), height.toFloat()),
            sampling,
            null,
            true,
        )
        return surface.makeImageSnapshot().also { surface.close() }
    }

    /** [image] as a bitmap at the size Coil asks for in [options] (like its decoder, never enlarged when inexact). */
    fun forCoil(image: Image, options: Options): Bitmap {
        val dstWidth = (options.size.width as? Dimension.Pixels)?.px ?: image.width
        val dstHeight = (options.size.height as? Dimension.Pixels)?.px ?: image.height
        var multiplier = DecodeUtils.computeSizeMultiplier(
            image.width, image.height, dstWidth, dstHeight, options.scale, options.maxBitmapSize,
        )
        if (options.precision == Precision.INEXACT) multiplier = multiplier.coerceAtMost(1.0)
        val width = (image.width * multiplier).roundToInt().coerceAtLeast(1)
        val height = (image.height * multiplier).roundToInt().coerceAtLeast(1)
        if (width >= image.width || height >= image.height) return Bitmap.makeFromImage(image)
        return resample(image, width, height).use { Bitmap.makeFromImage(it) }
    }

    /** Takes over the images Coil's SkiaImageDecoder would decode (first frame only, like it), shrinking them properly. */
    class CoilDecoder(private val source: ImageSource, private val options: Options) : Decoder {
        override suspend fun decode(): DecodeResult {
            val bytes = source.source().use { it.readByteArray() }
            val image = Image.makeFromEncoded(bytes)
            val sourceWidth = image.width
            val bitmap = image.use { forCoil(it, options) }
            bitmap.setImmutable()
            return DecodeResult(image = bitmap.asImage(), isSampled = bitmap.width < sourceWidth)
        }

        class Factory : Decoder.Factory {
            override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
                CoilDecoder(result.source, options)
        }
    }
}
