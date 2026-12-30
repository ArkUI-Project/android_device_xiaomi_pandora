/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.icu.text.NumberFormat;
import android.text.format.DateFormat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Draws one face on a {@link #W} x {@link #H} canvas. Seen from behind, the long edge is horizontal
 * and the cameras cover the left {@link #COVER} pixels: backgrounds go there, text does not.
 */
abstract class Face {

    static final int W = 904;
    static final int H = 572;
    static final int COVER = 296;
    /** Text keeps this distance, so that it is clear of the round corners also when it shifts. */
    static final int EDGE = 48;

    final Context context;
    final FaceConfig cfg;
    final RearState state;
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);

    Face(Context context, FaceConfig cfg) {
        this.context = context;
        this.cfg = cfg;
        state = RearState.get(context);
        text.setTypeface(typeface(cfg, cfg.weight));
    }

    static Typeface typeface(FaceConfig cfg, int weight) {
        return Typeface.create(Typeface.create(FaceConfig.FONTS[cfg.font], Typeface.NORMAL),
                Math.max(100, Math.min(900, weight)), false);
    }

    static Face create(Context context, FaceConfig cfg) {
        switch (cfg.type) {
            case FaceConfig.BIG: return new Faces.Big(context, cfg);
            case FaceConfig.GLOW: return new Faces.Glow(context, cfg);
            case FaceConfig.ANALOG: return new Faces.Analog(context, cfg);
            case FaceConfig.STEPS: return new Faces.Steps(context, cfg);
            case FaceConfig.KOI: return new LivingFaces.Koi(context, cfg);
            case FaceConfig.PET: return new LivingFaces.Pet(context, cfg);
            case FaceConfig.PHOTO: return new Faces.Photo(context, cfg);
            case FaceConfig.SIGNATURE: return new Faces.Signature(context, cfg);
            case FaceConfig.CALENDAR: return new Faces.Month(context, cfg);
            default: return new Faces.Classic(context, cfg);
        }
    }

    /** Frames per second while the screen is fully on, 0 to draw only when something changed. */
    int fps() {
        return cfg.shows(FaceConfig.SHOW_SECONDS) ? 1 : 0;
    }

    /** @param t seconds since the face came up */
    abstract void draw(Canvas canvas, Date now, float t);

    /** Whether the sleeping phone gets a picture of its own, a part of the face on black. */
    boolean hasStandby() {
        return false;
    }

    /**
     * For the sleeping phone, one frame per minute. Every face can be seen then: without a version
     * of its own it stays as it is, and only the light goes down.
     */
    void drawDozing(Canvas canvas, Date now, float t) {
        // A small shift every minute, so that no pixel shows the same thing all night.
        final int minute = (int) (now.getTime() / 60_000);
        mShiftX = minute * 7 % 23 - 11;
        mShiftY = minute * 5 % 17 - 8;
        canvas.save();
        if (isPicture()) {
            canvas.scale(ZOOM, ZOOM, W / 2f, H / 2f);
        } else {
            canvas.drawColor(cfg.background);
        }
        canvas.translate(mShiftX, mShiftY);
        draw(canvas, now, t);
        canvas.restore();
    }

    /** Whether the background is a picture, which has to grow a little to fill the screen. */
    boolean isPicture() {
        return false;
    }

    private static final float ZOOM = 1.04f;
    private int mShiftX;
    private int mShiftY;

    /** Nothing but the clock and its lines. */
    void drawClockOnly(Canvas canvas, Date now) {
        canvas.drawColor(Color.BLACK);
        // A small shift every minute, so that no pixel shows the same thing all night.
        final int minute = (int) (now.getTime() / 60_000);
        canvas.save();
        canvas.translate(minute * 7 % 23 - 11, minute * 5 % 17 - 8);
        clock(canvas, now, 0xFFB8BCC4, 0xFF7C828C);
        canvas.restore();
    }

    /** Set while {@link #drawDozing} draws. */
    boolean dozing;

    boolean onTap(float x, float y) {
        return false;
    }

    void release() {
    }

    /** Clock and the lines below it, at the place and in the size that the user chose. */
    void clock(Canvas canvas, Date now, int color, int secondary) {
        final List<String> lines = lines(now);
        final boolean clock = cfg.shows(FaceConfig.SHOW_CLOCK);
        if (!clock && lines.isEmpty()) {
            return;
        }
        canvas.save();
        if (dozing && isPicture()) {
            // Only the picture grows. The text would get below the round corners.
            canvas.translate(-mShiftX, -mShiftY);
            canvas.scale(1 / ZOOM, 1 / ZOOM, W / 2f, H / 2f);
            canvas.translate(mShiftX, mShiftY);
        }
        final float area = W - COVER - 2 * EDGE;
        String time = state.time(now);
        if (cfg.shows(FaceConfig.SHOW_SECONDS)) {
            time += DateFormat.format(":ss", now);
        }
        float size = 236 * cfg.scale / 100f;
        text.setFontFeatureSettings("tnum");
        text.setTextSize(size);
        final float measured = text.measureText(time);
        if (measured > area) {
            size *= area / measured;
            text.setTextSize(size);
        }
        final float lineSize = Math.max(30, Math.min(52, size * 0.24f));
        final float cap = clock ? size * 0.72f : 0;
        final float gap = lineSize * 1.45f;
        final float height = cap + lines.size() * gap;
        final int column = cfg.position % 3;
        final int row = cfg.position / 3;
        final float left = COVER + EDGE;
        final float x = column == 0 ? left : column == 1 ? left + area / 2 : left + area;
        float y = row == 0 ? EDGE : row == 1 ? (H - height) / 2 : H - EDGE - height;
        text.setTextAlign(column == 0 ? Paint.Align.LEFT
                : column == 1 ? Paint.Align.CENTER : Paint.Align.RIGHT);
        if (clock) {
            text.setColor(color);
            canvas.drawText(time, x, y + cap, text);
            y += cap;
        }
        text.setColor(secondary);
        for (String line : lines) {
            text.setTextSize(lineSize);
            final float width = text.measureText(line);
            if (width > area) {
                text.setTextSize(lineSize * area / width);
            }
            y += gap;
            canvas.drawText(line, x, y, text);
        }
        canvas.restore();
        text.setTextAlign(Paint.Align.LEFT);
    }

    List<String> lines(Date now) {
        final List<String> lines = new ArrayList<>();
        if (cfg.shows(FaceConfig.SHOW_DATE)) {
            lines.add(RearState.date(now, "MMMdEEE"));
        }
        if (cfg.shows(FaceConfig.SHOW_LUNAR)) {
            lines.add(RearState.lunar(now));
        }
        final List<String> small = new ArrayList<>();
        if (cfg.shows(FaceConfig.SHOW_BATTERY) && state.battery >= 0) {
            small.add((state.charging ? "⚡\uFE0E" : "") + percent(state.battery));
        }
        if (cfg.shows(FaceConfig.SHOW_STEPS)) {
            small.add(context.getString(R.string.steps_count, state.steps));
        }
        if (cfg.shows(FaceConfig.SHOW_ALARM) && state.nextAlarm != null) {
            small.add("⏰\uFE0E " + state.nextAlarm);
        }
        if (!small.isEmpty()) {
            lines.add(String.join("  ·  ", small));
        }
        if (cfg.shows(FaceConfig.SHOW_EVENT) && state.nextEvent != null) {
            lines.add(state.time(new Date(state.nextEventAt)) + "  " + state.nextEvent);
        }
        return lines;
    }

    static String percent(int value) {
        return NumberFormat.getPercentInstance(Locale.getDefault()).format(value / 100.0);
    }

    static int field(Date now, int field) {
        final Calendar calendar = Calendar.getInstance();
        calendar.setTime(now);
        return calendar.get(field);
    }

    static int mix(int from, int to, float amount) {
        return Color.valueOf(
                Color.red(from) / 255f * (1 - amount) + Color.red(to) / 255f * amount,
                Color.green(from) / 255f * (1 - amount) + Color.green(to) / 255f * amount,
                Color.blue(from) / 255f * (1 - amount) + Color.blue(to) / 255f * amount,
                Color.alpha(from) / 255f * (1 - amount) + Color.alpha(to) / 255f * amount).toArgb();
    }

    static int alpha(int color, float alpha) {
        return color & 0xFFFFFF | Math.round((color >>> 24) * alpha) << 24;
    }

    static RectF around(float x, float y, float rx, float ry) {
        return new RectF(x - rx, y - ry, x + rx, y + ry);
    }
}
