package androidx.compose.ui.graphics

import android.graphics.Bitmap


// Compose's Android Bitmap interop, on android-compat's Bitmap (a BufferedImage).

fun Bitmap.asImageBitmap(): ImageBitmap = image.toComposeImageBitmap()

fun ImageBitmap.asAndroidBitmap(): Bitmap = Bitmap(toAwtImage())

