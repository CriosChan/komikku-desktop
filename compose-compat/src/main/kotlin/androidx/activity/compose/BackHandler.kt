package androidx.activity.compose

import androidx.compose.runtime.Composable

/** Back press handling: Compose Multiplatform's BackHandler (Esc on desktop, plus what the shell dispatches). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    androidx.compose.ui.backhandler.BackHandler(enabled, onBack)
}
