/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.UserManager;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Notes on the rear screen. They can be private, so they need the first unlock after a start. */
final class Pins {

    static final int[] PAPER = {0xFFFFE58A, 0xFFBFE8C9, 0xFFFFC9D2, 0xFFC5DBFF, 0xFFE8D8FF};
    private static final int MAX = 20;

    static class Pin {
        String id = UUID.randomUUID().toString();
        String text = "";
        String image;
        int color;
    }

    private Pins() {
    }

    private static File folder(Context context) {
        final File folder = new File(context.createCredentialProtectedStorageContext()
                .getFilesDir(), "pins");
        folder.mkdirs();
        return folder;
    }

    static List<Pin> all(Context context) {
        final List<Pin> pins = new ArrayList<>();
        if (!context.getSystemService(UserManager.class).isUserUnlocked()) {
            return pins;
        }
        final File file = new File(folder(context), "pins.json");
        if (!file.exists()) {
            return pins;
        }
        try {
            final JSONArray array = new JSONArray(
                    new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < array.length(); i++) {
                final JSONObject o = array.getJSONObject(i);
                final Pin pin = new Pin();
                pin.id = o.getString("id");
                pin.text = o.optString("text");
                pin.image = o.has("image") ? o.getString("image") : null;
                pin.color = o.optInt("color");
                pins.add(pin);
            }
        } catch (IOException | JSONException e) {
            Log.w(RearController.TAG, "Cannot read the notes", e);
        }
        return pins;
    }

    private static void save(Context context, List<Pin> pins) {
        final JSONArray array = new JSONArray();
        try {
            for (Pin pin : pins) {
                array.put(new JSONObject().put("id", pin.id).put("text", pin.text)
                        .put("color", pin.color).putOpt("image", pin.image));
            }
            Files.write(new File(folder(context), "pins.json").toPath(),
                    array.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            Log.w(RearController.TAG, "Cannot keep the notes", e);
        }
    }

    static void addText(Context context, String text) {
        final Pin pin = new Pin();
        pin.text = text;
        add(context, pin);
    }

    static void addImage(Context context, Uri uri) throws IOException {
        final Bitmap bitmap = ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(context.getContentResolver(), uri),
                (decoder, info, source) -> {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    final int longest = Math.max(info.getSize().getWidth(),
                            info.getSize().getHeight());
                    if (longest > 1400) {
                        decoder.setTargetSize(Math.max(1, info.getSize().getWidth() * 1400 / longest),
                                Math.max(1, info.getSize().getHeight() * 1400 / longest));
                    }
                });
        final Pin pin = new Pin();
        pin.image = pin.id + ".webp";
        try (FileOutputStream out = new FileOutputStream(new File(folder(context), pin.image))) {
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, out);
        }
        add(context, pin);
    }

    private static void add(Context context, Pin pin) {
        final List<Pin> pins = all(context);
        pin.color = pins.isEmpty() ? 0 : (pins.get(0).color + 1) % PAPER.length;
        pins.add(0, pin);
        while (pins.size() > MAX) {
            drop(context, pins.remove(pins.size() - 1));
        }
        save(context, pins);
    }

    private static void drop(Context context, Pin pin) {
        if (pin.image != null) {
            new File(folder(context), pin.image).delete();
        }
    }

    static void remove(Context context, Pin pin) {
        final List<Pin> pins = all(context);
        pins.removeIf(p -> p.id.equals(pin.id));
        drop(context, pin);
        save(context, pins);
    }

    static Bitmap bitmap(Context context, Pin pin) {
        try {
            return ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(new File(folder(context), pin.image)));
        } catch (IOException e) {
            return null;
        }
    }
}
