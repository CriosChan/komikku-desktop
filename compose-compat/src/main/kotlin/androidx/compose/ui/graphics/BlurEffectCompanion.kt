@file:Suppress("ClassName", "unused", "UNUSED_PARAMETER")

package androidx.compose.ui.graphics

/**
 * Shadows Compose's `BlurEffect.Companion` (empty in Compose 1.13) on the classpath to bring back
 * `convertRadiusToSigma`, removed in 1.13 but still called by haze 1.7.2 (the blur behind Komikku's full cover
 * dialog): NoSuchMethodError otherwise. Same formula as the Compose versions haze was built against.
 */
class `BlurEffect$Companion` private constructor() {
    constructor(marker: kotlin.jvm.internal.DefaultConstructorMarker?) : this()

    fun convertRadiusToSigma(radius: Float): Float = if (radius > 0f) BLUR_SIGMA_SCALE * radius + 0.5f else 0f

    private companion object {
        const val BLUR_SIGMA_SCALE = 0.57735f
    }
}
