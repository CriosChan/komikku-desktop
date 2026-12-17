package androidx.compose.ui.platform

import android.content.ClipData
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import java.awt.datatransfer.StringSelection

/**
 * The Android Configuration of the window: the desktop shell provides one built from the window size
 * (screenWidthDp, orientation…), see [desktopConfiguration].
 */
val LocalConfiguration = compositionLocalOf { desktopConfiguration(1280, 800, dark = false) }

/** android-compat's Resources (backed by the generated R tables). */
val LocalResources = staticCompositionLocalOf<Resources> { Resources.getSystem() }

fun desktopConfiguration(widthDp: Int, heightDp: Int, dark: Boolean): Configuration = Configuration().apply {
    screenWidthDp = widthDp
    screenHeightDp = heightDp
    smallestScreenWidthDp = minOf(widthDp, heightDp)
    orientation = if (widthDp >= heightDp) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
    uiMode = Configuration.UI_MODE_TYPE_NORMAL or
        if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    densityDpi = 160
    fontScale = 1f
}

/** Android ClipData → desktop clipboard entry (text only, like everything Komikku copies). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun ClipData.toClipEntry(): ClipEntry {
    val text = (0 until itemCount).joinToString("\n") { getItemAt(it).text?.toString().orEmpty() }
    return ClipEntry(StringSelection(text))
}

/**
 * The Android View hosting the composition: on the desktop an android-compat View standing for the window
 * (keepScreenOn, no insets/parent), provided by the shell.
 */
val LocalView = staticCompositionLocalOf<android.view.View> {
    error("LocalView not provided: the desktop shell provides one per window")
}
