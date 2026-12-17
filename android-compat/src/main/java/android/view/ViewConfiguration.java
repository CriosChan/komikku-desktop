package android.view;

import android.content.Context;

/** Desktop version of android.view.ViewConfiguration: AOSP default values, density 1. */
public class ViewConfiguration {
    private static final ViewConfiguration INSTANCE = new ViewConfiguration();

    @Deprecated
    public ViewConfiguration() {}

    public static ViewConfiguration get(Context context) { return INSTANCE; }

    @Deprecated public static int getScrollBarSize() { return 4; }
    public int getScaledScrollBarSize() { return 4; }
    public static int getScrollBarFadeDuration() { return 250; }
    public static int getScrollDefaultDelay() { return 300; }
    @Deprecated public static int getFadingEdgeLength() { return 12; }
    public int getScaledFadingEdgeLength() { return 12; }
    public static int getPressedStateDuration() { return 64; }
    public static int getLongPressTimeout() { return 400; }
    public static int getMultiPressTimeout() { return 300; }
    public static int getKeyRepeatTimeout() { return 400; }
    public static int getKeyRepeatDelay() { return 50; }
    public static int getTapTimeout() { return 100; }
    public static int getJumpTapTimeout() { return 500; }
    public static int getDoubleTapTimeout() { return 300; }
    @Deprecated public static int getEdgeSlop() { return 12; }
    public int getScaledEdgeSlop() { return 12; }
    @Deprecated public static int getTouchSlop() { return 8; }
    public int getScaledTouchSlop() { return 8; }
    public int getScaledHoverSlop() { return 4; }
    public int getScaledPagingTouchSlop() { return 16; }
    public int getScaledDoubleTapSlop() { return 100; }
    @Deprecated public static int getWindowTouchSlop() { return 16; }
    public int getScaledWindowTouchSlop() { return 16; }
    @Deprecated public static int getMinimumFlingVelocity() { return 50; }
    public int getScaledMinimumFlingVelocity() { return 50; }
    @Deprecated public static int getMaximumFlingVelocity() { return 8000; }
    public int getScaledMaximumFlingVelocity() { return 8000; }
    public int getScaledOverscrollDistance() { return 0; }
    public int getScaledOverflingDistance() { return 6; }
    @Deprecated public static int getMaximumDrawingCacheSize() { return 480 * 800 * 4; }
    public static long getZoomControlsTimeout() { return 3000; }
    @Deprecated public static long getGlobalActionKeyTimeout() { return 500; }
    public static float getScrollFriction() { return 0.015f; }
    public static int getDefaultActionModeHideDuration() { return 2000; }
    public boolean hasPermanentMenuKey() { return false; }
    public boolean shouldShowMenuShortcutsWhenKeyboardPresent() { return true; }
    public float getScaledHorizontalScrollFactor() { return 64f; }
    public float getScaledVerticalScrollFactor() { return 64f; }
}
