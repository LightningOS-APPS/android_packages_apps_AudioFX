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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.RemoteViews;

import androidx.core.graphics.ColorUtils;

import org.lineageos.audiofx.Preset;
import org.lineageos.audiofx.R;
import org.lineageos.audiofx.activity.ActivityMusic;
import org.lineageos.audiofx.activity.EqualizerManager;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.service.AudioFxService;

/**
 * LightningOS: equaliser widget. Widgets can't drag, so each bar has two tap zones:
 * the top half raises that band, the bottom half lowers it.
 */
public class EqWidget extends AppWidgetProvider {

    private static final String ACTION_BAND = "org.lineageos.audiofx.widget.EQ_BAND";
    private static final String EXTRA_BAND = "band";
    private static final String EXTRA_UP = "up";
    private static final float STEP_DB = 1.5f;
    private static final int MAX_BANDS = 10;

    private static final int[] COLS = {
            R.id.eq_col_0, R.id.eq_col_1, R.id.eq_col_2, R.id.eq_col_3, R.id.eq_col_4,
            R.id.eq_col_5, R.id.eq_col_6, R.id.eq_col_7, R.id.eq_col_8, R.id.eq_col_9
    };
    private static final int[] UPS = {
            R.id.eq_up_0, R.id.eq_up_1, R.id.eq_up_2, R.id.eq_up_3, R.id.eq_up_4,
            R.id.eq_up_5, R.id.eq_up_6, R.id.eq_up_7, R.id.eq_up_8, R.id.eq_up_9
    };
    private static final int[] DOWNS = {
            R.id.eq_down_0, R.id.eq_down_1, R.id.eq_down_2, R.id.eq_down_3, R.id.eq_down_4,
            R.id.eq_down_5, R.id.eq_down_6, R.id.eq_down_7, R.id.eq_down_8, R.id.eq_down_9
    };

    private static final Handler sHandler = new Handler(Looper.getMainLooper());
    private static Runnable sPending;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        updateAll(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id,
            Bundle options) {
        updateAll(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (!ACTION_BAND.equals(intent.getAction())) {
            return;
        }
        final MasterConfigControl config = MasterConfigControl.getInstance(context);
        final EqualizerManager eq = config.getEqualizerManager();
        final int band = intent.getIntExtra(EXTRA_BAND, -1);
        if (band < 0 || band >= eq.getNumBands() || eq.isEqualizerLocked()) {
            return;
        }
        // like dragging in the app: built-in presets turn into Custom first
        if (!(eq.getCurrentPreset() instanceof Preset.CustomPreset)) {
            eq.copyToCustom();
        }
        final float step = intent.getBooleanExtra(EXTRA_UP, true) ? STEP_DB : -STEP_DB;
        final float level = Math.max(eq.getMinDB(),
                Math.min(eq.getMaxDB(), eq.getLevel(band) + step));
        eq.setLevel(band, level, false);
        AudioFxService.requestUpdate(context, AudioFxService.EQ_CHANGED);
        updateAll(context);
    }

    /** Debounced refresh for callers that change levels rapidly (e.g. dragging in the app). */
    public static void requestUpdate(Context context) {
        final Context app = context.getApplicationContext();
        if (sPending != null) {
            sHandler.removeCallbacks(sPending);
        }
        sPending = () -> updateAll(app);
        sHandler.postDelayed(sPending, 300);
    }

    public static void updateAll(Context context) {
        try {
            final AppWidgetManager manager = AppWidgetManager.getInstance(context);
            final int[] ids = manager.getAppWidgetIds(new ComponentName(context, EqWidget.class));
            if (ids == null || ids.length == 0) {
                return;
            }
            for (int id : ids) {
                manager.updateAppWidget(id, build(context, manager.getAppWidgetOptions(id)));
            }
        } catch (Exception e) {
            // never let a widget refresh break the caller
        }
    }

    private static RemoteViews build(Context context, Bundle options) {
        final MasterConfigControl config = MasterConfigControl.getInstance(context);
        final EqualizerManager eq = config.getEqualizerManager();
        final int bands = Math.min(MAX_BANDS, eq.getNumBands());
        final int presetIndex = eq.getCurrentPresetIndex();
        final int tint = ColorUtils.blendARGB(eq.getAssociatedPresetColorHex(presetIndex),
                0xFFFFFFFF, 0.55f);

        final RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_eq);
        v.setTextViewText(R.id.eq_widget_preset, eq.getLocalizedPresetName(presetIndex));
        v.setTextViewText(R.id.eq_widget_device,
                MasterConfigControl.getDeviceDisplayString(context, config.getCurrentDevice()));

        // size the picture to the widget so the pills keep their round ends
        final float d = context.getResources().getDisplayMetrics().density;
        int wDp = options == null ? 0 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int hDp = options == null ? 0 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if (wDp <= 0) wDp = 300;
        if (hDp <= 0) hDp = 180;
        final int w = Math.max(100, (int) ((wDp - 32) * d));
        final int h = Math.max(80, (int) ((hDp - 32 - 52) * d));
        v.setImageViewBitmap(R.id.eq_widget_image, draw(eq, bands, tint, w, h, d));

        // widgets can't be dragged, so tapping the bars opens the floating equaliser
        final PendingIntent panel = PendingIntent.getActivity(context, 1,
                new Intent(context, org.lineageos.audiofx.quickeq.QuickEqActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_IMMUTABLE);
        for (int i = 0; i < MAX_BANDS; i++) {
            final boolean shown = i < bands;
            v.setViewVisibility(COLS[i], shown ? View.VISIBLE : View.GONE);
            if (!shown) continue;
            v.setOnClickPendingIntent(UPS[i], panel);
            v.setOnClickPendingIntent(DOWNS[i], panel);
        }
        v.setOnClickPendingIntent(R.id.eq_widget_header, PendingIntent.getActivity(context, 0,
                new Intent(context, ActivityMusic.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE));
        return v;
    }

    private static PendingIntent bandIntent(Context c, int band, boolean up) {
        Intent i = new Intent(ACTION_BAND).setClass(c, EqWidget.class)
                .putExtra(EXTRA_BAND, band).putExtra(EXTRA_UP, up);
        return PendingIntent.getBroadcast(c, 100 + band * 2 + (up ? 1 : 0), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Centre frequencies are stored in Hz: 60 -> "60", 3600 -> "3.6k", 14000 -> "14k". */
    private static String freqLabel(float hz) {
        if (hz < 1000f) {
            return String.valueOf(Math.round(hz));
        }
        final float k = Math.round(hz / 100f) / 10f;
        return (k == (int) k ? String.valueOf((int) k) : String.valueOf(k)) + "k";
    }

    private static Bitmap draw(EqualizerManager eq, int bands, int tint, int w, int h, float d) {
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final Canvas c = new Canvas(bmp);
        final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        track.setColor(0x24FFFFFF);
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(tint);
        final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xFFC6C6D0);
        text.setTextSize(12 * d);
        text.setTextAlign(Paint.Align.CENTER);
        final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
        dash.setColor(0x55FFFFFF);
        dash.setStrokeWidth(1 * d);
        dash.setPathEffect(new DashPathEffect(new float[]{4 * d, 4 * d}, 0));

        final float labelH = 20 * d;
        final float barTop = 2 * d;
        final float barBottom = h - labelH;
        final float barH = barBottom - barTop;
        final float slot = w / (float) bands;
        final float barW = Math.min(slot * 0.62f, 40 * d);
        final float min = eq.getMinDB();
        final float max = eq.getMaxDB();

        final float zeroY = barBottom - barH * ((0 - min) / (max - min));
        c.drawLine(slot / 2f - barW / 2f, zeroY, w - slot / 2f + barW / 2f, zeroY, dash);

        for (int i = 0; i < bands; i++) {
            final float cx = slot * i + slot / 2f;
            final float left = cx - barW / 2f;
            final float r = barW / 2f;
            c.drawRoundRect(left, barTop, left + barW, barBottom, r, r, track);
            final float frac = Math.max(0f, Math.min(1f, (eq.getLevel(i) - min) / (max - min)));
            final float top = Math.min(barBottom - barW, barBottom - barH * frac);
            c.drawRoundRect(left, top, left + barW, barBottom, r, r, fill);
            c.drawText(freqLabel(eq.getCenterFreq(i)), cx, h - 5 * d, text);
        }
        return bmp;
    }
}
