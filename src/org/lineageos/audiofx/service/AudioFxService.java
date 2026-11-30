/*
 * SPDX-FileCopyrightText: 2014-2016 The CyanogenMod Project
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.audiofx.service;

import android.app.Service;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import android.media.audiofx.AudioEffect;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import org.lineageos.audiofx.backends.EffectSet;

import java.lang.ref.WeakReference;

/**
 * This service is responsible for applying all requested effects from the AudioFX UI.
 * <p>
 * Since the AudioFX UI allows for different configurations based on the current output device, the
 * service is also responsible for applying the effects properly based on user configuration, and
 * the current device output state.
 */
public class AudioFxService extends Service
        implements AudioOutputChangeListener.AudioOutputChangedCallback {

    static final String TAG = AudioFxService.class.getSimpleName();

    public static final boolean DEBUG = Log.isLoggable(TAG, Log.DEBUG);

    public static final String ACTION_DEVICE_OUTPUT_CHANGED
            = "org.lineageos.audiofx.ACTION_DEVICE_OUTPUT_CHANGED";

    public static final String EXTRA_DEVICE = "device";

    // LightningOS: lets tiles/widgets push pref changes to the backend without binding
    public static final String ACTION_UPDATE = "org.lineageos.audiofx.action.UPDATE";
    public static final String EXTRA_FLAGS = "flags";

    public static void requestUpdate(android.content.Context context, int flags) {
        try {
            context.startService(new Intent(context, AudioFxService.class)
                    .setAction(ACTION_UPDATE).putExtra(EXTRA_FLAGS, flags));
        } catch (Exception e) {
            Log.w(TAG, "requestUpdate failed", e);
        }
    }

    // flags for updateService to minimize DSP traffic
    public static final int EQ_CHANGED = 0x1;
    public static final int BASS_BOOST_CHANGED = 0x2;
    public static final int VIRTUALIZER_CHANGED = 0x4;
    public static final int VOLUME_BOOST_CHANGED = 0x10;
    public static final int REVERB_CHANGED = 0x20;
    public static final int DYNAMICS_CHANGED = 0x40;
    public static final int ALL_CHANGED = 0xFF;

    private AudioOutputChangeListener mOutputListener;
    private DevicePreferenceManager mDevicePrefs;
    private SessionManager mSessionManager;
    private Handler mHandler;

    private AudioDeviceInfo mCurrentDevice;

    public static class LocalBinder extends Binder {

        final WeakReference<AudioFxService> mService;

        public LocalBinder(AudioFxService service) {// added a constructor for Stub here
            mService = new WeakReference<AudioFxService>(service);
        }

        private boolean checkService() {
            if (mService.get() == null) {
                Log.e("AudioFx-LocalBinder", "Service was null!");
            }
            return mService.get() != null;
        }

        public void update(int flags) {
            if (checkService()) {
                mService.get().update(flags);
            }
        }

        public void setOverrideLevels(short band, float level) {
            if (checkService()) {
                mService.get().mSessionManager.setOverrideLevels(band, level);
            }
        }

        public EffectSet getEffect(Integer id) {
            if (checkService()) {
                return mService.get().mSessionManager.getEffectForSession(id);
            }
            return null;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (DEBUG) Log.i(TAG, "Starting service.");

        HandlerThread handlerThread = new HandlerThread("AudioFx-Backend");
        handlerThread.start();
        mHandler = new Handler(handlerThread.getLooper());

        mOutputListener = new AudioOutputChangeListener(getApplicationContext(), mHandler);
        mOutputListener.addCallback(this);

        mCurrentDevice = mOutputListener.getCurrentDevice();

        mDevicePrefs = new DevicePreferenceManager(getApplicationContext(), mCurrentDevice);
        if (!mDevicePrefs.initDefaults()) {
            stopSelf();
            return;
        }

        mSessionManager = new SessionManager(getApplicationContext(), mHandler, mDevicePrefs,
                mCurrentDevice);
        mOutputListener.addCallback(mDevicePrefs, mSessionManager);

        // LightningOS: loudness compensation follows the media volume
        mVolumeReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context c, Intent i) {
                if (i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                        != android.media.AudioManager.STREAM_MUSIC) {
                    return;
                }
                mHandler.removeCallbacks(mVolumeUpdate);
                mHandler.postDelayed(mVolumeUpdate, 150);
            }
        };
        final android.content.IntentFilter volumeFilter =
                new android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION");
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mVolumeReceiver, volumeFilter, RECEIVER_EXPORTED);
        } else {
            registerReceiver(mVolumeReceiver, volumeFilter);
        }
    }

    private android.content.BroadcastReceiver mVolumeReceiver;
    private final Runnable mVolumeUpdate = () -> {
        if (mSessionManager != null) {
            update(DYNAMICS_CHANGED);
        }
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (DEBUG) {
            Log.i(TAG, "onStartCommand() called with " + "intent = [" + intent + "], flags = ["
                    + flags + "], startId = [" + startId + "]");
        }
        if (intent != null && intent.getAction() != null) {
            String action = intent.getAction();
            int sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION,
                    AudioEffect.ERROR_BAD_VALUE);
            String pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME);

            if (action.equals(ACTION_UPDATE)) {
                if (mSessionManager != null) {
                    update(intent.getIntExtra(EXTRA_FLAGS, ALL_CHANGED));
                }
            } else if (action.equals(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)) {
                final int contentType = intent.getIntExtra(AudioEffect.EXTRA_CONTENT_TYPE,
                        AudioEffect.CONTENT_TYPE_MUSIC);
                if (pkg != null && !pkg.equals(getPackageName())) {
                    org.lineageos.audiofx.SoundProfiles.rememberApp(
                            org.lineageos.audiofx.Constants.getGlobalPrefs(this), pkg);
                }
                mSessionManager.addSession(sessionId, pkg, contentType);
            } else if (action.equals(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)) {
                mSessionManager.removeSession(sessionId);
            }
        }
        return START_STICKY;
    }

    @Override
    public synchronized void onAudioOutputChanged(boolean firstChange,
            AudioDeviceInfo outputDevice) {
        if (outputDevice == null) {
            return;
        }

        mCurrentDevice = outputDevice;

        if (DEBUG) {
            Log.d(TAG, "Broadcasting device changed event");
        }

        // Update the UI with the change
        Intent intent = new Intent(ACTION_DEVICE_OUTPUT_CHANGED);
        intent.putExtra("device", outputDevice.getId());
        LocalBroadcastManager.getInstance(getApplicationContext()).sendBroadcast(intent);
    }

    @Override
    public void onDestroy() {
        if (DEBUG) Log.i(TAG, "Stopping service.");
        if (mVolumeReceiver != null) {
            try {
                unregisterReceiver(mVolumeReceiver);
            } catch (Exception e) {
                // ignored
            }
        }

        mOutputListener.removeCallback(this, mSessionManager, mDevicePrefs);
        if (mSessionManager != null) {
            mSessionManager.onDestroy();
        }

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return new LocalBinder(this);
    }

    @Override
    public void onTrimMemory(int level) {
        if (DEBUG) Log.d(TAG, "onTrimMemory: level=" + level);
        switch (level) {
            case TRIM_MEMORY_BACKGROUND:
            case TRIM_MEMORY_MODERATE:
            case TRIM_MEMORY_RUNNING_MODERATE:
            case TRIM_MEMORY_COMPLETE:
                if (DEBUG) Log.d(TAG, "killing service if no effects active.");
                mHandler.postDelayed(() -> {
                    if (!mSessionManager.hasActiveSessions()) {
                        stopSelf();
                        Log.w(TAG, "self destructing, no sessions active and nothing to do.");
                    }
                }, 1000);
                break;
            case android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL:
            case android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW:
            case android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN:
                break;
        }
    }

    /**
     * Queue up a backend update.
     */
    private void update(int flags) {
        mSessionManager.update(flags);
    }
}
