/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** One timer or stopwatch. It goes on while the phone sleeps. */
final class TimerEngine implements AlarmManager.OnAlarmListener {

    static final int IDLE = 0;
    static final int RUNNING = 1;
    static final int PAUSED = 2;
    static final int RINGING = 3;
    private static final long RING_MS = 45_000;

    private static TimerEngine sInstance;

    int state = IDLE;
    boolean stopwatch;
    Cards.Timer card;

    private final Context mContext;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mStop = this::stop;
    private long mAt;
    private long mLeft;
    private boolean mFocus;
    private Ringtone mRingtone;

    static TimerEngine get(Context context) {
        if (sInstance == null) {
            sInstance = new TimerEngine(context.getApplicationContext());
        }
        return sInstance;
    }

    private TimerEngine(Context context) {
        mContext = context;
    }

    void start(long duration, boolean focus) {
        stop();
        stopwatch = false;
        mFocus = focus;
        if (focus) {
            mContext.getSystemService(NotificationManager.class)
                    .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        }
        run(duration);
    }

    void startStopwatch() {
        stop();
        stopwatch = true;
        mAt = SystemClock.elapsedRealtime();
        state = RUNNING;
        changed();
    }

    private void run(long duration) {
        mAt = SystemClock.elapsedRealtime() + duration;
        state = RUNNING;
        mContext.getSystemService(AlarmManager.class).setExact(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, mAt, "rear-timer", this, mHandler);
        changed();
    }

    /** Time left, or time passed for the stopwatch. */
    long shown() {
        if (state == PAUSED) {
            return mLeft;
        }
        final long now = SystemClock.elapsedRealtime();
        return state == RUNNING ? stopwatch ? now - mAt : Math.max(0, mAt - now) : 0;
    }

    void toggle() {
        if (state == RUNNING) {
            mLeft = shown();
            mContext.getSystemService(AlarmManager.class).cancel(this);
            state = PAUSED;
            changed();
        } else if (state == PAUSED) {
            if (stopwatch) {
                mAt = SystemClock.elapsedRealtime() - mLeft;
                state = RUNNING;
                changed();
            } else {
                run(mLeft);
            }
        }
    }

    void stop() {
        mHandler.removeCallbacks(mStop);
        mContext.getSystemService(AlarmManager.class).cancel(this);
        if (mRingtone != null) {
            mRingtone.stop();
            mRingtone = null;
            mContext.getSystemService(Vibrator.class).cancel();
        }
        endFocus();
        if (state != IDLE) {
            state = IDLE;
            changed();
        }
    }

    private void endFocus() {
        if (mFocus) {
            mFocus = false;
            mContext.getSystemService(NotificationManager.class)
                    .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        }
    }

    @Override
    public void onAlarm() {
        state = RINGING;
        endFocus();
        mRingtone = RingtoneManager.getRingtone(mContext,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
        if (mRingtone != null) {
            mRingtone.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM).build());
            mRingtone.setLooping(true);
            mRingtone.play();
        }
        mContext.getSystemService(Vibrator.class).vibrate(
                VibrationEffect.createWaveform(new long[] {0, 400, 500}, 0));
        mHandler.postDelayed(mStop, RING_MS);
        changed();
        if (card != null) {
            card.stage.controller.wake(RING_MS);
            card.stage.openDeck(Cards.TIMER);
        }
    }

    private void changed() {
        if (card != null) {
            card.stage.onNotifications();
        }
    }
}
