package eu.kanade.presentation.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Size
import androidx.compose.ui.platform.LocalContext

/**
 * Desktop replacement for the SubsamplingScaleImageView-based image views: an image that zooms with the mouse wheel,
 * pinch or double click, and pans by dragging.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ZoomableImage(
    data: Any?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null,
    maxScale: Float = 5f,
) {
    var scale by remember(data) { mutableFloatStateOf(1f) }
    var offset by remember(data) { mutableStateOf(Offset.Zero) }
    val context = LocalContext.current

    Box(
        modifier
            .fillMaxSize()
            .pointerInput(data) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            offset = (Offset(size.width / 2f, size.height / 2f) - tap) * (scale - 1f)
                        }
                    },
                    onTap = { onClick?.invoke() },
                )
            }
            .pointerInput(data) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, maxScale)
                    offset = if (scale == 1f) Offset.Zero else offset + pan
                }
            }
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
                scale = (scale * if (delta < 0) 1.15f else 1 / 1.15f).coerceIn(1f, maxScale)
                if (scale == 1f) offset = Offset.Zero
            },
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(data)
                .size(Size.ORIGINAL)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
