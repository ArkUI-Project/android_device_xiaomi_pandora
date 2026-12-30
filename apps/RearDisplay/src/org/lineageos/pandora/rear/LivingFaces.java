/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RuntimeShader;

import java.util.Calendar;
import java.util.Date;
import java.util.Random;

/** Faces that move by themselves and react to a touch. Everything is drawn in code. */
final class LivingFaces {

    private LivingFaces() {
    }

    /** Long-finned koi in a pond. They gather where the glass is touched. */
    static class Koi extends Face {
        private static final String WATER = "uniform float2 r; uniform float t;"
                + "layout(color) uniform half4 a;"
                + "half4 main(float2 p) { float2 u = p / r.y * 5.; float2 q = u; float c = 0.;"
                + " for (int i = 0; i < 4; i++) { float n = t * .35 * (1. - .7 / float(i + 1));"
                + "  q = u + float2(cos(n - q.x) + sin(n + q.y), sin(n - q.y) + cos(n + q.x));"
                + "  c += 1. / length(float2(u.x / (sin(q.x + n) / .012),"
                + "   u.y / (cos(q.y + n) / .012))); }"
                + " c = pow(clamp(1.2 - pow(clamp(c / 4., 0., 1.2), .5), 0., 1.), 4.);"
                + " float s = 1. - .45 * p.y / r.y;"
                + " return half4(a.rgb * s + half3(.55, .85, .8) * c * .16, 1); }";
        private static final int SPINE = 13;

        private final RuntimeShader mWater = new RuntimeShader(WATER);
        private final Fish[] mFish = new Fish[3];
        private float mLast;
        private float mFoodX;
        private float mFoodY;
        private float mFoodUntil = -1;

        private static class Fish {
            float x;
            float y;
            float angle;
            float speed = 60;
            float phase;
            float size;
            float turn;
            int body;
            int patch;
            final float[] sx = new float[SPINE];
            final float[] sy = new float[SPINE];
        }

        @Override
        boolean isPicture() {
            return true;
        }

        Koi(Context context, FaceConfig cfg) {
            super(context, cfg);
            mWater.setFloatUniform("r", W, H);
            mWater.setColorUniform("a", cfg.background);
            final Random random = new Random(7);
            for (int i = 0; i < mFish.length; i++) {
                final Fish f = new Fish();
                f.x = 380 + i * 170;
                f.y = 150 + i * 130;
                f.angle = random.nextFloat() * 6.28f;
                f.phase = i * 2;
                f.size = 1.15f - i * 0.2f;
                f.body = i == 1 ? cfg.accent : 0xFFFFF6EA;
                f.patch = i == 1 ? 0xFFFFE9D2 : i == 0 ? cfg.accent : 0xFF26313A;
                for (int k = 0; k < SPINE; k++) {
                    f.sx[k] = f.x - k * 14 * f.size;
                    f.sy[k] = f.y;
                }
                mFish[i] = f;
            }
        }

        @Override
        int fps() {
            return 30;
        }

        @Override
        boolean onTap(float x, float y) {
            mFoodX = x;
            mFoodY = y;
            mFoodUntil = mLast + 6;
            return true;
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            final float dt = Math.max(0, Math.min(0.1f, t - mLast));
            mLast = t;
            mWater.setFloatUniform("t", t);
            paint.setShader(mWater);
            canvas.drawRect(0, 0, W, H, paint);
            paint.setShader(null);
            for (Fish fish : mFish) {
                swim(fish, dt, t);
                draw(canvas, fish);
            }
            if (t < mFoodUntil) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3);
                final float age = 6 - (mFoodUntil - t);
                for (int i = 0; i < 3; i++) {
                    final float ring = age * 90 - i * 46;
                    if (ring > 0 && ring < 260) {
                        paint.setColor(alpha(Color.WHITE, 0.4f * (1 - ring / 260)));
                        canvas.drawCircle(mFoodX, mFoodY, ring, paint);
                    }
                }
                paint.setStyle(Paint.Style.FILL);
            }
            clock(canvas, now, cfg.color, alpha(cfg.color, 0.75f));
        }

        private void swim(Fish f, float dt, float t) {
            final boolean food = t < mFoodUntil;
            float tx = COVER * 0.4f + (W - COVER * 0.4f) * (0.5f
                    + 0.42f * (float) Math.sin(t * 0.13f + f.phase * 1.7f));
            float ty = H * (0.5f + 0.38f * (float) Math.sin(t * 0.21f + f.phase * 2.9f));
            if (food) {
                tx = mFoodX + (float) Math.cos(t + f.phase) * 60;
                ty = mFoodY + (float) Math.sin(t + f.phase) * 60;
            }
            float delta = (float) Math.atan2(ty - f.y, tx - f.x) - f.angle;
            delta = (float) Math.atan2(Math.sin(delta), Math.cos(delta));
            f.turn += (Math.max(-1.3f, Math.min(1.3f, delta)) - f.turn) * Math.min(1, dt * 2);
            f.angle += f.turn * dt;
            f.speed += ((food ? 150 : 62) - f.speed) * Math.min(1, dt * 1.4f);
            f.phase += 0;
            f.x += Math.cos(f.angle) * f.speed * dt;
            f.y += Math.sin(f.angle) * f.speed * dt;
            final float step = 14 * f.size;
            final float sway = (float) Math.sin(t * (4 + f.speed / 30) + f.phase * 3) * 7 * f.size;
            f.sx[0] = f.x - (float) Math.sin(f.angle) * sway * 0.4f;
            f.sy[0] = f.y + (float) Math.cos(f.angle) * sway * 0.4f;
            for (int k = 1; k < SPINE; k++) {
                final float dx = f.sx[k] - f.sx[k - 1];
                final float dy = f.sy[k] - f.sy[k - 1];
                final float length = Math.max(0.01f, (float) Math.hypot(dx, dy));
                f.sx[k] = f.sx[k - 1] + dx / length * step;
                f.sy[k] = f.sy[k - 1] + dy / length * step;
            }
        }

        private static float girth(int k) {
            final float u = k / (float) (SPINE - 4);
            return u > 1 ? 3 : 27 * (float) Math.pow(Math.sin(Math.PI * (0.12 + 0.88 * u)), 0.75)
                    + 3;
        }

        private void draw(Canvas canvas, Fish f) {
            canvas.save();
            canvas.translate(16, 22);
            paint.setColor(0x33000000);
            canvas.drawPath(body(f, 1), paint);
            canvas.restore();
            paint.setColor(alpha(f.patch, 0.6f));
            fin(canvas, f, 3, 1, 66);
            fin(canvas, f, 3, -1, 66);
            fin(canvas, f, 7, 1, 40);
            fin(canvas, f, 7, -1, 40);
            tail(canvas, f);
            paint.setColor(f.body);
            canvas.drawPath(body(f, 1), paint);
            canvas.save();
            canvas.clipPath(body(f, 1));
            paint.setColor(f.patch);
            canvas.drawCircle(f.sx[2], f.sy[2], 20 * f.size, paint);
            canvas.drawCircle(f.sx[5] + 6, f.sy[5] - 6, 24 * f.size, paint);
            canvas.drawCircle(f.sx[8] - 4, f.sy[8] + 6, 17 * f.size, paint);
            canvas.restore();
            paint.setColor(0xFF1A1A1A);
            final float nx = -(float) Math.sin(f.angle);
            final float ny = (float) Math.cos(f.angle);
            canvas.drawCircle(f.sx[1] + nx * 14 * f.size, f.sy[1] + ny * 14 * f.size, 3.6f * f.size,
                    paint);
            canvas.drawCircle(f.sx[1] - nx * 14 * f.size, f.sy[1] - ny * 14 * f.size, 3.6f * f.size,
                    paint);
        }

        private Path body(Fish f, float grow) {
            final Path path = new Path();
            final int end = SPINE - 3;
            for (int side = 1; side >= -1; side -= 2) {
                for (int i = 0; i < end; i++) {
                    final int k = side > 0 ? i : end - 1 - i;
                    final int a = Math.max(0, k - 1);
                    final int b = Math.min(SPINE - 1, k + 1);
                    final float dx = f.sx[a] - f.sx[b];
                    final float dy = f.sy[a] - f.sy[b];
                    final float length = Math.max(0.01f, (float) Math.hypot(dx, dy));
                    final float w = girth(k) * f.size * grow * side;
                    final float px = f.sx[k] - dy / length * w;
                    final float py = f.sy[k] + dx / length * w;
                    if (path.isEmpty()) {
                        path.moveTo(px, py);
                    } else {
                        path.lineTo(px, py);
                    }
                }
            }
            path.close();
            return path;
        }

        private void fin(Canvas canvas, Fish f, int k, int side, float length) {
            final float dx = f.sx[k - 1] - f.sx[k + 1];
            final float dy = f.sy[k - 1] - f.sy[k + 1];
            final float base = (float) Math.atan2(dy, dx);
            final float beat = 0.22f * (float) Math.sin(mLast * 3.1f + f.phase * 2 + k);
            final float a = base + side * (2.15f + beat);
            final float w = girth(k) * f.size * side;
            final float ox = f.sx[k] - (float) Math.sin(base) * w;
            final float oy = f.sy[k] + (float) Math.cos(base) * w;
            final float l = length * f.size;
            final Path path = new Path();
            path.moveTo(ox, oy);
            path.quadTo(ox + (float) Math.cos(a - side * 0.6f) * l,
                    oy + (float) Math.sin(a - side * 0.6f) * l,
                    ox + (float) Math.cos(a) * l * 1.2f, oy + (float) Math.sin(a) * l * 1.2f);
            path.quadTo(ox + (float) Math.cos(a + side * 0.5f) * l * 0.7f,
                    oy + (float) Math.sin(a + side * 0.5f) * l * 0.7f,
                    ox - (float) Math.cos(base) * 26 * f.size,
                    oy - (float) Math.sin(base) * 26 * f.size);
            path.close();
            canvas.drawPath(path, paint);
        }

        private void tail(Canvas canvas, Fish f) {
            final int k = SPINE - 4;
            final float a = (float) Math.atan2(f.sy[SPINE - 1] - f.sy[k],
                    f.sx[SPINE - 1] - f.sx[k]);
            for (int side = -1; side <= 1; side += 2) {
                final float sway = 0.16f * (float) Math.sin(mLast * 3.4f + f.phase + side);
                final float b = a + side * 0.42f + sway;
                final float l = 104 * f.size;
                final Path path = new Path();
                path.moveTo(f.sx[k], f.sy[k]);
                path.cubicTo(f.sx[k] + (float) Math.cos(b + side * 0.5f) * l * 0.5f,
                        f.sy[k] + (float) Math.sin(b + side * 0.5f) * l * 0.5f,
                        f.sx[k] + (float) Math.cos(b + side * 0.3f) * l * 0.9f,
                        f.sy[k] + (float) Math.sin(b + side * 0.3f) * l * 0.9f,
                        f.sx[k] + (float) Math.cos(b) * l, f.sy[k] + (float) Math.sin(b) * l);
                path.quadTo(f.sx[k] + (float) Math.cos(a) * l * 0.5f,
                        f.sy[k] + (float) Math.sin(a) * l * 0.5f, f.sx[k], f.sy[k]);
                canvas.drawPath(path, paint);
            }
        }
    }

    /**
     * A pet: style 0 is a cat, 1 a dumpling, 2 a black-faced puppy. It looks around, sleeps at
     * night, eats while the phone charges and likes to be touched.
     */
    static class Pet extends Face {
        private static final float CX = 474;
        private static final float CY = 372;

        private final Random mRandom = new Random();
        private float mLast;
        private float mBlinkAt = 2;
        private float mLookX;
        private float mLookY;
        private float mWantX;
        private float mWantY;
        private float mLookAt = 1;
        private float mHappyUntil = -1;
        private float mHearts = -10;
        private int mTaps;

        @Override
        boolean isPicture() {
            return true;
        }

        Pet(Context context, FaceConfig cfg) {
            super(context, cfg);
        }

        @Override
        int fps() {
            return 30;
        }

        @Override
        boolean onTap(float x, float y) {
            mHappyUntil = mLast + 2.6f;
            mHearts = mLast;
            mTaps++;
            mWantX = Math.max(-1, Math.min(1, (x - CX) / 220));
            mWantY = Math.max(-1, Math.min(1, (y - CY) / 200));
            mLookAt = mLast + 2.5f;
            return true;
        }

        @Override
        void draw(Canvas canvas, Date now, float t) {
            final float dt = Math.max(0, Math.min(0.1f, t - mLast));
            mLast = t;
            final int hour = field(now, Calendar.HOUR_OF_DAY);
            final boolean happy = !dozing && t < mHappyUntil;
            final boolean asleep = dozing || !happy && (hour >= 23 || hour < 7);
            final boolean eating = !happy && !asleep && state.charging;
            if (t > mLookAt) {
                mWantX = mRandom.nextFloat() * 2 - 1;
                mWantY = mRandom.nextFloat() * 1.2f - 0.6f;
                mLookAt = t + 1.5f + mRandom.nextFloat() * 3;
            }
            mLookX += (mWantX - mLookX) * Math.min(1, dt * 5);
            mLookY += (mWantY - mLookY) * Math.min(1, dt * 5);
            if (t > mBlinkAt + 0.16f) {
                mBlinkAt = t + 1.8f + mRandom.nextFloat() * 3.5f;
            }
            final boolean blink = t > mBlinkAt;

            canvas.drawColor(asleep ? mix(cfg.background, 0xFF161A33, 0.72f) : cfg.background);
            paint.setColor(alpha(Color.BLACK, 0.08f));
            canvas.drawOval(around(CX, H - 34, 230, 26), paint);

            final float jump = happy
                    ? -Math.abs((float) Math.sin((mHappyUntil - t) * 6.5)) * 46 : 0;
            final float breath = 1 + (asleep ? 0.028f : 0.014f)
                    * (float) Math.sin(t * (asleep ? 1.5 : 2.6));
            canvas.save();
            canvas.translate(0, jump);
            canvas.scale(2 - breath, breath, CX, H - 40);
            final float tilt = asleep ? 0 : mLookX * 3
                    + (happy ? 5 * (float) Math.sin(t * 14) : 0);
            canvas.rotate(tilt, CX, H - 60);
            switch (Math.floorMod(cfg.style, 3)) {
                case 1: dumpling(canvas); break;
                case 2: puppy(canvas, t, happy); break;
                default: cat(canvas, t, happy);
            }
            final boolean dark = Math.floorMod(cfg.style, 3) == 2;
            face(canvas, t, happy, asleep, blink, eating, dark);
            canvas.restore();

            if (asleep) {
                text.setColor(0xCCFFFFFF);
                for (int i = 0; i < 3; i++) {
                    final float u = (t * 0.33f + i / 3f) % 1;
                    text.setTextSize(28 + 34 * u);
                    text.setAlpha((int) (200 * (1 - u)));
                    canvas.drawText("z", CX + 130 + 60 * u, CY - 90 - 150 * u, text);
                }
            }
            final float since = t - mHearts;
            if (since < 1.8f) {
                for (int i = 0; i < 5; i++) {
                    paint.setColor(alpha(0xFFFF5C77, 1 - since / 1.8f));
                    heart(canvas, CX - 170 + i * 85 + 14 * (float) Math.sin(since * 5 + i),
                            CY - 170 - since * (90 + i % 2 * 50), 17);
                }
            }
            if (eating) {
                snack(canvas, t);
            }
            clock(canvas, now, asleep ? 0xFFE9ECF5 : cfg.color,
                    alpha(asleep ? 0xFFE9ECF5 : cfg.color, 0.75f));
        }

        private void cat(Canvas canvas, float t, boolean happy) {
            final int fur = 0xFFF3A54A;
            final int dark = 0xFFD9822B;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(34);
            paint.setColor(dark);
            final Path tail = new Path();
            final float wag = (happy ? 34 : 18) * (float) Math.sin(t * (happy ? 9 : 2));
            tail.moveTo(CX + 130, H - 70);
            tail.cubicTo(CX + 250, H - 60, CX + 230 + wag, H - 180, CX + 280 + wag, H - 250);
            canvas.drawPath(tail, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fur);
            canvas.drawOval(around(CX, H - 110, 168, 88), paint);
            for (int side = -1; side <= 1; side += 2) {
                final Path ear = new Path();
                ear.moveTo(CX + side * 164, CY - 76);
                ear.quadTo(CX + side * 176, CY - 214, CX + side * 128, CY - 204);
                ear.quadTo(CX + side * 76, CY - 178, CX + side * 40, CY - 132);
                ear.close();
                paint.setColor(fur);
                canvas.drawPath(ear, paint);
                paint.setColor(0xFFFFC9B0);
                canvas.drawCircle(CX + side * 122, CY - 140, 24, paint);
            }
            paint.setColor(fur);
            canvas.drawOval(around(CX, CY - 24, 188, 144), paint);
            paint.setColor(dark);
            for (int i = -1; i <= 1; i++) {
                canvas.drawRoundRect(CX + i * 40 - 9, CY - 164, CX + i * 40 + 9,
                        CY - 104 - Math.abs(i) * 12, 9, 9, paint);
            }
            paint.setColor(0xFFFFF3E2);
            canvas.drawOval(around(CX, CY + 40, 86, 56), paint);
        }

        private void dumpling(Canvas canvas) {
            paint.setColor(0xFFFDFBF6);
            canvas.drawOval(around(CX, H - 128, 214, 108), paint);
            canvas.drawOval(around(CX, CY - 30, 196, 150), paint);
            for (int side = -1; side <= 1; side += 2) {
                canvas.drawCircle(CX + side * 128, CY - 142, 46, paint);
                paint.setColor(0xFFFFD3D3);
                canvas.drawCircle(CX + side * 128, CY - 140, 24, paint);
                paint.setColor(0xFFFDFBF6);
            }
            paint.setColor(0xFF8CC46B);
            final Path leaf = new Path();
            leaf.moveTo(CX, CY - 172);
            leaf.quadTo(CX + 20, CY - 250, CX + 92, CY - 236);
            leaf.quadTo(CX + 70, CY - 180, CX, CY - 172);
            canvas.drawPath(leaf, paint);
        }

        private void puppy(Canvas canvas, float t, boolean happy) {
            paint.setColor(0xFFE2BE8E);
            canvas.drawOval(around(CX, H - 112, 172, 90), paint);
            canvas.drawOval(around(CX, CY - 26, 182, 146), paint);
            paint.setColor(0xFF3A2C26);
            canvas.drawOval(around(CX, CY + 18, 122, 92), paint);
            final float flap = happy ? 10 * (float) Math.sin(t * 16) : 0;
            for (int side = -1; side <= 1; side += 2) {
                canvas.save();
                canvas.rotate(side * (-14 + flap), CX + side * 140, CY - 130);
                canvas.drawOval(around(CX + side * 164, CY - 60, 42, 92), paint);
                canvas.restore();
            }
        }

        private void face(Canvas canvas, float t, boolean happy, boolean asleep, boolean blink,
                boolean eating, boolean dark) {
            final int ink = dark ? 0xFFFFF4E6 : 0xFF2E211B;
            final float ex = mLookX * 13;
            final float ey = mLookY * 9;
            for (int side = -1; side <= 1; side += 2) {
                final float x = CX + side * 74;
                final float y = CY - 22;
                if (happy || asleep || blink) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(9);
                    paint.setColor(ink);
                    canvas.drawArc(around(x, y + (happy ? 12 : -8), 25, 20), happy ? 190 : 10,
                            160, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else {
                    paint.setColor(dark ? 0xFFFFFFFF : ink);
                    canvas.drawOval(around(x + ex * 0.4f, y + ey * 0.4f, 25, 31), paint);
                    paint.setColor(dark ? 0xFF1C1512 : Color.WHITE);
                    canvas.drawCircle(x + ex + (dark ? 0 : -7), y + ey - (dark ? 0 : 11),
                            dark ? 15 : 9, paint);
                }
                paint.setColor(alpha(0xFFFF8A80, happy ? 0.75f : 0.4f));
                canvas.drawOval(around(CX + side * 122, CY + 26, 27, 16), paint);
            }
            paint.setColor(dark ? 0xFF120D0B : 0xFFE0705C);
            canvas.drawOval(around(CX + ex * 0.5f, CY + 22 + ey * 0.4f, 15, 11), paint);
            final float chew = eating ? Math.abs((float) Math.sin(t * 7)) : 0;
            if (happy || eating) {
                paint.setColor(dark ? 0xFFE0705C : 0xFF8A2E2A);
                canvas.drawOval(around(CX, CY + 54, 25, happy ? 21 : 5 + 14 * chew), paint);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(ink);
                canvas.drawArc(around(CX - 16, CY + 38, 16, 13), 10, 160, false, paint);
                canvas.drawArc(around(CX + 16, CY + 38, 16, 13), 10, 160, false, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void snack(Canvas canvas, float t) {
            final float x = CX + 216;
            final float y = H - 78;
            paint.setColor(0xFF5B8DEF);
            canvas.drawRoundRect(x - 66, y, x + 66, y + 42, 18, 18, paint);
            paint.setColor(0xFFFFE066);
            final Path bolt = new Path();
            final float up = 5 * (float) Math.sin(t * 4);
            bolt.moveTo(x + 8, y - 62 + up);
            bolt.lineTo(x - 20, y - 20 + up);
            bolt.lineTo(x - 2, y - 20 + up);
            bolt.lineTo(x - 8, y + 12 + up);
            bolt.lineTo(x + 22, y - 32 + up);
            bolt.lineTo(x + 3, y - 32 + up);
            bolt.close();
            canvas.drawPath(bolt, paint);
        }

        private void heart(Canvas canvas, float x, float y, float s) {
            final Path path = new Path();
            path.moveTo(x, y + s);
            path.cubicTo(x - s * 2, y - s * 0.4f, x - s, y - s * 1.6f, x, y - s * 0.5f);
            path.cubicTo(x + s, y - s * 1.6f, x + s * 2, y - s * 0.4f, x, y + s);
            canvas.drawPath(path, paint);
        }
    }
}
