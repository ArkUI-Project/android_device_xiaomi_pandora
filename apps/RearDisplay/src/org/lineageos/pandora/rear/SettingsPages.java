/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.widget.FrameLayout;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.widget.LayoutPreference;
import com.android.settingslib.widget.MainSwitchPreference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;
import com.android.settingslib.widget.SliderPreference;

import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The lists of settings. The faces have an editor of their own, see {@link FaceActivity}. */
public final class SettingsPages {

    private SettingsPages() {
    }

    /** What the pages have in common. */
    public abstract static class Page extends SettingsBasePreferenceFragment {

        @Override
        public void onCreatePreferences(Bundle state, String rootKey) {
            Prefs.use(getPreferenceManager());
            final PreferenceScreen screen =
                    getPreferenceManager().createPreferenceScreen(requireContext());
            // First, because a setting reads its value when it is added.
            setPreferenceScreen(screen);
            fill(screen);
        }

        abstract void fill(PreferenceScreen screen);

        SharedPreferences prefs() {
            return Prefs.get(requireContext());
        }

        PreferenceCategory category(PreferenceGroup parent, int title) {
            final PreferenceCategory category = new PreferenceCategory(requireContext());
            category.setKey("category_" + getResources().getResourceEntryName(title));
            category.setTitle(title);
            parent.addPreference(category);
            return category;
        }

        SwitchPreferenceCompat toggle(PreferenceGroup parent, String key, int title, int more,
                boolean fallback) {
            final SwitchPreferenceCompat toggle = new SwitchPreferenceCompat(requireContext());
            toggle.setKey(key);
            toggle.setTitle(title);
            if (more != 0) {
                toggle.setSummary(more);
            }
            toggle.setDefaultValue(fallback);
            parent.addPreference(toggle);
            return toggle;
        }

        Preference link(PreferenceGroup parent, int title, CharSequence summary, Runnable open) {
            final Preference link = new Preference(requireContext());
            link.setKey("link_" + getResources().getResourceEntryName(title));
            link.setPersistent(false);
            link.setTitle(title);
            link.setSummary(summary);
            link.setOnPreferenceClickListener(p -> {
                open.run();
                return true;
            });
            parent.addPreference(link);
            return link;
        }

        void open(Class<? extends Activity> page) {
            startActivity(new Intent(requireContext(), page));
        }
    }

    public static class Main extends Page {

        private FaceView mPreview;
        private Preference mFaces;
        private Preference mCards;
        private Preference mBlocked;

        @Override
        void fill(PreferenceScreen screen) {
            final Context context = requireContext();
            mPreview = new FaceView(context, true);
            final FrameLayout frame = new Frame(context);
            frame.addView(mPreview, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            Cards.rounded(frame, getResources().getDimension(
                    com.android.settingslib.widget.theme.R.dimen
                            .settingslib_expressive_radius_large2));
            // Keeps its distance from the title.
            final FrameLayout space = new FrameLayout(context);
            space.setPadding(0, Math.round(10 * getResources().getDisplayMetrics().density), 0, 0);
            space.addView(frame);
            final LayoutPreference preview = new LayoutPreference(context, space);
            preview.setKey("preview");
            preview.setOnPreferenceClickListener(p -> {
                open(FaceActivity.class);
                return true;
            });
            screen.addPreference(preview);

            final MainSwitchPreference enabled = new MainSwitchPreference(context);
            enabled.setKey(Prefs.ENABLED);
            enabled.setTitle(R.string.rear_on);
            enabled.setDefaultValue(true);
            screen.addPreference(enabled);

            final PreferenceCategory content = category(screen, R.string.content);
            mFaces = link(content, R.string.faces, null, () -> open(FaceActivity.class));
            mCards = link(content, R.string.cards, null,
                    () -> open(SettingsActivity.CardsActivity.class));

            final PreferenceCategory display = category(screen, R.string.display);
            final ListPreference sleeping = new ListPreference(context);
            sleeping.setKey("sleep_choice");
            // Kept as a number, which is not what a list stores.
            sleeping.setPersistent(false);
            sleeping.setTitle(R.string.while_sleeping);
            sleeping.setDialogTitle(R.string.while_sleeping);
            sleeping.setEntries(R.array.sleep_modes);
            sleeping.setEntryValues(new String[] {"0", "1", "2"});
            sleeping.setValue(String.valueOf(Prefs.sleep(context)));
            sleeping.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            sleeping.setOnPreferenceChangeListener((p, value) -> {
                prefs().edit().putInt(Prefs.SLEEP, Integer.parseInt((String) value)).apply();
                return true;
            });
            display.addPreference(sleeping);
            final ListPreference light = new ListPreference(context);
            light.setKey("light_choice");
            light.setPersistent(false);
            light.setTitle(R.string.idle_light);
            light.setDialogTitle(R.string.idle_light);
            light.setEntries(R.array.idle_lights);
            light.setEntryValues(new String[] {"0", "1", "2"});
            light.setValue(String.valueOf(
                    prefs().getInt(Prefs.IDLE_LIGHT, Prefs.LIGHT_SAVING)));
            light.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            light.setOnPreferenceChangeListener((p, value) -> {
                prefs().edit().putInt(Prefs.IDLE_LIGHT, Integer.parseInt((String) value)).apply();
                return true;
            });
            display.addPreference(light);
            toggle(display, Prefs.UPSIDE_DOWN, R.string.set_upside_down, 0, false);

            final PreferenceCategory notifications = category(screen, R.string.card_notifications);
            toggle(notifications, Prefs.NOTIFICATIONS, R.string.set_notifications,
                    R.string.set_notifications_more, true);
            toggle(notifications, Prefs.NOTIFICATION_DETAILS, R.string.set_details,
                    R.string.set_details_more, false).setDependency(Prefs.NOTIFICATIONS);
            toggle(notifications, Prefs.AUTO_CARDS, R.string.set_auto, R.string.set_auto_more,
                    true);
            toggle(notifications, Prefs.STEALTH, R.string.quick_stealth,
                    R.string.set_stealth_more, false);
            mBlocked = link(notifications, R.string.blocked_apps, null, () -> chooseApps(this,
                    R.string.blocked_apps, Prefs.BLOCKED_APPS, Set.of(), this::update));

            final PreferenceCategory gestures = category(screen, R.string.gestures);
            toggle(gestures, Prefs.DOUBLE_TAP, R.string.set_double_tap,
                    R.string.set_double_tap_more, true);
            toggle(gestures, Prefs.CAMERA_SWIPE, R.string.set_camera, 0, true);
            link(gestures, R.string.guide, null,
                    () -> open(SettingsActivity.GuideActivity.class));

            final PreferenceCategory steps = category(screen, R.string.card_steps);
            final SliderPreference goal = new SliderPreference(context);
            goal.setKey(Prefs.STEP_GOAL);
            goal.setTitle(R.string.step_goal);
            goal.setMax(30_000);
            goal.setMin(1_000);
            goal.setSliderIncrement(500);
            goal.setDefaultValue(8_000);
            goal.setSummary(getString(R.string.steps_count,
                    prefs().getInt(Prefs.STEP_GOAL, 8_000)));
            goal.setOnPreferenceChangeListener((p, value) -> {
                p.setSummary(getString(R.string.steps_count, (Integer) value));
                return true;
            });
            steps.addPreference(goal);

            for (PreferenceGroup group : List.of(content, display, notifications, gestures,
                    steps)) {
                group.setDependency(Prefs.ENABLED);
            }
            update();
        }

        private void update() {
            final Context context = requireContext();
            final List<FaceConfig> faces = Prefs.faces(context);
            final FaceConfig face = faces.get(Prefs.currentIndex(context, faces));
            mPreview.setFace(face);
            mFaces.setSummary(RearStage.faceName(context, face));
            final int off = prefs().getStringSet(Prefs.CARDS_OFF, Set.of()).size();
            mCards.setSummary(getString(R.string.cards_on, Cards.OPTIONAL.length - off));
            final int blocked = prefs().getStringSet(Prefs.BLOCKED_APPS, Set.of()).size();
            mBlocked.setSummary(blocked == 0 ? getString(R.string.none)
                    : getString(R.string.apps_count, blocked));
        }

        @Override
        public void onResume() {
            super.onResume();
            update();
            mPreview.setRunning(true);
        }

        @Override
        public void onPause() {
            mPreview.setRunning(false);
            super.onPause();
        }
    }

    public static class CardList extends Page {
        @Override
        void fill(PreferenceScreen screen) {
            final PreferenceCategory list = category(screen, R.string.cards_shown);
            final String[] names = getResources().getStringArray(R.array.card_names);
            final Set<String> off = prefs().getStringSet(Prefs.CARDS_OFF, Set.of());
            for (int i = 0; i < Cards.OPTIONAL.length; i++) {
                final String card = Cards.OPTIONAL[i];
                final SwitchPreferenceCompat toggle = new SwitchPreferenceCompat(requireContext());
                toggle.setKey("card_" + card);
                // What is stored are those that are off, together.
                toggle.setPersistent(false);
                toggle.setTitle(names[i]);
                toggle.setChecked(!off.contains(card));
                toggle.setOnPreferenceChangeListener((p, on) -> {
                    final Set<String> now = new TreeSet<>(
                            prefs().getStringSet(Prefs.CARDS_OFF, Set.of()));
                    if ((Boolean) on) {
                        now.remove(card);
                    } else {
                        now.add(card);
                    }
                    prefs().edit().putStringSet(Prefs.CARDS_OFF, now).apply();
                    return true;
                });
                list.addPreference(toggle);
            }
            final PreferenceCategory more = category(screen, R.string.apps_and_widgets);
            link(more, R.string.rear_apps, null, () -> chooseApps(this, R.string.rear_apps,
                    Prefs.REAR_APPS, Cards.Apps.defaults(requireContext()), null));
            link(more, R.string.add_widget, null, this::addWidget);
            link(more, R.string.remove_widgets, null, () -> {
                final AppWidgetHost host = new AppWidgetHost(requireContext(), Cards.Widgets.HOST);
                for (int id : Cards.Widgets.ids(requireContext())) {
                    host.deleteAppWidgetId(id);
                }
                prefs().edit().remove(Cards.Widgets.IDS).apply();
            });
        }

        private void addWidget() {
            final Context context = requireContext();
            final AppWidgetManager manager = AppWidgetManager.getInstance(context);
            final List<AppWidgetProviderInfo> all = manager.getInstalledProviders();
            final PackageManager pm = context.getPackageManager();
            final String[] names = new String[all.size()];
            for (int i = 0; i < names.length; i++) {
                String app = "";
                try {
                    app = pm.getApplicationLabel(pm.getApplicationInfo(
                            all.get(i).provider.getPackageName(), 0)) + " · ";
                } catch (PackageManager.NameNotFoundException e) {
                    // Uninstalled in this moment.
                }
                names[i] = app + all.get(i).loadLabel(pm);
            }
            new AlertDialog.Builder(context).setTitle(R.string.add_widget)
                    .setItems(names, (d, which) -> bind(manager, all.get(which))).show();
        }

        private void bind(AppWidgetManager manager, AppWidgetProviderInfo info) {
            final AppWidgetHost host = new AppWidgetHost(requireContext(), Cards.Widgets.HOST);
            final int id = host.allocateAppWidgetId();
            if (!manager.bindAppWidgetIdIfAllowed(id, info.provider)) {
                host.deleteAppWidgetId(id);
            } else if (info.configure != null && (info.widgetFeatures
                    & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) == 0) {
                ((SettingsActivity) requireActivity()).configureWidget(host, id);
            } else {
                keepWidget(requireContext(), id);
            }
        }
    }

    public static class Guide extends Page {
        @Override
        void fill(PreferenceScreen screen) {
            final PreferenceCategory list = new PreferenceCategory(requireContext());
            list.setKey("guide_lines");
            screen.addPreference(list);
            for (String line : getResources().getStringArray(R.array.guide_lines)) {
                // "What to do: what happens"
                final String[] parts = line.split("[：:]\\s*", 2);
                final Preference row = new Preference(requireContext());
                row.setPersistent(false);
                row.setSelectable(false);
                row.setSingleLineTitle(false);
                row.setTitle(parts[0]);
                row.setSummary(parts.length > 1 ? parts[1] : null);
                list.addPreference(row);
            }
        }
    }

    static void keepWidget(Context context, int id) {
        final Set<String> ids = new TreeSet<>(
                Prefs.get(context).getStringSet(Cards.Widgets.IDS, Set.of()));
        ids.add(String.valueOf(id));
        Prefs.get(context).edit().putStringSet(Cards.Widgets.IDS, ids).apply();
    }

    private static void chooseApps(Page page, int title, String key, Set<String> fallback,
            Runnable then) {
        final Context context = page.requireContext();
        final PackageManager pm = context.getPackageManager();
        // Two apps may have the same name.
        final TreeMap<String, ResolveInfo> apps = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ResolveInfo info : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            apps.put(info.loadLabel(pm) + "\u0000" + info.activityInfo.packageName, info);
        }
        final ResolveInfo[] infos = apps.values().toArray(new ResolveInfo[0]);
        final Set<String> chosen =
                new TreeSet<>(Prefs.get(context).getStringSet(key, fallback));
        final String[] names = new String[infos.length];
        final boolean[] checked = new boolean[infos.length];
        for (int i = 0; i < infos.length; i++) {
            names[i] = infos[i].loadLabel(pm).toString();
            checked[i] = chosen.contains(infos[i].activityInfo.packageName);
        }
        new AlertDialog.Builder(context).setTitle(title)
                .setMultiChoiceItems(names, checked, (d, which, on) -> {
                    if (on) {
                        chosen.add(infos[which].activityInfo.packageName);
                    } else {
                        chosen.remove(infos[which].activityInfo.packageName);
                    }
                })
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    Prefs.get(context).edit().putStringSet(key, chosen).apply();
                    if (then != null && page.isAdded()) {
                        then.run();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    /** As wide as the list, with the shape of the rear screen. */
    static class Frame extends FrameLayout {
        Frame(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            final int width = MeasureSpec.getSize(widthSpec);
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(width * Face.H / Face.W, MeasureSpec.EXACTLY));
        }
    }
}
