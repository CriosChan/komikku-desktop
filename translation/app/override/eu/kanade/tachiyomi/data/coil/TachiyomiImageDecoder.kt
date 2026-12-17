package eu.kanade.tachiyomi.data.coil

import android.app.Application
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.hippo.unifile.UniFile
import mihon.core.archive.CbzCrypto
import mihon.core.archive.CbzCrypto.getCoverStream
import mihon.core.archive.archiveReader
import okio.BufferedSource
import tachiyomi.core.common.util.system.ImageUtil
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import org.jetbrains.skia.Bitmap as SkiaBitmap
import org.jetbrains.skia.Image as SkiaImage

/**
 * Desktop version of Komikku's decoder for what Coil can't decode by itself: covers of encrypted archives (SY)
 * and AVIF/JXL/HEIF. Android uses tachiyomi's native image-decoder; here Skia, then ImageIO (TwelveMonkeys
 * plugins), are tried.
 */
class TachiyomiImageDecoder(private val resources: ImageSource, private val options: Options) : Decoder {
    private val context = Injekt.get<Application>()

    override suspend fun decode(): DecodeResult {
        // SY -->
        var bytes: ByteArray? = null
        if (resources.sourceOrNull()?.peek()?.use { CbzCrypto.detectCoverImageArchive(it.inputStream()) } == true) {
            if (resources.source().peek().use { ImageUtil.findImageType(it.inputStream()) == null }) {
                bytes = UniFile.fromFile(resources.file().toFile())
                    ?.archiveReader(context = context)
                    ?.getCoverStream()
                    ?.use { it.readBytes() }
            }
        }
        // SY <--
        val data = bytes ?: resources.source().use { it.readByteArray() }
        val bitmap = decodeBytes(data) ?: error("Failed to decode image")
        return DecodeResult(image = bitmap.asImage(), isSampled = false)
    }

    private fun decodeBytes(data: ByteArray): SkiaBitmap? {
        runCatching { SkiaBitmap.makeFromImage(SkiaImage.makeFromEncoded(data)) }.getOrNull()?.let { return it }
        return ImageIO.read(ByteArrayInputStream(data))?.toComposeImageBitmap()?.asSkiaBitmap()
    }

    class Factory : Decoder.Factory {

        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
            return if (options.customDecoder || isApplicable(result.source.source())) {
                TachiyomiImageDecoder(result.source, options)
            } else {
                null
            }
        }

        private fun isApplicable(source: BufferedSource): Boolean {
            val type = source.peek().inputStream().buffered().use { stream ->
                ImageUtil.findImageType(stream)
            }
            // SY -->
            source.peek().inputStream().use { stream ->
                if (CbzCrypto.detectCoverImageArchive(stream)) return true
            }
            // SY <--
            return when (type) {
                ImageUtil.ImageType.AVIF, ImageUtil.ImageType.JXL, ImageUtil.ImageType.HEIF -> true
                else -> false
            }
        }

        override fun equals(other: Any?) = other is Factory

        override fun hashCode() = javaClass.hashCode()
    }

    companion object {
        /** ICC display profile (Android reader); unused on the desktop. */
        var displayProfile: ByteArray? = null
    }
}
