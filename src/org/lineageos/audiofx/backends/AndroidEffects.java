/*
 * SPDX-FileCopyrightText: 2016 The CyanogenMod Project
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.audiofx.backends;

import android.media.AudioDeviceInfo;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.BassBoost;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.PresetReverb;
import android.media.audiofx.Virtualizer;
import android.util.Log;

import org.lineageos.audiofx.Constants;

/**
 * EffectSet which comprises standard Android effects
 */
class AndroidEffects extends EffectSetWithAndroidEq {

    /**
     * Session-specific bassboost
     */
    private BassBoost mBassBoost;

    /**
     * Session-specific virtualizer
     */
    private Virtualizer mVirtualizer;

    /**
     * Session-specific reverb
     */
    private PresetReverb mPresetReverb;

    /**
     * LightningOS: session-specific loudness boost and dynamics (leveller + dialogue)
     */
    private LoudnessEnhancer mLoudness;
    private DynamicsProcessing mDynamics;
    private boolean mLeveler;
    private boolean mDialogue;
    private boolean mDynamicsWanted;
    private boolean mPreEqActive;

    public AndroidEffects(int sessionId, AudioDeviceInfo deviceInfo) {
        super(sessionId, deviceInfo);
    }

    @Override
    protected void onCreate() {
        super.onCreate();

        mBassBoost = new BassBoost(100, mSessionId);
        mVirtualizer = new Virtualizer(100, mSessionId);
        mPresetReverb = new PresetReverb(100, mSessionId);

        // optional effects: never fail the whole set if these are missing
        try {
            mLoudness = new LoudnessEnhancer(mSessionId);
        } catch (Exception e) {
            Log.w(TAG, "LoudnessEnhancer unavailable for session " + mSessionId, e);
            mLoudness = null;
        }
        try {
            DynamicsProcessing.Config config = new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                    true, org.lineageos.audiofx.TenBandEq.BANDS, // pre-eq (10-band mode)
                    true, 1,  // multi-band compressor (one band = leveller)
                    true, 3,  // post-eq (dialogue)
                    true)     // limiter
                    .build();
            mDynamics = new DynamicsProcessing(100, mSessionId, config);
            mDynamics.setEnabled(false);
        } catch (Exception e) {
            Log.w(TAG, "DynamicsProcessing unavailable for session " + mSessionId, e);
            mDynamics = null;
        }
    }

    @Override
    public void release() {
        super.release();

        try {
            if (mBassBoost != null) {
                mBassBoost.release();
            }
        } catch (Exception e) {
            // ignored;
        }
        try {
            if (mVirtualizer != null) {
                mVirtualizer.release();
            }
        } catch (Exception e) {
            // ignored
        }
        try {
            if (mPresetReverb != null) {
                mPresetReverb.release();
            }
        } catch (Exception e) {
            // ignored
        }
        try {
            if (mLoudness != null) {
                mLoudness.release();
            }
        } catch (Exception e) {
            // ignored
        }
        try {
            if (mDynamics != null) {
                mDynamics.release();
            }
        } catch (Exception e) {
            // ignored
        }
        mBassBoost = null;
        mVirtualizer = null;
        mPresetReverb = null;
        mLoudness = null;
        mDynamics = null;
    }

    @Override
    public synchronized void setDevice(AudioDeviceInfo deviceInfo) {
        super.setDevice(deviceInfo);
    }

    @Override
    public void setGlobalEnabled(boolean globalEnabled) {
        super.setGlobalEnabled(globalEnabled);

        if (!globalEnabled) {
            // disable everything. it will get explictly enabled
            // individually when necessary.
            try {
                if (mVirtualizer != null) {
                    mVirtualizer.setEnabled(false);
                }
            } catch (Exception e) {
                Log.e(TAG, "Unable to disable virtualizer!", e);
            }
            try {
                if (mBassBoost != null) {
                    mBassBoost.setEnabled(false);
                }
            } catch (Exception e) {
                Log.e(TAG, "Unable to disable bass boost!", e);
            }
            try {
                if (mPresetReverb != null) {
                    mPresetReverb.setEnabled(false);
                }
            } catch (Exception e) {
                Log.e(TAG, "Unable to disable reverb!", e);
            }
            try {
                if (mLoudness != null) {
                    mLoudness.setEnabled(false);
                }
            } catch (Exception e) {
                Log.e(TAG, "Unable to disable loudness boost!", e);
            }
            try {
                if (mDynamics != null) {
                    mDynamics.setEnabled(false);
                }
            } catch (Exception e) {
                Log.e(TAG, "Unable to disable dynamics!", e);
            }
        }
    }

    @Override
    public boolean hasVirtualizer() {
        return mVirtualizer != null;
    }

    @Override
    public boolean hasReverb() {
        return mPresetReverb != null;
    }

    @Override
    public boolean hasBassBoost() {
        return mBassBoost != null;
    }

    @Override
    public void enableBassBoost(boolean enable) {
        try {
            if (mBassBoost != null) {
                mBassBoost.setEnabled(enable);
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to " + (enable ? "enable" : "disable") + " bass boost!", e);
        }
    }

    @Override
    public void setBassBoostStrength(short strength) {
        setParameterSafe(mBassBoost, BassBoost.PARAM_STRENGTH, strength);
    }

    @Override
    public void enableVirtualizer(boolean enable) {
        try {
            if (mVirtualizer != null) {
                mVirtualizer.setEnabled(enable);
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to " + (enable ? "enable" : "disable") + " virtualizer!", e);
        }
    }

    @Override
    public void setVirtualizerStrength(short strength) {
        setParameterSafe(mVirtualizer, Virtualizer.PARAM_STRENGTH, strength);
    }

    @Override
    public void enableReverb(boolean enable) {
        try {
            if (mPresetReverb != null) {
                mPresetReverb.setEnabled(enable);
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to " + (enable ? "enable" : "disable") + " preset reverb!", e);
        }

    }

    @Override
    public void setReverbPreset(short preset) {
        setParameterSafe(mPresetReverb, PresetReverb.PARAM_PRESET, preset);
    }

    private void updateDynamicsEnabled() {
        if (mDynamics == null) {
            return;
        }
        try {
            mDynamics.setEnabled(mGlobalEnabled && (mDynamicsWanted || mPreEqActive));
        } catch (Exception e) {
            Log.e(TAG, "Unable to update dynamics state", e);
        }
    }

    private static float clampDb(float db) {
        return Math.max(-24f, Math.min(24f, db));
    }

    /**
     * LightningOS: 10 levels on a phone with fewer native bands means 10-band mode, which runs
     * on DynamicsProcessing's pre-EQ while the native equaliser stays flat.
     */
    @Override
    public void setEqualizerLevelsDecibels(float[] levels) {
        final int bands = org.lineageos.audiofx.TenBandEq.BANDS;
        if (mDynamics != null && levels != null && levels.length == bands
                && getNumEqualizerBands() < bands) {
            super.setEqualizerLevelsDecibels(new float[getNumEqualizerBands()]);
            try {
                DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, true, bands);
                for (int i = 0; i < bands; i++) {
                    eq.setBand(i, new DynamicsProcessing.EqBand(true,
                            org.lineageos.audiofx.TenBandEq.CUTOFFS_HZ[i], clampDb(levels[i])));
                }
                mDynamics.setPreEqAllChannelsTo(eq);
                mPreEqActive = true;
            } catch (Exception e) {
                Log.e(TAG, "Unable to set 10-band levels", e);
            }
            updateDynamicsEnabled();
            return;
        }
        if (mPreEqActive && mDynamics != null) {
            try {
                mDynamics.setPreEqAllChannelsTo(new DynamicsProcessing.Eq(true, false, bands));
            } catch (Exception e) {
                // ignored
            }
            mPreEqActive = false;
            updateDynamicsEnabled();
        }
        super.setEqualizerLevelsDecibels(levels);
    }

    @Override
    public void setEqualizerBandLevel(short band, float level) {
        if (mPreEqActive && mDynamics != null && band >= 0
                && band < org.lineageos.audiofx.TenBandEq.BANDS) {
            try {
                // level arrives in millibels
                mDynamics.setPreEqBandAllChannelsTo(band, new DynamicsProcessing.EqBand(true,
                        org.lineageos.audiofx.TenBandEq.CUTOFFS_HZ[band], clampDb(level / 100f)));
            } catch (Exception e) {
                Log.e(TAG, "Unable to set 10-band level for band " + band, e);
            }
            return;
        }
        super.setEqualizerBandLevel(band, level);
    }

    @Override
    public boolean hasLoudnessEnhancer() {
        return mLoudness != null;
    }

    @Override
    public void setLoudnessGain(int gainMb) {
        if (mLoudness == null) {
            return;
        }
        try {
            mLoudness.setTargetGain(Math.max(0, gainMb));
            mLoudness.setEnabled(gainMb > 0);
        } catch (Exception e) {
            Log.e(TAG, "Unable to set loudness gain " + gainMb, e);
        }
    }

    @Override
    public boolean hasDynamics() {
        return mDynamics != null;
    }

    @Override
    public void setDynamics(boolean leveler, boolean dialogue, boolean night, int balance) {
        if (mDynamics == null) {
            return;
        }
        mLeveler = leveler;
        mDialogue = dialogue;
        try {
            // Compressor: leveller is gentle, night mode squeezes harder
            final boolean compress = leveler || night;
            DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(true, compress, 1);
            mDynamics.setMbcAllChannelsTo(mbc);
            mDynamics.setMbcBandAllChannelsTo(0, new DynamicsProcessing.MbcBand(
                    compress, 20000f,
                    night ? 5f : 10f,      // attack ms
                    night ? 300f : 250f,   // release ms
                    night ? 5f : 3f,       // ratio
                    night ? -38f : -28f,   // threshold dB
                    8f,                    // knee width dB
                    -90f,                  // noise gate threshold dB
                    1f,                    // expander ratio
                    0f,                    // pre gain dB
                    !compress ? 0f : (night ? 10f : 8f))); // make-up gain dB
            // Limiter so make-up gain never clips
            mDynamics.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(
                    true, compress, 0, 1f, 60f, 10f, -2f, 0f));

            // Post-EQ: dialogue lifts speech, night mode tames the bass
            final boolean eqOn = dialogue || night;
            DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, eqOn, 3);
            eq.setBand(0, new DynamicsProcessing.EqBand(eqOn, 250f,
                    (dialogue ? -3f : 0f) + (night ? -6f : 0f)));
            eq.setBand(1, new DynamicsProcessing.EqBand(eqOn, 4500f, dialogue ? 5f : 0f));
            eq.setBand(2, new DynamicsProcessing.EqBand(eqOn, 20000f, dialogue ? 1.5f : 0f));
            mDynamics.setPostEqAllChannelsTo(eq);

            // Balance: attenuate the opposite side, up to 24 dB
            final int b = Math.max(-100, Math.min(100, balance));
            final float att = Math.abs(b) * 0.24f;
            mDynamics.setInputGainbyChannel(0, b > 0 ? -att : 0f);
            mDynamics.setInputGainbyChannel(1, b < 0 ? -att : 0f);

            mDynamicsWanted = compress || eqOn || b != 0;
            updateDynamicsEnabled();
        } catch (Exception e) {
            Log.e(TAG, "Unable to set dynamics leveler=" + leveler + " dialogue=" + dialogue
                    + " night=" + night + " balance=" + balance, e);
        }
    }

    @Override
    public int getBrand() {
        return Constants.EFFECT_TYPE_ANDROID;
    }

    private void setParameterSafe(AudioEffect e, int p, short v) {
        if (e == null) {
            return;
        }
        try {
            e.setParameter(p, v);
        } catch (Exception ex) {
            Log.e(TAG, "Failed to set param " + p + " for effect " + e.getDescriptor().name, ex);
        }
    }
}
