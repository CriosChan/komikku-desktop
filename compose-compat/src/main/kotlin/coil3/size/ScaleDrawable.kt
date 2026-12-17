package coil3.size

import android.graphics.drawable.Drawable

/** Coil's Android ScaleDrawable (wraps a drawable to scale it); Coil never creates one on the desktop. */
abstract class ScaleDrawable : Drawable() {
    abstract val child: Drawable
}
