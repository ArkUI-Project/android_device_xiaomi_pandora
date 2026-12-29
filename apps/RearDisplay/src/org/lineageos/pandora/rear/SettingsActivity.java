/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.ActivityOptions;
import android.appwidget.AppWidgetHost;
import android.content.Intent;
import android.os.Bundle;
import android.view.Display;

import androidx.fragment.app.Fragment;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

/** The page behind the entry in Settings, made of the same parts as the pages there. */
public class SettingsActivity extends CollapsingToolbarBaseActivity {

    static final int CONFIGURE_WIDGET = 3;

    private static final String PENDING_WIDGET = "pending_widget";

    private int mPendingWidget;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null && getDisplayId() != Display.DEFAULT_DISPLAY) {
            // Without a caller that is an activity, the system goes where this app is already.
            startActivity(new Intent(getIntent()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_MULTIPLE_TASK), ActivityOptions.makeBasic()
                    .setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
            finish();
            return;
        }
        setTitle(title());
        if (state != null) {
            mPendingWidget = state.getInt(PENDING_WIDGET);
            return;
        }
        getSupportFragmentManager().beginTransaction()
                .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame, page())
                .commit();
    }

    int title() {
        return R.string.app_name;
    }

    Fragment page() {
        return new SettingsPages.Main();
    }

    /** Some widgets have a page of their own to set them up first. */
    void configureWidget(AppWidgetHost host, int id) {
        mPendingWidget = id;
        host.startAppWidgetConfigureActivityForResult(this, id, 0, CONFIGURE_WIDGET, null);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt(PENDING_WIDGET, mPendingWidget);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != CONFIGURE_WIDGET) {
            return;
        }
        if (result == RESULT_OK) {
            SettingsPages.keepWidget(this, mPendingWidget);
        } else {
            new AppWidgetHost(this, Cards.Widgets.HOST).deleteAppWidgetId(mPendingWidget);
        }
    }

    public static class CardsActivity extends SettingsActivity {
        @Override
        int title() {
            return R.string.cards;
        }

        @Override
        Fragment page() {
            return new SettingsPages.CardList();
        }
    }

    public static class GuideActivity extends SettingsActivity {
        @Override
        int title() {
            return R.string.guide;
        }

        @Override
        Fragment page() {
            return new SettingsPages.Guide();
        }
    }
}
