/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.UUID;

/** One face as the user set it up. Every option has a default, so old configurations stay valid. */
final class FaceConfig {

    static final String CLASSIC = "classic";
    static final String BIG = "big";
    static final String GLOW = "glow";
    static final String ANALOG = "analog";
    static final String STEPS = "steps";
    static final String KOI = "koi";
    static final String PET = "pet";
    static final String PHOTO = "photo";
    static final String SIGNATURE = "signature";
    static final String CALENDAR = "calendar";
    static final String[] TYPES =
            {CLASSIC, BIG, GLOW, ANALOG, STEPS, KOI, PET, PHOTO, SIGNATURE, CALENDAR};

    static final int SHOW_CLOCK = 1;
    static final int SHOW_DATE = 1 << 1;
    static final int SHOW_LUNAR = 1 << 2;
    static final int SHOW_BATTERY = 1 << 3;
    static final int SHOW_STEPS = 1 << 4;
    static final int SHOW_ALARM = 1 << 5;
    static final int SHOW_EVENT = 1 << 6;
    static final int SHOW_SECONDS = 1 << 7;

    /** Font families that the system ships. */
    static final String[] FONTS = {"sans-serif", "google-sans-flex", "source-sans-pro", "serif",
            "monospace", "cursive", "casual", "sans-serif-smallcaps", "serif-monospace"};

    String id = UUID.randomUUID().toString();
    String type = CLASSIC;
    /** Variant of the face, for example which pet or which dial. */
    int style;
    int color = 0xFFFFFFFF;
    int accent = 0xFFFF6A00;
    int background = 0xFF000000;
    int font;
    int weight = 500;
    /** Clock size in percent. */
    int scale = 100;
    /** 0 to 8, a 3 x 3 grid from top left to bottom right. */
    int position = 4;
    int show = SHOW_CLOCK | SHOW_DATE | SHOW_BATTERY;
    /** Files in the media folder of the app. */
    String[] media = new String[0];
    boolean video;
    /** 0 none, 1 flowing sand, 2 ripples, 3 slow zoom. */
    int effect;
    String text = "";

    FaceConfig() {
    }

    FaceConfig(String type) {
        this.type = type;
        switch (type) {
            case BIG:
                background = 0xFFE8542B;
                color = 0xFFFFF3E4;
                accent = 0xFF2A0F06;
                weight = 800;
                break;
            case GLOW:
                background = 0xFF0E1C3F;
                accent = 0xFF4571D9;
                color = 0xFFF2F6FF;
                break;
            case STEPS:
                accent = 0xFF3DDC84;
                show |= SHOW_STEPS;
                break;
            case KOI:
                background = 0xFF07303A;
                accent = 0xFFFF7A3D;
                position = 8;
                scale = 60;
                break;
            case PET:
                background = 0xFFFFD9A8;
                color = 0xFF4A2E1A;
                position = 2;
                scale = 50;
                break;
            case PHOTO:
                position = 8;
                scale = 60;
                break;
            case SIGNATURE:
                show = SHOW_CLOCK | SHOW_DATE;
                scale = 40;
                position = 8;
                break;
            case CALENDAR:
                show |= SHOW_LUNAR;
                accent = 0xFFE5484D;
                break;
            default:
        }
    }

    boolean shows(int what) {
        return (show & what) != 0;
    }

    FaceConfig copy() {
        final FaceConfig c = fromJson(toJson());
        c.id = UUID.randomUUID().toString();
        return c;
    }

    JSONObject toJson() {
        try {
            return new JSONObject().put("id", id).put("type", type).put("style", style)
                    .put("color", color).put("accent", accent).put("background", background)
                    .put("font", font).put("weight", weight).put("scale", scale)
                    .put("position", position).put("show", show)
                    .put("media", String.join("|", media)).put("video", video)
                    .put("effect", effect).put("text", text);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static FaceConfig fromJson(JSONObject o) {
        final FaceConfig c = new FaceConfig(o.optString("type", CLASSIC));
        c.id = o.optString("id", c.id);
        c.style = o.optInt("style", c.style);
        c.color = o.optInt("color", c.color);
        c.accent = o.optInt("accent", c.accent);
        c.background = o.optInt("background", c.background);
        c.font = Math.floorMod(o.optInt("font", c.font), FONTS.length);
        c.weight = o.optInt("weight", c.weight);
        c.scale = o.optInt("scale", c.scale);
        c.position = Math.floorMod(o.optInt("position", c.position), 9);
        c.show = o.optInt("show", c.show);
        final String media = o.optString("media", "");
        c.media = media.isEmpty() ? new String[0] : media.split("\\|");
        c.video = o.optBoolean("video", false);
        c.effect = o.optInt("effect", 0);
        c.text = o.optString("text", "");
        return c;
    }
}
