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
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.hardware.display.DisplayManagerGlobal;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.IWindowManager;
import android.view.InsetsFrameProvider;
import android.view.Surface;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowManagerGlobal;

/**
 * Owns the second built-in display: its window, its power and the apps that run on it.
 *
 * The screen has a life of its own. It is lit while somebody uses it, or something came up on it
 * that has to be seen; otherwise it shows the standby face. Whether the main display is on makes no
 * difference.
 */
class RearController implements DisplayManager.DisplayListener,
        SharedPreferences.OnSharedPreferenceChangeListener, SensorEventListener {

    static final String TAG = "PandoraRearDisplay";
    private static final String SENSOR_COVERED = "xiaomi.sensor.proxmity_back";
    private static final String ACTION_TAPPED =
            "org.lineageos.intent.action.REAR_DISPLAY_TAPPED";
    /**
     * For this long the dark panel of a sleeping phone stays in its low power state, black, instead
     * of off: from there it is on in 20 ms. From off it takes 200, in which the main display stands
     * still, too.
     */
    private static final long PARKED_MS = 15 * 60_000;
    /** So long an app may take until it is on the screen. */
    private static final long LAUNCH_MS = 1500;
    /** The time that a black picture has to get to the panel. */
    private static final long BLACK_MS = 400;
    /** Without a touch for this long the face comes back: from a card, the editor, an app. */
    private static final long CARD_IDLE_MS = 15_000;
    private static final long EDITOR_IDLE_MS = 30_000;
    private static final long APP_IDLE_MS = 60_000;
    /** The time in which a card or the editor goes away. */
    private static final long LEAVE_MS = 300;
    /** The panel keeps the brightness that it has when it goes to its low power state. */
    private static final long SETTLE_MS = 150;
    /**
     * What white may give while nobody uses the screen, in nits, for the light behind the phone in
     * lux. In use the screen has the brightness that is set.
     */
    private static final float[] IDLE_LUX = {0, 5, 20, 50, 200, 1_000, 5_000, 20_000};
    private static final float[] IDLE_NITS = {2, 4, 7, 10, 20, 60, 160, 450};
    /** While the phone sleeps: thin grey lines on black need more than a full picture. */
    private static final float STANDBY_FACTOR = 2;
    private static final float PICTURE_FACTOR = 0.7f;
    /** From the display's configuration: this value and everything below it are a straight line. */
    private static final float LINE_START = 0.000366256f;
    private static final float LINE_END = 0.374862654f;
    private static final float LINE_NITS = 600;
    private static final float DEFAULT_LIGHT = 0.04f;
    private static final String SENSOR_LIGHT = "xiaomi.sensor.back_lux";
    private static final long LIGHT_MS = 2_000;
    /** Shorter than the phone stays awake for the next minute. */
    private static final long LIGHT_DOZE_MS = 100;
    /** The time that the phone needs to draw the next minute before it sleeps on. */
    private static final long DRAW_MS = 500;

    final Context context;
    final Handler main = new Handler(Looper.getMainLooper());

    private final DisplayManager mDisplayManager;
    private final PowerManager mPower;
    private final KeyguardManager mKeyguard;
    private final SharedPreferences mPrefs;
    private final PowerManager.WakeLock mWakeLock;
    private final PowerManager.WakeLock mDrawLock;
    private final Runnable mUpdatePower = this::updatePower;

    private int mDisplayId = Display.INVALID_DISPLAY;
    private WindowManager mWindowManager;
    private WindowManager.LayoutParams mStageParams;
    private RearStage mStage;
    private EdgeBack mEdge;
    private final Binder mSafeArea = new Binder();
    private long mLaunchedAt = -LAUNCH_MS;
    private boolean mAppShown;
    private final Runnable mUpdateApp = this::updateApp;
    private boolean mCovered;
    private boolean mSensing;
    private boolean mSwitchedOff;
    /** In use, or something came up: lit until {@link #mAwakeUntil}. */
    private boolean mLit;
    private long mAwakeUntil;
    /** Since when the screen is dark, or the phone sleeps with a dark screen. 0 if it is not. */
    private long mDarkSince;
    private long mSettlingSince;
    private final AlarmManager.OnAlarmListener mUnpark = this::updatePower;
    private boolean mDozing;
    private final AlarmManager.OnAlarmListener mMinute = this::minute;
    private long mTouched;
    private long mBrightUntil;
    /** The brightness that the user has set for this screen. */
    private float mSetting = DEFAULT_LIGHT;
    private boolean mMeasuring;
    private float mLux = 20;
    private float mUsedLux = -1;
    private final Runnable mDim = () -> dim(false);
    private final SensorEventListener mLight = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            final float lux = event.values[0];
            if (!(lux >= 0)) {
                return;
            }
            mLux = lux;
            // A part of it is our own light, so that the value falls once more after dimming.
            if (!main.hasCallbacks(mDim)) {
                main.postDelayed(mDim, mDozing ? LIGHT_DOZE_MS : LIGHT_MS);
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }
    };
    private final Runnable mIdle = this::idle;
    private int mRequested = Display.STATE_UNKNOWN;

    RearController(Context context) {
        this.context = context;
        mDisplayManager = context.getSystemService(DisplayManager.class);
        mPower = context.getSystemService(PowerManager.class);
        mKeyguard = context.getSystemService(KeyguardManager.class);
        mPrefs = Prefs.get(context);
        mWakeLock = mPower.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG + ":lit");
        mWakeLock.setReferenceCounted(false);
        mDrawLock = mPower.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG + ":minute");
        mDrawLock.setReferenceCounted(false);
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
                // Only how deep a dark screen sleeps depends on the phone.
                if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction()) && mDarkSince != 0) {
                    mDarkSince = SystemClock.elapsedRealtime();
                }
                updatePower();
            }
        }, filter, Context.RECEIVER_NOT_EXPORTED);
        // From the policy: somebody taps twice on the rear glass while the panel is in its low
        // power state, in which it reports no other touch.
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
            mStageParams = lp;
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

    /** Lights the screen for a while. */
    void wake(long duration) {
        used();
        bright(duration);
        stay(duration);
    }

    /** For something that nobody has asked for here: a call, a message. False if it stays dark. */
    boolean announce(long duration) {
        if (mLit || Prefs.sleep(context) != Prefs.SLEEP_OFF) {
            wake(duration);
        }
        return mLit;
    }

    boolean isLit() {
        return mLit;
    }

    private void stay(long duration) {
        mSwitchedOff = false;
        mAwakeUntil = Math.max(mAwakeUntil, SystemClock.elapsedRealtime() + duration);
        if (!mLit) {
            updatePower();
        }
    }

    /** The use is over. */
    private void standBy(long delay) {
        mAwakeUntil = Math.min(mAwakeUntil, SystemClock.elapsedRealtime() + delay);
        mBrightUntil = 0;
        if (delay == 0) {
            updatePower();
        } else {
            main.removeCallbacks(mUpdatePower);
            main.postDelayed(mUpdatePower, delay + 20);
        }
    }

    /** Dark until somebody asks for the screen again. */
    void sleep() {
        mSwitchedOff = true;
        if (mStage != null) {
            mStage.leave();
        }
        standBy(0);
    }

    /** Twice on the glass: this lights the screen, and when it is lit it ends that. */
    void doubleTapped() {
        if (!isEnabled()) {
            return;
        }
        if (!mLit) {
            touched();
        } else if (mPrefs.getBoolean(Prefs.DOUBLE_TAP, true)) {
            if (mStage != null) {
                mStage.leave();
            }
            standBy(0);
        }
    }

    private void updatePower() {
        main.removeCallbacks(mUpdatePower);
        if (mDisplayId == Display.INVALID_DISPLAY) {
            return;
        }
        final long now = SystemClock.elapsedRealtime();
        final Display display = mDisplayManager.getDisplay(mDisplayId);
        final int current = display == null ? Display.STATE_UNKNOWN : display.getState();
        final boolean interactive = mPower.isInteractive();
        final boolean always = Prefs.sleep(context) == Prefs.SLEEP_ALWAYS;
        final boolean lit = isEnabled() && now < mAwakeUntil;
        final boolean standby = isEnabled() && !lit && always && !mCovered && !mSwitchedOff
                && !mPrefs.getBoolean(Prefs.STEALTH, false);
        if (lit || standby) {
            mDarkSince = 0;
        } else if (mDarkSince == 0) {
            mDarkSince = now;
        }
        final long dark = now - mDarkSince;
        // Neither an app, which would keep its own picture, nor a panel that is off already.
        final boolean parked = isEnabled() && !lit && !standby && !mAppShown
                && mRequested != Display.STATE_OFF && (interactive || dark < PARKED_MS);
        final int want;
        if (lit) {
            want = Display.STATE_ON;
        } else if (standby) {
            want = Display.STATE_DOZE;
            if (mAppShown) {
                closeApps();
            }
        } else if (parked) {
            if (mRequested == Display.STATE_DOZE_SUSPEND) {
                want = mRequested;
            } else if (interactive) {
                want = Display.STATE_DOZE;
            } else if (dark < BLACK_MS || mRequested != Display.STATE_DOZE) {
                want = Display.STATE_DOZE;
                main.postDelayed(mUpdatePower, BLACK_MS);
            } else {
                want = Display.STATE_DOZE_SUSPEND;
            }
        } else {
            want = Display.STATE_OFF;
        }
        final AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (parked && !interactive) {
            alarms.setWindow(AlarmManager.ELAPSED_REALTIME, mDarkSince + PARKED_MS, 60_000,
                    TAG + ":unpark", mUnpark, main);
        } else {
            alarms.cancel(mUnpark);
        }
        if (lit) {
            mWakeLock.acquire(mAwakeUntil - now + 500);
            main.postDelayed(mUpdatePower, mAwakeUntil - now + 20);
        }
        if (lit && !mLit) {
            final float setting = mDisplayManager.getBrightness(mDisplayId);
            mSetting = setting > 0 ? setting : DEFAULT_LIGHT;
        }
        mLit = lit;
        sense(isEnabled() && always);
        if (mStage != null) {
            mStage.setBlack(parked);
            mStage.setPower(lit, standby);
        }
        dozing(standby);
        measure(mStage != null && (lit || standby));
        dim(true);
        if (want != Display.STATE_ON && want != Display.STATE_OFF
                && current == Display.STATE_ON) {
            if (mSettlingSince == 0) {
                mSettlingSince = now;
            }
            final long left = mSettlingSince + SETTLE_MS - now;
            if (left > 0) {
                main.removeCallbacks(mUpdatePower);
                main.postDelayed(mUpdatePower, left);
                return;
            }
        }
        mSettlingSince = 0;
        if (want != mRequested || want != current) {
            mRequested = want;
            try {
                // False only means that it was in this state already.
                DisplayManagerGlobal.getInstance().requestDisplayPower(mDisplayId, want);
            } catch (SecurityException e) {
                Log.w(TAG, "Cannot switch the rear display", e);
            }
        }
        if (!lit && mWakeLock.isHeld()) {
            mWakeLock.release();
        }
    }

    /** The clock has to go on while the phone sleeps, when nobody announces the minutes. */
    private void dozing(boolean dozing) {
        if (mDozing == dozing) {
            return;
        }
        mDozing = dozing;
        if (dozing) {
            nextMinute();
        } else {
            context.getSystemService(AlarmManager.class).cancel(mMinute);
        }
    }

    private void nextMinute() {
        final long now = System.currentTimeMillis();
        context.getSystemService(AlarmManager.class).setExact(AlarmManager.RTC_WAKEUP,
                now - now % 60_000 + 60_000, TAG + ":minute", mMinute, main);
    }

    private void minute() {
        if (!mDozing) {
            return;
        }
        if (mStage != null) {
            mDrawLock.acquire(DRAW_MS);
            dim(false);
            mStage.drawMinute();
        }
        nextMinute();
    }

    // Brightness

    private void bright(long duration) {
        mBrightUntil = Math.max(mBrightUntil, SystemClock.elapsedRealtime() + duration);
        if (mLit) {
            dim(true);
        }
    }

    /** Full light for those who use the screen, little for the rest of the time. */
    private void dim(boolean now) {
        main.removeCallbacks(mDim);
        if (mStage == null) {
            return;
        }
        final long left = mBrightUntil - SystemClock.elapsedRealtime();
        if (left > 0 && mLit) {
            main.postDelayed(mDim, left + 20);
            setLight(mSetting);
            mUsedLux = -1;
            return;
        }
        // Small changes of the light are not worth a new picture.
        if (now || mUsedLux < 0 || Math.abs(mLux - mUsedLux) > 2 + mUsedLux * 0.3f) {
            mUsedLux = mLux;
        }
        setLight(idleLight(mUsedLux));
    }

    /** From the slider. */
    void setBrightness(float brightness) {
        mSetting = brightness;
        mDisplayManager.setBrightness(mDisplayId, brightness);
        dim(true);
    }

    /** The brightness of the panel itself. The system takes it from the window. */
    private void setLight(float brightness) {
        if (Math.abs(brightness - mStageParams.screenBrightness) < LINE_START / 2) {
            return;
        }
        mStageParams.screenBrightness = brightness;
        try {
            mWindowManager.updateViewLayout(mStage, mStageParams);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot change the light of the rear page", e);
        }
    }

    private float idleLight(float lux) {
        final int light = mPrefs.getInt(Prefs.IDLE_LIGHT, Prefs.LIGHT_SAVING);
        if (light == Prefs.LIGHT_FULL) {
            return mSetting;
        }
        int i = 1;
        while (i < IDLE_LUX.length - 1 && lux > IDLE_LUX[i]) {
            i++;
        }
        final float part = Math.min(1, (lux - IDLE_LUX[i - 1]) / (IDLE_LUX[i] - IDLE_LUX[i - 1]));
        float nits = IDLE_NITS[i - 1] + part * (IDLE_NITS[i] - IDLE_NITS[i - 1]);
        if (mDozing) {
            nits *= mStage.hasStandby() ? STANDBY_FACTOR : PICTURE_FACTOR;
        }
        if (light == Prefs.LIGHT_LOWEST) {
            nits *= 0.5f;
        }
        final float wanted = LINE_START
                + Math.max(0, nits - 1) / (LINE_NITS - 1) * (LINE_END - LINE_START);
        // Never brighter than it is in use.
        return Math.min(wanted, mSetting);
    }

    private void measure(boolean on) {
        if (on == mMeasuring) {
            return;
        }
        mMeasuring = on;
        final SensorManager sensors = context.getSystemService(SensorManager.class);
        if (!on) {
            sensors.unregisterListener(mLight);
            return;
        }
        for (Sensor sensor : sensors.getSensorList(Sensor.TYPE_ALL)) {
            if (SENSOR_LIGHT.equals(sensor.getStringType()) && !sensor.isWakeUpSensor()) {
                sensors.registerListener(mLight, sensor, SensorManager.SENSOR_DELAY_NORMAL, main);
            }
        }
    }

    // Back to the face

    /** Somebody uses the rear screen, or something came up on it. */
    void touched() {
        used();
        bright(CARD_IDLE_MS);
        stay(idleTime());
    }

    private void used() {
        mTouched = SystemClock.elapsedRealtime();
        main.removeCallbacks(mIdle);
        main.postDelayed(mIdle, CARD_IDLE_MS);
    }

    private long idleTime() {
        return mAppShown ? APP_IDLE_MS
                : mStage != null && mStage.isEditing() ? EDITOR_IDLE_MS : CARD_IDLE_MS;
    }

    private void idle() {
        main.removeCallbacks(mIdle);
        if (mStage == null || !mLit) {
            return;
        }
        final long unused = SystemClock.elapsedRealtime() - mTouched;
        final long left = idleTime() - unused;
        if (left > 0) {
            main.postDelayed(mIdle, left);
        } else if (mAppShown ? isAppBusy() : mStage.isBusy(unused)) {
            stay(2 * CARD_IDLE_MS);
            main.postDelayed(mIdle, CARD_IDLE_MS);
        } else if (mAppShown) {
            // Lit until the face is there again: see updateApp().
            stay(2 * LAUNCH_MS);
            closeApps();
        } else if (mStage.isAtRest()) {
            standBy(0);
        } else {
            mStage.rest();
            standBy(LEAVE_MS);
        }
    }

    /** An app that plays something, shows the way or is in a call stays without being touched. */
    private boolean isAppBusy() {
        String app = null;
        try {
            for (ActivityTaskManager.RootTaskInfo task : ActivityTaskManager.getService()
                    .getAllRootTaskInfosOnDisplay(mDisplayId)) {
                if (app == null && task.visible && task.topActivity != null) {
                    app = task.topActivity.getPackageName();
                }
            }
            if (app == null) {
                return false;
            }
            // Our own one is the camera, which has a limit of its own.
            if (app.equals(context.getPackageName())) {
                return true;
            }
            for (MediaController c : context.getSystemService(MediaSessionManager.class)
                    .getActiveSessions(RearListener.component(context))) {
                final PlaybackState state = c.getPlaybackState();
                if (app.equals(c.getPackageName()) && state != null && state.isActive()) {
                    return true;
                }
            }
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "Cannot tell whether the app is busy", e);
        }
        for (StatusBarNotification sbn : RearListener.current()) {
            if (sbn.getPackageName().equals(app)
                    && (RearListener.isLive(sbn) || RearListener.isCall(sbn))) {
                return true;
            }
        }
        return false;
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
            // Before the app comes, so that its first picture has the right size already.
            mLaunchedAt = SystemClock.elapsedRealtime();
            edge(true);
            appsChanged();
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
        main.postDelayed(mUpdateApp, LAUNCH_MS + 100);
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
        if (mStage == null) {
            return;
        }
        edge(shown || SystemClock.elapsedRealtime() - mLaunchedAt < LAUNCH_MS);
        if (shown == mAppShown) {
            return;
        }
        mAppShown = shown;
        mStage.setVisibility(shown ? View.GONE : View.VISIBLE);
        if (shown) {
            mStage.reset();
            touched();
        } else {
            mAwakeUntil = Math.min(mAwakeUntil, mTouched + CARD_IDLE_MS);
        }
        updatePower();
    }

    /** The strip for the way back. It also tells the app where the screen has no corner or lens. */
    private void edge(boolean shown) {
        if (shown == (mEdge != null) || mStage == null) {
            return;
        }
        if (!shown) {
            mWindowManager.removeView(mEdge);
            mEdge = null;
            return;
        }
        final WindowManager.LayoutParams lp = params(EdgeBack.WIDTH,
                WindowManager.LayoutParams.MATCH_PARENT, TAG + "Edge");
        lp.gravity = Gravity.RIGHT;
        lp.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        lp.providedInsets = safeArea();
        mEdge = new EdgeBack(mStage.getContext(), this);
        mWindowManager.addView(mEdge, lp);
    }

    /**
     * Apps know neither the round corners nor all of them the lenses, but every app keeps its
     * controls clear of system bars and draws its background below them.
     */
    private InsetsFrameProvider[] safeArea() {
        final Display display = mDisplayManager.getDisplay(mDisplayId);
        final DisplayCutout lenses = display == null ? null : display.getCutout();
        final int left = lenses == null ? 0 : lenses.getSafeInsetLeft();
        final int right = lenses == null ? 0 : lenses.getSafeInsetRight();
        return new InsetsFrameProvider[] {
                bar(0, WindowInsets.Type.statusBars(), Insets.of(0, Ui.SAFE_END, 0, 0)),
                bar(0, WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, Ui.SAFE_END)),
                bar(1, WindowInsets.Type.navigationBars(),
                        Insets.of(Math.max(left, Ui.SAFE_SIDE), 0, 0, 0)),
                bar(2, WindowInsets.Type.navigationBars(),
                        Insets.of(0, 0, Math.max(right, Ui.SAFE_SIDE), 0))};
    }

    private InsetsFrameProvider bar(int index, int type, Insets size) {
        return new InsetsFrameProvider(mSafeArea, index, type)
                .setSource(InsetsFrameProvider.SOURCE_DISPLAY).setInsetsSize(size);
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
