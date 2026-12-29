/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.Manifest.permission;
import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.icu.util.ChineseCalendar;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.CalendarContract;
import android.text.format.DateFormat;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/** What the faces and cards show about the phone. Main thread only. */
final class RearState implements SensorEventListener {

    interface Listener {
        void onStateChanged();
    }

    private static final String[] MONTHS =
            {"正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊"};
    private static final String[] DAY_TENS = {"初", "十", "廿", "三"};
    private static final String[] DIGITS = {"十", "一", "二", "三", "四", "五", "六", "七", "八", "九"};

    private static RearState sInstance;

    final List<Listener> listeners = new CopyOnWriteArrayList<>();
    int battery = -1;
    boolean charging;
    int steps;
    String nextAlarm;
    String nextEvent;
    long nextEventAt;

    private final Context mContext;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Handler mWorker;
    private int mStepBase = -1;
    private int mStepDay = -1;
    private int mRawSteps = -1;

    static RearState get(Context context) {
        if (sInstance == null) {
            sInstance = new RearState(context.getApplicationContext());
        }
        return sInstance;
    }

    private RearState(Context context) {
        mContext = context;
        final HandlerThread thread = new HandlerThread("rear-state");
        thread.start();
        mWorker = new Handler(thread.getLooper());
        final IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_LOCALE_CHANGED);
        filter.addAction(Intent.ACTION_USER_UNLOCKED);
        filter.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                onBroadcast(intent);
            }
        }, filter, Context.RECEIVER_NOT_EXPORTED);
        startSteps();
        refresh();
    }

    /** Again after the permission was granted. */
    void startSteps() {
        if (mContext.checkSelfPermission(permission.ACTIVITY_RECOGNITION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        final SensorManager sensors = mContext.getSystemService(SensorManager.class);
        final Sensor counter = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        if (counter != null) {
            sensors.unregisterListener(this);
            sensors.registerListener(this, counter, SensorManager.SENSOR_DELAY_NORMAL, 30_000_000);
        }
    }

    private void onBroadcast(Intent intent) {
        if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
            battery = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100
                    / Math.max(1, intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            changed();
        } else {
            updateSteps();
            refresh();
        }
    }

    private void refresh() {
        final AlarmManager.AlarmClockInfo alarm =
                mContext.getSystemService(AlarmManager.class).getNextAlarmClock();
        nextAlarm = alarm == null ? null : time(new Date(alarm.getTriggerTime()));
        mWorker.post(this::queryEvent);
        changed();
    }

    private void queryEvent() {
        String title = null;
        long at = 0;
        if (mContext.checkSelfPermission(permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED) {
            final long now = System.currentTimeMillis();
            final android.net.Uri.Builder uri = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(uri, now);
            ContentUris.appendId(uri, now + 36 * 3600_000L);
            try (Cursor c = mContext.getContentResolver().query(uri.build(),
                    new String[] {CalendarContract.Instances.TITLE,
                            CalendarContract.Instances.BEGIN},
                    CalendarContract.Instances.ALL_DAY + "=0 AND "
                            + CalendarContract.Instances.END + ">" + now, null,
                    CalendarContract.Instances.BEGIN + " ASC LIMIT 1")) {
                if (c != null && c.moveToFirst()) {
                    title = c.getString(0);
                    at = c.getLong(1);
                }
            } catch (RuntimeException e) {
                // No calendar storage before the first unlock.
            }
        }
        final String found = title;
        final long begin = at;
        mMain.post(() -> {
            nextEvent = found;
            nextEventAt = begin;
            changed();
        });
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        mRawSteps = (int) event.values[0];
        updateSteps();
        changed();
    }

    /** The sensor counts since boot. The value at the start of the day is kept in the settings. */
    private void updateSteps() {
        if (mRawSteps < 0) {
            return;
        }
        final int today = (int) (java.time.LocalDate.now().toEpochDay());
        final android.content.SharedPreferences prefs = Prefs.get(mContext);
        if (mStepDay < 0) {
            mStepDay = prefs.getInt("step_day", today);
            mStepBase = prefs.getInt("step_base", mRawSteps);
        }
        if (mStepDay != today) {
            mStepDay = today;
            mStepBase = mRawSteps;
        } else if (mStepBase > mRawSteps) {
            // Restarted since: keep what was counted before.
            mStepBase = mRawSteps - prefs.getInt("step_last", 0);
        }
        steps = Math.max(0, mRawSteps - mStepBase);
        prefs.edit().putInt("step_day", mStepDay).putInt("step_base", mStepBase)
                .putInt("step_last", steps).apply();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    void changed() {
        for (Listener listener : listeners) {
            listener.onStateChanged();
        }
    }

    String time(Date date) {
        return DateFormat.format(DateFormat.is24HourFormat(mContext) ? "HH:mm" : "h:mm", date)
                .toString();
    }

    static String date(Date date, String skeleton) {
        final Locale locale = Locale.getDefault();
        return DateFormat.format(DateFormat.getBestDateTimePattern(locale, skeleton), date)
                .toString();
    }

    static String lunarDay(int day) {
        if (day == 20) {
            return "二十";
        }
        if (day == 30) {
            return "三十";
        }
        return day == 10 ? "初十" : DAY_TENS[day / 10] + DIGITS[day % 10];
    }

    static String lunar(Date date) {
        final ChineseCalendar c = new ChineseCalendar(date);
        return (c.get(ChineseCalendar.IS_LEAP_MONTH) == 1 ? "闰" : "")
                + MONTHS[c.get(ChineseCalendar.MONTH)] + "月"
                + lunarDay(c.get(ChineseCalendar.DAY_OF_MONTH));
    }
}
