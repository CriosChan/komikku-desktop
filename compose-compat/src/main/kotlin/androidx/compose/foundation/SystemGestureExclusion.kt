package androidx.compose.foundation

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates

// No system back/edge gestures on desktop: nothing to exclude.

fun Modifier.systemGestureExclusion(): Modifier = this

@Suppress("UNUSED_PARAMETER")
fun Modifier.systemGestureExclusion(exclusion: (LayoutCoordinates) -> Rect): Modifier = this
