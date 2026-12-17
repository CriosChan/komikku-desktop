package coil3.request

import android.graphics.Bitmap
import coil3.transform.Transformation

// Android-only ImageRequest options: meaningless on the desktop (no hardware bitmaps, always ARGB_8888).

@Suppress("UnusedReceiverParameter", "UNUSED_PARAMETER")
fun ImageRequest.Builder.allowHardware(enable: Boolean): ImageRequest.Builder = this

@Suppress("UnusedReceiverParameter", "UNUSED_PARAMETER")
fun ImageRequest.Builder.allowRgb565(enable: Boolean): ImageRequest.Builder = this

@Suppress("UnusedReceiverParameter", "UNUSED_PARAMETER")
fun ImageRequest.Builder.bitmapConfig(config: Bitmap.Config): ImageRequest.Builder = this

@Suppress("UnusedReceiverParameter")
val Options.bitmapConfig: Bitmap.Config get() = Bitmap.Config.ARGB_8888

@Suppress("UnusedReceiverParameter")
val Options.allowRgb565: Boolean get() = false

fun ImageRequest.Builder.transformations(vararg transformations: Transformation): ImageRequest.Builder =
    transformations(transformations.toList())

@Suppress("UNUSED_PARAMETER")
fun ImageRequest.Builder.transformations(transformations: List<Transformation>): ImageRequest.Builder =
    // Not supported by Coil on the JVM; Komikku only rounds notification icons with it.
    this
