/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.quickeq;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.TextView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import org.lineageos.audiofx.R;
import org.lineageos.audiofx.activity.ActivityMusic;
import org.lineageos.audiofx.activity.EqualizerManager;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.service.AudioFxService;
import org.lineageos.audiofx.widget.EqWidget;

/** LightningOS: floating equaliser opened from the home screen widget. */
public class QuickEqActivity extends Activity {

    private MasterConfigControl mConfig;
    private EqualizerManager mEq;
    private QuickEqView mEqView;
    private TextView mPreset;
    private ChipGroup mChips;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.quick_eq);
        org.lineageos.audiofx.FrostedGlass.applyIfOn(this); // LightningOS
        mConfig = MasterConfigControl.getInstance(this);
        mEq = mConfig.getEqualizerManager();

        // tap outside the card to close
        findViewById(R.id.quick_eq_scrim).setOnClickListener(v -> finish());
        findViewById(R.id.quick_eq_card).setOnClickListener(v -> { });

        mPreset = findViewById(R.id.quick_eq_preset);
        ((TextView) findViewById(R.id.quick_eq_device)).setText(
                MasterConfigControl.getDeviceDisplayString(this, mConfig.getCurrentDevice()));
        mEqView = findViewById(R.id.quick_eq_view);
        mEqView.setListener(this::refresh);
        mChips = findViewById(R.id.quick_eq_presets);

        findViewById(R.id.quick_eq_open).setOnClickListener(v -> {
            startActivity(new Intent(this, ActivityMusic.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
        });

        buildChips();
        refresh();
    }

    @Override
    protected void onStart() {
        super.onStart();
        // bound so every drag reaches the audio service straight away
        mConfig.bindService();
    }

    @Override
    protected void onStop() {
        AudioFxService.requestUpdate(this, AudioFxService.EQ_CHANGED);
        EqWidget.updateAll(this);
        mConfig.unbindService();
        super.onStop();
        if (!isChangingConfigurations()) {
            finish();
        }
    }

    private void buildChips() {
        mChips.removeAllViews();
        for (int i = 0; i < mEq.getPresetCount(); i++) {
            final int index = i;
            Chip c = new Chip(mChips.getContext());
            c.setId(View.generateViewId());
            c.setText(mEq.getLocalizedPresetName(i));
            c.setCheckable(true);
            c.setCheckedIconVisible(false);
            c.setOnClickListener(v -> {
                mEq.setPreset(index);
                refresh();
            });
            mChips.addView(c);
        }
    }

    private void refresh() {
        final int current = mEq.getCurrentPresetIndex();
        mPreset.setText(mEq.getLocalizedPresetName(current));
        for (int i = 0; i < mChips.getChildCount(); i++) {
            ((Chip) mChips.getChildAt(i)).setChecked(i == current);
        }
        final View chip = mChips.getChildAt(current);
        if (chip != null) {
            mChips.post(() -> ((HorizontalScrollView) mChips.getParent()).smoothScrollTo(
                    Math.max(0, chip.getLeft() - chip.getWidth()), 0));
        }
        mEqView.invalidate();
        EqWidget.requestUpdate(this);
    }
}
