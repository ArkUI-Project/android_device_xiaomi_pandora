/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Notifications for the cards and for the short message while the phone is locked. */
public class RearListener extends NotificationListenerService {

    interface Listener {
        void onNotifications();

        void onArrived(StatusBarNotification notification);
    }

    static Listener sListener;
    private static RearListener sService;

    static void enable(Context context) {
        try {
            context.getSystemService(NotificationManager.class)
                    .setNotificationListenerAccessGranted(
                            new ComponentName(context, RearListener.class), true);
        } catch (SecurityException e) {
            Log.w(RearController.TAG, "No access to notifications", e);
        }
    }

    static ComponentName component(Context context) {
        return new ComponentName(context, RearListener.class);
    }

    /** What is worth a line, newest first. */
    static List<StatusBarNotification> current() {
        final List<StatusBarNotification> result = new ArrayList<>();
        final RearListener service = sService;
        if (service == null) {
            return result;
        }
        try {
            final StatusBarNotification[] active = service.getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    if (service.wanted(sbn)) {
                        result.add(sbn);
                    }
                }
            }
        } catch (RuntimeException e) {
            Log.w(RearController.TAG, "Cannot read the notifications", e);
        }
        result.sort(Comparator.comparingLong(StatusBarNotification::getPostTime).reversed());
        return result;
    }

    static void dismiss(StatusBarNotification sbn) {
        if (sService != null) {
            sService.cancelNotification(sbn.getKey());
        }
    }

    private boolean wanted(StatusBarNotification sbn) {
        final Notification n = sbn.getNotification();
        final Set<String> blocked = Prefs.get(this).getStringSet(Prefs.BLOCKED_APPS, Set.of());
        return (n.flags & Notification.FLAG_GROUP_SUMMARY) == 0
                && !blocked.contains(sbn.getPackageName())
                && !getPackageName().equals(sbn.getPackageName())
                && (title(sbn) != null || body(sbn) != null);
    }

    static String title(StatusBarNotification sbn) {
        final CharSequence s = sbn.getNotification().extras.getCharSequence(
                Notification.EXTRA_TITLE);
        return s == null || s.length() == 0 ? null : s.toString();
    }

    static String body(StatusBarNotification sbn) {
        CharSequence s = sbn.getNotification().extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (s == null || s.length() == 0) {
            s = sbn.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT);
        }
        return s == null || s.length() == 0 ? null : s.toString();
    }

    static String app(Context context, StatusBarNotification sbn) {
        final PackageManager pm = context.getPackageManager();
        final CharSequence own = sbn.getNotification().extras
                .getCharSequence(Notification.EXTRA_SUBSTITUTE_APP_NAME);
        if (own != null && own.length() > 0) {
            return own.toString();
        }
        if ("android".equals(sbn.getPackageName())) {
            return context.getString(R.string.android_system);
        }
        try {
            return pm.getApplicationInfoAsUser(sbn.getPackageName(), 0, sbn.getUserId())
                    .loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return sbn.getPackageName();
        }
    }

    /** Rides, deliveries, routes, timers: what Android calls a live update. */
    static boolean isLive(StatusBarNotification sbn) {
        final Notification n = sbn.getNotification();
        final boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        return (n.flags & Notification.FLAG_PROMOTED_ONGOING) != 0
                || ongoing && (Notification.CATEGORY_NAVIGATION.equals(n.category)
                || Notification.CATEGORY_PROGRESS.equals(n.category)
                || Notification.CATEGORY_STOPWATCH.equals(n.category)
                || Notification.CATEGORY_WORKOUT.equals(n.category)
                || Notification.CATEGORY_LOCATION_SHARING.equals(n.category)
                || n.extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0);
    }

    static boolean isCall(StatusBarNotification sbn) {
        final Notification n = sbn.getNotification();
        return Notification.CATEGORY_CALL.equals(n.category) || n.isStyle(
                Notification.CallStyle.class);
    }

    static boolean isMedia(StatusBarNotification sbn) {
        return sbn.getNotification().isMediaNotification();
    }

    @Override
    public void onListenerConnected() {
        sService = this;
        changed();
    }

    @Override
    public void onListenerDisconnected() {
        sService = null;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn, RankingMap map) {
        changed();
        final Ranking ranking = new Ranking();
        if (!wanted(sbn) || !map.getRanking(sbn.getKey(), ranking)
                || ranking.getImportance() < NotificationManager.IMPORTANCE_DEFAULT
                || !ranking.matchesInterruptionFilter()
                || ranking.getSuppressedVisualEffects() != 0) {
            return;
        }
        new Handler(Looper.getMainLooper()).post(() -> {
            if (sListener != null) {
                sListener.onArrived(sbn);
            }
        });
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        changed();
    }

    private void changed() {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (sListener != null) {
                sListener.onNotifications();
            }
        });
    }
}
