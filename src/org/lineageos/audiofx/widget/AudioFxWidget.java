/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import org.lineageos.audiofx.R;
import org.lineageos.audiofx.SoundProfiles;
import org.lineageos.audiofx.activity.ActivityMusic;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.fragment.SoundSheet;
import org.lineageos.audiofx.service.AudioFxService;

/** LightningOS: home screen widget with an on/off pill and the four sound profiles. */
public class AudioFxWidget extends AppWidgetProvider {

    private static final String ACTION_TOGGLE = "org.lineageos.audiofx.widget.TOGGLE";
    private static final String ACTION_PROFILE = "org.lineageos.audiofx.widget.PROFILE";
    private static final String EXTRA_PROFILE = "profile";

    private static final String[] PROFILES = {
            SoundProfiles.PROFILE_MUSIC, SoundProfiles.PROFILE_MOVIE,
            SoundProfiles.PROFILE_GAME, SoundProfiles.PROFILE_VOICE
    };
    private static final int[] IDS = {
            R.id.widget_music, R.id.widget_movie, R.id.widget_game, R.id.widget_voice
    };

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        updateAll(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        final String action = intent.getAction();
        if (ACTION_TOGGLE.equals(action)) {
            final MasterConfigControl config = MasterConfigControl.getInstance(context);
            config.setCurrentDeviceEnabled(!config.isCurrentDeviceEnabled());
            AudioFxService.requestUpdate(context, AudioFxService.ALL_CHANGED);
            updateAll(context);
        } else if (ACTION_PROFILE.equals(action)) {
            final String profile = intent.getStringExtra(EXTRA_PROFILE);
            if (profile != null) {
                SoundSheet.applyProfile(MasterConfigControl.getInstance(context), profile);
                AudioFxService.requestUpdate(context, AudioFxService.ALL_CHANGED);
                updateAll(context);
            }
        }
    }

    private static PendingIntent broadcast(Context c, int code, Intent i) {
        return PendingIntent.getBroadcast(c, code, i.setClass(c, AudioFxWidget.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Redraws every placed widget; safe to call from anywhere. */
    public static void updateAll(Context context) {
        try {
            final AppWidgetManager manager = AppWidgetManager.getInstance(context);
            final int[] ids = manager.getAppWidgetIds(
                    new ComponentName(context, AudioFxWidget.class));
            if (ids == null || ids.length == 0) {
                return;
            }
            final MasterConfigControl config = MasterConfigControl.getInstance(context);
            final boolean on = config.isCurrentDeviceEnabled();
            final String current = SoundSheet.getProfile(config);

            final RemoteViews v = new RemoteViews(context.getPackageName(),
                    R.layout.widget_audiofx);
            v.setTextViewText(R.id.widget_status,
                    MasterConfigControl.getDeviceDisplayString(context, config.getCurrentDevice())
                            + " · " + SoundSheet.profileLabel(context, current));
            v.setTextViewText(R.id.widget_toggle,
                    context.getString(on ? R.string.widget_on : R.string.qs_off));
            v.setInt(R.id.widget_toggle, "setBackgroundResource",
                    on ? R.drawable.widget_pill_on : R.drawable.widget_pill_off);
            v.setTextColor(R.id.widget_toggle, on ? context.getColor(R.color.lfx_on_primary) : context.getColor(R.color.lfx_on_surface));
            v.setOnClickPendingIntent(R.id.widget_toggle,
                    broadcast(context, 1, new Intent(ACTION_TOGGLE)));

            for (int i = 0; i < PROFILES.length; i++) {
                final boolean sel = PROFILES[i].equals(current);
                v.setTextViewText(IDS[i], SoundSheet.profileLabel(context, PROFILES[i]));
                v.setInt(IDS[i], "setBackgroundResource",
                        sel ? R.drawable.widget_pill_on : R.drawable.widget_pill_off);
                v.setTextColor(IDS[i], sel ? context.getColor(R.color.lfx_on_primary) : context.getColor(R.color.lfx_on_surface));
                v.setOnClickPendingIntent(IDS[i], broadcast(context, 10 + i,
                        new Intent(ACTION_PROFILE).putExtra(EXTRA_PROFILE, PROFILES[i])));
            }

            v.setOnClickPendingIntent(R.id.widget_title, PendingIntent.getActivity(context, 0,
                    new Intent(context, ActivityMusic.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE));
            manager.updateAppWidget(ids, v);
        } catch (Exception e) {
            // never let a widget refresh break the caller
        }
    }
}
