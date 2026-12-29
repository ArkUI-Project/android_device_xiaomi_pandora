/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;
import android.view.Display;

/**
 * Keeps the GPU off its lowest clocks while the front display is on.
 *
 * On its own the GPU starts every animation at 160 MHz and needs several frames to speed up. The
 * blurs of the panels and of the home screen miss their time until then: about one frame in eight.
 * The stock framework asks the performance service of the vendor for more in such moments, which
 * this framework knows nothing of. The floor costs little, since an idle GPU is powered down
 * regardless of it.
 */
final class GpuFloor implements DisplayManager.DisplayListener {

    /** Level 11 of 18 is 422 MHz. Higher ones brought nothing more. */
    private static final int LEVEL = 11;

    private static final String INTERFACE = "vendor.qti.hardware.perf2.IPerf";
    private static final int PERF_LOCK_ACQUIRE = IBinder.FIRST_CALL_TRANSACTION + 10;
    private static final int PERF_LOCK_RELEASE = IBinder.FIRST_CALL_TRANSACTION + 12;
    private static final int GPU_MIN_POWER_LEVEL = 0x42804000;

    /**
     * The service keeps an open-ended request even if the process behind it is gone, so it is
     * renewed instead.
     */
    private static final int DURATION_MS = 60_000;
    private static final int RENEW_MS = 50_000;

    private final DisplayManager mDisplays;
    private final Handler mHandler;
    private final Runnable mRenew = this::renew;
    private int mHandle;

    GpuFloor(Context context) {
        mDisplays = context.getSystemService(DisplayManager.class);
        final HandlerThread thread =
                new HandlerThread("GpuFloor", Process.THREAD_PRIORITY_DISPLAY);
        thread.start();
        mHandler = new Handler(thread.getLooper());
    }

    void start() {
        mDisplays.registerDisplayListener(this, mHandler);
        mHandler.post(this::update);
    }

    @Override
    public void onDisplayAdded(int displayId) {
    }

    @Override
    public void onDisplayRemoved(int displayId) {
    }

    @Override
    public void onDisplayChanged(int displayId) {
        if (displayId == Display.DEFAULT_DISPLAY) {
            update();
        }
    }

    private void update() {
        final Display front = mDisplays.getDisplay(Display.DEFAULT_DISPLAY);
        final boolean on = front != null && front.getState() == Display.STATE_ON;
        if (on == (mHandle > 0)) {
            return;
        }
        mHandler.removeCallbacks(mRenew);
        if (on) {
            renew();
        } else {
            release(mHandle);
            mHandle = 0;
        }
    }

    private void renew() {
        final int before = mHandle;
        // no earlier request, its duration and what it asks for
        mHandle = call(PERF_LOCK_ACQUIRE, 0, DURATION_MS, new int[] {GPU_MIN_POWER_LEVEL, LEVEL});
        release(before);
        if (mHandle > 0) {
            mHandler.postDelayed(mRenew, RENEW_MS);
        }
    }

    private static void release(int handle) {
        if (handle > 0) {
            call(PERF_LOCK_RELEASE, handle, -1, null);
        }
    }

    /** Returns the handle of a new request, or 0. */
    private static int call(int code, int handle, int duration, int[] request) {
        final IBinder service = ServiceManager.checkService(INTERFACE + "/default");
        if (service == null) {
            return 0;
        }
        final Parcel data = Parcel.obtain();
        final Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(INTERFACE);
            data.writeInt(handle);
            if (request != null) {
                data.writeInt(duration);
                data.writeIntArray(request);
            }
            data.writeIntArray(new int[] {Process.myTid(), Process.myPid()});
            service.transact(code, data, reply, 0);
            reply.readException();
            return request != null ? reply.readInt() : 0;
        } catch (RemoteException | RuntimeException e) {
            Log.w(RearController.TAG, "GPU floor: " + e);
            return 0;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
