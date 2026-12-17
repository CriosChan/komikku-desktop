package coil3

import android.content.Context
import android.content.res.Resources
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skiko.toBufferedImage

// Coil's Android-only API, for Komikku code that passes an Android Context / wants Android Drawables.
// (android.content.Context extends PlatformContext on the desktop, see android-compat.)

/** Coil's singleton image loader (Android: `context.imageLoader`). */
val Context.imageLoader: ImageLoader
    get() = SingletonImageLoader.get(this)

/** A Coil image as an Android Drawable (android-compat Bitmap backed by a BufferedImage). */
@Suppress("UnusedReceiverParameter")
fun Image.asDrawable(resources: Resources): Drawable = BitmapDrawable(resources, toAndroidBitmap())

fun Image.toAndroidBitmap(): android.graphics.Bitmap {
    val skia = toBitmap()
    return android.graphics.Bitmap(SkiaImage.makeFromBitmap(skia).toComposeBufferedImage())
}

private fun SkiaImage.toComposeBufferedImage() =
    org.jetbrains.skia.Bitmap.makeFromImage(this).toBufferedImage()

/** Cancels the request attached to a View (Android-only; desktop views never load images). */
@Suppress("UnusedReceiverParameter")
fun android.view.View.dispose() = Unit
