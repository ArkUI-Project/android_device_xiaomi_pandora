/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.media.AudioManager;
import android.os.SystemClock;
import android.telecom.TelecomManager;
import android.util.Log;

/**
 * Opens the way of a phone call to the modem once after the start of the phone and closes it again.
 * With a generic system the first call after a start was at times silent in both directions.
 */
final class CallAudioWarmup {

    private static final String TAG = "PandoraCallAudio";
    /** Telephony and the audio service are busy with their own start until then. */
    private static final long START_DELAY_MS = 10_000;
    private static final long OPEN_MS = 4_000;
    private static final long STEP_MS = 100;
    private static final String SESSION =
            "vsid=297816064;call_type=UNKNOWN;crs_call=false;call_state=";
    private static final String INACTIVE = "1";
    private static final String ACTIVE = "2";

    private CallAudioWarmup() {}

    static void start(Context context) {
        final Context app = context.getApplicationContext();
        final Thread thread = new Thread(() -> run(app), "call-audio-warmup");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run(Context context) {
        SystemClock.sleep(START_DELAY_MS);
        final AudioManager audio = context.getSystemService(AudioManager.class);
        final TelecomManager telecom = context.getSystemService(TelecomManager.class);
        if (telecom.isInCall() || audio.getMode() != AudioManager.MODE_NORMAL
                || audio.isMusicActive()) {
            Log.i(TAG, "audio is in use, nothing done");
            return;
        }
        boolean call = false;
        try {
            audio.setMode(AudioManager.MODE_IN_CALL);
            SystemClock.sleep(3 * STEP_MS);
            call = telecom.isInCall();
            if (!call) audio.setParameters(SESSION + ACTIVE);
            for (long t = 0; t < OPEN_MS && !call; t += STEP_MS) {
                SystemClock.sleep(STEP_MS);
                call = telecom.isInCall();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "warm-up failed", e);
        } finally {
            // A call that has come in meanwhile uses the same session, so it stays open for it.
            if (!call) audio.setParameters(SESSION + INACTIVE);
            audio.setMode(AudioManager.MODE_NORMAL);
        }
        Log.i(TAG, call ? "left to a call" : "done");
    }
}
