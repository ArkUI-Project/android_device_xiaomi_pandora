/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Everything the user can set. Kept in device protected storage: the faces show before unlock. */
final class Prefs {

    static final String ENABLED = "enabled";
    /** What the screen does while the phone sleeps: see the SLEEP values. */
    static final String SLEEP = "sleep";
    static final int SLEEP_OFF = 0;
    static final int SLEEP_WAKE = 1;
    static final int SLEEP_ALWAYS = 2;
    /** How bright the screen is while nobody uses it: see the LIGHT values. */
    static final String IDLE_LIGHT = "idle_light";
    static final int LIGHT_SAVING = 0;
    static final int LIGHT_LOWEST = 1;
    static final int LIGHT_FULL = 2;
    static final String NOTIFICATIONS = "notifications";
    static final String NOTIFICATION_DETAILS = "notification_details";
    static final String AUTO_CARDS = "auto_cards";
    static final String STEALTH = "stealth";
    static final String CAMERA_SWIPE = "camera_swipe";
    static final String DOUBLE_TAP = "double_tap";
    static final String UPSIDE_DOWN = "upside_down";
    static final String STEP_GOAL = "step_goal";
    static final String CARDS_OFF = "cards_off";
    static final String BLOCKED_APPS = "blocked_apps";
    static final String REAR_APPS = "rear_apps";
    static final String FACES = "faces";
    static final String CURRENT = "current";

    private static final String FILE = "rear";

    private Prefs() {
    }

    /** The pages of settings write to the same place. */
    static void use(androidx.preference.PreferenceManager manager) {
        manager.setStorageDeviceProtected();
        manager.setSharedPreferencesName(FILE);
    }

    static SharedPreferences get(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** Lit all the time unless the user wants something else. */
    static int sleep(Context context) {
        return get(context).getInt(SLEEP, SLEEP_ALWAYS);
    }

    static boolean is(Context context, String key, boolean fallback) {
        return get(context).getBoolean(key, fallback);
    }

    static List<FaceConfig> faces(Context context) {
        final List<FaceConfig> faces = new ArrayList<>();
        final String stored = get(context).getString(FACES, null);
        if (stored != null) {
            try {
                final JSONArray array = new JSONArray(stored);
                for (int i = 0; i < array.length(); i++) {
                    faces.add(FaceConfig.fromJson(array.getJSONObject(i)));
                }
            } catch (JSONException e) {
                faces.clear();
            }
        }
        if (faces.isEmpty()) {
            for (String type : FaceConfig.TYPES) {
                if (!type.equals(FaceConfig.PHOTO) && !type.equals(FaceConfig.SIGNATURE)) {
                    faces.add(new FaceConfig(type));
                }
            }
            saveFaces(context, faces);
        }
        return faces;
    }

    static void saveFaces(Context context, List<FaceConfig> faces) {
        final JSONArray array = new JSONArray();
        for (FaceConfig face : faces) {
            array.put(face.toJson());
        }
        get(context).edit().putString(FACES, array.toString()).apply();
    }

    static int currentIndex(Context context, List<FaceConfig> faces) {
        final String id = get(context).getString(CURRENT, null);
        for (int i = 0; i < faces.size(); i++) {
            if (faces.get(i).id.equals(id)) {
                return i;
            }
        }
        return 0;
    }

    static void setCurrent(Context context, FaceConfig face) {
        get(context).edit().putString(CURRENT, face.id).apply();
    }
}
