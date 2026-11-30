/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.quickeq;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;

import org.lineageos.audiofx.Preset;
import org.lineageos.audiofx.R;
import org.lineageos.audiofx.activity.EqualizerManager;
import org.lineageos.audiofx.activity.MasterConfigControl;

/** LightningOS: compact equaliser with real draggable pill bars, for the pop-up panel. */
public class QuickEqView extends View {

    public interface Listener {
        void onLevelsChanged();
    }

    private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mValue = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mD;

    private EqualizerManager mEq;
    private Listener mListener;
    private int mActive = -1;
    private int mLastStep = Integer.MIN_VALUE;

    public QuickEqView(Context context) {
        this(context, null);
    }

    public QuickEqView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mD = getResources().getDisplayMetrics().density;
        mTrack.setColor(0x24FFFFFF);
        mText.setColor(context.getColor(R.color.lfx_on_surface_variant));
        mText.setTextSize(12 * mD);
        mText.setTextAlign(Paint.Align.CENTER);
        mValue.setColor(context.getColor(R.color.lfx_on_surface));
        mValue.setTextSize(12 * mD);
        mValue.setTextAlign(Paint.Align.CENTER);
        mDash.setColor(0x55FFFFFF);
        mDash.setStrokeWidth(mD);
        mDash.setPathEffect(new DashPathEffect(new float[]{4 * mD, 4 * mD}, 0));
        mEq = MasterConfigControl.getInstance(context).getEqualizerManager();
    }

    public void setListener(Listener l) {
        mListener = l;
    }

    private float labelH() {
        return 22 * mD;
    }

    private float valueH() {
        return 20 * mD;
    }

    private static String freqLabel(float hz) {
        if (hz < 1000f) return String.valueOf(Math.round(hz));
        final float k = Math.round(hz / 100f) / 10f;
        return (k == (int) k ? String.valueOf((int) k) : String.valueOf(k)) + "k";
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        final int bands = mEq.getNumBands();
        final float w = getWidth();
        final float h = getHeight();
        final float top = valueH();
        final float bottom = h - labelH();
        final float barH = bottom - top;
        final float slot = w / bands;
        final float barW = Math.min(slot * 0.62f, 44 * mD);
        final float min = mEq.getMinDB();
        final float max = mEq.getMaxDB();
        final int tint = ColorUtils.blendARGB(
                mEq.getAssociatedPresetColorHex(mEq.getCurrentPresetIndex()), 0xFFFFFFFF, 0.55f);

        final float zeroY = bottom - barH * ((0 - min) / (max - min));
        c.drawLine(slot / 2f - barW / 2f, zeroY, w - slot / 2f + barW / 2f, zeroY, mDash);

        for (int i = 0; i < bands; i++) {
            final float cx = slot * i + slot / 2f;
            final float left = cx - barW / 2f;
            final float r = barW / 2f;
            c.drawRoundRect(left, top, left + barW, bottom, r, r, mTrack);
            final float lvl = mEq.getLevel(i);
            final float frac = Math.max(0f, Math.min(1f, (lvl - min) / (max - min)));
            final float y = Math.min(bottom - barW, bottom - barH * frac);
            mFill.setColor(i == mActive ? 0xFFFFFFFF : tint);
            c.drawRoundRect(left, y, left + barW, bottom, r, r, mFill);
            c.drawText(freqLabel(mEq.getCenterFreq(i)), cx, h - 6 * mD, mText);
            if (i == mActive) {
                final String v = (lvl > 0 ? "+" : "") + String.format("%.1f", lvl);
                c.drawText(v, cx, top - 6 * mD, mValue);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        final int bands = mEq.getNumBands();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (mEq.isEqualizerLocked()) {
                    Toast.makeText(getContext(), R.string.quick_eq_locked,
                            Toast.LENGTH_SHORT).show();
                    return false;
                }
                mActive = Math.max(0, Math.min(bands - 1, (int) (e.getX() / (getWidth()
                        / (float) bands))));
                getParent().requestDisallowInterceptTouchEvent(true);
                // like dragging in the app: built-in presets turn into Custom first
                if (!(mEq.getCurrentPreset() instanceof Preset.CustomPreset)) {
                    mEq.copyToCustom();
                }
                mLastStep = Integer.MIN_VALUE;
                applyY(e.getY());
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (mActive >= 0) applyY(e.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mActive = -1;
                invalidate();
                if (mListener != null) mListener.onLevelsChanged();
                return true;
        }
        return super.onTouchEvent(e);
    }

    private void applyY(float y) {
        final float top = valueH();
        final float bottom = getHeight() - labelH();
        final float frac = Math.max(0f, Math.min(1f, (bottom - y) / (bottom - top)));
        final float min = mEq.getMinDB();
        final float max = mEq.getMaxDB();
        // half-dB steps, with a tick on every whole dB
        final float db = Math.round((min + frac * (max - min)) * 2f) / 2f;
        final int step = Math.round(db);
        if (step != mLastStep) {
            if (mLastStep != Integer.MIN_VALUE) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            mLastStep = step;
        }
        if (db != mEq.getLevel(mActive)) {
            mEq.setLevel(mActive, db, false);
        }
        invalidate();
    }
}
