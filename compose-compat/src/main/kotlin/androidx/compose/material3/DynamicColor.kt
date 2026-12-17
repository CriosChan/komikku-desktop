package androidx.compose.material3

import android.content.Context

// No Material You wallpaper colors on the desktop (Komikku only calls these when dynamic color is available).

@Suppress("UNUSED_PARAMETER")
fun dynamicLightColorScheme(context: Context): ColorScheme = lightColorScheme()

@Suppress("UNUSED_PARAMETER")
fun dynamicDarkColorScheme(context: Context): ColorScheme = darkColorScheme()
