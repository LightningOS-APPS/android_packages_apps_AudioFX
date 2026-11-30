/*
 * SPDX-FileCopyrightText: 2016 The CyanogenMod Project
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.audiofx.service;

import static org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_BASS_ENABLE;
import static org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_BASS_STRENGTH;
import static org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_EQ_PRESET_LEVELS;
import static org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_GLOBAL_ENABLE;
import static org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_REVERB_PRESET;
import static org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_VIRTUALIZER_ENABLE;
import static org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_VIRTUALIZER_STRENGTH;
import static org.lineageos.audiofx.Constants.DEVICE_DEFAULT_GLOBAL_ENABLE;
import static org.lineageos.audiofx.activity.MasterConfigControl.getDeviceIdentifierString;
import static org.lineageos.audiofx.service.AudioFxService.ALL_CHANGED;
import static org.lineageos.audiofx.service.AudioFxService.BASS_BOOST_CHANGED;
import static org.lineageos.audiofx.service.AudioFxService.EQ_CHANGED;
import static org.lineageos.audiofx.service.AudioFxService.REVERB_CHANGED;
import static org.lineageos.audiofx.service.AudioFxService.VIRTUALIZER_CHANGED;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioSystem;
import android.media.audiofx.PresetReverb;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.util.Log;
import android.util.SparseArray;

import org.lineageos.audiofx.backends.EffectSet;
import org.lineageos.audiofx.backends.EffectsFactory;
import org.lineageos.audiofx.eq.EqUtils;

class SessionManager implements AudioOutputChangeListener.AudioOutputChangedCallback {

    private static final String TAG = AudioFxService.TAG;
    private static final boolean DEBUG = Log.isLoggable(TAG, Log.DEBUG);

    private final Context mContext;
    private final Handler mHandler;
    private final DevicePreferenceManager mDevicePrefs;

    /**
     * All fields ending with L should be locked on {@link #mAudioSessionsL}
     */
    private final SparseArray<EffectSet> mAudioSessionsL = new SparseArray<EffectSet>();


    private AudioDeviceInfo mCurrentDevice = null;

    // LightningOS: which app owns each session, and what it says it's playing
    private final SparseArray<String> mSessionPackagesL = new SparseArray<>();
    private final android.util.SparseIntArray mSessionContentL = new android.util.SparseIntArray();

    // audio priority handler messages
    private static final int MSG_UPDATE_DSP = 100;
    private static final int MSG_ADD_SESSION = 101;
    private static final int MSG_REMOVE_SESSION = 102;
    private static final int MSG_UPDATE_FOR_SESSION = 103;
    private static final int MSG_UPDATE_EQ_OVERRIDE = 104;

    public SessionManager(Context context, Handler handler, DevicePreferenceManager devicePrefs,
            AudioDeviceInfo outputDevice) {
        mContext = context;
        mDevicePrefs = devicePrefs;
        mCurrentDevice = outputDevice;
        mHandler = new Handler(handler.getLooper(), new AudioServiceHandler());
    }

    public void onDestroy() {
        synchronized (mAudioSessionsL) {
            mHandler.removeCallbacksAndMessages(null);
            mHandler.getLooper().quit();
        }
    }

    public void update(int flags) {
        if (mHandler == null) {
            return;
        }
        synchronized (mAudioSessionsL) {
            mHandler.obtainMessage(MSG_UPDATE_DSP, flags, 0).sendToTarget();
        }
    }

    public void setOverrideLevels(short band, float level) {
        synchronized (mAudioSessionsL) {
            mHandler.obtainMessage(MSG_UPDATE_EQ_OVERRIDE, band, 0, level).sendToTarget();
        }
    }

    /**
     * LightningOS: ISO 226 compensation for the current media volume. Full volume is taken as
     * an 83 phon reference; every dB the volume is turned down lowers the listening level too.
     */
    private float[] loudnessCompensation() {
        final android.media.AudioManager am =
                mContext.getSystemService(android.media.AudioManager.class);
        final int idx = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
        final int max = Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));
        float volumeDb;
        try {
            volumeDb = am.getStreamVolumeDb(android.media.AudioManager.STREAM_MUSIC, idx,
                    mCurrentDevice != null ? mCurrentDevice.getType()
                            : AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        } catch (Exception e) {
            volumeDb = Float.NEGATIVE_INFINITY;
        }
        if (Float.isInfinite(volumeDb) || Float.isNaN(volumeDb)) {
            // fall back to a 50 dB volume range
            volumeDb = -50f * (1f - idx / (float) max);
        }
        final double phon = Math.max(20, Math.min(83, 83 + volumeDb));
        return org.lineageos.audiofx.backends.Iso226.compensation(phon, 83,
                org.lineageos.audiofx.TenBandEq.FREQS_HZ, 12f);
    }

    /**
     * LightningOS: ISO 226 loudness compensation plus AutoEq headphone correction, both on the
     * 10 ISO bands, summed into one curve for the post-EQ (auto headroom covers the boosts).
     */
    private float[] toneCurve(android.content.SharedPreferences prefs) {
        final float[] loud = prefs.getBoolean(
                org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_LOUDNESS_COMP, false)
                ? loudnessCompensation() : null;
        final float[] hp = org.lineageos.audiofx.HeadphoneCorrection.gainsFor(mContext,
                prefs.getString(org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_HP_MODEL, null),
                prefs.getInt(org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_HP_STRENGTH, 100));
        if (loud == null) return hp;
        if (hp == null) return loud;
        final float[] sum = new float[loud.length];
        for (int i = 0; i < sum.length; i++) sum[i] = loud[i] + (i < hp.length ? hp[i] : 0f);
        return sum;
    }

    public void addSession(int stream, String pkg, int contentType) {
        synchronized (mAudioSessionsL) {
            if (pkg != null) {
                mSessionPackagesL.put(stream, pkg);
            }
            mSessionContentL.put(stream, contentType);
        }
        addSession(stream);
    }

    public void addSession(int stream) {
        synchronized (mAudioSessionsL) {
            // Never auto-attach is someone is recording! We don't want to interfere
            // with any sort of loopback mechanisms.
            final boolean recording = AudioSystem.isSourceActive(0) || AudioSystem.isSourceActive(
                    6);
            if (recording) {
                Log.w(TAG, "Recording in progress, not performing auto-attach!");
                return;
            }
            if (!mHandler.hasMessages(MSG_ADD_SESSION, stream)) {
                mHandler.removeMessages(MSG_REMOVE_SESSION, stream);
                mHandler.obtainMessage(MSG_ADD_SESSION, stream).sendToTarget();
                if (DEBUG) Log.i(TAG, "New audio session: " + stream);
            }
        }
    }

    public void removeSession(int stream) {
        synchronized (mAudioSessionsL) {
            if (!mHandler.hasMessages(MSG_REMOVE_SESSION, stream)) {
                final EffectSet effects = mAudioSessionsL.get(stream);
                if (effects != null) {
                    effects.setMarkedForDeath(true);
                    mHandler.sendMessageDelayed(
                            mHandler.obtainMessage(MSG_REMOVE_SESSION, stream),
                            effects.getReleaseDelay());
                    if (DEBUG) Log.i(TAG, "Audio session queued for removal: " + stream);
                }
            }
        }
    }

    public String getCurrentDeviceIdentifier() {
        return getDeviceIdentifierString(mCurrentDevice);
    }

    public boolean hasActiveSessions() {
        synchronized (mAudioSessionsL) {
            return mAudioSessionsL.size() > 0;
        }
    }

    EffectSet getEffectForSession(int sessionId) {
        synchronized (mAudioSessionsL) {
            return mAudioSessionsL.get(sessionId);
        }
    }

    /**
     * Update the backend with our changed preferences.
     * <p>
     * This must only be called from the HandlerThread!
     */
    private void updateBackendLocked(int flags, EffectSet session) {
        if (Looper.getMainLooper().equals(Looper.myLooper())) {
            throw new IllegalStateException("updateBackend must not be called on the UI thread!");
        }

        final SharedPreferences prefs = mDevicePrefs.getCurrentDevicePrefs();

        if (DEBUG) {
            Log.i(TAG, "+++ updateBackend() called with flags=[" + flags + "], session=[" + session
                    + "]");
        }

        if (session == null) {
            return;
        }

        final boolean globalEnabled = prefs.getBoolean(DEVICE_AUDIOFX_GLOBAL_ENABLE,
                DEVICE_DEFAULT_GLOBAL_ENABLE);

        // LightningOS: per-app / per-content profile overrides device sound settings
        final int sid = session.getSessionId();
        final String profile = org.lineageos.audiofx.SoundProfiles.effectiveProfile(
                org.lineageos.audiofx.Constants.getGlobalPrefs(mContext),
                mSessionPackagesL.get(sid),
                mSessionContentL.get(sid, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC));
        final int[] ov = org.lineageos.audiofx.SoundProfiles.values(profile);
        // AudioFX keeps bass/virtualiser off on the built-in speaker
        final boolean speaker = mCurrentDevice != null
                && mCurrentDevice.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
        final boolean ovKnobs = ov != null && !speaker;

        if ((flags & ALL_CHANGED) > 0) {
            // global bypass toggle
            session.setGlobalEnabled(globalEnabled);
        }

        if (globalEnabled) {
            // tell the backend it's time to party
            if (!session.beginUpdate()) {
                Log.e(TAG, "session " + session + " failed to beginUpdate()");
                return;
            }

            // equalizer
            try {
                if ((flags & EQ_CHANGED) > 0) {
                    // equalizer is always on unless bypassed
                    session.enableEqualizer(true);
                    String savedPreset = prefs.getString(DEVICE_AUDIOFX_EQ_PRESET_LEVELS, null);
                    if (savedPreset != null) {
                        session.setEqualizerLevelsDecibels(
                                EqUtils.stringBandsToFloats(savedPreset));
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error enabling equalizer!", e);
            }

            // bass
            try {
                if ((flags & BASS_BOOST_CHANGED) > 0 && session.hasBassBoost()) {
                    boolean enable = ovKnobs ? ov[0] > 0
                            : prefs.getBoolean(DEVICE_AUDIOFX_BASS_ENABLE, false);
                    session.enableBassBoost(enable);
                    session.setBassBoostStrength(ovKnobs ? (short) (ov[0] * 10)
                            : Short.valueOf(prefs.getString(DEVICE_AUDIOFX_BASS_STRENGTH, "0")));
                }
            } catch (Exception e) {
                Log.e(TAG, "Error enabling bass boost!", e);
            }

            // reverb
            try {
                if ((flags & REVERB_CHANGED) > 0 && session.hasReverb()) {
                    short preset = Short.decode(prefs.getString(DEVICE_AUDIOFX_REVERB_PRESET,
                            String.valueOf(PresetReverb.PRESET_NONE)));
                    session.enableReverb(preset > 0);
                    session.setReverbPreset(preset);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error enabling reverb preset", e);
            }

            // virtualizer
            try {
                if ((flags & VIRTUALIZER_CHANGED) > 0 && session.hasVirtualizer()) {
                    boolean enable = ovKnobs ? ov[1] > 0
                            : prefs.getBoolean(DEVICE_AUDIOFX_VIRTUALIZER_ENABLE, false);
                    session.enableVirtualizer(enable);
                    session.setVirtualizerStrength(ovKnobs ? (short) (ov[1] * 10)
                            : Short.valueOf(prefs.getString(
                                    DEVICE_AUDIOFX_VIRTUALIZER_STRENGTH, "0")));
                }
            } catch (Exception e) {
                Log.e(TAG, "Error enabling virtualizer!");
            }

            // LightningOS: loudness boost (0-100 -> 0-12 dB)
            try {
                if ((flags & AudioFxService.VOLUME_BOOST_CHANGED) > 0
                        && session.hasLoudnessEnhancer()) {
                    session.setLoudnessGain((ov != null ? ov[2] : prefs.getInt(
                            org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_LOUDNESS_STRENGTH, 0))
                            * 12);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error setting loudness boost!", e);
            }

            // LightningOS: volume leveller + dialogue enhancer
            try {
                if ((flags & AudioFxService.DYNAMICS_CHANGED) > 0 && session.hasDynamics()) {
                    final boolean nightAuto = prefs.getBoolean(
                            org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_NIGHT_AUTO, false);
                    final int hour = java.util.Calendar.getInstance()
                            .get(java.util.Calendar.HOUR_OF_DAY);
                    final boolean night = prefs.getBoolean(
                            org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_NIGHT_ENABLE, false)
                            || (nightAuto && (hour >= 22 || hour < 7));
                    session.setDynamics(
                            ov != null ? ov[3] == 1 : prefs.getBoolean(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_LEVELER_ENABLE,
                                    false),
                            ov != null ? ov[4] == 1 : prefs.getBoolean(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_DIALOGUE_ENABLE,
                                    false),
                            night,
                            prefs.getInt(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_BALANCE, 0));
                }
            } catch (Exception e) {
                Log.e(TAG, "Error setting dynamics!", e);
            }

            // LightningOS: mastering (headroom, limiter, output gain, ISO 226 loudness)
            try {
                if ((flags & AudioFxService.DYNAMICS_CHANGED) > 0 && session.hasDynamics()) {
                    session.setMastering(
                            prefs.getBoolean(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_HEADROOM_AUTO,
                                    true),
                            prefs.getBoolean(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_LIMITER, true),
                            prefs.getInt(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_OUTPUT_GAIN, 0),
                            toneCurve(prefs));
                    session.setPrecision(
                            prefs.getBoolean(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_BITPERFECT, true),
                            prefs.getInt(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_LIMITER_KNEE, 6),
                            prefs.getBoolean(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_PBASS_ENABLE,
                                    false),
                            prefs.getInt(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_PBASS_GAIN, 6),
                            prefs.getInt(
                                    org.lineageos.audiofx.Constants.DEVICE_AUDIOFX_PBASS_CUTOFF,
                                    100));
                }
            } catch (Exception e) {
                Log.e(TAG, "Error setting mastering!", e);
            }

            // mic drop
            if (!session.commitUpdate()) {
                Log.e(TAG, "session " + session + " failed to commitUpdate()");
            }
        }
        if (DEBUG) {
            Log.i(TAG, "--- updateBackend() called with flags=[" + flags + "], session=[" + session
                    + "]");
        }
    }

    private class AudioServiceHandler implements Handler.Callback {

        @Override
        public boolean handleMessage(Message msg) {
            synchronized (mAudioSessionsL) {
                EffectSet session = null;
                Integer sessionId = 0;
                int flags = 0;

                switch (msg.what) {
                    case MSG_ADD_SESSION:
                        /**
                         * msg.obj = sessionId
                         */
                        sessionId = (Integer) msg.obj;
                        if (sessionId == null || sessionId <= 0) {
                            break;
                        }

                        session = mAudioSessionsL.get(sessionId);
                        if (session == null) {
                            try {
                                session = new EffectsFactory()
                                        .createEffectSet(mContext, sessionId, mCurrentDevice);
                            } catch (Exception e) {
                                Log.e(TAG, "couldn't create effects for session id: " + sessionId,
                                        e);
                                break;
                            }
                            mAudioSessionsL.put(sessionId, session);
                            if (DEBUG) Log.w(TAG, "added new EffectSet for sessionId=" + sessionId);
                            updateBackendLocked(ALL_CHANGED, session);
                        } else {
                            session.setMarkedForDeath(false);
                        }
                        break;

                    case MSG_REMOVE_SESSION:
                        /**
                         * msg.obj = sessionId
                         */
                        sessionId = (Integer) msg.obj;
                        if (sessionId == null || sessionId <= 0) {
                            break;
                        }

                        session = mAudioSessionsL.get(sessionId);
                        if (session != null && session.isMarkedForDeath()) {
                            mHandler.removeMessages(MSG_UPDATE_FOR_SESSION, sessionId);
                            session.release();
                            mAudioSessionsL.remove(sessionId);
                            mSessionPackagesL.remove(sessionId);
                            mSessionContentL.delete(sessionId);
                            if (DEBUG) Log.w(TAG, "removed and released sessionId=" + sessionId);
                        }

                        break;

                    case MSG_UPDATE_DSP:
                        /**
                         * msg.arg1 = update what flags
                         */
                        flags = msg.arg1;

                        final String mode = getCurrentDeviceIdentifier();
                        if (DEBUG) Log.i(TAG, "Updating to configuration: " + mode);

                        final int N = mAudioSessionsL.size();
                        for (int i = 0; i < N; i++) {
                            sessionId = mAudioSessionsL.keyAt(i);
                            mHandler.obtainMessage(MSG_UPDATE_FOR_SESSION, flags, 0,
                                    sessionId).sendToTarget();
                        }
                        break;

                    case MSG_UPDATE_FOR_SESSION:
                        /**
                         * msg.arg1 = update what flags
                         * msg.arg2 = unused
                         * msg.obj = session id integer (for consistency)
                         */
                        sessionId = (Integer) msg.obj;
                        flags = msg.arg1;

                        if (sessionId == null || sessionId <= 0) {
                            break;
                        }

                        String device = getCurrentDeviceIdentifier();
                        if (DEBUG) {
                            Log.i(TAG, "updating DSP for sessionId=" + sessionId +
                                    ", device=" + device + " flags=" + flags);
                        }

                        session = mAudioSessionsL.get(sessionId);
                        if (session != null) {
                            updateBackendLocked(flags, session);
                        }
                        break;

                    case MSG_UPDATE_EQ_OVERRIDE:
                        for (int i = 0; i < mAudioSessionsL.size(); i++) {
                            sessionId = mAudioSessionsL.keyAt(i);
                            session = mAudioSessionsL.get(sessionId);
                            if (session != null) {
                                session.setEqualizerBandLevel((short) msg.arg1, (float) msg.obj);
                            }
                        }
                        break;
                }
                return true;
            }
        }
    }

    /**
     * Updates the backend and notifies the frontend when the output device has changed
     */
    @Override
    public void onAudioOutputChanged(boolean firstChange, AudioDeviceInfo outputDevice) {
        synchronized (mAudioSessionsL) {
            if (mCurrentDevice == null ||
                    (outputDevice != null && mCurrentDevice.getId() != outputDevice.getId())) {
                mCurrentDevice = outputDevice;
            }

            EffectSet session = null;

            // Update all the sessions for this output which are moving
            final int N = mAudioSessionsL.size();
            for (int i = 0; i < N; i++) {
                session = mAudioSessionsL.valueAt(i);

                session.setDevice(mCurrentDevice);
                updateBackendLocked(ALL_CHANGED, session);
            }
        }
    }
}
