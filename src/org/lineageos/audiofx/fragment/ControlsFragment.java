/*
 * SPDX-FileCopyrightText: 2016 The CyanogenMod Project
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.audiofx.fragment;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.media.AudioDeviceInfo;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.view.ViewGroup;
import android.widget.CompoundButton;

import androidx.annotation.Nullable;

import com.google.android.material.materialswitch.MaterialSwitch;

import org.lineageos.audiofx.R;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.knobs.KnobCommander;
import org.lineageos.audiofx.knobs.KnobContainer;

public class ControlsFragment extends AudioFxBaseFragment {

    private static final String TAG = ControlsFragment.class.getSimpleName();
    private static final boolean DEBUG = false;

    KnobCommander mKnobCommander;
    KnobContainer mKnobContainer;
    MaterialSwitch mReverbSwitch;
    TextView mSoundSummary;

    private final CompoundButton.OnCheckedChangeListener mReverbListener
            = (buttonView, isChecked) -> mConfig.setReverbEnabled(isChecked);

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mKnobCommander = KnobCommander.getInstance(getActivity());
    }

    @Override
    public void onPause() {
        if (mBypassing && getView() != null) {
            setBypass(getView().findViewById(R.id.compare_tile), false);
        }
        MasterConfigControl.getInstance(getActivity()).getCallbacks().removeDeviceChangedCallback(
                mKnobContainer);
        super.onPause();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshSound();
        MasterConfigControl.getInstance(getActivity()).getCallbacks().addDeviceChangedCallback(
                mKnobContainer);
    }

    @Override
    public void updateFragmentBackgroundColors(int color) {
        if (mKnobContainer != null) {
            mKnobContainer.updateKnobHighlights(color);
        }
        if (mReverbSwitch != null) {
            updateSwitchColor(mReverbSwitch, color);
        }
    }


    public void updateEnabledState() {
        final AudioDeviceInfo device = mConfig.getCurrentDevice();
        boolean currentDeviceEnabled = mConfig.isCurrentDeviceEnabled();

        if (DEBUG) {
            Log.d(TAG, "updating with current device: " + device.getType());
        }

        if (mReverbSwitch != null) {
            mReverbSwitch.setChecked(mConfig.getReverbEnabled());
            mReverbSwitch.setEnabled(currentDeviceEnabled);
        }
    }

    // LightningOS: hold to hear the sound without effects
    private boolean mBypassing;
    private long mCompareDown;

    private void setBypass(View tile, boolean bypass) {
        if (bypass == mBypassing) return;
        mBypassing = bypass;
        mConfig.getPrefs().edit().putBoolean(
                org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_GLOBAL_ENABLE, !bypass).apply();
        mConfig.updateService(org.lineageos.audiofx.service.AudioFxService.ALL_CHANGED);
        if (tile != null) {
            tile.setBackgroundResource(bypass ? R.drawable.expressive_tile_active
                    : R.drawable.expressive_tile);
            final android.widget.ImageView icon = tile.findViewById(R.id.compare_icon);
            if (icon != null) {
                icon.setColorFilter(bypass ? tile.getContext().getColor(R.color.lfx_on_primary) : tile.getContext().getColor(R.color.lfx_on_surface));
            }
        }
    }

    private void setupCompare(View root) {
        final View tile = root.findViewById(R.id.compare_tile);
        if (tile == null) return;
        tile.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    mCompareDown = System.currentTimeMillis();
                    if (mConfig.isCurrentDeviceEnabled()) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        setBypass(v, true);
                    }
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    final boolean wasBypassing = mBypassing;
                    setBypass(v, false);
                    if (System.currentTimeMillis() - mCompareDown < 250) {
                        android.widget.Toast.makeText(getActivity(), wasBypassing
                                        ? R.string.compare_hint : R.string.compare_needs_on,
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                    return true;
            }
            return true;
        });
    }

    private void refreshSound() {
        if (mSoundSummary != null && getActivity() != null) {
            mSoundSummary.setText(SoundSheet.profileLabel(getActivity(),
                    SoundSheet.getProfile(mConfig)));
        }
        if (mKnobContainer != null && mConfig != null) {
            // profiles can change bass/virtualiser, so redraw the dials
            mKnobContainer.onDeviceChanged(mConfig.getCurrentDevice(), false);
        }
    }

    private void updateSwitchColor(MaterialSwitch view, int color) {
        ColorStateList trackStates = new ColorStateList(
                new int[][]{
                        new int[]{-android.R.attr.state_enabled},
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{
                        color,
                        color,
                        Color.GRAY
                }
        );

        view.setTrackTintList(trackStates);
        view.invalidate();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container,
            Bundle savedInstanceState) {
        return inflater.inflate(R.layout.controls_generic, container, false);
    }

    @Override
    public void onViewCreated(View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mKnobContainer = view.findViewById(R.id.knob_container);
        mReverbSwitch = view.findViewById(R.id.reverb_switch);

        // LightningOS: Sound tile opens profiles / loudness / leveller / dialogue / spatial
        mSoundSummary = view.findViewById(R.id.sound_tile_summary);
        final View soundTile = view.findViewById(R.id.sound_tile);
        if (soundTile != null) {
            soundTile.setOnClickListener(v -> SoundSheet.show(getActivity(), this::refreshSound));
        }
        refreshSound();
        setupCompare(view);

        updateFragmentBackgroundColors(getCurrentBackgroundColor());

        if (mReverbSwitch != null) {
            mReverbSwitch.setOnCheckedChangeListener(mReverbListener);
        }
    }


}
