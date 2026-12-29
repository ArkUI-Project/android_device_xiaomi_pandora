/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Log;

/**
 * Keeps the rear page alive for the lifetime of the (persistent) process.
 *
 * The system restarts a persistent process at once and without limit. After a few crashes in a row
 * the page therefore stays off for a while, so that a fault costs the page and not the battery.
 */
public class RearApplication extends Application {

    private static final String CRASHES = "crashes";
    private static final String LAST_CRASH = "last_crash";
    private static final int LIMIT = 3;
    private static final long WINDOW_MS = 60_000;
    private static final long PAUSE_MS = 5 * 60_000;

    private RearController mController;

    @Override
    public void onCreate() {
        super.onCreate();
        final SharedPreferences prefs = Prefs.get(this);
        final Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            final long now = SystemClock.elapsedRealtime();
            final int before = isRecent(prefs, now, WINDOW_MS) ? prefs.getInt(CRASHES, 0) : 0;
            prefs.edit().putInt(CRASHES, before + 1).putLong(LAST_CRASH, now).commit();
            system.uncaughtException(thread, error);
        });
        new GpuFloor(this).start();
        mController = new RearController(this);
        if (prefs.getInt(CRASHES, 0) >= LIMIT
                && isRecent(prefs, SystemClock.elapsedRealtime(), PAUSE_MS)) {
            Log.w(RearController.TAG, "Too many crashes, the rear page stays off for a while");
            mController.main.postDelayed(mController::start, PAUSE_MS);
        } else {
            mController.start();
        }
    }

    /** The clock starts again with the phone, which ends a pause as well. */
    private static boolean isRecent(SharedPreferences prefs, long now, long span) {
        final long last = prefs.getLong(LAST_CRASH, -1);
        return last >= 0 && now >= last && now - last < span;
    }

    RearController getController() {
        return mController;
    }
}
