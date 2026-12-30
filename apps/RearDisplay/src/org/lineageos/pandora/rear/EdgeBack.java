/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.hardware.input.InputManagerGlobal;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/** Right edge of the rear screen while an app runs there: inwards is back, and hold closes it. */
class EdgeBack extends View {

    static final int WIDTH = 30;
    private static final long HOLD_MS = 450;

    private final RearController mController;
    private float mDownX;
    private boolean mDone;
    private final Runnable mClose = () -> {
        mDone = true;
        close();
    };

    EdgeBack(Context context, RearController controller) {
        super(context);
        mController = controller;
    }

    private void close() {
        mController.tick();
        mController.closeApps();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final float moved = mDownX - event.getRawX();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_OUTSIDE:
                // Not for us, but it tells that the app is in use.
                mController.touched();
                break;
            case MotionEvent.ACTION_DOWN:
                mController.touched();
                mDownX = event.getRawX();
                mDone = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (moved > 70 && !mDone && !getHandler().hasCallbacks(mClose)) {
                    postDelayed(mClose, HOLD_MS);
                } else if (moved < 40) {
                    removeCallbacks(mClose);
                }
                break;
            case MotionEvent.ACTION_UP:
                removeCallbacks(mClose);
                if (moved > 70 && !mDone) {
                    key(KeyEvent.ACTION_DOWN);
                    key(KeyEvent.ACTION_UP);
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mClose);
                break;
            default:
        }
        return true;
    }

    private void key(int action) {
        final long now = SystemClock.uptimeMillis();
        final KeyEvent event = new KeyEvent(now, now, action, KeyEvent.KEYCODE_BACK, 0, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM
                        | KeyEvent.FLAG_VIRTUAL_HARD_KEY, InputDevice.SOURCE_KEYBOARD);
        ((InputEvent) event).setDisplayId(mController.displayId());
        InputManagerGlobal.getInstance().injectInputEvent(event, 0 /* async */);
    }
}
