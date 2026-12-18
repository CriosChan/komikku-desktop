package tachiyomi.decoder

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.InputStream
import javax.imageio.ImageIO

/**
 * Desktop replacement for tachiyomi's native image-decoder (shadows it on the classpath): the type comes from the
 * magic bytes, decoding from ImageIO (TwelveMonkeys: JPEG/PNG/GIF/WebP…), then Skia for the rest.
 */
class ImageDecoder private constructor(private var image: BufferedImage?) {
    val width: Int = image!!.width
    val height: Int = image!!.height

    var isRecycled: Boolean = false
        private set

    fun decode(region: Rect = Rect(0, 0, width, height), sampleSize: Int = 1): Bitmap? {
        val source = image ?: error("This image decoder has been recycled")
        require(sampleSize >= 1) { "sampleSize must be >= 1" }
        require(region.left >= 0 && region.top >= 0 && region.right <= width && region.bottom <= height && !region.isEmpty) {
            "Invalid region $region for a ${width}x$height image"
        }
        val sub = source.getSubimage(region.left, region.top, region.width(), region.height())
        val w = maxOf(1, region.width() / sampleSize)
        val h = maxOf(1, region.height() / sampleSize)
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(sub, 0, 0, w, h, null)
        g.dispose()
        return Bitmap(out)
    }

    fun recycle() {
        isRecycled = true
        image = null
    }

    companion object {
        fun newInstance(stream: InputStream, cropBorders: Boolean = false, displayProfile: ByteArray? = null): ImageDecoder? {
            val bytes = stream.use { it.readBytes() }
            val image = readImage(bytes) ?: return null
            return ImageDecoder(if (cropBorders) cropBorders(image) else image)
        }

        fun findType(bytes: ByteArray): ImageType? {
            fun at(offset: Int, vararg expected: Int) =
                bytes.size >= offset + expected.size && expected.indices.all { bytes[offset + it].toInt() and 0xFF == expected[it] }
            fun ascii(offset: Int, text: String) = at(offset, *text.map { it.code }.toIntArray())
            return when {
                at(0, 0xFF, 0xD8, 0xFF) -> ImageType(Format.Jpeg, false)
                at(0, 0x89, 0x50, 0x4E, 0x47) -> ImageType(Format.Png, containsChunk(bytes, "acTL"))
                ascii(0, "GIF8") -> ImageType(Format.Gif, isAnimatedGif(bytes))
                ascii(0, "RIFF") && ascii(8, "WEBP") ->
                    ImageType(Format.Webp, ascii(12, "VP8X") && bytes.size > 20 && bytes[20].toInt() and 0x02 != 0)
                ascii(4, "ftyp") -> {
                    val brand = String(bytes, 8, 4, Charsets.US_ASCII)
                    when (brand) {
                        "avif" -> ImageType(Format.Avif, false)
                        "avis" -> ImageType(Format.Avif, true)
                        "heic", "heix", "heim", "heis", "mif1" -> ImageType(Format.Heif, false)
                        "hevc", "hevx", "msf1" -> ImageType(Format.Heif, true)
                        else -> null
                    }
                }
                at(0, 0xFF, 0x0A) || at(0, 0x00, 0x00, 0x00, 0x0C, 0x4A, 0x58, 0x4C, 0x20) -> ImageType(Format.Jxl, false)
                else -> null
            }
        }

        private fun readImage(bytes: ByteArray): BufferedImage? {
            runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull()?.let { return it }
            return runCatching {
                org.jetbrains.skia.Image.makeFromEncoded(bytes).use { skia ->
                    val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(skia)
                    bitmap.asComposeImageBitmap().toAwtImage()
                }
            }.getOrNull()
        }

        private fun containsChunk(bytes: ByteArray, name: String): Boolean {
            // PNG chunks: length(4) type(4) data crc(4), starting after the 8-byte signature; acTL comes before IDAT
            var pos = 8
            while (pos + 8 <= bytes.size) {
                val length = ((bytes[pos].toInt() and 0xFF) shl 24) or ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 2].toInt() and 0xFF) shl 8) or (bytes[pos + 3].toInt() and 0xFF)
                val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
                if (type == name) return true
                if (type == "IDAT" || length < 0) return false
                pos += 12 + length
            }
            return false
        }

        private fun isAnimatedGif(bytes: ByteArray): Boolean {
            // more than one Graphic Control Extension (0x21 0xF9 0x04) = several frames
            var count = 0
            for (i in 0 until bytes.size - 2) {
                if (bytes[i].toInt() == 0x21 && bytes[i + 1].toInt() and 0xFF == 0xF9 && bytes[i + 2].toInt() == 0x04) {
                    if (++count > 1) return true
                }
            }
            return false
        }

        /** Trims uniform borders (the native decoder's cropBorders): rows/columns close to the corner color. */
        private fun cropBorders(image: BufferedImage): BufferedImage {
            val w = image.width
            val h = image.height
            if (w < 3 || h < 3) return image
            val ref = image.getRGB(0, 0)
            fun close(rgb: Int): Boolean {
                val dr = ((rgb shr 16) and 0xFF) - ((ref shr 16) and 0xFF)
                val dg = ((rgb shr 8) and 0xFF) - ((ref shr 8) and 0xFF)
                val db = (rgb and 0xFF) - (ref and 0xFF)
                return dr * dr + dg * dg + db * db < 3 * 25 * 25
            }
            fun rowUniform(y: Int) = (0 until w step 2).all { close(image.getRGB(it, y)) }
            fun colUniform(x: Int, top: Int, bottom: Int) = (top until bottom step 2).all { close(image.getRGB(x, it)) }
            var top = 0
            while (top < h - 1 && rowUniform(top)) top++
            var bottom = h
            while (bottom > top + 1 && rowUniform(bottom - 1)) bottom--
            var left = 0
            while (left < w - 1 && colUniform(left, top, bottom)) left++
            var right = w
            while (right > left + 1 && colUniform(right - 1, top, bottom)) right--
            if (top == 0 && left == 0 && bottom == h && right == w) return image
            if (right - left < w / 4 || bottom - top < h / 4) return image // nearly blank page: keep it whole
            return image.getSubimage(left, top, right - left, bottom - top)
        }
    }
}
