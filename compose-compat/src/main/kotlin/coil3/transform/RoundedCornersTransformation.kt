package coil3.transform

import coil3.size.Size
import org.jetbrains.skia.Bitmap

/** Coil's Android RoundedCornersTransformation; Komikku uses it for notification icons only: left as is. */
class RoundedCornersTransformation(private val radius: Float = 0f) : Transformation() {
    override val cacheKey: String = "${javaClass.name}-$radius"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap = input
}
