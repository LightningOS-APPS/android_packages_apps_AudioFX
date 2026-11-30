/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.eq;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.audiofx.Visualizer;
import android.util.AttributeSet;
import android.view.View;

import org.lineageos.audiofx.Constants;

/** LightningOS: soft live spectrum drawn behind the EQ bars (output mix, session 0). */
public class SpectrumView extends View implements SharedPreferences.OnSharedPreferenceChangeListener {

    public static final String PREF_SPECTRUM = "audiofx.spectrum";

    private static final int BANDS = 28;

    private final float[] mLevels = new float[BANDS];
    private final float[] mTargets = new float[BANDS];
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Visualizer mVisualizer;
    private SharedPreferences mPrefs;

    public SpectrumView(Context context) {
        this(context, null);
    }

    public SpectrumView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mPaint.setColor(0x30FFFFFF);
        mPaint.setStyle(Paint.Style.FILL);
        setWillNotDraw(false);
    }

    public static boolean isEnabled(Context context) {
        return Constants.getGlobalPrefs(context).getBoolean(PREF_SPECTRUM, false);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mPrefs = Constants.getGlobalPrefs(getContext());
        mPrefs.registerOnSharedPreferenceChangeListener(this);
        maybeStart();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mPrefs != null) {
            mPrefs.unregisterOnSharedPreferenceChangeListener(this);
        }
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            maybeStart();
        } else {
            stop();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        // the permission prompt returns focus here once it's answered
        if (hasWindowFocus) {
            maybeStart();
        }
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (PREF_SPECTRUM.equals(key)) {
            if (isEnabled(getContext())) {
                maybeStart();
            } else {
                stop();
            }
        }
    }

    private void maybeStart() {
        if (mVisualizer != null || !isEnabled(getContext())) {
            return;
        }
        if (getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            mVisualizer = new Visualizer(0);
            mVisualizer.setEnabled(false);
            mVisualizer.setCaptureSize(Math.min(1024, Visualizer.getCaptureSizeRange()[1]));
            mVisualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer v, byte[] waveform, int rate) {
                }

                @Override
                public void onFftDataCapture(Visualizer v, byte[] fft, int rate) {
                    onFft(fft);
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true);
            mVisualizer.setEnabled(true);
        } catch (Throwable t) {
            stop();
        }
    }

    private void stop() {
        if (mVisualizer != null) {
            try {
                mVisualizer.setEnabled(false);
                mVisualizer.release();
            } catch (Throwable t) {
                // ignored
            }
            mVisualizer = null;
        }
        java.util.Arrays.fill(mTargets, 0f);
        postInvalidateOnAnimation();
    }

    private void onFft(byte[] fft) {
        final int bins = fft.length / 2;
        if (bins < 4) {
            return;
        }
        for (int b = 0; b < BANDS; b++) {
            int lo = Math.max(1, (int) Math.pow(bins, b / (float) BANDS));
            int hi = Math.max(lo + 1, (int) Math.pow(bins, (b + 1) / (float) BANDS));
            hi = Math.min(hi, bins);
            float peak = 0f;
            for (int k = lo; k < hi; k++) {
                final float re = fft[2 * k];
                final float im = fft[2 * k + 1];
                peak = Math.max(peak, (float) Math.hypot(re, im));
            }
            mTargets[b] = Math.min(1f, (float) (Math.log10(1 + peak) / Math.log10(1 + 128)));
        }
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final float w = getWidth();
        final float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        final float slot = w / BANDS;
        final float barW = slot * 0.5f;
        boolean moving = false;
        for (int b = 0; b < BANDS; b++) {
            final float t = mTargets[b];
            // rise fast, fall slowly
            mLevels[b] += (t - mLevels[b]) * (t > mLevels[b] ? 0.5f : 0.12f);
            if (Math.abs(t - mLevels[b]) > 0.005f || mLevels[b] > 0.005f) {
                moving = true;
            }
            final float bh = mLevels[b] * h * 0.9f;
            if (bh < 1f) {
                continue;
            }
            final float left = b * slot + (slot - barW) / 2f;
            canvas.drawRoundRect(left, h - bh, left + barW, h, barW / 2f, barW / 2f, mPaint);
        }
        if (moving && mVisualizer != null) {
            postInvalidateOnAnimation();
        }
    }
}
