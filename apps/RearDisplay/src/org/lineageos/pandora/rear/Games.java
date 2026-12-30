/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** Three small games for the area next to the cameras. The cross in the corner leaves them. */
final class Games {

    private Games() {
    }

    abstract static class Game extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Random random = new Random();
        final float w = Face.W - Face.COVER;
        final float h = Face.H;
        int score;
        boolean over;
        float downX;
        float downY;
        private final String mKey;
        private final Runnable mLeave;
        private boolean mRunning;
        private long mLast;
        private long mOverAt;

        Game(Context context, String key, Runnable leave) {
            super(context);
            mKey = key;
            mLeave = leave;
        }

        abstract void reset();

        abstract void step(float dt);

        abstract void paint(Canvas canvas);

        abstract void touch(MotionEvent e);

        void resume() {
            mRunning = true;
            mLast = SystemClock.uptimeMillis();
            invalidate();
        }

        void pause() {
            mRunning = false;
        }

        void end() {
            over = true;
            mOverAt = SystemClock.uptimeMillis();
            final android.content.SharedPreferences prefs = Prefs.get(getContext());
            if (score > prefs.getInt("best_" + mKey, 0)) {
                prefs.edit().putInt("best_" + mKey, score).apply();
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getX();
                downY = e.getY();
                if (downX > w - 124 && downY < 104) {
                    mLeave.run();
                    return true;
                }
                if (over && SystemClock.uptimeMillis() - mOverAt > 500) {
                    over = false;
                    score = 0;
                    reset();
                    return true;
                }
            }
            if (!over) {
                touch(e);
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final long now = SystemClock.uptimeMillis();
            if (mRunning && !over) {
                step(Math.min(0.05f, (now - mLast) / 1000f));
            }
            mLast = now;
            canvas.drawColor(0xFF0E1116);
            paint(canvas);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setColor(0xCCFFFFFF);
            paint.setTextSize(36);
            canvas.drawText(String.valueOf(score), 26, 63, paint);
            // Far enough from the round corner of the screen to be whole.
            paint.setColor(0x33FFFFFF);
            canvas.drawCircle(w - 66, 50, 27, paint);
            paint.setColor(0xFFFFFFFF);
            paint.setStrokeWidth(5);
            canvas.drawLine(w - 76, 40, w - 56, 60, paint);
            canvas.drawLine(w - 56, 40, w - 76, 60, paint);
            if (over) {
                canvas.drawColor(0xA0000000);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setColor(0xFFFFFFFF);
                paint.setTextSize(64);
                canvas.drawText(getContext().getString(R.string.game_over), w / 2, h / 2 - 10,
                        paint);
                paint.setTextSize(32);
                canvas.drawText(getContext().getString(R.string.game_again, score), w / 2,
                        h / 2 + 50, paint);
            }
            if (mRunning) {
                postInvalidateOnAnimation();
            }
        }
    }

    static class Snake extends Game {
        private static final int CELL = 36;
        private static final int LEFT = 22;
        private static final int TOP = 88;
        private final int mColumns = (int) (w - LEFT - Ui.SAFE_SIDE) / CELL;
        private final int mRows = (int) (h - TOP - Ui.SAFE_END) / CELL;
        private final ArrayDeque<int[]> mBody = new ArrayDeque<>();
        private int mDx;
        private int mDy;
        private int mNextDx;
        private int mNextDy;
        private int[] mFood;
        private float mWait;

        Snake(Context context, Runnable leave) {
            super(context, "snake", leave);
            reset();
        }

        @Override
        void reset() {
            mBody.clear();
            for (int i = 0; i < 4; i++) {
                mBody.addLast(new int[] {5 - i, mRows / 2});
            }
            mDx = mNextDx = 1;
            mDy = mNextDy = 0;
            food();
        }

        private void food() {
            do {
                mFood = new int[] {random.nextInt(mColumns), random.nextInt(mRows)};
            } while (hits(mFood[0], mFood[1]));
        }

        private boolean hits(int x, int y) {
            for (int[] part : mBody) {
                if (part[0] == x && part[1] == y) {
                    return true;
                }
            }
            return false;
        }

        @Override
        void step(float dt) {
            mWait += dt;
            if (mWait < Math.max(0.085f, 0.2f - score * 0.004f)) {
                return;
            }
            mWait = 0;
            mDx = mNextDx;
            mDy = mNextDy;
            final int[] head = mBody.getFirst();
            final int x = Math.floorMod(head[0] + mDx, mColumns);
            final int y = Math.floorMod(head[1] + mDy, mRows);
            if (hits(x, y)) {
                end();
                return;
            }
            mBody.addFirst(new int[] {x, y});
            if (x == mFood[0] && y == mFood[1]) {
                score++;
                food();
            } else {
                mBody.removeLast();
            }
        }

        @Override
        void paint(Canvas canvas) {
            canvas.save();
            canvas.translate(LEFT, TOP);
            paint.setColor(0xFF171C24);
            canvas.drawRoundRect(0, 0, mColumns * CELL, mRows * CELL, 16, 16, paint);
            int i = 0;
            for (int[] part : mBody) {
                paint.setColor(Face.mix(0xFF4ADE80, 0xFF14613A, Math.min(1, i++ / 26f)));
                canvas.drawRoundRect(part[0] * CELL + 2, part[1] * CELL + 2,
                        (part[0] + 1) * CELL - 2, (part[1] + 1) * CELL - 2, 12, 12, paint);
            }
            paint.setColor(0xFFFF6B5E);
            canvas.drawCircle((mFood[0] + 0.5f) * CELL, (mFood[1] + 0.5f) * CELL, CELL * 0.4f,
                    paint);
            canvas.restore();
        }

        @Override
        void touch(MotionEvent e) {
            final float dx = e.getX() - downX;
            final float dy = e.getY() - downY;
            if (Math.max(Math.abs(dx), Math.abs(dy)) < 34) {
                return;
            }
            downX = e.getX();
            downY = e.getY();
            if (Math.abs(dx) > Math.abs(dy)) {
                if (mDx == 0) {
                    mNextDx = dx > 0 ? 1 : -1;
                    mNextDy = 0;
                }
            } else if (mDy == 0) {
                mNextDx = 0;
                mNextDy = dy > 0 ? 1 : -1;
            }
        }
    }

    /** Tap to jump, tap again in the air for a second jump. */
    static class Runner extends Game {
        private static final float GROUND = 470;
        private final List<float[]> mBlocks = new ArrayList<>();
        private float mY;
        private float mSpeedY;
        private int mJumps;
        private float mNext;
        private float mTime;

        Runner(Context context, Runnable leave) {
            super(context, "runner", leave);
            reset();
        }

        @Override
        void reset() {
            mBlocks.clear();
            mY = 0;
            mSpeedY = 0;
            mJumps = 0;
            mNext = 1.2f;
            mTime = 0;
        }

        @Override
        void step(float dt) {
            mTime += dt;
            score = (int) (mTime * 10);
            final float speed = 330 + mTime * 7;
            mSpeedY -= 2300 * dt;
            mY = Math.max(0, mY + mSpeedY * dt);
            if (mY == 0) {
                mSpeedY = 0;
                mJumps = 0;
            }
            mNext -= dt;
            if (mNext < 0) {
                mBlocks.add(new float[] {w + 40, 36 + random.nextInt(34), 46 + random.nextInt(80)});
                mNext = 0.85f + random.nextFloat() * 0.9f - Math.min(0.3f, mTime / 200);
            }
            for (Iterator<float[]> i = mBlocks.iterator(); i.hasNext();) {
                final float[] b = i.next();
                b[0] -= speed * dt;
                if (b[0] < -120) {
                    i.remove();
                } else if (b[0] < 158 && b[0] + b[1] > 102 && mY < b[2] - 8) {
                    end();
                }
            }
        }

        @Override
        void paint(Canvas canvas) {
            paint.setColor(0xFF1B2230);
            for (int i = 0; i < 6; i++) {
                final float x = Math.floorMod((int) (i * 170 - mTime * 60), 1020) - 170;
                canvas.drawCircle(x + 80, GROUND + 30, 130, paint);
            }
            paint.setColor(0xFF2D3646);
            canvas.drawRect(0, GROUND, w, h, paint);
            paint.setColor(0xFFFF9F43);
            for (float[] b : mBlocks) {
                canvas.drawRoundRect(b[0], GROUND - b[2], b[0] + b[1], GROUND, 10, 10, paint);
            }
            final float y = GROUND - mY;
            paint.setColor(0xFFF3A54A);
            canvas.drawRoundRect(96, y - 58, 164, y - 8, 24, 24, paint);
            canvas.drawCircle(154, y - 62, 27, paint);
            canvas.drawRect(132, y - 96, 146, y - 74, paint);
            canvas.drawRect(162, y - 96, 176, y - 74, paint);
            paint.setColor(0xFF2E211B);
            canvas.drawCircle(163, y - 65, 4.5f, paint);
            paint.setColor(0xFFD9822B);
            final float leg = mY > 0 ? 6 : 12 * (float) Math.sin(mTime * 20);
            canvas.drawRoundRect(108 + leg, y - 16, 120 + leg, y, 6, 6, paint);
            canvas.drawRoundRect(142 - leg, y - 16, 154 - leg, y, 6, 6, paint);
        }

        @Override
        void touch(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && mJumps < 2) {
                mJumps++;
                mSpeedY = 880;
            }
        }
    }

    static class Bricks extends Game {
        private static final int COLUMNS = 8;
        private static final int ROWS = 5;
        private static final int[] COLORS =
                {0xFFFF6B5E, 0xFFFF9F43, 0xFFFFD54A, 0xFF4ADE80, 0xFF4F9DFF};
        private static final int WALL = 96;
        /** The field ends before the round corners, or the paddle would get below them. */
        private final float mField = w - 36;
        private final boolean[] mGone = new boolean[COLUMNS * ROWS];
        private float mPaddle;
        private float mX;
        private float mY;
        private float mVx;
        private float mVy;
        private int mLevel;

        Bricks(Context context, Runnable leave) {
            super(context, "bricks", leave);
            reset();
        }

        @Override
        void reset() {
            mLevel = 0;
            wall();
        }

        private void wall() {
            java.util.Arrays.fill(mGone, false);
            mPaddle = mField / 2;
            mX = mField / 2;
            mY = h - 110;
            final float speed = 390 + mLevel * 50;
            mVx = speed * 0.45f * (random.nextBoolean() ? 1 : -1);
            mVy = -speed * 0.9f;
        }

        @Override
        void step(float dt) {
            mX += mVx * dt;
            mY += mVy * dt;
            if (mX < 12 && mVx < 0 || mX > mField - 12 && mVx > 0) {
                mVx = -mVx;
            }
            if (mY < WALL && mVy < 0) {
                mVy = -mVy;
            }
            if (mVy > 0 && mY > h - 62 && mY < h - 34 && Math.abs(mX - mPaddle) < 82) {
                final float speed = (float) Math.hypot(mVx, mVy);
                final double angle = (mX - mPaddle) / 82 * 1.05;
                mVx = (float) Math.sin(angle) * speed;
                mVy = -(float) Math.cos(angle) * speed;
            }
            if (mY > h + 20) {
                end();
                return;
            }
            final float bw = (mField - 24) / COLUMNS;
            final int column = (int) ((mX - 12) / bw);
            final int row = (int) Math.floor((mY - WALL) / 34);
            if (row >= 0 && row < ROWS && column >= 0 && column < COLUMNS
                    && !mGone[row * COLUMNS + column]) {
                mGone[row * COLUMNS + column] = true;
                score++;
                mVy = -mVy;
                boolean done = true;
                for (boolean gone : mGone) {
                    done &= gone;
                }
                if (done) {
                    mLevel++;
                    wall();
                }
            }
        }

        @Override
        void paint(Canvas canvas) {
            paint.setColor(0xFF171C24);
            canvas.drawRoundRect(4, WALL - 10, mField, h + 60, 40, 40, paint);
            final float bw = (mField - 24) / COLUMNS;
            for (int i = 0; i < mGone.length; i++) {
                if (!mGone[i]) {
                    paint.setColor(COLORS[i / COLUMNS]);
                    final float x = 12 + i % COLUMNS * bw;
                    final float y = WALL + i / COLUMNS * 34;
                    canvas.drawRoundRect(x + 3, y + 3, x + bw - 3, y + 31, 8, 8, paint);
                }
            }
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(mX, mY, 12, paint);
            canvas.drawRoundRect(mPaddle - 74, h - 50, mPaddle + 74, h - 32, 9, 9, paint);
        }

        @Override
        void touch(MotionEvent e) {
            mPaddle = Math.max(74, Math.min(mField - 74, e.getX()));
        }
    }
}
