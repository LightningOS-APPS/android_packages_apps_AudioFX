/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.fragment;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.lineageos.audiofx.R;
import org.lineageos.audiofx.SoundProfiles;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.service.AudioFxService;

import java.util.ArrayList;
import java.util.List;

/** LightningOS: pick a sound profile per app (apps show up once they've played audio). */
public final class AppProfilesDialog {

    private static final String[] CHOICES = {
            null, SoundProfiles.PROFILE_MUSIC, SoundProfiles.PROFILE_MOVIE,
            SoundProfiles.PROFILE_GAME, SoundProfiles.PROFILE_VOICE
    };

    private AppProfilesDialog() {
    }

    private static final class App {
        String pkg;
        CharSequence label;
        Drawable icon;
    }

    private static String choiceLabel(Context c, String profile) {
        return profile == null ? c.getString(R.string.app_profile_follow)
                : SoundSheet.profileLabel(c, profile);
    }

    public static void show(Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        final Context ctx = new ContextThemeWrapper(activity,
                com.google.android.material.R.style.Theme_Material3_DynamicColors_Dark);
        final MasterConfigControl config = MasterConfigControl.getInstance(activity);
        final SharedPreferences global = config.getGlobalPrefs();
        final PackageManager pm = activity.getPackageManager();
        final float d = activity.getResources().getDisplayMetrics().density;

        final List<App> apps = new ArrayList<>();
        for (String pkg : SoundProfiles.seenApps(global)) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                App a = new App();
                a.pkg = pkg;
                a.label = pm.getApplicationLabel(ai);
                a.icon = pm.getApplicationIcon(ai);
                apps.add(a);
            } catch (PackageManager.NameNotFoundException e) {
                // uninstalled
            }
        }
        apps.sort((x, y) -> x.label.toString().compareToIgnoreCase(y.label.toString()));

        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding((int) (8 * d), (int) (4 * d), (int) (8 * d), (int) (4 * d));

        if (apps.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText(R.string.app_profiles_empty);
            empty.setTextColor(activity.getColor(R.color.lfx_outline));
            empty.setPadding((int) (16 * d), (int) (16 * d), (int) (16 * d), (int) (16 * d));
            list.addView(empty);
        }

        for (App a : apps) {
            final LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (16 * d), (int) (10 * d), (int) (16 * d), (int) (10 * d));
            row.setClickable(true);
            row.setFocusable(true);
            android.util.TypedValue tv = new android.util.TypedValue();
            ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);

            ImageView icon = new ImageView(ctx);
            icon.setImageDrawable(a.icon);
            row.addView(icon, new LinearLayout.LayoutParams((int) (36 * d), (int) (36 * d)));

            LinearLayout texts = new LinearLayout(ctx);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding((int) (16 * d), 0, 0, 0);
            TextView name = new TextView(ctx);
            name.setText(a.label);
            name.setTextColor(activity.getColor(R.color.lfx_on_surface));
            name.setTextSize(16);
            final TextView value = new TextView(ctx);
            value.setText(choiceLabel(activity, SoundProfiles.getAppProfile(global, a.pkg)));
            value.setTextColor(activity.getColor(R.color.lfx_on_surface_variant));
            value.setTextSize(13);
            texts.addView(name);
            texts.addView(value);
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(v -> {
                final String current = SoundProfiles.getAppProfile(global, a.pkg);
                final String[] labels = new String[CHOICES.length];
                int checked = 0;
                for (int i = 0; i < CHOICES.length; i++) {
                    labels[i] = choiceLabel(activity, CHOICES[i]);
                    if (current != null && current.equals(CHOICES[i])) checked = i;
                }
                new MaterialAlertDialogBuilder(ctx)
                        .setTitle(a.label)
                        .setSingleChoiceItems(labels, checked, (dlg, which) -> {
                            SoundProfiles.setAppProfile(global, a.pkg, CHOICES[which]);
                            value.setText(labels[which]);
                            config.updateService(AudioFxService.ALL_CHANGED);
                            dlg.dismiss();
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
            list.addView(row);
        }

        final ScrollView scroll = new ScrollView(ctx);
        scroll.addView(list);
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.app_profiles)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}
