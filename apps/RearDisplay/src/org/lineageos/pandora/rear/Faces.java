/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.icu.util.ChineseCalendar;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.Calendar;
import java.util.Date;

/** The faces that show time and pictures. The animals are in {@link LivingFaces}. */
final class Faces {

    private Faces() {
    }

    /** Time, date and the chosen lines on a plain colour. */
    static class Classic extends Face {
        Classic(Context context, FaceConfig cfg) {
            super(context, cfg);
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            canvas.drawColor(cfg.background);
            clock(canvas, now, cfg.color, mix(cfg.color, cfg.background, 0.3f));
        }

        @Override
        boolean hasStandby() {
            return true;
        }

        @Override
        void drawDozing(Canvas canvas, Date now, float t) {
            drawClockOnly(canvas, now);
        }
    }

    /** Four digits that fill the screen; the minutes grow as the hour passes. */
    static class Big extends Face {
        private final Path mGlyph = new Path();
        private final RectF mBounds = new RectF();
        private final Matrix mMatrix = new Matrix();

        Big(Context context, FaceConfig cfg) {
            super(context, cfg);
            text.setTextSize(400);
        }

        @Override
        int fps() {
            return 30;
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            canvas.drawColor(cfg.background);
            digits(canvas, now, t, cfg.color, cfg.accent);
        }

        private void digits(Canvas canvas, Date now, float t, int first, int second) {
            final String time = state.time(now).replace(":", "");
            final String four = time.length() == 3 ? "0" + time : time;
            final float minute = field(now, Calendar.MINUTE) + field(now, Calendar.SECOND) / 60f;
            final float settle = 1 - (float) Math.exp(-3 * t);
            final float share = 0.5f + (minute / 60f - 0.5f) * 0.44f * settle;
            // A digit with a square corner has to stay clear of the round corners as well.
            final float top = 36;
            final float bottom = H - 36;
            final float width = (W - COVER - 24 - 44 - 20) / 2f;
            for (int i = 0; i < 4; i++) {
                final float x = COVER + 24 + (i % 2) * (width + 20);
                final float wobble = 9 * (float) Math.sin(t * 1.1 + i % 2 * 1.9);
                final float split = bottom - (bottom - top) * share + wobble;
                paint.setColor(i < 2 ? first : second);
                if (i < 2) {
                    glyph(canvas, four.charAt(i), x, top, width, split - 12 - top);
                } else {
                    glyph(canvas, four.charAt(i), x, split + 12, width, bottom - split - 12);
                }
            }
        }

        private void glyph(Canvas canvas, char c, float x, float y, float w, float h) {
            text.getTextPath(String.valueOf(c), 0, 1, 0, 0, mGlyph);
            // The parts of a variable font's glyph overlap, which shows in the outline.
            mGlyph.op(mGlyph, Path.Op.UNION);
            mGlyph.computeBounds(mBounds, true);
            // A "1" stays slim instead of becoming a block.
            final float use = c == '1' ? w * 0.52f : w;
            mMatrix.setRectToRect(mBounds, new RectF(x + (w - use) / 2, y, x + (w + use) / 2, y + h),
                    Matrix.ScaleToFit.FILL);
            mGlyph.transform(mMatrix);
            canvas.drawPath(mGlyph, paint);
        }

        @Override
        boolean hasStandby() {
            return true;
        }

        @Override
        void drawDozing(Canvas canvas, Date now, float t) {
            canvas.drawColor(Color.BLACK);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            digits(canvas, now, 5, 0xFF9AA0AA, 0xFF6C727C);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    /** Slow light in the colours background, accent and a mix of them. */
    static class Glow extends Face {
        private static final String CODE = "uniform float2 r; uniform float t;"
                + "layout(color) uniform half4 a; layout(color) uniform half4 b;"
                + "layout(color) uniform half4 k;"
                + "half4 main(float2 p) {"
                + " float2 u = p / r.y; float v = sin(u.x * 2.1 + t * .5)"
                + "  + sin(u.y * 2.7 - t * .37 + sin(u.x * 1.7 + t * .21))"
                + "  + sin((u.x + u.y) * 1.6 + t * .29);"
                + " v = v / 6. + .5;"
                + " half4 c = mix(a, b, smoothstep(.1, .62, v));"
                + " c = mix(c, k, smoothstep(.55, .98, v) * .85);"
                + " float g = fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);"
                + " c.rgb += (g - .5) * .03; return half4(c.rgb, 1); }";
        private final RuntimeShader mShader = new RuntimeShader(CODE);

        Glow(Context context, FaceConfig cfg) {
            super(context, cfg);
            mShader.setFloatUniform("r", W, H);
            mShader.setColorUniform("a", cfg.background);
            mShader.setColorUniform("b", cfg.accent);
            mShader.setColorUniform("k", mix(cfg.accent, Color.WHITE, 0.55f));
        }

        @Override
        boolean isPicture() {
            return true;
        }

        @Override
        int fps() {
            return 30;
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            mShader.setFloatUniform("t", t);
            paint.setShader(mShader);
            canvas.drawRect(0, 0, W, H, paint);
            paint.setShader(null);
            clock(canvas, now, cfg.color, alpha(cfg.color, 0.8f));
        }
    }

    /** Dials. Style 0 is a sports watch, 1 has only hands, 2 has numerals. */
    static class Analog extends Face {
        private static final String[] NUMERALS = {"12", "1", "2", "3", "4", "5", "6", "7", "8", "9",
                "10", "11"};

        Analog(Context context, FaceConfig cfg) {
            super(context, cfg);
        }

        @Override
        int fps() {
            return 30;
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            canvas.drawColor(cfg.background);
            if (cfg.style == 0) {
                weave(canvas);
            }
            dial(canvas, now, true, cfg.color, cfg.accent);
        }

        private void weave(Canvas canvas) {
            paint.setColor(mix(cfg.background, Color.WHITE, 0.07f));
            for (int y = 0; y < H; y += 22) {
                for (int x = (y / 22 % 2) * 22; x < W; x += 44) {
                    canvas.drawRoundRect(x + 2, y + 2, x + 20, y + 20, 5, 5, paint);
                }
            }
        }

        private void dial(Canvas canvas, Date now, boolean seconds, int color, int accent) {
            final float cx = COVER + (W - COVER) / 2f;
            final float cy = H / 2f;
            final float radius = 248 * Math.min(110, Math.max(60, cfg.scale)) / 100f;
            final float s = field(now, Calendar.SECOND) + now.getTime() % 1000 / 1000f;
            final float m = field(now, Calendar.MINUTE) + s / 60;
            final float h = field(now, Calendar.HOUR) + m / 60;
            if (cfg.style == 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(20);
                paint.setShader(new SweepGradient(cx, cy, new int[] {accent,
                        mix(accent, Color.BLACK, 0.7f), accent}, null));
                canvas.drawCircle(cx, cy, radius, paint);
                paint.setShader(null);
                paint.setStyle(Paint.Style.FILL);
            }
            for (int i = 0; i < 60; i++) {
                final boolean hour = i % 5 == 0;
                if (!hour && cfg.style != 0) {
                    continue;
                }
                canvas.save();
                canvas.rotate(i * 6, cx, cy);
                paint.setColor(hour ? color : alpha(color, 0.45f));
                final float length = cfg.style == 2 ? 0 : hour ? 34 : 14;
                canvas.drawRoundRect(cx - (hour ? 4 : 1.5f), cy - radius + 22,
                        cx + (hour ? 4 : 1.5f), cy - radius + 22 + length, 4, 4, paint);
                canvas.restore();
            }
            if (cfg.style == 2) {
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(radius * 0.2f);
                text.setColor(color);
                for (int i = 0; i < 12; i++) {
                    final double a = Math.toRadians(i * 30 - 90);
                    canvas.drawText(NUMERALS[i], cx + (float) Math.cos(a) * radius * 0.84f,
                            cy + (float) Math.sin(a) * radius * 0.84f + radius * 0.07f, text);
                }
                text.setTextAlign(Paint.Align.LEFT);
            }
            if (cfg.shows(FaceConfig.SHOW_DATE)) {
                label(canvas, RearState.date(now, "EEEd"), cx, cy + radius * 0.42f, color);
            }
            if (cfg.shows(FaceConfig.SHOW_BATTERY) && state.battery >= 0) {
                label(canvas, percent(state.battery), cx, cy - radius * 0.34f,
                        alpha(color, 0.7f));
            }
            hand(canvas, cx, cy, h * 30, radius * 0.52f, 15, color);
            hand(canvas, cx, cy, m * 6, radius * 0.78f, 10, color);
            if (seconds) {
                hand(canvas, cx, cy, s * 6, radius * 0.88f, 4, accent);
            }
            paint.setColor(accent);
            canvas.drawCircle(cx, cy, 13, paint);
            paint.setColor(cfg.background);
            canvas.drawCircle(cx, cy, 5, paint);
        }

        private void label(Canvas canvas, String label, float x, float y, int color) {
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(34);
            text.setColor(color);
            canvas.drawText(label, x, y, text);
            text.setTextAlign(Paint.Align.LEFT);
        }

        private void hand(Canvas canvas, float x, float y, float angle, float length, float width,
                int color) {
            canvas.save();
            canvas.rotate(angle, x, y);
            paint.setColor(color);
            canvas.drawRoundRect(x - width / 2, y - length, x + width / 2, y + 34, width / 2,
                    width / 2, paint);
            canvas.restore();
        }

        @Override
        boolean hasStandby() {
            return true;
        }

        @Override
        void drawDozing(Canvas canvas, Date now, float t) {
            canvas.drawColor(Color.BLACK);
            final int minute = (int) (now.getTime() / 60_000);
            canvas.save();
            canvas.translate(minute * 7 % 15 - 7, minute * 5 % 13 - 6);
            dial(canvas, now, false, 0xFFA0A6B0, 0xFF6C727C);
            canvas.restore();
        }
    }

    /** Time next to a ring for the steps of the day. */
    static class Steps extends Face {
        Steps(Context context, FaceConfig cfg) {
            super(context, cfg);
        }

        @Override
        int fps() {
            return 0;
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            canvas.drawColor(cfg.background);
            final int goal = Math.max(1000, Prefs.get(context).getInt(Prefs.STEP_GOAL, 8000));
            final float done = Math.min(1, state.steps / (float) goal);
            final RectF ring = around(COVER + 150, H / 2f, 118, 118);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(30);
            paint.setColor(alpha(cfg.accent, 0.22f));
            canvas.drawArc(ring, 0, 360, false, paint);
            paint.setColor(cfg.accent);
            canvas.drawArc(ring, -90, Math.max(1, 360 * done), false, paint);
            paint.setStyle(Paint.Style.FILL);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(cfg.color);
            text.setTextSize(state.steps > 9999 ? 54 : 64);
            canvas.drawText(String.valueOf(state.steps), ring.centerX(), ring.centerY() + 14, text);
            text.setTextSize(28);
            text.setColor(alpha(cfg.color, 0.6f));
            canvas.drawText(context.getString(R.string.steps), ring.centerX(),
                    ring.centerY() + 54, text);
            text.setTextAlign(Paint.Align.LEFT);
            final float x = COVER + 312;
            final float width = W - x - 34;
            final String time = state.time(now);
            text.setColor(cfg.color);
            text.setTextSize(130);
            text.setTextSize(Math.min(130, 130 * width / text.measureText(time)));
            canvas.drawText(time, x, H / 2f - 8, text);
            text.setTextSize(36);
            text.setColor(alpha(cfg.color, 0.75f));
            canvas.drawText(RearState.date(now, "MMMdEEE"), x, H / 2f + 48, text);
            text.setColor(cfg.accent);
            canvas.drawText(context.getString(R.string.distance_km, state.steps * 0.00068f), x,
                    H / 2f + 104, text);
        }
    }

    /** Pictures, animated pictures or, with {@link FaceView}'s player below, a video. */
    static class Photo extends Face {
        private static final long EACH_MS = 60_000;
        private static final String SAND = "uniform shader img; uniform float2 r; uniform float t;"
                + "float h(float2 p) {"
                + " return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }"
                + "half4 main(float2 p) {"
                + " float2 cell = floor(p / 3.); float wave = .5 + .5 * sin(t * .35);"
                + " float edge = r.y * (1.2 - 1.05 * wave) + h(float2(cell.x, 0)) * 60. - 30."
                + "  + 26. * sin(p.x * .018 + t * .6);"
                + " float fall = max(0., p.y - edge); float n = h(cell);"
                + " float2 q = p - float2((n - .5) * fall * .35 * sin(t + n * 6.),"
                + "  fall * (.35 + .65 * n));"
                + " half4 c = img.eval(clamp(q, float2(0), r - 1.));"
                + " float keep = step(h(cell + floor(t * 12.) * .37),"
                + "  1. - smoothstep(0., r.y * .75, fall));"
                + " return half4(c.rgb * keep, 1); }";
        private static final String RIPPLES = "uniform shader img; uniform float2 r;"
                + "uniform float t; half4 main(float2 p) {"
                + " float2 c = r * float2(.66, .5); float d = length(p - c);"
                + " float a = 9. * sin(d * .045 - t * 2.2) * smoothstep(620., 40., d);"
                + " float2 q = p + normalize(p - c + .01) * a;"
                + " half4 o = img.eval(clamp(q, float2(0), r - 1.));"
                + " return half4(o.rgb * (1. + a * .012), 1); }";

        private final Matrix mMatrix = new Matrix();
        private RuntimeShader mEffect;
        private Bitmap mBitmap;
        private AnimatedImageDrawable mAnimated;
        private int mShown = -1;

        Photo(Context context, FaceConfig cfg) {
            super(context, cfg);
            if (cfg.effect == 1 || cfg.effect == 2) {
                mEffect = new RuntimeShader(cfg.effect == 1 ? SAND : RIPPLES);
                mEffect.setFloatUniform("r", W, H);
            }
        }

        @Override
        boolean isPicture() {
            return true;
        }

        static File file(Context context, String name) {
            return new File(new File(context.createDeviceProtectedStorageContext().getFilesDir(),
                    "media"), name);
        }

        @Override
        int fps() {
            return mAnimated != null || cfg.effect != 0 ? 30 : super.fps();
        }

        private void load(long now) {
            if (cfg.media.length == 0 || cfg.video) {
                return;
            }
            final int index = (int) (now / EACH_MS % cfg.media.length);
            if (index == mShown) {
                return;
            }
            mShown = index;
            release();
            try {
                final Drawable drawable = ImageDecoder.decodeDrawable(
                        ImageDecoder.createSource(file(context, cfg.media[index])),
                        (decoder, info, source) -> {
                            final float scale = Math.max(W / (float) info.getSize().getWidth(),
                                    H / (float) info.getSize().getHeight());
                            if (scale < 1) {
                                decoder.setTargetSize(
                                        Math.max(1, Math.round(info.getSize().getWidth() * scale)),
                                        Math.max(1,
                                                Math.round(info.getSize().getHeight() * scale)));
                            }
                            if (!info.isAnimated()) {
                                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            }
                        });
                if (drawable instanceof AnimatedImageDrawable) {
                    mAnimated = (AnimatedImageDrawable) drawable;
                    final float scale = Math.max(W / (float) mAnimated.getIntrinsicWidth(),
                            H / (float) mAnimated.getIntrinsicHeight());
                    final int w = Math.round(mAnimated.getIntrinsicWidth() * scale);
                    final int h = Math.round(mAnimated.getIntrinsicHeight() * scale);
                    mAnimated.setBounds((W - w) / 2, (H - h) / 2, (W + w) / 2, (H + h) / 2);
                    mAnimated.start();
                } else {
                    final Bitmap source = ((android.graphics.drawable.BitmapDrawable) drawable)
                            .getBitmap();
                    mBitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
                    final float scale = Math.max(W / (float) source.getWidth(),
                            H / (float) source.getHeight());
                    mMatrix.setScale(scale, scale);
                    mMatrix.postTranslate((W - source.getWidth() * scale) / 2,
                            (H - source.getHeight() * scale) / 2);
                    new Canvas(mBitmap).drawBitmap(source, mMatrix, paint);
                    if (mEffect != null) {
                        mEffect.setInputShader("img", new BitmapShader(mBitmap,
                                Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                    }
                }
            } catch (IOException | RuntimeException e) {
                Log.w("PandoraRearDisplay", "Cannot show a picture", e);
            }
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            load(now.getTime());
            if (cfg.video && cfg.media.length > 0) {
                canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR);
            } else if (mAnimated != null) {
                mAnimated.draw(canvas);
            } else if (mBitmap != null && mEffect != null && !dozing) {
                mEffect.setFloatUniform("t", t);
                paint.setShader(mEffect);
                canvas.drawRect(0, 0, W, H, paint);
                paint.setShader(null);
            } else if (mBitmap != null) {
                canvas.save();
                if (cfg.effect == 3) {
                    final float zoom = 1.08f + 0.08f * (float) Math.sin(t * 0.12);
                    canvas.scale(zoom, zoom, W * 0.62f, H / 2f);
                }
                canvas.drawBitmap(mBitmap, 0, 0, paint);
                canvas.restore();
            } else {
                canvas.drawColor(cfg.background);
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(36);
                text.setColor(alpha(cfg.color, 0.7f));
                canvas.drawText(context.getString(R.string.pick_picture_hint),
                        COVER + (W - COVER) / 2f, H * 0.4f, text);
                text.setTextAlign(Paint.Align.LEFT);
            }
            text.setShadowLayer(10, 0, 2, 0x99000000);
            clock(canvas, now, cfg.color, cfg.color);
            text.clearShadowLayer();
        }

        @Override
        void release() {
            if (mAnimated != null) {
                mAnimated.stop();
            }
            mAnimated = null;
            mBitmap = null;
        }
    }

    /** Words of the user. Style 0 plain, 1 neon, 2 running text, 3 gradient. */
    static class Signature extends Face {
        Signature(Context context, FaceConfig cfg) {
            super(context, cfg);
        }

        @Override
        int fps() {
            return cfg.style == 0 ? super.fps() : 30;
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            canvas.drawColor(cfg.background);
            final String words = cfg.text.isEmpty()
                    ? context.getString(R.string.signature_default) : cfg.text;
            text.setColor(cfg.color);
            if (cfg.style == 2) {
                text.setTextSize(250);
                final float width = text.measureText(words) + 220;
                float x = COVER - t * 150 % width;
                while (x < W) {
                    canvas.drawText(words, x, H * 0.52f, text);
                    x += width;
                }
            } else {
                final String[] rows = words.split("\n");
                final float area = W - COVER - 2 * EDGE;
                float size = Math.min(170, 330f / rows.length);
                text.setTextSize(size);
                for (String row : rows) {
                    size = Math.min(size, text.getTextSize() * area
                            / Math.max(1, text.measureText(row)));
                }
                text.setTextSize(size);
                text.setTextAlign(Paint.Align.CENTER);
                if (cfg.style == 3) {
                    final float move = t * 90 % 1200;
                    text.setShader(new LinearGradient(COVER - move, 0, COVER - move + 600, H,
                            new int[] {cfg.color, cfg.accent, cfg.color}, null,
                            Shader.TileMode.MIRROR));
                }
                final float cx = COVER + (W - COVER) / 2f;
                float y = H * 0.44f - (rows.length - 1) * size * 0.58f + size * 0.3f;
                for (String row : rows) {
                    if (cfg.style == 1) {
                        final float glow = 0.75f + 0.25f * (float) Math.sin(t * 2.3)
                                * (Math.sin(t * 13) > 0.96 ? 0.2f : 1);
                        text.setColor(alpha(cfg.accent, glow));
                        text.setMaskFilter(new BlurMaskFilter(26, BlurMaskFilter.Blur.NORMAL));
                        canvas.drawText(row, cx, y, text);
                        text.setMaskFilter(new BlurMaskFilter(8, BlurMaskFilter.Blur.NORMAL));
                        canvas.drawText(row, cx, y, text);
                        text.setMaskFilter(null);
                        text.setColor(mix(cfg.accent, Color.WHITE, 0.8f));
                    }
                    canvas.drawText(row, cx, y, text);
                    y += size * 1.16f;
                }
                text.setShader(null);
                text.setTextAlign(Paint.Align.LEFT);
            }
            clock(canvas, now, alpha(cfg.color, 0.85f), alpha(cfg.color, 0.6f));
        }
    }

    /** The month with lunar days, and the date in large. */
    static class Month extends Face {
        Month(Context context, FaceConfig cfg) {
            super(context, cfg);
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            canvas.drawColor(cfg.background);
            final int today = field(now, Calendar.DAY_OF_MONTH);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(cfg.accent);
            text.setTextSize(40);
            canvas.drawText(RearState.date(now, "MMMM"), COVER + 26, 70, text);
            text.setTextAlign(Paint.Align.RIGHT);
            text.setColor(cfg.color);
            canvas.drawText(state.time(now), W - 58, 70, text);
            if (cfg.shows(FaceConfig.SHOW_LUNAR)) {
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(30);
                text.setColor(alpha(cfg.color, 0.65f));
                canvas.drawText(RearState.lunar(now), COVER + (W - COVER) / 2f - 14, 68, text);
            }
            final Calendar c = Calendar.getInstance();
            c.setTime(now);
            c.set(Calendar.DAY_OF_MONTH, 1);
            final int first = c.getFirstDayOfWeek();
            final int offset = (c.get(Calendar.DAY_OF_WEEK) - first + 7) % 7;
            final int days = c.getActualMaximum(Calendar.DAY_OF_MONTH);
            final int rows = (offset + days + 6) / 7;
            final float left = COVER + 18;
            final float cell = (W - 40 - left) / 7f;
            final float rowHeight = (H - 122f - 26) / rows;
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 7; i++) {
                final Calendar name = Calendar.getInstance();
                name.set(Calendar.DAY_OF_WEEK, (first - 1 + i) % 7 + 1);
                text.setTextSize(22);
                text.setColor(alpha(cfg.color, 0.5f));
                canvas.drawText(RearState.date(name.getTime(), "ccccc"),
                        left + cell * (i + 0.5f), 109, text);
            }
            for (int day = 1; day <= days; day++) {
                final int slot = offset + day - 1;
                final float x = left + cell * (slot % 7 + 0.5f);
                final float y = 122 + rowHeight * (slot / 7 + 0.5f);
                if (day == today) {
                    paint.setColor(cfg.accent);
                    canvas.drawCircle(x, y, Math.min(cell, rowHeight) * 0.5f, paint);
                }
                text.setTextSize(30);
                text.setColor(day == today ? Color.WHITE : cfg.color);
                final boolean lunar = cfg.shows(FaceConfig.SHOW_LUNAR);
                canvas.drawText(String.valueOf(day), x, y + (lunar ? 2 : 11), text);
                if (lunar) {
                    c.set(Calendar.DAY_OF_MONTH, day);
                    final ChineseCalendar l = new ChineseCalendar(c.getTime());
                    final int d = l.get(ChineseCalendar.DAY_OF_MONTH);
                    text.setTextSize(17);
                    text.setColor(day == today ? 0xE6FFFFFF : alpha(cfg.color, 0.5f));
                    canvas.drawText(d == 1 ? RearState.lunar(c.getTime()).replaceAll("月.*", "月")
                            : RearState.lunarDay(d), x, y + 23, text);
                }
            }
            text.setTextAlign(Paint.Align.LEFT);
        }
    }
}
