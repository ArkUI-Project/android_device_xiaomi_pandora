/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntConsumer;

/** Choose and change the faces. */
public class FaceActivity extends CollapsingToolbarBaseActivity {

    private static final int PICK_IMAGES = 1;
    private static final int PICK_VIDEO = 2;

    private List<FaceConfig> mFaces;
    private int mIndex;
    private FaceView mPreview;
    private LinearLayout mStrip;
    private LinearLayout mEditor;
    private LinearLayout mPage;
    private int mText;
    private int mGrey;
    private int mCard;
    private int mAccent;
    private int mOnAccent;
    private float mRadius;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle(R.string.faces);
        mText = getColor(R.color.settingslib_materialColorOnSurface);
        mGrey = getColor(R.color.settingslib_materialColorOnSurfaceVariant);
        mCard = getColor(R.color.settingslib_materialColorSurfaceBright);
        mAccent = getColor(R.color.settingslib_materialColorPrimary);
        mOnAccent = getColor(R.color.settingslib_materialColorOnPrimary);
        mRadius = getResources().getDimension(R.dimen.settingslib_expressive_radius_large2);
        final NestedScrollView scroll = new NestedScrollView(this);
        mPage = Ui.box(this, true, Gravity.TOP);
        mPage.setPadding(dp(16), dp(8), dp(16), dp(32));
        scroll.addView(mPage);
        setContentView(scroll);
        mFaces = Prefs.faces(this);
        mIndex = Prefs.currentIndex(this, mFaces);
        build();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void build() {
        mPage.removeAllViews();
        final FrameLayout frame = new SettingsPages.Frame(this);
        mPreview = new FaceView(this, true);
        Cards.rounded(frame, mRadius);
        frame.addView(mPreview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        mPage.addView(frame, margins(0, 0, 0, 14));

        final HorizontalScrollView row = new HorizontalScrollView(this);
        row.setHorizontalScrollBarEnabled(false);
        mStrip = Ui.box(this, false, Gravity.CENTER_VERTICAL);
        row.addView(mStrip);
        mPage.addView(row, margins(0, 0, 0, 12));

        mEditor = Ui.box(this, true, Gravity.TOP);
        mPage.addView(mEditor, margins(0, 0, 0, 0));
        showFaces();
        showEditor();
    }

    // Faces

    private FaceConfig face() {
        return mFaces.get(mIndex);
    }

    private void save() {
        Prefs.saveFaces(this, mFaces);
        Prefs.setCurrent(this, face());
        mPreview.setFace(face());
    }

    private void showFaces() {
        mPreview.setFace(face());
        mStrip.removeAllViews();
        final int width = dp(104);
        for (int i = 0; i < mFaces.size(); i++) {
            final int index = i;
            final FaceView small = new FaceView(this, true);
            small.setFace(mFaces.get(i));
            small.setRunning(false);
            Cards.rounded(small, dp(12));
            final FrameLayout border = new FrameLayout(this);
            border.setPadding(dp(3), dp(3), dp(3), dp(3));
            if (i == mIndex) {
                border.setBackground(Ui.round(mAccent, dp(15)));
            }
            border.addView(small);
            border.setContentDescription(RearStage.faceName(this, mFaces.get(i)));
            border.setOnClickListener(v -> {
                mIndex = index;
                save();
                showFaces();
                showEditor();
            });
            mStrip.addView(border, Ui.at(width, width * Face.H / Face.W + dp(2), 0, 0, 0, dp(8),
                    0));
        }
        final TextView add = text(R.string.add_face, 14, mAccent, 600);
        add.setGravity(Gravity.CENTER);
        add.setBackground(Ui.pressable(mCard, dp(14)));
        add.setOnClickListener(v -> addFace());
        mStrip.addView(add, Ui.at(width, width * Face.H / Face.W + dp(2), 0, 0, 0, 0, 0));
    }

    private void addFace() {
        final String[] names = getResources().getStringArray(R.array.face_names);
        new AlertDialog.Builder(this).setTitle(R.string.add_face).setItems(names, (d, which) -> {
            mFaces.add(new FaceConfig(FaceConfig.TYPES[which]));
            mIndex = mFaces.size() - 1;
            save();
            showFaces();
            showEditor();
        }).show();
    }

    private void showEditor() {
        mEditor.removeAllViews();
        final FaceConfig f = face();
        final LinearLayout box = section(mEditor, RearStage.faceName(this, f));

        if (RearStage.styles(f.type) > 1) {
            final int names = f.type.equals(FaceConfig.ANALOG) ? R.array.styles_analog
                    : f.type.equals(FaceConfig.PET) ? R.array.styles_pet : R.array.styles_signature;
            choice(box, R.string.style, getResources().getStringArray(names), f.style, v -> {
                f.style = v;
                save();
            });
        }
        if (f.type.equals(FaceConfig.SIGNATURE)) {
            final EditText edit = new EditText(this);
            edit.setText(f.text);
            edit.setHint(R.string.signature_hint);
            edit.setTextColor(mText);
            edit.setHintTextColor(mGrey);
            edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            edit.setMaxLines(4);
            edit.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    f.text = s.toString();
                    save();
                }
            });
            box.addView(edit, margins(0, 0, 0, 10));
        }
        if (f.type.equals(FaceConfig.PHOTO)) {
            final LinearLayout row = Ui.box(this, false, Gravity.CENTER_VERTICAL);
            row.addView(action(R.string.pick_pictures, () -> pick(false)),
                    Ui.at(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1, 0, 0, dp(8), 0));
            row.addView(action(R.string.pick_video, () -> pick(true)),
                    Ui.at(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1, 0, 0, 0, 0));
            box.addView(row, margins(0, 0, 0, 10));
            if (!f.video) {
                choice(box, R.string.effect, getResources().getStringArray(R.array.effects),
                        f.effect, v -> {
                            f.effect = v;
                            save();
                        });
            }
        }

        label(box, R.string.colors);
        final HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout palettes = Ui.box(this, false, Gravity.CENTER_VERTICAL);
        for (int[] p : RearStage.PALETTES) {
            final View swatch = new View(this);
            final GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {p[0], p[0], p[1], p[2]});
            d.setCornerRadius(dp(18));
            d.setStroke(dp(1), 0x40808080);
            swatch.setBackground(d);
            swatch.setOnClickListener(v -> {
                f.background = p[0];
                f.accent = p[1];
                f.color = p[2];
                save();
                showEditor();
            });
            palettes.addView(swatch, Ui.at(dp(36), dp(36), 0, 0, 0, dp(10), 0));
        }
        scroll.addView(palettes);
        box.addView(scroll, margins(0, 0, 0, 10));
        final LinearLayout own = Ui.box(this, false, Gravity.CENTER_VERTICAL);
        color(own, R.string.color_background, f.background, v -> f.background = v);
        color(own, R.string.color_accent, f.accent, v -> f.accent = v);
        color(own, R.string.color_text, f.color, v -> f.color = v);
        box.addView(own, margins(0, 0, 0, 12));

        choice(box, R.string.font, getResources().getStringArray(R.array.fonts), f.font, v -> {
            f.font = v;
            save();
        });
        slider(box, R.string.weight, 100, 900, f.weight, v -> f.weight = v);
        slider(box, R.string.clock_size, 30, 120, f.scale, v -> f.scale = v);
        if (!f.type.equals(FaceConfig.BIG) && !f.type.equals(FaceConfig.ANALOG)
                && !f.type.equals(FaceConfig.STEPS) && !f.type.equals(FaceConfig.CALENDAR)) {
            label(box, R.string.clock_position);
            final GridLayout grid = new GridLayout(this);
            grid.setColumnCount(3);
            for (int i = 0; i < 9; i++) {
                final int at = i;
                final View cell = new View(this);
                cell.setBackground(Ui.pressable(i == f.position ? mAccent : 0x26808080, dp(8)));
                cell.setOnClickListener(v -> {
                    f.position = at;
                    save();
                    showEditor();
                });
                final GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                lp.width = dp(62);
                lp.height = dp(34);
                lp.setMargins(0, 0, dp(6), dp(6));
                grid.addView(cell, lp);
            }
            box.addView(grid, margins(0, 0, 0, 10));
        }
        label(box, R.string.show);
        final String[] what = getResources().getStringArray(R.array.show_items);
        final GridLayout chips = new GridLayout(this);
        chips.setColumnCount(4);
        for (int i = 0; i < what.length; i++) {
            final int bit = 1 << i;
            final TextView chip = chip(what[i], f.shows(bit));
            chip.setOnClickListener(v -> {
                f.show ^= bit;
                save();
                showEditor();
            });
            final GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.setMargins(0, 0, dp(8), dp(8));
            chips.addView(chip, lp);
        }
        box.addView(chips, margins(0, 0, 0, 8));

        final LinearLayout end = Ui.box(this, false, Gravity.CENTER_VERTICAL);
        end.addView(action(R.string.duplicate, () -> {
            mFaces.add(mIndex + 1, f.copy());
            mIndex++;
            save();
            showFaces();
            showEditor();
        }), Ui.at(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1, 0, 0, dp(8), 0));
        end.addView(action(R.string.delete, () -> {
            if (mFaces.size() > 1) {
                mFaces.remove(mIndex);
                mIndex = Math.max(0, mIndex - 1);
                clean();
                save();
                showFaces();
                showEditor();
            }
        }), Ui.at(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1, 0, 0, 0, 0));
        box.addView(end, margins(0, 4, 0, 0));
    }

    private void color(LinearLayout row, int label, int now, IntConsumer set) {
        final TextView view = text(label, 14, Color.luminance(now) > 0.5f ? 0xFF16181D : Ui.WHITE,
                600);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, dp(11), 0, dp(11));
        final GradientDrawable d = Ui.round(now, dp(14));
        d.setStroke(dp(1), 0x40808080);
        view.setBackground(d);
        view.setOnClickListener(v -> pickColor(label, now, set));
        row.addView(view, Ui.at(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1, 0, 0, dp(8), 0));
    }

    private void pickColor(int label, int now, IntConsumer set) {
        final float[] hsv = new float[3];
        Color.colorToHSV(now, hsv);
        final LinearLayout box = Ui.box(this, true, Gravity.TOP);
        box.setPadding(dp(24), dp(12), dp(24), 0);
        final View sample = new View(this);
        final Runnable show = () -> sample.setBackground(Ui.round(Color.HSVToColor(hsv), dp(16)));
        show.run();
        box.addView(sample, Ui.at(ViewGroup.LayoutParams.MATCH_PARENT, dp(56), 0, 0, 0, 0, dp(8)));
        final int[] names = {R.string.hue, R.string.saturation, R.string.brightness};
        for (int i = 0; i < 3; i++) {
            final int part = i;
            final int max = i == 0 ? 359 : 100;
            slider(box, names[i], 0, max, Math.round(i == 0 ? hsv[0] : hsv[i] * 100), v -> {
                hsv[part] = part == 0 ? v : v / 100f;
                show.run();
            });
        }
        new AlertDialog.Builder(this).setTitle(label).setView(box)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    set.accept(Color.HSVToColor(hsv));
                    save();
                    showEditor();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void pick(boolean video) {
        final Intent intent = new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES);
        intent.setType(video ? "video/*" : "image/*");
        if (!video) {
            intent.putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX, 20);
        }
        startActivityForResult(intent, video ? PICK_VIDEO : PICK_IMAGES);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) {
            return;
        }
        final List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        final FaceConfig f = face();
        new Thread(() -> {
            final List<String> names = new ArrayList<>();
            for (Uri uri : uris) {
                final String name = java.util.UUID.randomUUID().toString();
                final File file = Faces.Photo.file(this, name);
                file.getParentFile().mkdirs();
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    Files.copy(in, file.toPath());
                    names.add(name);
                } catch (IOException | RuntimeException e) {
                    Log.w(RearController.TAG, "Cannot copy a file", e);
                }
            }
            runOnUiThread(() -> {
                if (!names.isEmpty() && !isDestroyed()) {
                    f.media = names.toArray(new String[0]);
                    f.video = request == PICK_VIDEO;
                    clean();
                    save();
                    showFaces();
                    showEditor();
                }
            });
        }).start();
    }

    /** Removes files that no face uses any more. */
    private void clean() {
        final Set<String> used = new TreeSet<>();
        for (FaceConfig f : mFaces) {
            used.addAll(List.of(f.media));
        }
        final File[] files = Faces.Photo.file(this, "x").getParentFile().listFiles();
        for (int i = 0; files != null && i < files.length; i++) {
            if (!used.contains(files[i].getName())) {
                files[i].delete();
            }
        }
    }

    // Building blocks

    private LinearLayout.LayoutParams margins(int l, int t, int r, int b) {
        return Ui.at(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0,
                dp(l), dp(t), dp(r), dp(b));
    }

    private TextView text(int res, float size, int color, int weight) {
        final TextView view = Ui.text(this, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                size, getResources().getDisplayMetrics()), color, weight, 2);
        if (res != 0) {
            view.setText(res);
        }
        return view;
    }

    private LinearLayout section(LinearLayout parent, String title) {
        final TextView head = text(0, 14, mAccent, 500);
        head.setText(title);
        parent.addView(head, margins(16, 8, 16, 8));
        final LinearLayout box = Ui.box(this, true, Gravity.TOP);
        box.setPadding(dp(16), dp(16), dp(16), dp(16));
        box.setBackground(Ui.round(mCard, mRadius));
        parent.addView(box, margins(0, 0, 0, 14));
        return box;
    }

    private void label(LinearLayout box, int res) {
        box.addView(text(res, 13, mGrey, 600), margins(0, 0, 0, 8));
    }

    private TextView chip(String name, boolean on) {
        final TextView chip = text(0, 14, on ? mOnAccent : mText, 600);
        chip.setText(name);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(14), dp(9), dp(14), dp(9));
        chip.setBackground(Ui.pressable(on ? mAccent : 0x1F808080, dp(18)));
        chip.setSelected(on);
        return chip;
    }

    private TextView action(int res, Runnable run) {
        final TextView view = text(res, 15, mAccent, 600);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(12), dp(12), dp(12), dp(12));
        view.setBackground(Ui.pressable(0x1F808080, dp(16)));
        view.setOnClickListener(v -> run.run());
        return view;
    }

    private void choice(LinearLayout box, int label, String[] names, int now, IntConsumer set) {
        label(box, label);
        final HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout row = Ui.box(this, false, Gravity.CENTER_VERTICAL);
        for (int i = 0; i < names.length; i++) {
            final int value = i;
            final TextView chip = chip(names[i], i == now);
            chip.setOnClickListener(v -> {
                set.accept(value);
                for (int k = 0; k < row.getChildCount(); k++) {
                    final TextView other = (TextView) row.getChildAt(k);
                    other.setTextColor(k == value ? mOnAccent : mText);
                    other.setBackground(Ui.pressable(k == value ? mAccent : 0x1F808080, dp(18)));
                }
            });
            row.addView(chip, Ui.wrap(0, 0, dp(8), 0));
        }
        scroll.addView(row);
        box.addView(scroll, margins(0, 0, 0, 12));
    }

    private void slider(LinearLayout box, int label, int min, int max, int now, IntConsumer set) {
        final TextView name = text(0, 13, mGrey, 600);
        name.setText(getString(R.string.slider, getString(label), now));
        box.addView(name, margins(0, 0, 0, 4));
        final SeekBar bar = new SeekBar(this);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(now);
        bar.setProgressTintList(ColorStateList.valueOf(mAccent));
        bar.setThumbTintList(ColorStateList.valueOf(mAccent));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int progress, boolean user) {
                if (user) {
                    set.accept(progress);
                    name.setText(getString(R.string.slider, getString(label), progress));
                    mPreview.setFace(face());
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar b) {
                save();
            }
        });
        box.addView(bar, margins(0, 0, 0, 12));
    }

    @Override
    protected void onResume() {
        super.onResume();
        mPreview.setRunning(true);
    }

    @Override
    protected void onPause() {
        mPreview.setRunning(false);
        super.onPause();
    }
}
