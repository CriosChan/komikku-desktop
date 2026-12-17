package androidx.activity.compose

import android.app.Activity
import androidx.compose.runtime.compositionLocalOf

/** No Android Activity on the desktop (the shell may provide one if a screen really needs it). */
val LocalActivity = compositionLocalOf<Activity?> { null }
