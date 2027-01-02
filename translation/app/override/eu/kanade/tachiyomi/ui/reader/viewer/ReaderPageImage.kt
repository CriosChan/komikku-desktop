package eu.kanade.tachiyomi.ui.reader.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import komikku.desktop.shell.ImageResampler
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image as SkiaImage
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** A decoded reader page, cut in slices no taller than [ReaderImages.MAX_SLICE] (GPU texture limits). */
class DecodedPage(val width: Int, val height: Int, val slices: List<ImageBitmap>)

object ReaderImages {
    const val MAX_SLICE = 4096

    private fun decodeSkia(bytes: ByteArray): SkiaImage? = runCatching { SkiaImage.makeFromEncoded(bytes) }.getOrNull()

    fun decode(bytes: ByteArray, maxDimension: Int? = null): DecodedPage? {
        val image = decodeSkia(bytes)
        if (image == null) {
            val buffered = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
            val bitmap = buffered.toComposeImageBitmap()
            return DecodedPage(buffered.width, buffered.height, listOf(bitmap))
        }
        var source = image
        if (maxDimension != null && (image.width > maxDimension || image.height > maxDimension)) {
            val scale = maxDimension.toFloat() / maxOf(image.width, image.height)
            val w = (image.width * scale).toInt().coerceAtLeast(1)
            val h = (image.height * scale).toInt().coerceAtLeast(1)
            source = ImageResampler.resample(image, w, h)
        }
        val full = Bitmap.makeFromImage(source)
        if (full.height <= MAX_SLICE) {
            return DecodedPage(full.width, full.height, listOf(full.asComposeImageBitmap()))
        }
        val slices = (0 until full.height step MAX_SLICE).map { top ->
            val bottom = minOf(top + MAX_SLICE, full.height)
            val slice = Bitmap()
            full.extractSubset(slice, IRect.makeLTRB(0, top, full.width, bottom))
            slice.setImmutable()
            slice.asComposeImageBitmap()
        }
        return DecodedPage(full.width, full.height, slices)
    }
}

/**
 * [Image] of a reader page, drawn from a copy resampled to the size it's shown at (see [ImageResampler]) when
 * it's shrunk: Compose draws bitmaps with a bilinear filter, which makes shrunk pages look pixelated. Computed off the
 * main thread, the page is drawn as is (cubic filter) meanwhile.
 */
@Composable
fun PageImage(
    bitmap: ImageBitmap,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
) {
    // produceState keeps its value when its keys change: a copy of another bitmap must not be shown
    key(bitmap) { PageImageOf(bitmap, contentScale, modifier, alignment) }
}

@Composable
private fun PageImageOf(bitmap: ImageBitmap, contentScale: ContentScale, modifier: Modifier, alignment: Alignment) {
    var target by remember { mutableStateOf(IntSize.Zero) }
    val resampled by produceState<ImageBitmap?>(null, target) {
        val size = target
        value = if (size.width in 1 until bitmap.width && size.height in 1 until bitmap.height) {
            withContext(Dispatchers.Default) {
                runCatching {
                    SkiaImage.makeFromBitmap(bitmap.asSkiaBitmap()).use { source ->
                        ImageResampler.resample(source, size.width, size.height).use { Bitmap.makeFromImage(it) }
                    }.asComposeImageBitmap()
                }.getOrNull()
            }
        } else {
            null
        }
    }
    Image(
        bitmap = resampled ?: bitmap,
        contentDescription = null,
        contentScale = contentScale,
        alignment = alignment,
        filterQuality = FilterQuality.High,
        modifier = modifier.onSizeChanged { layout ->
            if (layout.width <= 0 || layout.height <= 0) return@onSizeChanged
            val factor = contentScale.computeScaleFactor(
                Size(bitmap.width.toFloat(), bitmap.height.toFloat()),
                Size(layout.width.toFloat(), layout.height.toFloat()),
            )
            // Shrunk by less than 10%: the cubic filter is enough
            target = if (factor.scaleX < 0.9f || factor.scaleY < 0.9f) {
                IntSize((bitmap.width * factor.scaleX).roundToInt(), (bitmap.height * factor.scaleY).roundToInt())
            } else {
                IntSize.Zero
            }
        },
    )
}

/**
 * Loads [page] through its chapter's page loader and shows it once ready (with progress and retry), like Komikku's
 * PagerPageHolder/WebtoonPageHolder.
 */
@Composable
fun ReaderPageImage(
    page: ReaderPage,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
    maxDimension: Int? = null,
    placeholder: @Composable (content: @Composable () -> Unit) -> Unit = { it() },
    content: @Composable (DecodedPage) -> Unit = { decoded -> DefaultPageImage(decoded, fillWidth) },
) {
    LaunchedEffect(page) {
        val loader = page.chapter.pageLoader ?: return@LaunchedEffect
        launch(Dispatchers.IO) { loader.loadPage(page) }
    }
    val status by page.statusFlow.collectAsState()
    var decoded by remember(page) { mutableStateOf<DecodedPage?>(null) }
    var decodeError by remember(page) { mutableStateOf<Throwable?>(null) }

    LaunchedEffect(page, status) {
        if (status == Page.State.Ready && decoded == null) {
            decoded = withContext(Dispatchers.IO) {
                try {
                    val bytes = page.stream!!().use { it.readBytes() }
                    ReaderImages.decode(bytes, maxDimension) ?: error("Unsupported image format")
                } catch (e: Throwable) {
                    logcat(LogPriority.ERROR, e) { "Can't decode page ${page.number}" }
                    decodeError = e
                    null
                }
            }
        }
    }

    val image = decoded
    if (image != null) {
        Box(modifier) { content(image) }
        return
    }
    placeholder {
        Box(modifier, contentAlignment = Alignment.Center) {
            val error = (status as? Page.State.Error)?.error ?: decodeError
            if (error != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error.message ?: error.javaClass.simpleName, color = MaterialTheme.colorScheme.error)
                    TextButton(
                        onClick = {
                            decodeError = null
                            page.chapter.pageLoader?.retryPage(page)
                        },
                    ) { Text(stringResource(MR.strings.action_retry)) }
                }
            } else {
                val progress by page.progressFlow.collectAsState()
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (status == Page.State.DownloadImage && progress > 0) {
                        CircularProgressIndicator(progress = { progress / 100f }, modifier = Modifier.size(48.dp))
                    } else {
                        CircularProgressIndicator(modifier = Modifier.size(48.dp))
                    }
                    Text("${page.number}", modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Composable
fun DefaultPageImage(decoded: DecodedPage, fillWidth: Boolean) {
    if (decoded.slices.size == 1 && !fillWidth) {
        PageImage(decoded.slices[0], contentScale = ContentScale.Fit)
        return
    }
    Column(Modifier.fillMaxWidth()) {
        decoded.slices.forEach { slice ->
            PageImage(
                slice,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().aspectRatio(slice.width.toFloat() / slice.height),
            )
        }
    }
}
