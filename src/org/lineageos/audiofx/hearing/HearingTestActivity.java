/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.hearing;

import android.app.Activity;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import org.lineageos.audiofx.Preset;
import org.lineageos.audiofx.R;
import org.lineageos.audiofx.TenBandEq;
import org.lineageos.audiofx.activity.EqualizerManager;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.backends.Iso226;
import org.lineageos.audiofx.quickeq.QuickEqView;
import org.lineageos.audiofx.service.AudioFxService;

/**
 * LightningOS: personal sound. Plays pulsed tones that slowly get louder; you tap when you hear
 * each one. Your thresholds are compared with normal hearing (ISO 226 threshold contour) and
 * turned into an EQ curve (half-gain rule), saved as a "Personal sound" preset.
 */
public class HearingTestActivity extends Activity {

    private static final float[] TEST_HZ = {250f, 500f, 1000f, 2000f, 4000f, 8000f};
    private static final int RATE = 48000;
    private static final float START_DB = -72f;
    private static final float END_DB = -6f;
    private static final float STEP_DB = 2f;

    private enum State { INTRO, TESTING, RESULT }

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final float[] mThresholds = new float[TEST_HZ.length];

    private State mState = State.INTRO;
    private int mIndex;
    private volatile boolean mHeard;
    private volatile boolean mStopped;
    private volatile float mCurrentDb;
    private Thread mToneThread;

    private TextView mTitle, mBody, mStep;
    private LinearProgressIndicator mProgress;
    private MaterialButton mHear, mPrimary, mSecondary;
    private QuickEqView mResult;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.hearing_test);
        org.lineageos.audiofx.FrostedGlass.applyIfOn(this); // LightningOS
        mTitle = findViewById(R.id.ht_title);
        mBody = findViewById(R.id.ht_body);
        mStep = findViewById(R.id.ht_step);
        mProgress = findViewById(R.id.ht_progress);
        mHear = findViewById(R.id.ht_hear);
        mPrimary = findViewById(R.id.ht_primary);
        mSecondary = findViewById(R.id.ht_secondary);
        mResult = findViewById(R.id.ht_result);

        mHear.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            mHeard = true;
        });
        mPrimary.setOnClickListener(v -> {
            if (mState == State.INTRO) {
                startTest();
            } else {
                finish();
            }
        });
        mSecondary.setOnClickListener(v -> {
            if (mState == State.TESTING) {
                // can't hear it at all: count it as the loudest step
                mCurrentDb = END_DB;
                mHeard = true;
            } else if (mState == State.RESULT) {
                startTest();
            } else {
                finish();
            }
        });
        showIntro();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopTone();
        if (mState == State.TESTING) {
            showIntro();
        }
    }

    private void showIntro() {
        mState = State.INTRO;
        mTitle.setText(R.string.ht_title);
        mBody.setText(R.string.ht_intro);
        mStep.setVisibility(View.GONE);
        mProgress.setVisibility(View.GONE);
        mHear.setVisibility(View.GONE);
        mResult.setVisibility(View.GONE);
        mPrimary.setVisibility(View.VISIBLE);
        mPrimary.setText(R.string.ht_start);
        mSecondary.setText(android.R.string.cancel);
    }

    private void startTest() {
        mState = State.TESTING;
        mIndex = 0;
        mTitle.setText(R.string.ht_listen);
        mBody.setText(R.string.ht_listen_body);
        mStep.setVisibility(View.VISIBLE);
        mProgress.setVisibility(View.VISIBLE);
        mHear.setVisibility(View.VISIBLE);
        mResult.setVisibility(View.GONE);
        mPrimary.setVisibility(View.GONE);
        mSecondary.setText(R.string.ht_cant_hear);
        playTone(0);
    }

    private void playTone(int index) {
        mIndex = index;
        mHeard = false;
        mStopped = false;
        final float hz = TEST_HZ[index];
        mStep.setText(getString(R.string.ht_step, index + 1, TEST_HZ.length,
                hz >= 1000 ? Math.round(hz / 1000) + " kHz" : Math.round(hz) + " Hz"));
        mProgress.setProgressCompat(0, false);

        mToneThread = new Thread(() -> {
            final int on = RATE / 4;           // 250 ms beep
            final int off = RATE / 10;         // 100 ms gap
            final int fade = RATE / 100;       // 10 ms fades, no clicks
            final float[] buf = new float[(on + off) * 2];
            AudioTrack track = null;
            try {
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                                .setSampleRate(RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                                .build())
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setBufferSizeInBytes(buf.length * 4)
                        .build();
                track.play();
                double phase = 0;
                final double inc = 2 * Math.PI * hz / RATE;
                for (float db = START_DB; db <= END_DB && !mHeard && !mStopped; db += STEP_DB) {
                    mCurrentDb = db;
                    final float amp = (float) Math.pow(10, db / 20.0);
                    for (int i = 0; i < on + off; i++) {
                        float s = 0f;
                        if (i < on) {
                            float env = 1f;
                            if (i < fade) env = i / (float) fade;
                            else if (i > on - fade) env = (on - i) / (float) fade;
                            s = (float) (Math.sin(phase) * amp * env);
                            phase += inc;
                        }
                        buf[2 * i] = s;
                        buf[2 * i + 1] = s;
                    }
                    track.write(buf, 0, buf.length, AudioTrack.WRITE_BLOCKING);
                    final int pct = Math.round((db - START_DB) / (END_DB - START_DB) * 100);
                    mMain.post(() -> mProgress.setProgressCompat(pct, true));
                }
            } catch (Exception e) {
                mStopped = true;
            } finally {
                if (track != null) {
                    try {
                        track.stop();
                        track.release();
                    } catch (Exception ignored) {
                    }
                }
            }
            if (mStopped) return;
            // never tapped by the loudest step: treat as not heard at all
            final float result = mHeard ? mCurrentDb : END_DB;
            mMain.post(() -> onToneDone(result));
        });
        mToneThread.start();
    }

    private void stopTone() {
        mStopped = true;
        if (mToneThread != null) {
            try {
                mToneThread.join(500);
            } catch (InterruptedException ignored) {
            }
        }
    }

    private void onToneDone(float thresholdDb) {
        if (mState != State.TESTING) return;
        mThresholds[mIndex] = thresholdDb;
        if (mIndex + 1 < TEST_HZ.length) {
            mMain.postDelayed(() -> {
                if (mState == State.TESTING) playTone(mIndex + 1);
            }, 700);
        } else {
            applyResult();
        }
    }

    /** Thresholds -> EQ: compare with normal hearing, then the half-gain rule. */
    private void applyResult() {
        final float[] loss = new float[TEST_HZ.length];
        float min = Float.MAX_VALUE;
        for (int i = 0; i < TEST_HZ.length; i++) {
            // normal hearing threshold at this frequency (0 phon), relative shape only
            loss[i] = mThresholds[i] - (float) Iso226.spl(TEST_HZ[i], 0);
            min = Math.min(min, loss[i]);
        }
        final float[] gain = new float[TEST_HZ.length];
        for (int i = 0; i < TEST_HZ.length; i++) {
            gain[i] = Math.max(0f, Math.min(10f, (loss[i] - min) * 0.5f));
        }

        final MasterConfigControl config = MasterConfigControl.getInstance(this);
        final EqualizerManager eq = config.getEqualizerManager();
        final int bands = eq.getNumBands();
        final float[] bandHz = new float[bands];
        for (int i = 0; i < bands; i++) bandHz[i] = eq.getCenterFreq(i);
        final float[] levels = TenBandEq.interp(TEST_HZ, gain, bandHz);

        // replace an older "Personal sound" preset
        final String name = getString(R.string.ht_preset_name);
        for (int i = eq.getPresetCount() - 1; i >= 0; i--) {
            if (eq.getPreset(i) instanceof Preset.CustomPreset
                    && !(eq.getPreset(i) instanceof Preset.PermCustomPreset)
                    && name.equals(eq.getLocalizedPresetName(i))) {
                eq.removePreset(i);
            }
        }
        if (!(eq.getCurrentPreset() instanceof Preset.PermCustomPreset)) {
            eq.copyToCustom();
        }
        for (int i = 0; i < bands; i++) {
            eq.setLevel(i, Math.max(eq.getMinDB(), Math.min(eq.getMaxDB(), levels[i])), false);
        }
        eq.addPresetFromCustom();
        eq.renameCurrentPreset(name);
        config.updateService(AudioFxService.EQ_CHANGED);
        AudioFxService.requestUpdate(this, AudioFxService.EQ_CHANGED);

        mState = State.RESULT;
        mTitle.setText(R.string.ht_done);
        mBody.setText(R.string.ht_done_body);
        mStep.setVisibility(View.GONE);
        mProgress.setVisibility(View.GONE);
        mHear.setVisibility(View.GONE);
        mResult.setVisibility(View.VISIBLE);
        mResult.invalidate();
        mPrimary.setVisibility(View.VISIBLE);
        mPrimary.setText(R.string.ht_finish);
        mSecondary.setText(R.string.ht_again);
    }
}
