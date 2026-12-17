package androidx.compose.foundation.layout

import androidx.compose.runtime.Composable

// The on-screen keyboard (Steam keyboard included) doesn't resize the window: report it as hidden.

@ExperimentalLayoutApi
val WindowInsets.Companion.isImeVisible: Boolean
    @Composable get() = false
