/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The cards, one at a time. Up and down goes through them. */
class CardDeck extends FrameLayout {

    private final RearStage mStage;
    private final List<Cards.Card> mAll;
    private final List<Cards.Card> mShown = new ArrayList<>();
    private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Set<String> mDismissed = new android.util.ArraySet<>();

    private Cards.Card mCurrent;
    private Cards.Card mNext;
    private boolean mOpen;
    private boolean mRunning;
    private float mDownX;
    private float mDownY;
    private boolean mDragging;
    private VelocityTracker mVelocity;

    private boolean mHeld;
    private boolean mPending;

    /** So long a route, a timer or music keeps the screen lit without a touch. */
    private static final long BUSY_MS = 10 * 60_000;

    CardDeck(Context context, RearStage stage) {
        super(context);
        mStage = stage;
        setBackgroundColor(0xFF0B0C0F);
        setWillNotDraw(false);
        setVisibility(GONE);
        mAll = Cards.create(context, stage);
    }

    boolean isOpen() {
        return mOpen;
    }

    /**
     * The card has something to show that goes on: a call, or for a while a route, a timer, music.
     */
    boolean isBusy(long unused) {
        return mOpen && mCurrent != null && mCurrent.isUrgent()
                && (unused < BUSY_MS || Cards.CALL.equals(mCurrent.key));
    }

    void setRunning(boolean running) {
        mRunning = running;
        if (mCurrent != null) {
            mCurrent.setActive(mOpen && running);
        }
        if (running) {
            refresh();
        }
    }

    /** While a finger is down nothing is rebuilt, the tap would get lost. */
    void hold(boolean held) {
        mHeld = held;
        if (!held && mPending) {
            mPending = false;
            post(this::refresh);
        }
    }

    /** Something changed: new cards may have appeared, and a service may want to be seen. */
    void refresh() {
        if (mHeld) {
            mPending = true;
            return;
        }
        final Set<String> off = Prefs.get(getContext()).getStringSet(Prefs.CARDS_OFF, Set.of());
        mShown.clear();
        for (Cards.Card card : mAll) {
            final boolean available = !off.contains(card.key) && card.isAvailable();
            if (available) {
                mShown.add(card);
            } else {
                mDismissed.remove(card.key);
            }
        }
        if (mOpen && !mShown.contains(mCurrent)) {
            if (mShown.isEmpty() || mCurrent != null && mCurrent.isUrgent()) {
                close(true);
                return;
            }
            show(mShown.get(0));
        }
        if (mCurrent != null && mOpen) {
            mCurrent.refresh();
        }
        // In standby only what lights the screen comes up: see RearStage.onArrived().
        if (!mOpen && mRunning && Prefs.is(getContext(), Prefs.AUTO_CARDS, true)
                && !Prefs.is(getContext(), Prefs.STEALTH, false)) {
            for (Cards.Card card : mShown) {
                if (card.isUrgent() && !mDismissed.contains(card.key)) {
                    mStage.openDeck(card.key);
                    break;
                }
            }
        }
        invalidate();
    }

    void open(String key) {
        if (mShown.isEmpty()) {
            return;
        }
        Cards.Card card = mShown.get(0);
        for (Cards.Card c : mShown) {
            if (c.key.equals(key)) {
                card = c;
            }
        }
        final boolean wasOpen = mOpen;
        mOpen = true;
        setVisibility(VISIBLE);
        if (card != mCurrent || !wasOpen) {
            show(card);
        }
        if (!wasOpen) {
            setTranslationY(-Face.H);
            animate().translationY(0).setDuration(240).start();
        }
    }

    /** Somebody has seen enough of it, so that it does not come up by itself again. */
    void close(boolean animate) {
        if (!mOpen) {
            return;
        }
        for (Cards.Card card : mShown) {
            if (card.isUrgent()) {
                mDismissed.add(card.key);
            }
        }
        leave(animate);
    }

    void leave(boolean animate) {
        if (!mOpen) {
            return;
        }
        mOpen = false;
        final Runnable end = () -> {
            if (!mOpen) {
                setVisibility(GONE);
                if (mCurrent != null) {
                    mCurrent.setActive(false);
                    removeAllViews();
                    mCurrent = null;
                }
            }
        };
        if (animate) {
            animate().translationY(-Face.H).setDuration(200).withEndAction(end).start();
        } else {
            animate().cancel();
            end.run();
        }
        mStage.onDeckClosed();
    }

    private void show(Cards.Card card) {
        if (mCurrent != null) {
            mCurrent.setActive(false);
        }
        removeAllViews();
        mCurrent = card;
        add(card, 0);
        card.setActive(mRunning);
        invalidate();
    }

    private void add(Cards.Card card, float y) {
        if (card.getParent() != null) {
            ((FrameLayout) card.getParent()).removeView(card);
        }
        final LayoutParams lp = new LayoutParams(Face.W - Face.COVER, Face.H, Gravity.RIGHT);
        addView(card, lp);
        card.setTranslationY(y);
        card.setAlpha(1);
        card.refresh();
    }

    private Cards.Card neighbour(int by) {
        final int index = mShown.indexOf(mCurrent) + by;
        return index < 0 || index >= mShown.size() ? null : mShown.get(index);
    }

    /** A swipe to the next card must not move a slider on its way. */
    @Override
    public boolean shouldDelayChildPressedState() {
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mDownX = e.getX();
            mDownY = e.getY();
            mDragging = false;
            return false;
        }
        final float dy = e.getY() - mDownY;
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.abs(dy) > 28
                && Math.abs(dy) > Math.abs(e.getX() - mDownX)
                && (mCurrent == null || !mCurrent.keepsDrag(dy))) {
            mDragging = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mVelocity == null) {
            mVelocity = VelocityTracker.obtain();
        }
        mVelocity.addMovement(e);
        final float dy = e.getY() - mDownY;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (!mDragging && Math.abs(dy) > 28
                        && (mCurrent == null || !mCurrent.keepsDrag(dy))) {
                    mDragging = true;
                }
                if (mDragging) {
                    drag(dy);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mVelocity.computeCurrentVelocity(1000);
                final float speed = mVelocity.getYVelocity();
                mVelocity.recycle();
                mVelocity = null;
                if (mDragging) {
                    settle(dy, speed);
                }
                mDragging = false;
                break;
            default:
        }
        return true;
    }

    private void drag(float dy) {
        final Cards.Card wanted = neighbour(dy < 0 ? 1 : -1);
        if (wanted != mNext) {
            if (mNext != null) {
                removeView(mNext);
            }
            mNext = wanted;
            if (mNext != null) {
                add(mNext, dy < 0 ? Face.H : -Face.H);
            }
        }
        final float moved = mNext == null ? dy * 0.25f : dy;
        mCurrent.setTranslationY(moved);
        if (mNext != null) {
            mNext.setTranslationY(moved + (dy < 0 ? Face.H : -Face.H));
        }
    }

    private void settle(float dy, float speed) {
        final Cards.Card from = mCurrent;
        final Cards.Card to = mNext;
        mNext = null;
        if (to != null && (Math.abs(dy) > 170 || Math.abs(speed) > 900 && speed * dy > 0)) {
            mCurrent = to;
            from.setActive(false);
            from.animate().translationY(dy < 0 ? -Face.H : Face.H).setDuration(180)
                    .withEndAction(() -> removeView(from)).start();
            to.animate().translationY(0).setDuration(180).start();
            to.setActive(mRunning);
            invalidate();
        } else {
            if (from != null) {
                from.animate().translationY(0).setDuration(160).start();
            }
            if (to != null) {
                to.animate().translationY(dy < 0 ? Face.H : -Face.H).setDuration(160)
                        .withEndAction(() -> removeView(to)).start();
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int count = mShown.size();
        final int at = mShown.indexOf(mCurrent);
        final float top = Face.H / 2f - (count - 1) * 11;
        for (int i = 0; i < count; i++) {
            mDot.setColor(i == at ? 0xFFFFFFFF : 0x55FFFFFF);
            canvas.drawCircle(Face.W - 20, top + i * 22, i == at ? 6 : 4, mDot);
        }
    }
}
