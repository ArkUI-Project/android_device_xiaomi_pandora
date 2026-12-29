/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Sent once per start of the phone. The page itself is created in {@link RearApplication}. */
public class StartReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        RearState.get(context).startSteps();
        CallAudioWarmup.start(context);
    }
}
