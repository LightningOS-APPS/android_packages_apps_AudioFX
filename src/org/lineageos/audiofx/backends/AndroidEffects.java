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

    // LightningOS: mastering state (headroom, limiter, output gain, ISO 226 loudness)
    private boolean mNight;
    private int mBalance;
    private boolean mHeadroomAuto = true;
    private boolean mLimiterOn = true;
    private float mOutputGainDb;
    private float[] mLoudnessComp;
    private float[] mEqLevels = new float[0];
    private boolean mBassOn;
    private int mBassStrength;
    private boolean mVirtOn;
    private int mVirtStrength;

    // LightningOS: precision options
    private boolean mBitPerfect = true;   // neutral effects switch off entirely
    private int mKneeDb = 6;              // 0 = hard limiter only
    private boolean mPBassOn;
    private float mPBassGainDb;
    private float mPBassCutoffHz = 100f;

    // tone shaping per 10-band region (TenBandEq.CUTOFFS_HZ)
    private static final float[] DIALOGUE_DB = {-3f, -3f, -3f, -1.5f, 1f, 3f, 5f, 4f, 1.5f, 1f};
    private static final float[] NIGHT_DB = {-6f, -6f, -5f, -3f, 0f, 0f, 0f, 0f, 0f, 0f};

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
                    true, 2,  // multi-band compressor: [bass shelf | rest]
                    true, org.lineageos.audiofx.TenBandEq.BANDS, // post-eq (tone + mastering)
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
        mBassOn = enable;
        try {
            if (mBassBoost != null) {
                mBassBoost.setEnabled(enable && !(mBitPerfect && mBassStrength <= 0));
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to " + (enable ? "enable" : "disable") + " bass boost!", e);
        }
    }

    @Override
    public void setBassBoostStrength(short strength) {
        mBassStrength = strength;
        applyDynamics();
        setParameterSafe(mBassBoost, BassBoost.PARAM_STRENGTH, strength);
        if (mBassOn) enableBassBoost(true);
    }

    @Override
    public void enableVirtualizer(boolean enable) {
        mVirtOn = enable;
        try {
            if (mVirtualizer != null) {
                mVirtualizer.setEnabled(enable && !(mBitPerfect && mVirtStrength <= 0));
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to " + (enable ? "enable" : "disable") + " virtualizer!", e);
        }
    }

    @Override
    public void setVirtualizerStrength(short strength) {
        mVirtStrength = strength;
        setParameterSafe(mVirtualizer, Virtualizer.PARAM_STRENGTH, strength);
        if (mVirtOn) enableVirtualizer(true);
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
        mEqLevels = levels == null ? new float[0] : levels.clone();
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
            updateNativeEq(levels);
            applyDynamics();
            return;
        }
        if (mPreEqActive && mDynamics != null) {
            try {
                mDynamics.setPreEqAllChannelsTo(new DynamicsProcessing.Eq(true, false, bands));
            } catch (Exception e) {
                // ignored
            }
            mPreEqActive = false;
        }
        super.setEqualizerLevelsDecibels(levels);
        updateNativeEq(levels);
        applyDynamics();
    }

    /** LightningOS: bit-perfect — a flat native equaliser is switched off, not run at 0 dB. */
    private void updateNativeEq(float[] levels) {
        if (!mGlobalEnabled) return;
        boolean flat = true;
        if (levels != null) {
            for (float l : levels) {
                if (Math.abs(l) > 0.01f) {
                    flat = false;
                    break;
                }
            }
        }
        enableEqualizer(!(mBitPerfect && (flat || mPreEqActive)));
    }

    @Override
    public void setPrecision(boolean bitPerfect, int kneeDb, boolean bassOn, float bassGainDb,
            float bassCutoffHz) {
        mBitPerfect = bitPerfect;
        mKneeDb = Math.max(0, Math.min(12, kneeDb));
        mPBassOn = bassOn;
        mPBassGainDb = Math.max(-12f, Math.min(12f, bassGainDb));
        mPBassCutoffHz = Math.max(20f, Math.min(500f, bassCutoffHz));
        enableBassBoost(mBassOn);
        enableVirtualizer(mVirtOn);
        updateNativeEq(mEqLevels);
        applyDynamics();
    }

    @Override
    public void setEqualizerBandLevel(short band, float level) {
        if (band >= 0 && band < mEqLevels.length) {
            mEqLevels[band] = level / 100f;
            applyDynamics();
        }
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
        mLeveler = leveler;
        mDialogue = dialogue;
        mNight = night;
        mBalance = Math.max(-100, Math.min(100, balance));
        applyDynamics();
    }

    @Override
    public void setMastering(boolean headroomAuto, boolean limiter, float outputGainDb,
            float[] loudnessComp) {
        mHeadroomAuto = headroomAuto;
        mLimiterOn = limiter;
        mOutputGainDb = Math.max(-12f, Math.min(12f, outputGainDb));
        mLoudnessComp = loudnessComp;
        applyDynamics();
    }

    /**
     * One DynamicsProcessing chain for everything:
     * input gain (auto headroom + balance) -> pre-EQ (10-band mode) -> compressor (leveller /
     * night) -> post-EQ (dialogue, night, ISO 226 loudness, output gain) -> limiter.
     */
    private void applyDynamics() {
        if (mDynamics == null) {
            return;
        }
        final int bands = org.lineageos.audiofx.TenBandEq.BANDS;
        try {
            // Multi-band compressor, 2 bands split at the precision-bass cutoff:
            //  - leveller / night: compression on both bands (soft 8 dB knee)
            //  - soft-knee limiter: gentle 20:1 just under the ceiling
            //  - precision bass: band 0 post gain = an exact-cutoff low shelf (or low cut)
            final boolean compress = mLeveler || mNight;
            final boolean pbass = mPBassOn && mPBassGainDb != 0f;
            final boolean softLimit = mLimiterOn && mKneeDb > 0 && !compress;
            final boolean mbcOn = compress || pbass || softLimit;
            mDynamics.setMbcAllChannelsTo(new DynamicsProcessing.Mbc(true, mbcOn, 2));
            final float makeup = !compress ? 0f : (mNight ? 10f : 8f);
            for (int band = 0; band < 2; band++) {
                final float cutoff = band == 0 ? (pbass ? mPBassCutoffHz : 120f) : 20000f;
                final float post = makeup + (band == 0 && pbass ? mPBassGainDb : 0f);
                final DynamicsProcessing.MbcBand mb;
                if (compress) {
                    mb = new DynamicsProcessing.MbcBand(true, cutoff,
                            mNight ? 5f : 10f, mNight ? 300f : 250f, mNight ? 5f : 3f,
                            mNight ? -38f : -28f, 8f, -90f, 1f, 0f, post);
                } else if (softLimit) {
                    mb = new DynamicsProcessing.MbcBand(true, cutoff,
                            1f, 80f, 20f, -1f - mKneeDb / 2f, mKneeDb, -90f, 1f, 0f, post);
                } else {
                    // no compression: ratio 1, only the band's gain
                    mb = new DynamicsProcessing.MbcBand(mbcOn, cutoff,
                            1f, 50f, 1f, 0f, 0f, -90f, 1f, 0f, post);
                }
                mDynamics.setMbcBandAllChannelsTo(band, mb);
            }

            // Post-EQ: tone shaping + loudness compensation, then output gain on top
            float toneBoost = 0f;
            boolean postOn = mOutputGainDb != 0f;
            final DynamicsProcessing.Eq post = new DynamicsProcessing.Eq(true, true, bands);
            for (int i = 0; i < bands; i++) {
                float g = 0f;
                if (mDialogue) g += DIALOGUE_DB[i];
                if (mNight) g += NIGHT_DB[i];
                if (mLoudnessComp != null && i < mLoudnessComp.length) g += mLoudnessComp[i];
                toneBoost = Math.max(toneBoost, g);
                if (g != 0f) postOn = true;
                post.setBand(i, new DynamicsProcessing.EqBand(true,
                        org.lineageos.audiofx.TenBandEq.CUTOFFS_HZ[i], g + mOutputGainDb));
            }
            post.setEnabled(postOn);
            mDynamics.setPostEqAllChannelsTo(post);

            // Auto headroom: pull the input down by the biggest boost so nothing clips
            float eqPeak = 0f;
            for (float l : mEqLevels) eqPeak = Math.max(eqPeak, l);
            final float bassDb = (mBassOn ? mBassStrength / 1000f * 9f : 0f)
                    + (pbass ? Math.max(0f, mPBassGainDb) : 0f);
            final float headroom = mHeadroomAuto
                    ? Math.min(24f, eqPeak + toneBoost + bassDb) : 0f;

            // Input gain per channel: headroom + balance (attenuate the opposite side)
            final float att = Math.abs(mBalance) * 0.24f;
            mDynamics.setInputGainbyChannel(0, -headroom - (mBalance > 0 ? att : 0f));
            mDynamics.setInputGainbyChannel(1, -headroom - (mBalance < 0 ? att : 0f));

            // Limiter: brick-wall safety at -1 dBFS, or the gentler one for leveller/night
            final boolean limit = mLimiterOn || compress || mOutputGainDb > 0f;
            mDynamics.setLimiterAllChannelsTo(compress
                    ? new DynamicsProcessing.Limiter(true, limit, 0, 1f, 60f, 10f, -2f, 0f)
                    : new DynamicsProcessing.Limiter(true, limit, 0, 0.5f, 50f, 20f, -1f, 0f));

            // Bit-perfect: with nothing to do (no boost, cut, compression or balance) the whole
            // chain switches off instead of passing audio through at unity gain
            final boolean active = compress || pbass || postOn || mBalance != 0
                    || headroom > 0f || mPreEqActive;
            mDynamicsWanted = mBitPerfect ? active : (active || limit);
            updateDynamicsEnabled();
        } catch (Exception e) {
            Log.e(TAG, "Unable to apply dynamics", e);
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
