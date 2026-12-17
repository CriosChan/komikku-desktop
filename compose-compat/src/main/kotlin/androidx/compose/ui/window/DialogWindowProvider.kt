package androidx.compose.ui.window

import android.view.Window

/** Compose's Android dialog window access. Never found on the desktop (LocalView has no parent). */
interface DialogWindowProvider {
    val window: Window
}
