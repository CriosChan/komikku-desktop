package android.widget;

/*
 * Copyright (C) Contributors to the Suwayomi project
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

public class Toast {
    public static final int LENGTH_LONG = 1;
    public static final int LENGTH_SHORT = 0;

    /** Shows toasts on desktop (set by the desktop shell); null: printed on the console. */
    public static volatile java.util.function.BiConsumer<CharSequence, Integer> presenter;

    private CharSequence text;
    private int duration;

    private Toast(CharSequence text, int duration) {
        this.text = text;
        this.duration = duration;
    }

    public Toast(android.content.Context context) {
        throw new RuntimeException("Stub!");
    }

    public void show() {
        java.util.function.BiConsumer<CharSequence, Integer> p = presenter;
        if (p != null) p.accept(text, duration);
        else System.out.printf("made a Toast: \"%s\"\n", text);
    }

    public void cancel() {}

    public void setView(android.view.View view) {
        throw new RuntimeException("Stub!");
    }

    public android.view.View getView() {
        throw new RuntimeException("Stub!");
    }

    public void setDuration(int duration) {
        this.duration = duration;
    }

    public int getDuration() {
        return duration;
    }

    public void setMargin(float horizontalMargin, float verticalMargin) {
        throw new RuntimeException("Stub!");
    }

    public float getHorizontalMargin() {
        throw new RuntimeException("Stub!");
    }

    public float getVerticalMargin() {
        throw new RuntimeException("Stub!");
    }

    public void setGravity(int gravity, int xOffset, int yOffset) {
        throw new RuntimeException("Stub!");
    }

    public int getGravity() {
        throw new RuntimeException("Stub!");
    }

    public int getXOffset() {
        throw new RuntimeException("Stub!");
    }

    public int getYOffset() {
        throw new RuntimeException("Stub!");
    }

    public static Toast makeText(android.content.Context context, java.lang.CharSequence text, int duration) {
        return new Toast(text, duration);
    }

    public static android.widget.Toast makeText(android.content.Context context, int resId, int duration) throws android.content.res.Resources.NotFoundException {
        return new Toast(context.getResources().getText(resId), duration);
    }

    public void setText(int resId) {
        this.text = android.content.res.Resources.getSystem().getText(resId);
    }

    public void setText(java.lang.CharSequence s) {
        this.text = s;
    }
}