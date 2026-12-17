package androidx.compose.animation.graphics.res

import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.remember
import androidx.compose.ui.res.AndroidVectors
import xyz.nulldev.androidcompat.res.ResourceTable

// Animated vector drawables on the desktop: the static vector they animate (no morphing animation).

@Composable
fun AnimatedImageVector.Companion.animatedVectorResource(id: Int): AnimatedImageVector {
    val density = LocalDensity.current
    return remember(id, density) {
        val xml = ResourceTable.open(id).use { it.readBytes().decodeToString() }
        val drawable = Regex("android:drawable=\"@drawable/([A-Za-z0-9_]+)\"").find(xml)?.groupValues?.get(1)
        val vector = if (drawable != null) {
            AndroidVectors.load(ResourceTable.identifier("drawable", drawable), density)
        } else {
            // Inline <aapt:attr name="android:drawable"><vector …></aapt:attr>
            // (its namespace is declared on the <animated-vector> root: repeat it for the standalone document)
            val inline = Regex("<vector[\\s\\S]*?</vector>").find(xml)!!.value
                .replaceFirst("<vector", "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\"")
            AndroidVectors.parse(AndroidVectors.resolve(inline), density)
        }
        // The constructor is internal to Compose: reflection.
        AnimatedImageVector::class.java.getDeclaredConstructor(ImageVector::class.java, List::class.java)
            .apply { isAccessible = true }
            .newInstance(vector, emptyList<Any>())
    }
}

@Composable
fun rememberAnimatedVectorPainter(animatedImageVector: AnimatedImageVector, atEnd: Boolean): Painter =
    rememberVectorPainter(animatedImageVector.imageVector)
