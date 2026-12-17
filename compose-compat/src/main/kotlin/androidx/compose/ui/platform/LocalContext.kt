package androidx.compose.ui.platform

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf

/** The android-compat Context, provided by the desktop shell around the whole UI. */
val LocalContext = staticCompositionLocalOf<Context> {
    error("LocalContext not provided: wrap the UI in CompositionLocalProvider(LocalContext provides context)")
}
