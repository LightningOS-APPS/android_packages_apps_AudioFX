/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.fragment;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.Spatializer;
import android.media.audiofx.AudioEffect;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

import org.lineageos.audiofx.Constants;
import org.lineageos.audiofx.R;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.service.AudioFxService;

import java.util.UUID;

/**
 * LightningOS: "Sound" bottom sheet with Dolby-style profiles, loudness boost,
 * volume leveller, dialogue enhancer and spatial audio.
 */
public final class SoundSheet {

    public static final String PROFILE_CUSTOM = org.lineageos.audiofx.SoundProfiles.PROFILE_CUSTOM;
    public static final String PROFILE_MUSIC = org.lineageos.audiofx.SoundProfiles.PROFILE_MUSIC;
    public static final String PROFILE_MOVIE = org.lineageos.audiofx.SoundProfiles.PROFILE_MOVIE;
    public static final String PROFILE_GAME = org.lineageos.audiofx.SoundProfiles.PROFILE_GAME;
    public static final String PROFILE_VOICE = org.lineageos.audiofx.SoundProfiles.PROFILE_VOICE;

    private static final String[] PROFILES = {
            PROFILE_MUSIC, PROFILE_MOVIE, PROFILE_GAME, PROFILE_VOICE, PROFILE_CUSTOM
    };

    private static int[] profileValues(String profile) {
        return org.lineageos.audiofx.SoundProfiles.values(profile);
    }

    private SoundSheet() {
    }

    public static String getProfile(MasterConfigControl config) {
        return config.getPrefs().getString(Constants.DEVICE_AUDIOFX_PROFILE, PROFILE_CUSTOM);
    }

    public static String profileLabel(Context c, String profile) {
        switch (profile) {
            case PROFILE_MUSIC:
                return c.getString(R.string.sound_profile_music);
            case PROFILE_MOVIE:
                return c.getString(R.string.sound_profile_movie);
            case PROFILE_GAME:
                return c.getString(R.string.sound_profile_game);
            case PROFILE_VOICE:
                return c.getString(R.string.sound_profile_voice);
            default:
                return c.getString(R.string.sound_profile_custom);
        }
    }

    private static boolean isEffectAvailable(UUID type) {
        try {
            for (AudioEffect.Descriptor d : AudioEffect.queryEffects()) {
                if (type.equals(d.type)) {
                    return true;
                }
            }
        } catch (Throwable t) {
            // fall through
        }
        return false;
    }

    private static String balanceLabel(Context c, int value) {
        if (value == 0) {
            return c.getString(R.string.sound_balance_centre);
        }
        return value < 0 ? c.getString(R.string.sound_balance_left, -value)
                : c.getString(R.string.sound_balance_right, value);
    }

    // LightningOS: which implementation of each effect the ROM provides
    private static final UUID[] ENGINE_TYPES = {
            AudioEffect.EFFECT_TYPE_EQUALIZER, AudioEffect.EFFECT_TYPE_BASS_BOOST,
            AudioEffect.EFFECT_TYPE_VIRTUALIZER, AudioEffect.EFFECT_TYPE_PRESET_REVERB,
            AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING, AudioEffect.EFFECT_TYPE_LOUDNESS_ENHANCER
    };
    private static final int[] ENGINE_LABELS = {
            R.string.engine_eq, R.string.engine_bass, R.string.engine_virtualizer,
            R.string.engine_reverb, R.string.engine_dynamics, R.string.engine_loudness
    };

    private static boolean isVendor(String implementor) {
        if (implementor == null) return false;
        final String s = implementor.toLowerCase(java.util.Locale.ROOT);
        return !(s.contains("android open source") || s.contains("google")
                || s.contains("nxp") || s.contains("aosp"));
    }

    private static void buildEngineList(Context c, android.widget.LinearLayout list) {
        AudioEffect.Descriptor[] all;
        try {
            all = AudioEffect.queryEffects();
        } catch (Throwable t) {
            all = new AudioEffect.Descriptor[0];
        }
        if (all == null) all = new AudioEffect.Descriptor[0];
        final float d = c.getResources().getDisplayMetrics().density;
        for (int i = 0; i < ENGINE_TYPES.length; i++) {
            final StringBuilder impls = new StringBuilder();
            for (AudioEffect.Descriptor desc : all) {
                if (!ENGINE_TYPES[i].equals(desc.type)) continue;
                if (impls.length() > 0) impls.append('\n');
                impls.append(desc.implementor).append(" · ").append(c.getString(
                        isVendor(desc.implementor) ? R.string.engine_vendor
                                : R.string.engine_software));
            }
            final TextView name = new TextView(c);
            name.setText(ENGINE_LABELS[i]);
            name.setTextSize(15);
            name.setTextColor(c.getColor(R.color.lfx_on_surface));
            name.setPadding(0, i == 0 ? 0 : (int) (10 * d), 0, 0);
            final TextView value = new TextView(c);
            value.setText(impls.length() > 0 ? impls : c.getString(R.string.engine_missing));
            value.setTextSize(13);
            value.setTextColor(c.getColor(R.color.lfx_on_surface_variant));
            list.addView(name);
            list.addView(value);
        }
    }

    private static boolean isSpeaker(MasterConfigControl config) {
        AudioDeviceInfo d = config.getCurrentDevice();
        return d != null && d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
    }

    /** Writes a whole profile to the current device's prefs and pushes it to the service. */
    public static void applyProfile(MasterConfigControl config, String profile) {
        final SharedPreferences.Editor e = config.getPrefs().edit();
        e.putString(Constants.DEVICE_AUDIOFX_PROFILE, profile);
        final int[] v = profileValues(profile);
        if (v != null) {
            // AudioFX keeps bass/virtualiser off on the built-in speaker, so respect that
            if (!isSpeaker(config)) {
                e.putBoolean(Constants.DEVICE_AUDIOFX_BASS_ENABLE, v[0] > 0);
                e.putString(Constants.DEVICE_AUDIOFX_BASS_STRENGTH, String.valueOf(v[0] * 10));
                e.putBoolean(Constants.DEVICE_AUDIOFX_VIRTUALIZER_ENABLE, v[1] > 0);
                e.putString(Constants.DEVICE_AUDIOFX_VIRTUALIZER_STRENGTH,
                        String.valueOf(v[1] * 10));
            }
            e.putInt(Constants.DEVICE_AUDIOFX_LOUDNESS_STRENGTH, v[2]);
            e.putBoolean(Constants.DEVICE_AUDIOFX_LEVELER_ENABLE, v[3] == 1);
            e.putBoolean(Constants.DEVICE_AUDIOFX_DIALOGUE_ENABLE, v[4] == 1);
        }
        e.apply();
        config.updateService(AudioFxService.BASS_BOOST_CHANGED
                | AudioFxService.VIRTUALIZER_CHANGED
                | AudioFxService.VOLUME_BOOST_CHANGED
                | AudioFxService.DYNAMICS_CHANGED);
    }

    private static void markCustom(MasterConfigControl config) {
        config.getPrefs().edit()
                .putString(Constants.DEVICE_AUDIOFX_PROFILE, PROFILE_CUSTOM).apply();
    }

    public static void show(Activity activity, Runnable onChanged) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        final Context ctx = new ContextThemeWrapper(activity,
                com.google.android.material.R.style.Theme_Material3_DynamicColors_Dark);
        final MasterConfigControl config = MasterConfigControl.getInstance(activity);
        // refresh the main screen and any home screen widgets after a change
        final Runnable changed = () -> {
            org.lineageos.audiofx.widget.AudioFxWidget.updateAll(activity);
            if (onChanged != null) onChanged.run();
        };
        final BottomSheetDialog dialog = new BottomSheetDialog(ctx);
        final View root = LayoutInflater.from(ctx).inflate(R.layout.sound_sheet, null);
        dialog.setContentView(root);

        final ChipGroup chips = root.findViewById(R.id.sound_profiles);
        final Slider loudness = root.findViewById(R.id.loudness_slider);
        final TextView loudnessValue = root.findViewById(R.id.loudness_value);
        final MaterialSwitch leveler = root.findViewById(R.id.leveler_switch);
        final MaterialSwitch dialogue = root.findViewById(R.id.dialogue_switch);
        final MaterialSwitch spatial = root.findViewById(R.id.spatial_switch);
        final View spatialSummary = root.findViewById(R.id.spatial_summary);
        final Slider balance = root.findViewById(R.id.balance_slider);
        final TextView balanceValue = root.findViewById(R.id.balance_value);
        final MaterialSwitch night = root.findViewById(R.id.night_switch);
        final MaterialSwitch nightAuto = root.findViewById(R.id.night_auto_switch);
        final MaterialSwitch perAppAuto = root.findViewById(R.id.perapp_auto_switch);
        final TextView deviceLabel = root.findViewById(R.id.sound_device);

        // Headphone memory: every output keeps its own settings, so say which one this is
        deviceLabel.setText(activity.getString(R.string.sound_for_device,
                MasterConfigControl.getDeviceDisplayString(activity, config.getCurrentDevice())));

        // Per-app profiles
        perAppAuto.setChecked(config.getGlobalPrefs().getBoolean(
                org.lineageos.audiofx.SoundProfiles.GLOBAL_PERAPP_AUTO, true));
        perAppAuto.setOnCheckedChangeListener((b, on) -> {
            config.getGlobalPrefs().edit().putBoolean(
                    org.lineageos.audiofx.SoundProfiles.GLOBAL_PERAPP_AUTO, on).apply();
            config.updateService(AudioFxService.ALL_CHANGED);
        });
        // Live spectrum behind the EQ bars (needs the microphone permission to read the output)
        final MaterialSwitch spectrum = root.findViewById(R.id.spectrum_switch);
        spectrum.setChecked(org.lineageos.audiofx.eq.SpectrumView.isEnabled(activity));
        spectrum.setOnCheckedChangeListener((b, on) -> {
            config.getGlobalPrefs().edit().putBoolean(
                    org.lineageos.audiofx.eq.SpectrumView.PREF_SPECTRUM, on).apply();
            if (on && activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(
                        new String[]{android.Manifest.permission.RECORD_AUDIO}, 7201);
            }
        });

        // Mastering: headroom, limiter, ISO 226 loudness compensation, output gain
        final MaterialSwitch headroom = root.findViewById(R.id.headroom_switch);
        final MaterialSwitch limiter = root.findViewById(R.id.limiter_switch);
        final MaterialSwitch loudComp = root.findViewById(R.id.loudness_comp_switch);
        final Slider outGain = root.findViewById(R.id.output_gain_slider);
        final TextView outGainValue = root.findViewById(R.id.output_gain_value);
        final SharedPreferences mp = config.getPrefs();
        final boolean dpAvailable =
                isEffectAvailable(AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING);
        headroom.setChecked(mp.getBoolean(Constants.DEVICE_AUDIOFX_HEADROOM_AUTO, true));
        limiter.setChecked(mp.getBoolean(Constants.DEVICE_AUDIOFX_LIMITER, true));
        loudComp.setChecked(mp.getBoolean(Constants.DEVICE_AUDIOFX_LOUDNESS_COMP, false));
        final int gain = Math.max(-12, Math.min(12, mp.getInt(Constants.DEVICE_AUDIOFX_OUTPUT_GAIN, 0)));
        outGain.setValue(gain);
        outGainValue.setText(activity.getString(R.string.db_value, (gain > 0 ? "+" : "") + gain));
        for (MaterialSwitch m : new MaterialSwitch[]{headroom, limiter, loudComp}) {
            m.setEnabled(dpAvailable);
        }
        outGain.setEnabled(dpAvailable);
        final android.widget.CompoundButton.OnCheckedChangeListener master = (b, on) -> {
            final String key = b == headroom ? Constants.DEVICE_AUDIOFX_HEADROOM_AUTO
                    : b == limiter ? Constants.DEVICE_AUDIOFX_LIMITER
                    : Constants.DEVICE_AUDIOFX_LOUDNESS_COMP;
            config.getPrefs().edit().putBoolean(key, on).apply();
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
        };
        headroom.setOnCheckedChangeListener(master);
        limiter.setOnCheckedChangeListener(master);
        loudComp.setOnCheckedChangeListener(master);
        outGain.addOnChangeListener((sl, value, fromUser) -> {
            final int v = (int) value;
            outGainValue.setText(activity.getString(R.string.db_value, (v > 0 ? "+" : "") + v));
            if (!fromUser) return;
            config.getPrefs().edit().putInt(Constants.DEVICE_AUDIOFX_OUTPUT_GAIN, v).apply();
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
        });

        // Headphone correction (AutoEq), saved per output like everything else
        final TextView hpModel = root.findViewById(R.id.hp_model);
        final Slider hpStrength = root.findViewById(R.id.hp_strength);
        final TextView hpStrengthValue = root.findViewById(R.id.hp_strength_value);
        final View hpStrengthRow = root.findViewById(R.id.hp_strength_row);
        final Runnable bindHp = () -> {
            final String model = config.getPrefs().getString(Constants.DEVICE_AUDIOFX_HP_MODEL, null);
            final boolean on = model != null
                    && org.lineageos.audiofx.HeadphoneCorrection.find(activity, model) != null;
            hpModel.setText(on ? model : activity.getString(R.string.hp_off));
            hpStrengthRow.setVisibility(on ? View.VISIBLE : View.GONE);
            hpStrength.setVisibility(on ? View.VISIBLE : View.GONE);
            final int st = config.getPrefs().getInt(Constants.DEVICE_AUDIOFX_HP_STRENGTH, 100);
            hpStrength.setValue(Math.round(Math.max(0, Math.min(100, st)) / 10f) * 10f);
            hpStrengthValue.setText(activity.getString(R.string.sound_percent, st));
        };
        bindHp.run();
        root.findViewById(R.id.hp_pick).setOnClickListener(v ->
                HeadphonePickerDialog.show(activity, name -> {
                    final SharedPreferences.Editor e = config.getPrefs().edit();
                    if (name == null) {
                        e.remove(Constants.DEVICE_AUDIOFX_HP_MODEL);
                    } else {
                        e.putString(Constants.DEVICE_AUDIOFX_HP_MODEL, name);
                    }
                    e.apply();
                    config.updateService(AudioFxService.DYNAMICS_CHANGED);
                    bindHp.run();
                }));
        hpStrength.addOnChangeListener((sl, value, fromUser) -> {
            hpStrengthValue.setText(activity.getString(R.string.sound_percent, (int) value));
            if (!fromUser) return;
            config.getPrefs().edit()
                    .putInt(Constants.DEVICE_AUDIOFX_HP_STRENGTH, (int) value).apply();
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
        });

        // Precision bass, limiter knee and bit-perfect
        final MaterialSwitch pbass = root.findViewById(R.id.pbass_switch);
        final Slider pbassGain = root.findViewById(R.id.pbass_gain_slider);
        final Slider pbassCut = root.findViewById(R.id.pbass_cutoff_slider);
        final TextView pbassGainValue = root.findViewById(R.id.pbass_gain_value);
        final TextView pbassCutValue = root.findViewById(R.id.pbass_cutoff_value);
        final Slider knee = root.findViewById(R.id.knee_slider);
        final TextView kneeValue = root.findViewById(R.id.knee_value);
        final MaterialSwitch bitPerfect = root.findViewById(R.id.bitperfect_switch);
        pbass.setChecked(mp.getBoolean(Constants.DEVICE_AUDIOFX_PBASS_ENABLE, false));
        final float pg = Math.max(-12, Math.min(12, mp.getInt(Constants.DEVICE_AUDIOFX_PBASS_GAIN, 6)));
        final int pc = Math.max(20, Math.min(300, mp.getInt(Constants.DEVICE_AUDIOFX_PBASS_CUTOFF, 100)));
        pbassGain.setValue(pg);
        pbassCut.setValue(Math.round(pc / 5f) * 5f);
        pbassGainValue.setText(activity.getString(R.string.db_value, (pg > 0 ? "+" : "") + (int) pg));
        pbassCutValue.setText(activity.getString(R.string.hz_value, pc));
        final int kn = Math.max(0, Math.min(12, mp.getInt(Constants.DEVICE_AUDIOFX_LIMITER_KNEE, 6)));
        knee.setValue(kn);
        kneeValue.setText(kn == 0 ? activity.getString(R.string.knee_hard)
                : activity.getString(R.string.knee_soft, kn));
        bitPerfect.setChecked(mp.getBoolean(Constants.DEVICE_AUDIOFX_BITPERFECT, true));
        for (View v : new View[]{pbass, pbassGain, pbassCut, knee, bitPerfect}) {
            v.setEnabled(dpAvailable);
        }
        pbass.setOnCheckedChangeListener((b, on) -> {
            config.getPrefs().edit().putBoolean(Constants.DEVICE_AUDIOFX_PBASS_ENABLE, on).apply();
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
        });
        bitPerfect.setOnCheckedChangeListener((b, on) -> {
            config.getPrefs().edit().putBoolean(Constants.DEVICE_AUDIOFX_BITPERFECT, on).apply();
            config.updateService(AudioFxService.ALL_CHANGED);
        });
        pbassGain.addOnChangeListener((sl, value, fromUser) -> {
            pbassGainValue.setText(activity.getString(R.string.db_value,
                    (value > 0 ? "+" : "") + (value == (int) value ? String.valueOf((int) value)
                            : String.valueOf(value))));
            if (!fromUser) return;
            config.getPrefs().edit().putInt(Constants.DEVICE_AUDIOFX_PBASS_GAIN,
                    Math.round(value)).apply();
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
        });
        pbassCut.addOnChangeListener((sl, value, fromUser) -> {
            pbassCutValue.setText(activity.getString(R.string.hz_value, (int) value));
            if (!fromUser) return;
            config.getPrefs().edit().putInt(Constants.DEVICE_AUDIOFX_PBASS_CUTOFF,
                    (int) value).apply();
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
        });
        knee.addOnChangeListener((sl, value, fromUser) -> {
            final int v = (int) value;
            kneeValue.setText(v == 0 ? activity.getString(R.string.knee_hard)
                    : activity.getString(R.string.knee_soft, v));
            if (!fromUser) return;
            config.getPrefs().edit().putInt(Constants.DEVICE_AUDIOFX_LIMITER_KNEE, v).apply();
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
        });

        // Mono audio: the system-wide accessibility setting
        final MaterialSwitch mono = root.findViewById(R.id.mono_switch);
        final android.content.ContentResolver cr = activity.getContentResolver();
        mono.setChecked(android.provider.Settings.System.getInt(cr, "master_mono", 0) == 1);
        mono.setOnCheckedChangeListener((b, on) -> {
            try {
                android.provider.Settings.System.putInt(cr, "master_mono", on ? 1 : 0);
            } catch (Throwable t) {
                b.setOnCheckedChangeListener(null);
                b.setChecked(!on);
                Toast.makeText(activity, R.string.mono_unavailable, Toast.LENGTH_SHORT).show();
            }
        });

        // 10-band equaliser (runs on DynamicsProcessing; converts saved levels both ways)
        final MaterialSwitch tenBand = root.findViewById(R.id.ten_band_switch);
        final boolean tenSupported =
                isEffectAvailable(AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING)
                && org.lineageos.audiofx.TenBandEq.isSupported(activity);
        root.findViewById(R.id.ten_band_tile).setVisibility(
                tenSupported ? View.VISIBLE : View.GONE);
        tenBand.setChecked(org.lineageos.audiofx.TenBandEq.isEnabled(activity));
        tenBand.setOnCheckedChangeListener((b, on) -> {
            org.lineageos.audiofx.TenBandEq.setEnabled(activity, on);
            config.getEqualizerManager().applyDefaults();
            config.updateService(AudioFxService.ALL_CHANGED);
            org.lineageos.audiofx.widget.EqWidget.updateAll(activity);
            dialog.dismiss();
            // rebuild the screen with the new number of bars
            activity.recreate();
        });

        root.findViewById(R.id.personal_sound_button).setOnClickListener(v -> {
            dialog.dismiss();
            activity.startActivity(new android.content.Intent(activity,
                    org.lineageos.audiofx.hearing.HearingTestActivity.class));
        });

        root.findViewById(R.id.app_profiles_button).setOnClickListener(
                v -> AppProfilesDialog.show(activity));

        final boolean hasLoudness = isEffectAvailable(AudioEffect.EFFECT_TYPE_LOUDNESS_ENHANCER);
        final boolean hasDynamics =
                isEffectAvailable(AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING);

        // guards listener feedback while we refresh the controls
        final boolean[] binding = {false};

        final Runnable bind = () -> {
            binding[0] = true;
            final SharedPreferences p = config.getPrefs();
            final String current = getProfile(config);
            for (int i = 0; i < chips.getChildCount(); i++) {
                Chip c = (Chip) chips.getChildAt(i);
                c.setChecked(current.equals(c.getTag()));
            }
            final int loud = Math.max(0, Math.min(100,
                    p.getInt(Constants.DEVICE_AUDIOFX_LOUDNESS_STRENGTH, 0)));
            loudness.setValue(Math.round(loud / 5f) * 5f);
            loudnessValue.setText(activity.getString(R.string.sound_percent, loud));
            leveler.setChecked(p.getBoolean(Constants.DEVICE_AUDIOFX_LEVELER_ENABLE, false));
            dialogue.setChecked(p.getBoolean(Constants.DEVICE_AUDIOFX_DIALOGUE_ENABLE, false));
            final int bal = Math.max(-100, Math.min(100,
                    p.getInt(Constants.DEVICE_AUDIOFX_BALANCE, 0)));
            balance.setValue(Math.round(bal / 5f) * 5f);
            balanceValue.setText(balanceLabel(activity, bal));
            night.setChecked(p.getBoolean(Constants.DEVICE_AUDIOFX_NIGHT_ENABLE, false));
            nightAuto.setChecked(p.getBoolean(Constants.DEVICE_AUDIOFX_NIGHT_AUTO, false));
            binding[0] = false;
        };

        for (String profile : PROFILES) {
            Chip c = new Chip(chips.getContext());
            c.setId(View.generateViewId());
            c.setTag(profile);
            c.setText(profileLabel(activity, profile));
            c.setCheckable(true);
            c.setCheckedIconVisible(false);
            c.setOnClickListener(v -> {
                if (binding[0]) return;
                applyProfile(config, profile);
                bind.run();
                changed.run();
            });
            chips.addView(c);
        }

        loudness.setEnabled(hasLoudness);
        loudness.addOnChangeListener((s, value, fromUser) -> {
            loudnessValue.setText(activity.getString(R.string.sound_percent, (int) value));
            if (!fromUser || binding[0]) return;
            config.getPrefs().edit()
                    .putInt(Constants.DEVICE_AUDIOFX_LOUDNESS_STRENGTH, (int) value).apply();
            markCustom(config);
            config.updateService(AudioFxService.VOLUME_BOOST_CHANGED);
            bind.run();
            changed.run();
        });

        leveler.setEnabled(hasDynamics);
        dialogue.setEnabled(hasDynamics);
        final android.widget.CompoundButton.OnCheckedChangeListener dyn = (b, on) -> {
            if (binding[0]) return;
            config.getPrefs().edit()
                    .putBoolean(b == leveler ? Constants.DEVICE_AUDIOFX_LEVELER_ENABLE
                            : Constants.DEVICE_AUDIOFX_DIALOGUE_ENABLE, on).apply();
            markCustom(config);
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
            bind.run();
            changed.run();
        };
        leveler.setOnCheckedChangeListener(dyn);
        dialogue.setOnCheckedChangeListener(dyn);

        // Balance and night mode run on the same dynamics effect
        balance.setEnabled(hasDynamics);
        balance.addOnChangeListener((s, value, fromUser) -> {
            balanceValue.setText(balanceLabel(activity, (int) value));
            if (!fromUser || binding[0]) return;
            config.getPrefs().edit()
                    .putInt(Constants.DEVICE_AUDIOFX_BALANCE, (int) value).apply();
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
        });
        night.setEnabled(hasDynamics);
        nightAuto.setEnabled(hasDynamics);
        final android.widget.CompoundButton.OnCheckedChangeListener nightListener = (b, on) -> {
            if (binding[0]) return;
            config.getPrefs().edit()
                    .putBoolean(b == night ? Constants.DEVICE_AUDIOFX_NIGHT_ENABLE
                            : Constants.DEVICE_AUDIOFX_NIGHT_AUTO, on).apply();
            config.updateService(AudioFxService.DYNAMICS_CHANGED);
        };
        night.setOnCheckedChangeListener(nightListener);
        nightAuto.setOnCheckedChangeListener(nightListener);

        // Spatial audio: system-wide, only shown when the device supports it
        Spatializer sp = null;
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S_V2) {
                sp = activity.getSystemService(AudioManager.class).getSpatializer();
            }
        } catch (Throwable t) {
            // ignored
        }
        final Spatializer spatializer = sp;
        final boolean spatialSupported = spatializer != null
                && spatializer.getImmersiveAudioLevel()
                != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE;
        spatial.setVisibility(spatialSupported ? View.VISIBLE : View.GONE);
        spatialSummary.setVisibility(spatialSupported ? View.VISIBLE : View.GONE);
        if (spatialSupported) {
            spatial.setChecked(spatializer.isEnabled());
            spatial.setOnCheckedChangeListener((b, on) -> {
                try {
                    spatializer.setEnabled(on);
                } catch (Throwable t) {
                    b.setOnCheckedChangeListener(null);
                    b.setChecked(!on);
                    Toast.makeText(activity, R.string.sound_spatial_unavailable,
                            Toast.LENGTH_SHORT).show();
                }
            });
        }

        buildEngineList(activity, root.findViewById(R.id.engine_list));

        if (!hasLoudness || !hasDynamics) {
            root.findViewById(R.id.sound_unsupported).setVisibility(View.VISIBLE);
        }

        bind.run();
        dialog.setOnShowListener(d -> {
            final String current = getProfile(config);
            for (int i = 0; i < chips.getChildCount(); i++) {
                final View c = chips.getChildAt(i);
                if (current.equals(c.getTag())) {
                    ((HorizontalScrollView) chips.getParent()).smoothScrollTo(
                            Math.max(0, c.getLeft() - c.getWidth()), 0);
                }
            }
        });
        dialog.show();
    }
}
