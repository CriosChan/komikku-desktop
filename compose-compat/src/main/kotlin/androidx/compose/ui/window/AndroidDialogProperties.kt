package androidx.compose.ui.window

/** Android's DialogProperties signature (window flags such as decorFitsSystemWindows don't apply on desktop). */
@Suppress("FunctionName", "UNUSED_PARAMETER")
fun DialogProperties(
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    usePlatformDefaultWidth: Boolean = true,
    decorFitsSystemWindows: Boolean,
): DialogProperties = DialogProperties(
    dismissOnBackPress = dismissOnBackPress,
    dismissOnClickOutside = dismissOnClickOutside,
    usePlatformDefaultWidth = usePlatformDefaultWidth,
)
