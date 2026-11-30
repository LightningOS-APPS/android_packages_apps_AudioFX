/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx;

import android.app.Activity;
import android.content.SharedPreferences;
import android.text.Html;
import android.view.ContextThemeWrapper;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** "What's new" dialog, shown once per changelog version. */
public final class Changelog {
    private static final int VERSION = 13;
    private static final String PREFS = "lightning_expressive";
    private static final String KEY = "changelog_seen_version";

    private Changelog() {
    }

    public static void maybeShow(Activity a) {
        SharedPreferences p = a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        if (p.getInt(KEY, 0) >= VERSION) return;
        p.edit().putInt(KEY, VERSION).apply();
        a.getWindow().getDecorView().post(() -> show(a));
    }

    public static void show(Activity a) {
        if (a == null || a.isFinishing()) return;
        new MaterialAlertDialogBuilder(new ContextThemeWrapper(a,
                com.google.android.material.R.style.Theme_Material3_DynamicColors_Dark))
                .setTitle(R.string.whats_new)
                .setMessage(Html.fromHtml(a.getString(R.string.changelog_body),
                        Html.FROM_HTML_MODE_COMPACT))
                .setPositiveButton(R.string.changelog_ok, null)
                .show();
    }
}
