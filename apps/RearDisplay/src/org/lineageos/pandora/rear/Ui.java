/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small view helpers. Sizes are panel pixels on the rear screen. */
final class Ui {

    static final int WHITE = 0xFFFFFFFF;
    static final int GREY = 0xFF9AA0AA;
    static final int CARD = 0xFF1C1E24;
    static final int GREEN = 0xFF34C759;
    static final int RED = 0xFFFF453A;
    static final int BLUE = 0xFF3D8BFF;
    static final int ORANGE = 0xFFFF9F0A;

    private Ui() {
    }

    static TextView text(Context context, float size, int color, int weight, int lines) {
        final TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(Typeface.SANS_SERIF, weight, false));
        view.setMaxLines(lines);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        return view;
    }

    static GradientDrawable round(int color, float radius) {
        final GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    static RippleDrawable pressable(int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), round(color, radius),
                round(WHITE, radius));
    }

    static ImageView button(Context context, int icon, int color, int size, int label,
            Runnable action) {
        final ImageView view = new ImageView(context);
        view.setImageResource(icon);
        view.setImageTintList(ColorStateList.valueOf(WHITE));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final int pad = size * 27 / 100;
        view.setPadding(pad, pad, pad, pad);
        view.setBackground(pressable(color, size / 2f));
        view.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        view.setContentDescription(context.getString(label));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    static TextView chip(Context context, String label, int color, float size, Runnable action) {
        final TextView view = text(context, size, WHITE, 600, 1);
        view.setText(label);
        view.setGravity(Gravity.CENTER);
        view.setPadding((int) size, (int) (size * 0.62f), (int) size, (int) (size * 0.62f));
        view.setBackground(pressable(color, size * 1.4f));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    static LinearLayout box(Context context, boolean vertical, int gravity) {
        final LinearLayout box = new LinearLayout(context);
        box.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        box.setGravity(gravity);
        return box;
    }

    static LinearLayout.LayoutParams at(int w, int h, float weight, int l, int t, int r, int b) {
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    static LinearLayout.LayoutParams wrap(int l, int t, int r, int b) {
        return at(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, l,
                t, r, b);
    }

    static LinearLayout.LayoutParams wide(int t, int b) {
        return at(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0,
                t, 0, b);
    }

    static View space(Context context) {
        final View view = new View(context);
        view.setLayoutParams(at(0, 0, 1, 0, 0, 0, 0));
        return view;
    }
}
