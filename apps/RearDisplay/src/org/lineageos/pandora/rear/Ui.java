/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.Path;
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
import android.widget.ScrollView;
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

    /**
     * The corners of the screen follow the curve that iOS uses, whose curvature grows bit by bit.
     * The glass is cut along an arc of 97 pixels, and this curve is the largest one inside of it.
     */
    static final int CORNER = 98;
    /** Safe area: a rectangle with this distance to the right and to the top and bottom is whole. */
    static final int SAFE_SIDE = 44;
    static final int SAFE_END = 26;

    /** The same three cubics as in the system's renderer, in radii from the corner. */
    private static final float[] CURVE = {1.528665f, 0, 1.08849296f, 0, .86840694f, 0,
            .63149379f, .07491139f, .37282383f, .16905956f, .16905956f, .37282383f,
            .07491139f, .63149379f, 0, .86840694f, 0, 1.08849296f, 0, 1.528665f};

    private Ui() {
    }

    /** The radius for something that lies this far inside of the screen's corner. */
    static float concentric(float margin) {
        return CORNER - margin;
    }

    /** What the curve leaves over in the four corners of the screen. */
    static Path corners(float w, float h) {
        final float[] c = new float[CURVE.length];
        for (int i = 0; i < c.length; i++) {
            c[i] = CURVE[i] * CORNER;
        }
        final Path one = new Path();
        one.moveTo(-1, -1);
        one.lineTo(c[0], -1);
        one.lineTo(c[0], c[1]);
        for (int i = 2; i < c.length; i += 6) {
            one.cubicTo(c[i], c[i + 1], c[i + 2], c[i + 3], c[i + 4], c[i + 5]);
        }
        one.lineTo(-1, c[c.length - 1]);
        one.close();
        final Path all = new Path();
        final Matrix flip = new Matrix();
        for (int i = 0; i < 4; i++) {
            flip.setScale(i % 2 == 0 ? 1 : -1, i < 2 ? 1 : -1, w / 2, h / 2);
            all.addPath(one, flip);
        }
        return all;
    }

    /** A list that goes on below the edge of the screen and fades out below the title. */
    static ScrollView scroll(Context context) {
        final ScrollView scroll = new ScrollView(context) {
            @Override
            protected float getBottomFadingEdgeStrength() {
                return 0;
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setPadding(0, 0, 0, SAFE_END);
        scroll.setClipToPadding(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(30);
        return scroll;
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
