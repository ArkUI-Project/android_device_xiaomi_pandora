/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.telecom.TelecomManager;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** What can be pulled down over the face. */
final class Cards {

    static final String CALL = "call";
    static final String LIVE = "live";
    static final String MUSIC = "music";
    static final String TIMER = "timer";
    static final String NOTIFICATIONS = "notifications";
    static final String PINS = "pins";
    static final String QUICK = "quick";
    static final String AGENDA = "agenda";
    static final String BATTERY = "battery";
    static final String WIDGETS = "widgets";
    static final String APPS = "apps";
    static final String GAMES = "games";
    /** In the order of the settings; a call and live updates cannot be switched off. */
    static final String[] OPTIONAL = {MUSIC, NOTIFICATIONS, TIMER, PINS, QUICK, AGENDA, BATTERY,
            WIDGETS, APPS, GAMES};

    private Cards() {
    }

    static List<Card> create(Context context, RearStage stage) {
        final List<Card> cards = new ArrayList<>();
        cards.add(new Call(context, stage));
        cards.add(new Live(context, stage, 0));
        cards.add(new Live(context, stage, 1));
        cards.add(new Live(context, stage, 2));
        cards.add(new Timer(context, stage));
        cards.add(new Music(context, stage));
        cards.add(new Notifications(context, stage));
        cards.add(new Pinned(context, stage));
        cards.add(new Quick(context, stage));
        cards.add(new Agenda(context, stage));
        cards.add(new Battery(context, stage));
        cards.add(new Widgets(context, stage));
        cards.add(new Apps(context, stage));
        cards.add(new GameCard(context, stage));
        return cards;
    }

    abstract static class Card extends FrameLayout {
        final String key;
        final RearStage stage;
        final LinearLayout body;
        private boolean mActive;
        private final Runnable mTick = new Runnable() {
            @Override
            public void run() {
                tick();
                postDelayed(this, tickMs());
            }
        };

        Card(Context context, RearStage stage, String key) {
            super(context);
            this.stage = stage;
            this.key = key;
            body = Ui.box(context, true, Gravity.CENTER_VERTICAL);
            body.setPadding(22, Ui.SAFE_END, Ui.SAFE_SIDE, Ui.SAFE_END);
            addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        boolean isAvailable() {
            return true;
        }

        /** Comes up by itself. */
        boolean isUrgent() {
            return false;
        }

        abstract void update();

        /** One card that cannot get at its data must not take the whole page down. */
        final void refresh() {
            try {
                update();
            } catch (RuntimeException e) {
                Log.w(RearController.TAG, "Card " + key + " cannot be updated", e);
            }
        }

        int tickMs() {
            return 0;
        }

        void tick() {
        }

        boolean keepsDrag(float dy) {
            return false;
        }

        void setActive(boolean active) {
            if (mActive == active) {
                return;
            }
            mActive = active;
            removeCallbacks(mTick);
            if (active && tickMs() > 0) {
                post(mTick);
            }
        }

        boolean isActive() {
            return mActive;
        }

        boolean hidesDetails() {
            return stage.controller.isLocked()
                    && !Prefs.is(getContext(), Prefs.NOTIFICATION_DETAILS, false);
        }

        void title(int text) {
            final TextView view = Ui.text(getContext(), 32, Ui.GREY, 600, 1);
            view.setText(text);
            body.addView(view, Ui.wide(0, 18));
        }

        /** The list goes down to the edge of the screen and keeps its distance only at its end. */
        void list(ScrollView scroll) {
            body.setPadding(22, Ui.SAFE_END, Ui.SAFE_SIDE, 0);
            body.addView(scroll, Ui.at(LayoutParams.MATCH_PARENT, 0, 1, 0, 0, 0, 0));
        }

        void message(int text) {
            final TextView view = Ui.text(getContext(), 38, Ui.GREY, 400, 3);
            view.setText(text);
            view.setGravity(Gravity.CENTER);
            body.addView(view, Ui.wide(60, 60));
        }

        void send(PendingIntent intent) {
            if (intent == null) {
                return;
            }
            try {
                final android.app.ActivityOptions options = android.app.ActivityOptions.makeBasic();
                options.setPendingIntentBackgroundActivityStartMode(
                        android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                intent.send(getContext(), 0, null, null, null, null, options.toBundle());
            } catch (PendingIntent.CanceledException e) {
                Log.w(RearController.TAG, "The app took its action back", e);
            }
        }
    }

    static void rounded(View view, float radius) {
        view.setClipToOutline(true);
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
    }

    /** Works with the phone app and with every app that announces calls in Android's own style. */
    static class Call extends Card {
        private String mShown;

        Call(Context context, RearStage stage) {
            super(context, stage, CALL);
        }

        private StatusBarNotification call() {
            for (StatusBarNotification sbn : RearListener.current()) {
                if (RearListener.isCall(sbn)) {
                    return sbn;
                }
            }
            return null;
        }

        @Override
        boolean isAvailable() {
            return call() != null;
        }

        @Override
        boolean isUrgent() {
            return true;
        }

        @Override
        void update() {
            final StatusBarNotification sbn = call();
            if (sbn == null) {
                return;
            }
            final Bundle extras = sbn.getNotification().extras;
            final PendingIntent answer = extras.getParcelable(Notification.EXTRA_ANSWER_INTENT,
                    PendingIntent.class);
            final PendingIntent decline = extras.getParcelable(Notification.EXTRA_DECLINE_INTENT,
                    PendingIntent.class);
            final PendingIntent hangUp = extras.getParcelable(Notification.EXTRA_HANG_UP_INTENT,
                    PendingIntent.class);
            final TelecomManager telecom = getContext().getSystemService(TelecomManager.class);
            final boolean ringing = answer != null || telecom.isRinging();
            final String shown = sbn.getKey() + RearListener.title(sbn) + ringing;
            if (shown.equals(mShown)) {
                return;
            }
            mShown = shown;
            body.removeAllViews();
            final Context c = getContext();
            final TextView state = Ui.text(c, 34, Ui.GREY, 500, 1);
            state.setText(ringing ? R.string.call_incoming : R.string.call_ongoing);
            body.addView(state, Ui.wide(0, 14));
            final TextView name = Ui.text(c, 66, Ui.WHITE, 700, 2);
            name.setText(RearListener.title(sbn) == null ? c.getString(R.string.call_unknown)
                    : RearListener.title(sbn));
            body.addView(name, Ui.wide(0, 10));
            if (RearListener.body(sbn) != null) {
                final TextView text = Ui.text(c, 32, Ui.GREY, 400, 1);
                text.setText(RearListener.body(sbn));
                body.addView(text, Ui.wide(0, 40));
            }
            final LinearLayout row = Ui.box(c, false, Gravity.CENTER_VERTICAL);
            row.addView(Ui.button(c, R.drawable.ic_call_end, Ui.RED, 128, R.string.call_end, () -> {
                if (hangUp != null || decline != null) {
                    send(hangUp != null ? hangUp : decline);
                } else {
                    telecom.endCall();
                }
            }));
            row.addView(Ui.space(c));
            if (ringing) {
                row.addView(Ui.button(c, R.drawable.ic_call, Ui.GREEN, 128, R.string.call_answer,
                        () -> {
                            if (answer != null) {
                                send(answer);
                            } else {
                                telecom.acceptRingingCall();
                            }
                        }));
            } else {
                final AudioManager audio = c.getSystemService(AudioManager.class);
                row.addView(Ui.button(c, R.drawable.ic_mic_off,
                        audio.isMicrophoneMute() ? Ui.BLUE : Ui.CARD, 128, R.string.call_mute,
                        () -> {
                            audio.setMicrophoneMute(!audio.isMicrophoneMute());
                            mShown = null;
                            refresh();
                        }));
                row.addView(Ui.space(c));
                row.addView(Ui.button(c, R.drawable.ic_volume,
                        audio.isSpeakerphoneOn() ? Ui.BLUE : Ui.CARD, 128, R.string.call_speaker,
                        () -> {
                            audio.setSpeakerphoneOn(!audio.isSpeakerphoneOn());
                            mShown = null;
                            refresh();
                        }));
            }
            body.addView(row, Ui.wide(20, 0));
        }
    }

    /** Rides, deliveries, routes: every app that posts a live update or shows progress. */
    static class Live extends Card {
        private final int mIndex;
        private final ImageView mIcon;
        private final TextView mApp;
        private final TextView mTitle;
        private final TextView mText;
        private final ProgressBar mProgress;
        private final LinearLayout mActions;

        Live(Context context, RearStage stage, int index) {
            super(context, stage, LIVE + index);
            mIndex = index;
            final LinearLayout head = Ui.box(context, false, Gravity.CENTER_VERTICAL);
            mIcon = new ImageView(context);
            head.addView(mIcon, Ui.at(64, 64, 0, 0, 0, 18, 0));
            mApp = Ui.text(context, 32, Ui.GREY, 500, 1);
            head.addView(mApp);
            body.addView(head, Ui.wide(0, 26));
            mTitle = Ui.text(context, 56, Ui.WHITE, 700, 2);
            body.addView(mTitle, Ui.wide(0, 14));
            mText = Ui.text(context, 36, 0xFFD5D8DE, 400, 4);
            body.addView(mText, Ui.wide(0, 26));
            mProgress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            body.addView(mProgress, Ui.at(LayoutParams.MATCH_PARENT, 26, 0, 0, 0, 0, 24));
            mActions = Ui.box(context, false, Gravity.CENTER_VERTICAL);
            body.addView(mActions, Ui.wide(0, 0));
        }

        private StatusBarNotification live() {
            int i = 0;
            for (StatusBarNotification sbn : RearListener.current()) {
                if (RearListener.isLive(sbn) && !RearListener.isCall(sbn)
                        && !RearListener.isMedia(sbn) && i++ == mIndex) {
                    return sbn;
                }
            }
            return null;
        }

        @Override
        boolean isAvailable() {
            return live() != null;
        }

        @Override
        boolean isUrgent() {
            return mIndex == 0;
        }

        @Override
        void update() {
            final StatusBarNotification sbn = live();
            if (sbn == null) {
                return;
            }
            final Notification n = sbn.getNotification();
            try {
                mIcon.setImageDrawable(getContext().getPackageManager()
                        .getApplicationIcon(sbn.getPackageName()));
            } catch (PackageManager.NameNotFoundException e) {
                mIcon.setImageResource(R.drawable.ic_rear);
            }
            mApp.setText(RearListener.app(getContext(), sbn));
            final CharSequence critical =
                    n.extras.getCharSequence(Notification.EXTRA_SHORT_CRITICAL_TEXT);
            mTitle.setText(critical != null && critical.length() > 0
                    ? critical + "  " + (RearListener.title(sbn) == null ? ""
                    : RearListener.title(sbn)) : RearListener.title(sbn));
            mText.setText(RearListener.body(sbn));
            final int max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX);
            mProgress.setVisibility(max > 0 ? VISIBLE : GONE);
            mProgress.setMax(Math.max(1, max));
            mProgress.setProgress(n.extras.getInt(Notification.EXTRA_PROGRESS), true);
            mProgress.setIndeterminate(
                    n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE));
            mActions.removeAllViews();
            for (int i = 0; n.actions != null && i < Math.min(2, n.actions.length); i++) {
                final Notification.Action action = n.actions[i];
                if (action.title != null && action.getRemoteInputs() == null) {
                    mActions.addView(Ui.chip(getContext(), action.title.toString(), 0xFF2B2E37, 30,
                            () -> send(action.actionIntent)), Ui.wrap(0, 0, 14, 0));
                }
            }
        }
    }

    static class Music extends Card {
        private final MediaSessionManager mSessions;
        private final ImageView mArt;
        private final TextView mTitle;
        private final TextView mArtist;
        private final TextView mTime;
        private final SeekBar mSeek;
        private final ImageView mPlay;
        private MediaController mController;
        private boolean mSeeking;
        private final MediaController.Callback mCallback = new MediaController.Callback() {
            @Override
            public void onPlaybackStateChanged(PlaybackState state) {
                stageRefresh();
            }

            @Override
            public void onMetadataChanged(MediaMetadata metadata) {
                stageRefresh();
            }

            @Override
            public void onSessionDestroyed() {
                pick(null);
            }
        };

        Music(Context context, RearStage stage) {
            super(context, stage, MUSIC);
            mSessions = context.getSystemService(MediaSessionManager.class);
            final LinearLayout head = Ui.box(context, false, Gravity.CENTER_VERTICAL);
            mArt = new ImageView(context);
            mArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
            rounded(mArt, 30);
            head.addView(mArt, Ui.at(188, 188, 0, 0, 0, 28, 0));
            final LinearLayout words = Ui.box(context, true, Gravity.CENTER_VERTICAL);
            mTitle = Ui.text(context, 46, Ui.WHITE, 700, 2);
            words.addView(mTitle, Ui.wide(0, 12));
            mArtist = Ui.text(context, 32, Ui.GREY, 400, 2);
            words.addView(mArtist, Ui.wide(0, 0));
            head.addView(words, Ui.at(0, LayoutParams.WRAP_CONTENT, 1, 0, 0, 0, 0));
            body.addView(head, Ui.wide(0, 26));
            mSeek = new SeekBar(context);
            mSeek.setPadding(16, 14, 16, 14);
            mSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                }

                @Override
                public void onStartTrackingTouch(SeekBar bar) {
                    mSeeking = true;
                }

                @Override
                public void onStopTrackingTouch(SeekBar bar) {
                    mSeeking = false;
                    if (mController != null) {
                        mController.getTransportControls().seekTo(bar.getProgress());
                    }
                }
            });
            body.addView(mSeek, Ui.wide(0, 0));
            mTime = Ui.text(context, 24, Ui.GREY, 400, 1);
            body.addView(mTime, Ui.wide(0, 20));
            final LinearLayout row = Ui.box(context, false, Gravity.CENTER);
            row.addView(Ui.button(context, R.drawable.ic_previous, Ui.CARD, 104,
                    R.string.music_previous,
                    () -> control(c -> c.getTransportControls().skipToPrevious())));
            mPlay = Ui.button(context, R.drawable.ic_play, Ui.BLUE, 128, R.string.music_play,
                    () -> control(c -> {
                        if (isPlaying(c)) {
                            c.getTransportControls().pause();
                        } else {
                            c.getTransportControls().play();
                        }
                    }));
            ((LinearLayout.LayoutParams) mPlay.getLayoutParams()).setMargins(46, 0, 46, 0);
            row.addView(mPlay);
            row.addView(Ui.button(context, R.drawable.ic_next, Ui.CARD, 104, R.string.music_next,
                    () -> control(c -> c.getTransportControls().skipToNext())));
            body.addView(row, Ui.wide(0, 0));
            try {
                mSessions.addOnActiveSessionsChangedListener(this::pick,
                        RearListener.component(context));
                pick(mSessions.getActiveSessions(RearListener.component(context)));
            } catch (SecurityException e) {
                Log.w(RearController.TAG, "No access to the players", e);
            }
        }

        private void control(java.util.function.Consumer<MediaController> action) {
            if (mController != null) {
                action.accept(mController);
            }
        }

        private static boolean isPlaying(MediaController c) {
            return c.getPlaybackState() != null && c.getPlaybackState().isActive();
        }

        private void pick(List<MediaController> all) {
            MediaController best = null;
            if (all == null) {
                try {
                    all = mSessions.getActiveSessions(RearListener.component(getContext()));
                } catch (SecurityException e) {
                    all = List.of();
                }
            }
            for (MediaController c : all) {
                if (c.getMetadata() != null && (best == null || isPlaying(c) && !isPlaying(best))) {
                    best = c;
                }
            }
            if (mController != null) {
                mController.unregisterCallback(mCallback);
            }
            mController = best;
            if (mController != null) {
                mController.registerCallback(mCallback);
            }
            stageRefresh();
        }

        private void stageRefresh() {
            post(stage::onNotifications);
        }

        @Override
        boolean isAvailable() {
            return mController != null && mController.getMetadata() != null;
        }

        @Override
        boolean isUrgent() {
            return mController != null && isPlaying(mController) && stage.controller.isLocked();
        }

        @Override
        void update() {
            final MediaMetadata data = mController == null ? null : mController.getMetadata();
            if (data == null) {
                return;
            }
            mTitle.setText(data.getDescription().getTitle());
            mArtist.setText(data.getDescription().getSubtitle());
            final Bitmap art = data.getDescription().getIconBitmap();
            if (art != null) {
                mArt.setImageBitmap(art);
            } else if (data.getDescription().getIconUri() != null) {
                mArt.setImageURI(data.getDescription().getIconUri());
            } else {
                mArt.setImageDrawable(Ui.round(Ui.CARD, 30));
            }
            mPlay.setImageResource(isPlaying(mController) ? R.drawable.ic_pause
                    : R.drawable.ic_play);
            tick();
        }

        @Override
        int tickMs() {
            return 1000;
        }

        @Override
        void tick() {
            final PlaybackState state = mController == null ? null
                    : mController.getPlaybackState();
            final MediaMetadata data = mController == null ? null : mController.getMetadata();
            if (state == null || data == null || mSeeking) {
                return;
            }
            final long duration = data.getLong(MediaMetadata.METADATA_KEY_DURATION);
            long at = state.getPosition();
            if (state.isActive()) {
                at += (long) ((SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime())
                        * state.getPlaybackSpeed());
            }
            mSeek.setVisibility(duration > 0 ? VISIBLE : INVISIBLE);
            mSeek.setMax((int) Math.max(1, duration));
            mSeek.setProgress((int) Math.max(0, Math.min(at, duration)));
            mTime.setText(duration > 0 ? DateUtils.formatElapsedTime(Math.max(0, at) / 1000) + " / "
                    + DateUtils.formatElapsedTime(duration / 1000) : "");
        }
    }

    static class Notifications extends Card {
        private String mShown = "";
        private String mExpanded;
        private final ScrollView mScroll;
        private final LinearLayout mList;

        Notifications(Context context, RearStage stage) {
            super(context, stage, NOTIFICATIONS);
            body.setGravity(Gravity.TOP);
            title(R.string.card_notifications);
            mScroll = Ui.scroll(context);
            mList = Ui.box(context, true, Gravity.TOP);
            mScroll.addView(mList);
            list(mScroll);
        }

        @Override
        boolean keepsDrag(float dy) {
            return mScroll.canScrollVertically(dy < 0 ? 1 : -1);
        }

        @Override
        void update() {
            final List<StatusBarNotification> all = new ArrayList<>();
            final StringBuilder shown = new StringBuilder().append(hidesDetails()).append(mExpanded);
            for (StatusBarNotification sbn : RearListener.current()) {
                if (!RearListener.isMedia(sbn) && !RearListener.isCall(sbn) && all.size() < 12) {
                    all.add(sbn);
                    shown.append(sbn.getKey()).append(RearListener.title(sbn))
                            .append(RearListener.body(sbn));
                }
            }
            if (shown.toString().equals(mShown)) {
                return;
            }
            mShown = shown.toString();
            mList.removeAllViews();
            final Context c = getContext();
            if (all.isEmpty()) {
                final TextView none = Ui.text(c, 38, Ui.GREY, 400, 1);
                none.setText(R.string.no_notifications);
                none.setGravity(Gravity.CENTER);
                mList.addView(none, Ui.wide(130, 0));
            }
            for (StatusBarNotification sbn : all) {
                mList.addView(row(sbn), Ui.wide(0, 14));
            }
        }

        private View row(StatusBarNotification sbn) {
            final Context c = getContext();
            final boolean open = sbn.getKey().equals(mExpanded);
            final LinearLayout row = Ui.box(c, false, Gravity.TOP);
            row.setPadding(24, 22, 24, 22);
            row.setBackground(Ui.pressable(Ui.CARD, 34));
            final ImageView icon = new ImageView(c);
            try {
                icon.setImageDrawable(c.getPackageManager()
                        .getApplicationIcon(sbn.getPackageName()));
            } catch (PackageManager.NameNotFoundException e) {
                icon.setImageResource(R.drawable.ic_rear);
            }
            row.addView(icon, Ui.at(60, 60, 0, 0, 4, 20, 0));
            final LinearLayout words = Ui.box(c, true, Gravity.TOP);
            final TextView title = Ui.text(c, 34, Ui.WHITE, 600, open ? 3 : 1);
            final boolean hidden = hidesDetails();
            title.setText(hidden || RearListener.title(sbn) == null ? RearListener.app(c, sbn)
                    : RearListener.title(sbn));
            words.addView(title, Ui.wide(0, 6));
            final TextView text = Ui.text(c, 29, 0xFFC3C7CE, 400, open ? 30 : 2);
            text.setText(hidden ? c.getString(R.string.new_message) : RearListener.body(sbn));
            words.addView(text, Ui.wide(0, 0));
            if (open && !hidden) {
                final LinearLayout actions = Ui.box(c, false, Gravity.CENTER_VERTICAL);
                final Notification.Action[] all = sbn.getNotification().actions;
                for (int i = 0; all != null && i < Math.min(2, all.length); i++) {
                    final Notification.Action action = all[i];
                    if (action.title != null && action.getRemoteInputs() == null) {
                        actions.addView(Ui.chip(c, action.title.toString(), 0xFF2F333D, 26,
                                () -> send(action.actionIntent)), Ui.wrap(0, 0, 12, 0));
                    }
                }
                if (sbn.isClearable()) {
                    actions.addView(Ui.chip(c, c.getString(R.string.dismiss), 0xFF2F333D, 26,
                            () -> RearListener.dismiss(sbn)), Ui.wrap(0, 0, 0, 0));
                }
                words.addView(actions, Ui.wide(18, 0));
            }
            row.addView(words, Ui.at(0, LayoutParams.WRAP_CONTENT, 1, 0, 0, 0, 0));
            row.setOnClickListener(v -> {
                mExpanded = open ? null : sbn.getKey();
                refresh();
            });
            return row;
        }
    }

    /** Countdown, stopwatch and a focus session that keeps the phone quiet. */
    static class Timer extends Card {
        private static final int[] MINUTES = {1, 3, 5, 10, 15, 30};
        private final TextView mBig;
        private final GridLayout mChoices;
        private final LinearLayout mButtons;
        private int mState = -1;

        Timer(Context context, RearStage stage) {
            super(context, stage, TIMER);
            TimerEngine.get(context).card = this;
            title(R.string.card_timer);
            mBig = Ui.text(context, 112, Ui.WHITE, 600, 1);
            mBig.setFontFeatureSettings("tnum");
            mBig.setGravity(Gravity.CENTER);
            body.addView(mBig, Ui.wide(0, 14));
            mChoices = new GridLayout(context);
            mChoices.setColumnCount(3);
            for (int minutes : MINUTES) {
                add(context.getString(R.string.minutes, minutes), 0xFF2B2E37,
                        () -> TimerEngine.get(context).start(minutes * 60_000L, false));
            }
            add(context.getString(R.string.stopwatch), 0xFF214A35,
                    () -> TimerEngine.get(context).startStopwatch());
            add(context.getString(R.string.focus), 0xFF4A3121,
                    () -> TimerEngine.get(context).start(25 * 60_000L, true));
            body.addView(mChoices, Ui.wide(0, 0));
            mButtons = Ui.box(context, false, Gravity.CENTER);
            body.addView(mButtons, Ui.wide(0, 0));
        }

        private void add(String label, int color, Runnable action) {
            final TextView chip = Ui.chip(getContext(), label, color, 30, () -> {
                action.run();
                refresh();
            });
            final GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 164;
            lp.setMargins(6, 5, 6, 5);
            mChoices.addView(chip, lp);
        }

        @Override
        boolean isUrgent() {
            return TimerEngine.get(getContext()).state != TimerEngine.IDLE;
        }

        @Override
        int tickMs() {
            return 100;
        }

        @Override
        void tick() {
            final TimerEngine engine = TimerEngine.get(getContext());
            final long shown = engine.shown();
            if (engine.state == TimerEngine.IDLE) {
                mBig.setText("0:00");
            } else if (engine.stopwatch) {
                mBig.setText(DateUtils.formatElapsedTime(shown / 1000) + "." + shown / 100 % 10);
            } else {
                mBig.setText(DateUtils.formatElapsedTime((shown + 999) / 1000));
            }
            mBig.setTextColor(engine.state == TimerEngine.RINGING
                    && SystemClock.uptimeMillis() / 400 % 2 == 0 ? Ui.ORANGE : Ui.WHITE);
        }

        @Override
        void update() {
            tick();
            final TimerEngine engine = TimerEngine.get(getContext());
            if (engine.state == mState) {
                return;
            }
            mState = engine.state;
            mChoices.setVisibility(mState == TimerEngine.IDLE ? VISIBLE : GONE);
            mButtons.setVisibility(mState == TimerEngine.IDLE ? GONE : VISIBLE);
            mButtons.removeAllViews();
            if (mState == TimerEngine.RUNNING || mState == TimerEngine.PAUSED) {
                final boolean running = mState == TimerEngine.RUNNING;
                final ImageView toggle = Ui.button(getContext(),
                        running ? R.drawable.ic_pause : R.drawable.ic_play, Ui.BLUE, 124,
                        running ? R.string.pause : R.string.resume, engine::toggle);
                ((LinearLayout.LayoutParams) toggle.getLayoutParams()).rightMargin = 60;
                mButtons.addView(toggle);
            }
            if (mState != TimerEngine.IDLE) {
                mButtons.addView(Ui.button(getContext(), R.drawable.ic_stop, Ui.RED, 124,
                        R.string.stop, engine::stop));
            }
        }
    }

    /** Notes and pictures that were sent here with Share. */
    static class Pinned extends Card {
        private static final int PAPER_EDGE = 22;
        private static final int PAPER_RADIUS = 68;
        private int mIndex;
        private float mDownX;

        Pinned(Context context, RearStage stage) {
            super(context, stage, PINS);
            body.setPadding(16, PAPER_EDGE, 38, PAPER_EDGE);
        }

        @Override
        void update() {
            body.removeAllViews();
            final Context c = getContext();
            final List<Pins.Pin> pins = Pins.all(c);
            if (pins.isEmpty()) {
                title(R.string.card_pins);
                message(R.string.pins_hint);
                return;
            }
            if (hidesDetails()) {
                title(R.string.card_pins);
                message(R.string.unlock_first);
                return;
            }
            mIndex = Math.floorMod(mIndex, pins.size());
            final Pins.Pin pin = pins.get(mIndex);
            final FrameLayout paper = new FrameLayout(c);
            rounded(paper, PAPER_RADIUS);
            if (pin.image != null) {
                final ImageView image = new ImageView(c);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setImageBitmap(Pins.bitmap(c, pin));
                paper.setBackgroundColor(0xFF000000);
                paper.addView(image, new LayoutParams(LayoutParams.MATCH_PARENT,
                        LayoutParams.MATCH_PARENT));
            } else {
                paper.setBackgroundColor(Pins.PAPER[Math.floorMod(pin.color, Pins.PAPER.length)]);
                final int size = pin.text.length() < 24 ? 60 : pin.text.length() < 80 ? 44 : 32;
                final TextView text = Ui.text(c, size, 0xFF2A2417, 500, 14);
                text.setText(pin.text);
                text.setPadding(40, 38, 40, 104);
                paper.addView(text);
            }
            final LinearLayout tools = Ui.box(c, false, Gravity.CENTER_VERTICAL);
            if (pins.size() > 1) {
                final TextView count = Ui.text(c, 26, 0xFFFFFFFF, 600, 1);
                count.setText((mIndex + 1) + " / " + pins.size());
                count.setPadding(22, 14, 22, 14);
                count.setBackground(Ui.round(0x99000000, 30));
                tools.addView(count, Ui.wrap(0, 0, 14, 0));
            }
            tools.addView(Ui.button(c, R.drawable.ic_close, 0x99000000, 72, R.string.pin_delete,
                    () -> {
                        Pins.remove(c, pin);
                        refresh();
                    }));
            final LayoutParams corner = new LayoutParams(LayoutParams.WRAP_CONTENT,
                    LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.RIGHT);
            // The button of 72 pixels has the same centre as the corner of the paper.
            corner.setMargins(0, 0, PAPER_RADIUS - 36, PAPER_RADIUS - 36);
            paper.addView(tools, corner);
            paper.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    mDownX = e.getX();
                } else if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP
                        && Math.abs(e.getX() - mDownX) > 90) {
                    mIndex += e.getX() < mDownX ? 1 : -1;
                    refresh();
                }
                return true;
            });
            body.addView(paper, Ui.at(LayoutParams.MATCH_PARENT, 0, 1, 0, 0, 0, 0));
        }
    }

    static class Quick extends Card {
        private final CameraManager mCameras;
        private final GridLayout mGrid;
        private final SeekBar mBrightness;
        private String mTorchId;
        private boolean mTorch;

        Quick(Context context, RearStage stage) {
            super(context, stage, QUICK);
            mCameras = context.getSystemService(CameraManager.class);
            title(R.string.card_quick);
            mGrid = new GridLayout(context);
            mGrid.setColumnCount(4);
            body.addView(mGrid, Ui.wide(0, 18));
            mBrightness = new SeekBar(context);
            mBrightness.setMax(1000);
            mBrightness.setPadding(20, 16, 20, 16);
            mBrightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                    if (user) {
                        final float value = Math.max(0.004f, progress / 1000f);
                        stage.controller.setBrightness(value * value);
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar bar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar bar) {
                }
            });
            final TextView label = Ui.text(context, 26, Ui.GREY, 500, 1);
            label.setText(R.string.rear_brightness);
            body.addView(label, Ui.wide(0, 4));
            body.addView(mBrightness, Ui.wide(0, 0));
            try {
                for (String id : mCameras.getCameraIdList()) {
                    final CameraCharacteristics info = mCameras.getCameraCharacteristics(id);
                    if (Boolean.TRUE.equals(info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                        mTorchId = id;
                        break;
                    }
                }
                mCameras.registerTorchCallback(new CameraManager.TorchCallback() {
                    @Override
                    public void onTorchModeChanged(String id, boolean enabled) {
                        if (id.equals(mTorchId)) {
                            mTorch = enabled;
                            refresh();
                        }
                    }
                }, stage.controller.main);
            } catch (CameraAccessException | RuntimeException e) {
                Log.w(RearController.TAG, "No flash", e);
            }
        }

        private void add(int icon, int label, boolean on, Runnable action) {
            final Context c = getContext();
            final LinearLayout cell = Ui.box(c, true, Gravity.CENTER_HORIZONTAL);
            cell.addView(Ui.button(c, icon, on ? Ui.BLUE : Ui.CARD, 104, label, () -> {
                stage.controller.tick();
                action.run();
                refresh();
            }));
            final TextView text = Ui.text(c, 22, Ui.GREY, 500, 1);
            text.setText(label);
            text.setGravity(Gravity.CENTER);
            cell.addView(text, Ui.wide(8, 0));
            final GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 134;
            lp.setMargins(0, 0, 0, 16);
            mGrid.addView(cell, lp);
        }

        private void toggle(String key, boolean fallback) {
            Prefs.get(getContext()).edit()
                    .putBoolean(key, !Prefs.is(getContext(), key, fallback)).apply();
        }

        @Override
        void update() {
            final Context c = getContext();
            final NotificationManager notifications = c.getSystemService(NotificationManager.class);
            final AudioManager audio = c.getSystemService(AudioManager.class);
            mGrid.removeAllViews();
            add(R.drawable.ic_torch, R.string.quick_torch, mTorch, () -> {
                try {
                    if (mTorchId != null) {
                        mCameras.setTorchMode(mTorchId, !mTorch);
                    }
                } catch (CameraAccessException | RuntimeException e) {
                    Log.w(RearController.TAG, "The flash is in use", e);
                }
            });
            add(R.drawable.ic_camera, R.string.quick_camera, false, stage::openCamera);
            final boolean quiet = notifications.getCurrentInterruptionFilter()
                    != NotificationManager.INTERRUPTION_FILTER_ALL;
            add(R.drawable.ic_dnd, R.string.quick_dnd, quiet, () ->
                    notifications.setInterruptionFilter(quiet
                            ? NotificationManager.INTERRUPTION_FILTER_ALL
                            : NotificationManager.INTERRUPTION_FILTER_PRIORITY));
            final boolean silent = audio.getRingerModeInternal() != AudioManager.RINGER_MODE_NORMAL;
            add(R.drawable.ic_silent, R.string.quick_silent, silent, () ->
                    audio.setRingerModeInternal(silent ? AudioManager.RINGER_MODE_NORMAL
                            : AudioManager.RINGER_MODE_VIBRATE));
            add(R.drawable.ic_stealth, R.string.quick_stealth, Prefs.is(c, Prefs.STEALTH, false),
                    () -> toggle(Prefs.STEALTH, false));
            final boolean always = Prefs.sleep(c) == Prefs.SLEEP_ALWAYS;
            add(R.drawable.ic_always, R.string.quick_always, always, () ->
                    Prefs.get(c).edit().putInt(Prefs.SLEEP, always ? Prefs.SLEEP_WAKE
                            : Prefs.SLEEP_ALWAYS).apply());
            add(R.drawable.ic_timer, R.string.card_timer, false, () -> stage.openDeck(TIMER));
            add(R.drawable.ic_power, R.string.quick_off, false, stage.controller::sleep);
            final float now = c.getSystemService(DisplayManager.class)
                    .getBrightness(stage.controller.displayId());
            if (now >= 0 && !mBrightness.isPressed()) {
                mBrightness.setProgress((int) (Math.sqrt(now) * 1000));
            }
        }
    }

    static class Agenda extends Card {
        Agenda(Context context, RearStage stage) {
            super(context, stage, AGENDA);
        }

        @Override
        void update() {
            body.removeAllViews();
            final Context c = getContext();
            final RearState state = RearState.get(c);
            final Date now = new Date();
            final TextView day = Ui.text(c, 52, Ui.WHITE, 700, 1);
            day.setText(RearState.date(now, "MMMdEEE"));
            body.addView(day, Ui.wide(0, 4));
            final TextView lunar = Ui.text(c, 28, Ui.GREY, 500, 1);
            lunar.setText(RearState.lunar(now));
            body.addView(lunar, Ui.wide(0, 18));
            line(R.string.next_event, state.nextEvent == null ? c.getString(R.string.nothing_soon)
                    : hidesDetails() ? state.time(new Date(state.nextEventAt))
                    : state.time(new Date(state.nextEventAt)) + "  " + state.nextEvent);
            line(R.string.next_alarm, state.nextAlarm == null ? c.getString(R.string.not_set)
                    : state.nextAlarm);
            line(R.string.steps_today, c.getString(R.string.steps_count, state.steps));
        }

        private void line(int label, String value) {
            final Context c = getContext();
            final LinearLayout box = Ui.box(c, true, Gravity.CENTER_VERTICAL);
            box.setPadding(28, 12, 28, 12);
            box.setBackground(Ui.round(Ui.CARD, 30));
            final TextView name = Ui.text(c, 24, Ui.GREY, 500, 1);
            name.setText(label);
            box.addView(name, Ui.wide(0, 2));
            final TextView text = Ui.text(c, 34, Ui.WHITE, 600, 1);
            text.setText(value);
            box.addView(text, Ui.wide(0, 0));
            body.addView(box, Ui.wide(0, 10));
        }
    }

    static class Battery extends Card {
        private final TextView mLevel;
        private final TextView mDetails;
        private final ProgressBar mBar;

        Battery(Context context, RearStage stage) {
            super(context, stage, BATTERY);
            title(R.string.card_battery);
            mLevel = Ui.text(context, 150, Ui.WHITE, 700, 1);
            body.addView(mLevel, Ui.wide(0, 14));
            mBar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            mBar.setMax(100);
            body.addView(mBar, Ui.at(LayoutParams.MATCH_PARENT, 34, 0, 0, 0, 0, 22));
            mDetails = Ui.text(context, 34, 0xFFC3C7CE, 500, 3);
            mDetails.setLineSpacing(10, 1);
            body.addView(mDetails, Ui.wide(0, 0));
        }

        @Override
        int tickMs() {
            return 2000;
        }

        @Override
        void tick() {
            refresh();
        }

        @Override
        void update() {
            final Context c = getContext();
            final RearState state = RearState.get(c);
            final BatteryManager manager = c.getSystemService(BatteryManager.class);
            mLevel.setText(Face.percent(Math.max(0, state.battery)));
            mBar.setProgress(state.battery);
            mBar.setProgressTintList(android.content.res.ColorStateList.valueOf(
                    state.battery <= 20 && !state.charging ? Ui.RED : Ui.GREEN));
            final Intent sticky = c.registerReceiver(null,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            final float volts = sticky == null ? 0
                    : sticky.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f;
            final float degrees = sticky == null ? 0
                    : sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            final float watts = Math.abs(volts
                    * manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) / 1e6f);
            final long left = state.charging ? manager.computeChargeTimeRemaining() : -1;
            mDetails.setText(c.getString(state.charging ? R.string.battery_in : R.string.battery_out,
                    watts, degrees) + (left > 0 ? "\n" + c.getString(R.string.battery_full_in,
                    DateUtils.formatElapsedTime(left / 1000)) : ""));
        }
    }

    /** Any home screen widget. */
    static class Widgets extends Card {
        static final int HOST = 0x5EA2;
        static final String IDS = "widget_ids";
        private AppWidgetHost mHost;
        private String mShown;
        private int mIndex;
        private float mDownX;
        private float mDownY;

        Widgets(Context context, RearStage stage) {
            super(context, stage, WIDGETS);
            body.setPadding(12, 22, 38, 22);
        }

        static List<Integer> ids(Context context) {
            final List<Integer> ids = new ArrayList<>();
            for (String id : new TreeSet<>(Prefs.get(context).getStringSet(IDS, Set.of()))) {
                ids.add(Integer.parseInt(id));
            }
            return ids;
        }

        @Override
        boolean isAvailable() {
            return !ids(getContext()).isEmpty();
        }

        @Override
        void setActive(boolean active) {
            super.setActive(active);
            try {
                if (active) {
                    if (mHost == null) {
                        mHost = new AppWidgetHost(getContext(), HOST);
                    }
                    mHost.startListening();
                } else if (mHost != null) {
                    mHost.stopListening();
                }
            } catch (RuntimeException e) {
                Log.w(RearController.TAG, "Cannot follow the widgets", e);
            }
        }

        @Override
        void update() {
            final Context c = getContext();
            final List<Integer> ids = ids(c);
            final boolean locked = stage.controller.isLocked();
            final String shown = ids + ":" + mIndex + locked;
            if (shown.equals(mShown) || ids.isEmpty()) {
                return;
            }
            mShown = shown;
            body.removeAllViews();
            if (locked) {
                title(R.string.card_widgets);
                message(R.string.unlock_first);
                return;
            }
            if (mHost == null) {
                mHost = new AppWidgetHost(c, HOST);
            }
            mIndex = Math.floorMod(mIndex, ids.size());
            final int id = ids.get(mIndex);
            final AppWidgetProviderInfo info = AppWidgetManager.getInstance(c).getAppWidgetInfo(id);
            if (info == null) {
                message(R.string.widget_gone);
                return;
            }
            final AppWidgetHostView view = mHost.createView(c, id, info);
            final float density = getResources().getDisplayMetrics().density;
            view.updateAppWidgetSize(new Bundle(), List.of(
                    new android.util.SizeF(558 / density, 528 / density)));
            rounded(view, 68);
            body.addView(view, Ui.at(LayoutParams.MATCH_PARENT, 0, 1, 0, 0, 0, 0));
        }

        @Override
        public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                mDownX = e.getX();
                mDownY = e.getY();
            }
            return Math.abs(e.getX() - mDownX) > 60
                    && Math.abs(e.getX() - mDownX) > Math.abs(e.getY() - mDownY);
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP
                    && Math.abs(e.getX() - mDownX) > 90) {
                mIndex += e.getX() < mDownX ? 1 : -1;
                refresh();
            }
            return true;
        }
    }

    /** Apps that the user allowed on the rear screen. */
    static class Apps extends Card {
        private static final String CAMERA = "org.lineageos.aperture";
        private String mShown;
        private final ScrollView mScroll;
        private final GridLayout mGrid;

        Apps(Context context, RearStage stage) {
            super(context, stage, APPS);
            body.setGravity(Gravity.TOP);
            title(R.string.card_apps);
            mScroll = Ui.scroll(context);
            mGrid = new GridLayout(context);
            mGrid.setColumnCount(4);
            mScroll.addView(mGrid);
            list(mScroll);
        }

        @Override
        boolean keepsDrag(float dy) {
            return mScroll.canScrollVertically(dy < 0 ? 1 : -1);
        }

        @Override
        void update() {
            final Context c = getContext();
            final PackageManager pm = c.getPackageManager();
            final Set<String> chosen = new TreeSet<>(
                    Prefs.get(c).getStringSet(Prefs.REAR_APPS, defaults(c)));
            final String shown = chosen + "" + stage.controller.isLocked();
            if (shown.equals(mShown)) {
                return;
            }
            mShown = shown;
            mGrid.removeAllViews();
            for (String name : chosen) {
                final Intent intent = pm.getLaunchIntentForPackage(name);
                if (intent == null) {
                    continue;
                }
                final LinearLayout cell = Ui.box(c, true, Gravity.CENTER_HORIZONTAL);
                final ImageView icon = new ImageView(c);
                final TextView label = Ui.text(c, 22, Ui.GREY, 500, 1);
                try {
                    icon.setImageDrawable(pm.getApplicationIcon(name));
                    label.setText(pm.getApplicationLabel(pm.getApplicationInfo(name, 0)));
                } catch (PackageManager.NameNotFoundException e) {
                    continue;
                }
                cell.addView(icon, Ui.at(100, 100, 0, 0, 0, 0, 10));
                label.setGravity(Gravity.CENTER);
                cell.addView(label, Ui.wide(0, 0));
                cell.setAlpha(stage.controller.isLocked() && !CAMERA.equals(name) ? 0.4f : 1);
                cell.setOnClickListener(v -> {
                    if (CAMERA.equals(name)) {
                        // Its finder would be a narrow strip here. Ours is made for this screen.
                        stage.openCamera();
                    } else if (stage.controller.isLocked()) {
                        android.widget.Toast.makeText(c, R.string.unlock_first,
                                android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        stage.controller.launch(intent);
                    }
                });
                final GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                lp.width = 134;
                lp.setMargins(0, 8, 0, 18);
                mGrid.addView(cell, lp);
            }
        }

        static Set<String> defaults(Context c) {
            final Set<String> found = new TreeSet<>();
            for (String name : List.of("org.lineageos.aperture", "com.android.deskclock",
                    "org.lineageos.twelve", "org.lineageos.etar", "com.android.calculator2",
                    "org.lineageos.recorder", "com.android.dialer", "org.lineageos.glimpse")) {
                if (c.getPackageManager().getLaunchIntentForPackage(name) != null) {
                    found.add(name);
                }
            }
            return found;
        }
    }

    static class GameCard extends Card {
        private Games.Game mGame;
        private String mShown;

        GameCard(Context context, RearStage stage) {
            super(context, stage, GAMES);
        }

        @Override
        boolean keepsDrag(float dy) {
            return mGame != null;
        }

        @Override
        void setActive(boolean active) {
            super.setActive(active);
            if (mGame != null) {
                if (active) {
                    mGame.resume();
                } else {
                    leave();
                }
            }
        }

        private void leave() {
            if (mGame != null) {
                mGame.pause();
                removeView(mGame);
                mGame = null;
                body.setVisibility(VISIBLE);
                refresh();
            }
        }

        private void play(Games.Game game) {
            mGame = game;
            body.setVisibility(INVISIBLE);
            addView(game, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            game.resume();
        }

        @Override
        void update() {
            final Context c = getContext();
            final StringBuilder shown = new StringBuilder();
            for (String key : List.of("snake", "runner", "bricks")) {
                shown.append(Prefs.get(c).getInt("best_" + key, 0)).append('/');
            }
            // Rebuilding the list under a finger would swallow the tap.
            if (mGame != null || shown.toString().equals(mShown)) {
                return;
            }
            mShown = shown.toString();
            body.removeAllViews();
            title(R.string.card_games);
            entry(R.string.game_snake, "snake", 0xFF214A35, () -> new Games.Snake(c, this::leave));
            entry(R.string.game_runner, "runner", 0xFF4A3121,
                    () -> new Games.Runner(c, this::leave));
            entry(R.string.game_bricks, "bricks", 0xFF22365C,
                    () -> new Games.Bricks(c, this::leave));
        }

        private void entry(int name, String key, int color,
                java.util.function.Supplier<Games.Game> game) {
            final Context c = getContext();
            final LinearLayout row = Ui.box(c, false, Gravity.CENTER_VERTICAL);
            row.setPadding(34, 28, 34, 28);
            row.setBackground(Ui.pressable(color, 36));
            final TextView label = Ui.text(c, 42, Ui.WHITE, 700, 1);
            label.setText(name);
            row.addView(label);
            row.addView(Ui.space(c));
            final TextView best = Ui.text(c, 28, 0xCCFFFFFF, 500, 1);
            best.setText(c.getString(R.string.game_best, Prefs.get(c).getInt("best_" + key, 0)));
            row.addView(best);
            row.setOnClickListener(v -> play(game.get()));
            body.addView(row, Ui.wide(0, 16));
        }
    }
}
