/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.ActivityOptions;
import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.TaskStackListener;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.hardware.display.DisplayManagerGlobal;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.IWindowManager;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.view.WindowManagerGlobal;

/** Owns the second built-in display: its window, its power and the apps that run on it. */
class RearController implements DisplayManager.DisplayListener,
        SharedPreferences.OnSharedPreferenceChangeListener, SensorEventListener {

    static final String TAG = "PandoraRearDisplay";
    private static final String SENSOR_COVERED = "xiaomi.sensor.proxmity_back";
    private static final String ACTION_TAPPED =
            "org.lineageos.intent.action.REAR_DISPLAY_TAPPED";
    private static final long AWAKE_MS = 8_000;
    /**
     * For this long the panel of a sleeping phone stays in its low power state, black, instead of
     * off: from there it is on in 20 ms. From off it takes 200, in which the main display stands
     * still, too.
     */
    private static final long PARKED_MS = 15 * 60_000;
    /** The time that a black picture has to get to the panel. */
    private static final long BLACK_MS = 400;

    final Context context;
    final Handler main = new Handler(Looper.getMainLooper());

    private final DisplayManager mDisplayManager;
    private final PowerManager mPower;
    private final KeyguardManager mKeyguard;
    private final SharedPreferences mPrefs;
    private final PowerManager.WakeLock mWakeLock;
    private final Runnable mUpdatePower = this::updatePower;

    private int mDisplayId = Display.INVALID_DISPLAY;
    private WindowManager mWindowManager;
    private RearStage mStage;
    private EdgeBack mEdge;
    private boolean mAppShown;
    private final Runnable mUpdateApp = this::updateApp;
    private boolean mCovered;
    private boolean mSensing;
    private boolean mSwitchedOff;
    private long mAwakeUntil;
    private long mAsleepSince;
    private final AlarmManager.OnAlarmListener mUnpark = this::updatePower;
    private int mRequested = Display.STATE_UNKNOWN;

    RearController(Context context) {
        this.context = context;
        mDisplayManager = context.getSystemService(DisplayManager.class);
        mPower = context.getSystemService(PowerManager.class);
        mKeyguard = context.getSystemService(KeyguardManager.class);
        mPrefs = Prefs.get(context);
        mWakeLock = mPower.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG + ":lit");
        mWakeLock.setReferenceCounted(false);
    }

    void start() {
        mPrefs.registerOnSharedPreferenceChangeListener(this);
        final IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY);
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                    mSwitchedOff = false;
                } else if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    mAsleepSince = SystemClock.elapsedRealtime();
                }
                // The system settles the display first; ours has to be the last word.
                main.postDelayed(mUpdatePower, 350);
                updatePower();
            }
        }, filter, Context.RECEIVER_NOT_EXPORTED);
        // From the policy: the phone sleeps and somebody taps twice on the rear glass.
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                doubleTapped();
            }
        }, new IntentFilter(ACTION_TAPPED), android.Manifest.permission.DEVICE_POWER, main,
                Context.RECEIVER_EXPORTED);
        try {
            ActivityTaskManager.getService().registerTaskStackListener(new TaskStackListener() {
                @Override
                public void onTaskStackChanged() {
                    appsChanged();
                }

                @Override
                public void onTaskMovedToFront(ActivityManager.RunningTaskInfo info) {
                    appsChanged();
                }

                @Override
                public void onTaskDisplayChanged(int taskId, int displayId) {
                    appsChanged();
                }

                @Override
                public void onTaskRemoved(int taskId) {
                    appsChanged();
                }
            });
        } catch (RemoteException | SecurityException e) {
            Log.w(TAG, "Cannot follow the apps on the rear display", e);
        }
        RearListener.enable(context);
        mDisplayManager.registerDisplayListener(this, main);
        for (Display display : mDisplayManager.getDisplays()) {
            attach(display);
        }
    }

    boolean isEnabled() {
        return mPrefs.getBoolean(Prefs.ENABLED, true);
    }

    void setEnabled(boolean enabled) {
        mPrefs.edit().putBoolean(Prefs.ENABLED, enabled).apply();
    }

    boolean isLocked() {
        return mKeyguard.isKeyguardLocked();
    }

    int displayId() {
        return mDisplayId;
    }

    RearStage stage() {
        return mStage;
    }

    void tick() {
        final Vibrator vibrator = context.getSystemService(Vibrator.class);
        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK));
    }

    private void attach(Display display) {
        if (display == null || mStage != null || display.getDisplayId() == Display.DEFAULT_DISPLAY
                || display.getType() != Display.TYPE_INTERNAL) {
            return;
        }
        final int id = display.getDisplayId();
        rotate(id);
        // Above the second keyguard, and unlike the overlay types this one gets touches.
        final int type = WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL;
        final Context windowContext = context.createWindowContext(display, type, null);
        final RearStage stage = new RearStage(windowContext, this);
        final WindowManager windowManager = windowContext.getSystemService(WindowManager.class);
        try {
            final WindowManager.LayoutParams lp = params(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT, TAG);
            // Enough for the faces and games. More only takes time from the main display.
            lp.preferredRefreshRate = 60;
            windowManager.addView(stage, lp);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot show the rear page on display " + id + " yet: " + e);
            return;
        }
        mStage = stage;
        mWindowManager = windowManager;
        mDisplayId = id;
        mRequested = Display.STATE_UNKNOWN;
        updatePower();
    }

    private static WindowManager.LayoutParams params(int width, int height, String title) {
        final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_SPLIT_TOUCH
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.setTitle(title);
        lp.setFitInsetsTypes(0);
        lp.privateFlags |= WindowManager.LayoutParams.SYSTEM_FLAG_SHOW_FOR_ALL_USERS
                | WindowManager.LayoutParams.PRIVATE_FLAG_TRUSTED_OVERLAY;
        lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return lp;
    }

    /** The panel is mounted sideways. Turning the display helps apps as well as our own page. */
    private void rotate(int displayId) {
        final IWindowManager wm = WindowManagerGlobal.getWindowManagerService();
        try {
            wm.freezeDisplayRotation(displayId, mPrefs.getBoolean(Prefs.UPSIDE_DOWN, false)
                    ? Surface.ROTATION_270 : Surface.ROTATION_90, TAG);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "Cannot turn the rear display", e);
        }
    }

    // Power

    /** Lights the screen for a while although the phone sleeps. */
    void wake(long duration) {
        mSwitchedOff = false;
        mAwakeUntil = Math.max(mAwakeUntil, SystemClock.elapsedRealtime() + duration);
        updatePower();
    }

    void wake() {
        wake(AWAKE_MS);
    }

    boolean isLit() {
        final Display display = mDisplayManager.getDisplay(mDisplayId);
        return display != null && display.getState() == Display.STATE_ON;
    }

    /** Double tap: off until it is asked for again or the phone wakes up. */
    void sleep() {
        mAwakeUntil = 0;
        mSwitchedOff = true;
        if (mStage != null) {
            mStage.reset();
        }
        updatePower();
    }

    void doubleTapped() {
        if (!isEnabled() || !mPrefs.getBoolean(Prefs.DOUBLE_TAP, true)) {
            return;
        }
        if (isLit()) {
            sleep();
        } else {
            wake(2 * AWAKE_MS);
        }
    }

    private void updatePower() {
        main.removeCallbacks(mUpdatePower);
        if (mDisplayId == Display.INVALID_DISPLAY) {
            return;
        }
        final long now = SystemClock.elapsedRealtime();
        final boolean interactive = mPower.isInteractive();
        final int sleep = mPrefs.getInt(Prefs.SLEEP, Prefs.SLEEP_WAKE);
        final boolean stealth = mPrefs.getBoolean(Prefs.STEALTH, false);
        final long asleep = now - mAsleepSince;
        // An app would keep its own picture.
        final boolean park = asleep < PARKED_MS && !mAppShown;
        boolean parked = false;
        final int want;
        if (!isEnabled() || (mSwitchedOff && interactive)) {
            want = Display.STATE_OFF;
        } else if (interactive) {
            // Follows the phone, which is on.
            want = Display.STATE_UNKNOWN;
        } else if (now < mAwakeUntil && sleep != Prefs.SLEEP_OFF) {
            want = Display.STATE_ON;
        } else if (sleep == Prefs.SLEEP_ALWAYS && !mCovered && !stealth && !mSwitchedOff) {
            want = Display.STATE_DOZE;
        } else if (park) {
            parked = true;
            want = asleep < BLACK_MS || (mRequested != Display.STATE_DOZE
                    && mRequested != Display.STATE_DOZE_SUSPEND)
                    ? Display.STATE_DOZE : Display.STATE_DOZE_SUSPEND;
            if (want == Display.STATE_DOZE) {
                main.postDelayed(mUpdatePower, BLACK_MS);
            }
        } else {
            want = Display.STATE_OFF;
        }
        final AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (parked) {
            alarms.setWindow(AlarmManager.ELAPSED_REALTIME, mAsleepSince + PARKED_MS, 60_000,
                    TAG + ":unpark", mUnpark, main);
        } else {
            alarms.cancel(mUnpark);
        }
        if (want == Display.STATE_ON) {
            mWakeLock.acquire(mAwakeUntil - now + 500);
            main.postDelayed(mUpdatePower, mAwakeUntil - now + 20);
        } else if (mWakeLock.isHeld()) {
            mWakeLock.release();
        }
        sense(!interactive && sleep == Prefs.SLEEP_ALWAYS);
        final boolean on = interactive ? want == Display.STATE_UNKNOWN : want == Display.STATE_ON;
        if (mStage != null) {
            mStage.setPower(on, want == Display.STATE_DOZE && !parked);
            mStage.setBlack(parked);
        }
        final Display display = mDisplayManager.getDisplay(mDisplayId);
        final int current = display == null ? Display.STATE_UNKNOWN : display.getState();
        if (want == mRequested && (want == Display.STATE_UNKNOWN || want == current)) {
            return;
        }
        mRequested = want;
        try {
            // False only means that it was in this state already.
            DisplayManagerGlobal.getInstance().requestDisplayPower(mDisplayId, want);
        } catch (SecurityException e) {
            Log.w(TAG, "Cannot switch the rear display", e);
        }
    }

    private void sense(boolean on) {
        if (on == mSensing) {
            return;
        }
        final SensorManager sensors = context.getSystemService(SensorManager.class);
        if (!on) {
            sensors.unregisterListener(this);
            mSensing = false;
            mCovered = false;
            return;
        }
        for (Sensor sensor : sensors.getSensorList(Sensor.TYPE_ALL)) {
            if (SENSOR_COVERED.equals(sensor.getStringType()) && sensor.isWakeUpSensor()) {
                mSensing = sensors.registerListener(this, sensor,
                        SensorManager.SENSOR_DELAY_NORMAL, main);
            }
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        final boolean covered = event.values[0] < 1;
        if (covered != mCovered) {
            mCovered = covered;
            updatePower();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    // Apps on the rear display

    /** Starts an app there. While the phone is locked only those that show above the lock work. */
    boolean launch(Intent intent) {
        final ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchDisplayId(mDisplayId);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        try {
            context.startActivity(intent, options.toBundle());
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot start an app on the rear display", e);
            return false;
        }
    }

    /**
     * The news about a task comes before the task is visible, and nothing comes afterwards. So look
     * again when it has settled.
     */
    void appsChanged() {
        main.removeCallbacks(mUpdateApp);
        main.post(mUpdateApp);
        main.postDelayed(mUpdateApp, 300);
        main.postDelayed(mUpdateApp, 1000);
    }

    private void updateApp() {
        if (mDisplayId == Display.INVALID_DISPLAY) {
            return;
        }
        boolean shown = false;
        try {
            for (ActivityTaskManager.RootTaskInfo task : ActivityTaskManager.getService()
                    .getAllRootTaskInfosOnDisplay(mDisplayId)) {
                shown |= task.topActivity != null && task.visible
                        && task.numActivities > 0;
            }
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "Cannot list the apps on the rear display", e);
        }
        if (shown == mAppShown || mStage == null) {
            return;
        }
        mAppShown = shown;
        mStage.setVisibility(shown ? View.GONE : View.VISIBLE);
        if (shown) {
            mStage.reset();
            mEdge = new EdgeBack(mStage.getContext(), this);
            final WindowManager.LayoutParams lp = params(EdgeBack.WIDTH,
                    WindowManager.LayoutParams.MATCH_PARENT, TAG + "Edge");
            lp.gravity = Gravity.RIGHT;
            mWindowManager.addView(mEdge, lp);
        } else if (mEdge != null) {
            mWindowManager.removeView(mEdge);
            mEdge = null;
        }
    }

    void closeApps() {
        try {
            for (ActivityTaskManager.RootTaskInfo task : ActivityTaskManager.getService()
                    .getAllRootTaskInfosOnDisplay(mDisplayId)) {
                for (int id : task.childTaskIds) {
                    ActivityTaskManager.getService().removeTask(id);
                }
            }
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "Cannot close the apps on the rear display", e);
        }
    }

    // Events

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        main.post(() -> {
            if (Prefs.UPSIDE_DOWN.equals(key) && mDisplayId != Display.INVALID_DISPLAY) {
                rotate(mDisplayId);
            }
            if (mStage != null) {
                mStage.onSettingChanged(key);
            }
            updatePower();
        });
    }

    @Override
    public void onDisplayAdded(int displayId) {
        attach(mDisplayManager.getDisplay(displayId));
    }

    @Override
    public void onDisplayRemoved(int displayId) {
        if (displayId != mDisplayId) {
            return;
        }
        try {
            mWindowManager.removeViewImmediate(mStage);
        } catch (RuntimeException e) {
            Log.w(TAG, "The rear page went away with its display", e);
        }
        mStage = null;
        mEdge = null;
        mAppShown = false;
        mWindowManager = null;
        mDisplayId = Display.INVALID_DISPLAY;
    }

    @Override
    public void onDisplayChanged(int displayId) {
        // Another window may have been in the way when the display was first seen.
        attach(mDisplayManager.getDisplay(displayId));
    }
}
