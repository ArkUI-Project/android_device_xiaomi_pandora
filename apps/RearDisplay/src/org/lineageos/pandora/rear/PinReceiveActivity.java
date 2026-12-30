/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import java.io.IOException;

/** Share, or the menu over selected text, puts something on the rear screen. */
public class PinReceiveActivity extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        final Intent intent = getIntent();
        final Uri image = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (Intent.ACTION_PROCESS_TEXT.equals(intent.getAction())) {
            text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        }
        boolean done = false;
        try {
            if (image != null && !"file".equals(image.getScheme())) {
                Pins.addImage(this, image);
                done = true;
            } else if (text != null && text.length() > 0) {
                Pins.addText(this, text.toString().trim());
                done = true;
            }
        } catch (IOException | RuntimeException e) {
            Log.w(RearController.TAG, "Cannot pin this", e);
        }
        Toast.makeText(this, done ? R.string.pin_done : R.string.pin_failed, Toast.LENGTH_SHORT)
                .show();
        final RearStage stage = ((RearApplication) getApplication()).getController().stage();
        if (done && stage != null) {
            stage.controller.touched();
            stage.openDeck(Cards.PINS);
        }
        finish();
    }
}
