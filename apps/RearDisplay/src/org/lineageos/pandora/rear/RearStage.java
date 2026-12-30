/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.service.notification.StatusBarNotification;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The rear page: the face, above it the short message of a new notification and the cards.
 *
 * Pull down from the top for the cards, up from the bottom to leave them; swipe to the right for
 * the camera; hold to change the face; tap twice to switch the screen off.
 */
class RearStage extends FrameLayout implements RearListener.Listener {

    private static final long POPUP_MS = 8_000;
    private static final int TOP = 84;
    private static final int BOTTOM = 70;
    /** The face as it is shown in the editor: smaller, and concentric with the screen's corner. */
    private static final float EDIT_SCALE = 0.76f;
    private static final int EDIT_GAP = 20;
    /** Background, accent and text colours for a quick change on the screen itself. */
    static final int[][] PALETTES = {
            {0xFF000000, 0xFFFF6A00, 0xFFFFFFFF}, {0xFF0E1C3F, 0xFF4571D9, 0xFFF2F6FF},
            {0xFF0B2B1C, 0xFF4EA666, 0xFFEFFBF2}, {0xFF25143F, 0xFF8F67E0, 0xFFF6F0FF},
            {0xFF3B1706, 0xFFEF7C25, 0xFFFFF3E4}, {0xFFE8542B, 0xFF2A0F06, 0xFFFFF3E4},
            {0xFFF3EFE6, 0xFFD6453D, 0xFF1E1B16}, {0xFF07303A, 0xFFFF7A3D, 0xFFE9FBFF},
            {0xFFFFC9D9, 0xFFE0457B, 0xFF4A1328}, {0xFFFFD9A8, 0xFFE07A2F, 0xFF4A2E1A}};

    final RearController controller;
    private final Page mPage;
    private final FaceView mFace;
    private final CardDeck mDeck;
    private final LinearLayout mPopup;
    private final LinearLayout mEditor;
    private final TextView mName;
    private final Runnable mHidePopup = this::hidePopup;

    private List<FaceConfig> mFaces;
    private int mIndex;
    private boolean mEditing;
    private boolean mOn;

    RearStage(Context context, RearController controller) {
        super(context);
        this.controller = controller;
        setBackgroundColor(Color.BLACK);
        setClipChildren(false);
        mPage = new Page(context);
        addView(mPage, new LayoutParams(Face.W, Face.H, Gravity.TOP | Gravity.LEFT));
        mFace = new FaceView(context, false);
        mPage.addView(mFace, new LayoutParams(Face.W, Face.H));
        mFace.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        Ui.concentric(EDIT_GAP) / EDIT_SCALE);
            }
        });

        mEditor = Ui.box(context, false, Gravity.CENTER_VERTICAL);
        mName = Ui.text(context, 26, Ui.WHITE, 600, 2);
        mEditor.addView(mName, Ui.at(0, LayoutParams.WRAP_CONTENT, 1, 8, 0, 8, 0));
        mEditor.addView(Ui.chip(context, context.getString(R.string.edit_style), 0xFF2B2E37, 28,
                () -> change(true)), Ui.wrap(8, 0, 0, 0));
        mEditor.addView(Ui.chip(context, context.getString(R.string.edit_color), 0xFF2B2E37, 28,
                () -> change(false)), Ui.wrap(12, 0, 0, 0));
        mEditor.addView(Ui.chip(context, context.getString(R.string.edit_use), Ui.BLUE, 28,
                () -> edit(false)), Ui.wrap(12, 0, 0, 0));
        mEditor.setVisibility(GONE);
        final LayoutParams bar = new LayoutParams(Face.W - Face.COVER - 52, 84,
                Gravity.BOTTOM | Gravity.RIGHT);
        bar.rightMargin = 32;
        bar.bottomMargin = 22;
        mPage.addView(mEditor, bar);

        mDeck = new CardDeck(context, this);
        mPage.addView(mDeck, new LayoutParams(Face.W, Face.H));

        mPopup = Ui.box(context, true, Gravity.CENTER_VERTICAL);
        mPopup.setBackground(Ui.pressable(0xFF181A20, Ui.concentric(20)));
        mPopup.setPadding(42, 36, 42, 36);
        mPopup.setVisibility(GONE);
        mPopup.setOnClickListener(v -> {
            hidePopup();
            openDeck(Cards.NOTIFICATIONS);
        });
        final LayoutParams popup = new LayoutParams(Face.W - Face.COVER - 40,
                LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        popup.rightMargin = 20;
        mPage.addView(mPopup, popup);
        loadFaces();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        RearListener.sListener = this;
        mDeck.refresh();
    }

    @Override
    protected void onDetachedFromWindow() {
        RearListener.sListener = null;
        mFace.release();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        // Usually the display itself is turned. If that did not work, the page turns.
        final boolean upright = h > w;
        final boolean down = Prefs.is(getContext(), Prefs.UPSIDE_DOWN, false);
        mPage.setPivotX(0);
        mPage.setPivotY(0);
        mPage.setRotation(upright ? down ? -90 : 90 : 0);
        mPage.setTranslationX(upright && !down ? w : 0);
        mPage.setTranslationY(upright && down ? h : 0);
    }

    private void loadFaces() {
        mFaces = Prefs.faces(getContext());
        mIndex = Prefs.currentIndex(getContext(), mFaces);
        mFace.setFace(mFaces.get(mIndex));
    }

    void onSettingChanged(String key) {
        if ((Prefs.FACES.equals(key) || Prefs.CURRENT.equals(key)) && !mEditing) {
            loadFaces();
        }
        mDeck.refresh();
    }

    void setPower(boolean on, boolean dozing) {
        mOn = on;
        mFace.setDozing(dozing);
        mFace.setRunning(on && !mDeck.isOpen());
        mDeck.setRunning(on);
        if (!on) {
            leave();
        }
    }

    /** The sleeping phone gets few thin lines from the face, not its whole picture. */
    boolean hasStandby() {
        return mFace.face() != null && mFace.face().hasStandby();
    }

    /** For the time in which the panel sleeps but is not off. */
    void setBlack(boolean black) {
        setForeground(black ? new android.graphics.drawable.ColorDrawable(0xFF000000) : null);
    }

    /** Only the face is there. */
    boolean isAtRest() {
        return !mDeck.isOpen() && !mEditing;
    }

    boolean isEditing() {
        return mEditing;
    }

    boolean isBusy(long unused) {
        return mDeck.isBusy(unused);
    }

    /** Nobody uses the screen any more: back to the face. */
    void rest() {
        mDeck.leave(true);
        edit(false);
    }

    /** The same at once. */
    void leave() {
        mDeck.leave(false);
        hidePopup();
        edit(false);
    }

    void drawMinute() {
        mFace.onStateChanged();
    }

    void reset() {
        mDeck.close(false);
        hidePopup();
        if (mEditing) {
            edit(false);
        }
    }

    void openDeck(String key) {
        if (mEditing) {
            edit(false);
        }
        mDeck.open(key);
        mFace.setRunning(false);
    }

    void onDeckClosed() {
        mFace.setRunning(mOn);
    }

    // The editor

    private void edit(boolean editing) {
        if (mEditing == editing) {
            return;
        }
        mEditing = editing;
        if (editing) {
            controller.tick();
            controller.touched();
        } else {
            Prefs.saveFaces(getContext(), mFaces);
            Prefs.setCurrent(getContext(), mFaces.get(mIndex));
        }
        mFace.setClipToOutline(editing);
        mFace.setPivotX(Face.W);
        mFace.setPivotY(0);
        mFace.animate().scaleX(editing ? EDIT_SCALE : 1).scaleY(editing ? EDIT_SCALE : 1)
                .translationX(editing ? -EDIT_GAP : 0).translationY(editing ? EDIT_GAP : 0)
                .setDuration(220).start();
        mEditor.setVisibility(editing ? VISIBLE : GONE);
        showName();
    }

    private void showName() {
        mName.setText(getContext().getString(R.string.face_name,
                faceName(getContext(), mFaces.get(mIndex)), mIndex + 1, mFaces.size()));
    }

    static String faceName(Context context, FaceConfig face) {
        final String[] names = context.getResources().getStringArray(R.array.face_names);
        for (int i = 0; i < FaceConfig.TYPES.length; i++) {
            if (FaceConfig.TYPES[i].equals(face.type)) {
                return names[i];
            }
        }
        return names[0];
    }

    private void turn(int by) {
        mIndex = Math.floorMod(mIndex + by, mFaces.size());
        controller.tick();
        mFace.animate().alpha(0).translationX(-EDIT_GAP - by * 160).setDuration(120)
                .withEndAction(() -> {
                    mFace.setFace(mFaces.get(mIndex));
                    showName();
                    mFace.setTranslationX(-EDIT_GAP + by * 160);
                    mFace.animate().alpha(1).translationX(mEditing ? -EDIT_GAP : 0).setDuration(160)
                            .start();
                }).start();
    }

    private void change(boolean style) {
        final FaceConfig face = mFaces.get(mIndex);
        if (style) {
            if (FaceConfig.PHOTO.equals(face.type)) {
                face.effect = (face.effect + 1) % 4;
            } else if (styles(face.type) > 1) {
                face.style = (face.style + 1) % styles(face.type);
            } else {
                face.font = (face.font + 1) % FaceConfig.FONTS.length;
            }
        } else {
            int next = 0;
            for (int i = 0; i < PALETTES.length; i++) {
                if (PALETTES[i][0] == face.background && PALETTES[i][1] == face.accent) {
                    next = (i + 1) % PALETTES.length;
                }
            }
            face.background = PALETTES[next][0];
            face.accent = PALETTES[next][1];
            face.color = PALETTES[next][2];
        }
        mFace.setFace(face);
    }

    static int styles(String type) {
        switch (type) {
            case FaceConfig.ANALOG:
            case FaceConfig.PET: return 3;
            case FaceConfig.SIGNATURE: return 4;
            default: return 1;
        }
    }

    // Notifications

    @Override
    public void onNotifications() {
        mDeck.refresh();
    }

    @Override
    public void onArrived(StatusBarNotification sbn) {
        final Context context = getContext();
        if (RearListener.isCall(sbn)) {
            mDeck.refresh();
            if (controller.announce(45_000)) {
                openDeck(Cards.CALL);
            }
            return;
        }
        if (RearListener.isLive(sbn) || RearListener.isMedia(sbn)) {
            return;
        }
        if (!Prefs.is(context, Prefs.NOTIFICATIONS, true)
                || Prefs.is(context, Prefs.STEALTH, false) || !controller.isLocked()
                || mDeck.isOpen() || mEditing) {
            return;
        }
        mPopup.removeAllViews();
        final LinearLayout head = Ui.box(context, false, Gravity.CENTER_VERTICAL);
        final ImageView icon = new ImageView(context);
        try {
            icon.setImageDrawable(context.getPackageManager()
                    .getApplicationIcon(sbn.getPackageName()));
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            icon.setImageResource(R.drawable.ic_rear);
        }
        head.addView(icon, Ui.at(56, 56, 0, 0, 0, 18, 0));
        final TextView app = Ui.text(context, 30, Ui.GREY, 500, 1);
        app.setText(RearListener.app(context, sbn));
        head.addView(app);
        mPopup.addView(head, Ui.wide(0, 20));
        final boolean details = Prefs.is(context, Prefs.NOTIFICATION_DETAILS, false);
        final TextView title = Ui.text(context, 44, Ui.WHITE, 700, 2);
        title.setText(details && RearListener.title(sbn) != null ? RearListener.title(sbn)
                : context.getString(R.string.new_message));
        mPopup.addView(title, Ui.wide(0, 10));
        if (details && RearListener.body(sbn) != null) {
            final TextView body = Ui.text(context, 34, 0xFFD5D8DE, 400, 4);
            body.setText(RearListener.body(sbn));
            mPopup.addView(body, Ui.wide(4, 0));
        }
        mPopup.setVisibility(VISIBLE);
        mPopup.setAlpha(0);
        mPopup.setTranslationY(40);
        mPopup.animate().alpha(1).translationY(0).setDuration(220).start();
        removeCallbacks(mHidePopup);
        postDelayed(mHidePopup, POPUP_MS);
        if (!controller.announce(POPUP_MS)) {
            hidePopup();
        }
    }

    private void hidePopup() {
        removeCallbacks(mHidePopup);
        mPopup.setVisibility(GONE);
    }

    /** Takes the touches that are not for a card. */
    private final class Page extends FrameLayout {

        private final GestureDetector mGestures;
        private final Path mCorners = Ui.corners(Face.W, Face.H);
        private final Paint mBlack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float mDownX;
        private float mDownY;
        private boolean mUsed;

        Page(Context context) {
            super(context);
            mGestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onSingleTapUp(MotionEvent e) {
                    if (!mEditing && mFace.face() != null) {
                        mFace.face().onTap(e.getX(), e.getY());
                    }
                    return true;
                }

                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    if (!mEditing) {
                        controller.doubleTapped();
                    }
                    return true;
                }

                @Override
                public void onLongPress(MotionEvent e) {
                    if (!mUsed && !mDeck.isOpen()) {
                        mUsed = true;
                        edit(true);
                    }
                }
            });
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            canvas.drawPath(mCorners, mBlack);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            final int action = event.getActionMasked();
            // The end of the second tap must not light the screen that it has just switched.
            if (action == MotionEvent.ACTION_DOWN || controller.isLit()) {
                controller.touched();
            }
            if (action == MotionEvent.ACTION_DOWN) {
                mDeck.hold(true);
            }
            final boolean used = super.dispatchTouchEvent(event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                mDeck.hold(false);
            }
            return used;
        }

        private boolean inside(View view, MotionEvent e) {
            return view.getVisibility() == VISIBLE && e.getX() >= view.getLeft()
                    && e.getX() < view.getRight() && e.getY() >= view.getTop()
                    && e.getY() < view.getBottom();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                mDownX = e.getX();
                mDownY = e.getY();
                mUsed = false;
            }
            if (mDeck.isOpen()) {
                return mDownY > Face.H - BOTTOM && mDownY - e.getY() > 40;
            }
            return !inside(mPopup, e) && !inside(mEditor, e);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            final float dx = e.getX() - mDownX;
            final float dy = e.getY() - mDownY;
            if (mDeck.isOpen()) {
                if (dy < -90 && !mUsed) {
                    mUsed = true;
                    mDeck.close(true);
                }
                return true;
            }
            mGestures.onTouchEvent(e);
            if (mUsed || e.getActionMasked() != MotionEvent.ACTION_MOVE) {
                return true;
            }
            if (mEditing) {
                if (Math.abs(dx) > 90 && Math.abs(dx) > Math.abs(dy)) {
                    mUsed = true;
                    turn(dx < 0 ? 1 : -1);
                }
            } else if (mDownY < TOP && dy > 90) {
                mUsed = true;
                openDeck(null);
            } else if (dx > 170 && Math.abs(dy) < 90
                    && Prefs.is(getContext(), Prefs.CAMERA_SWIPE, true)) {
                mUsed = true;
                controller.tick();
                openCamera();
            } else if (dx < -170 && Math.abs(dy) < 90) {
                mUsed = true;
                openDeck(Cards.APPS);
            }
            return true;
        }
    }

    void openCamera() {
        controller.launch(new Intent(getContext(), RearCameraActivity.class));
    }
}
