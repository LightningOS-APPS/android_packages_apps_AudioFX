/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx;

import android.content.Context;
import android.content.SharedPreferences;

import org.lineageos.audiofx.eq.EqUtils;

import java.io.File;

/**
 * LightningOS: optional 10-band equaliser. The service runs it through DynamicsProcessing's
 * pre-EQ; here we rewrite the stored band layout and convert every saved level between the
 * phone's native bands and the 10 ISO bands, keeping the native data to switch back exactly.
 */
public final class TenBandEq {

    public static final String PREF_ENABLED = "audiofx.eq.ten_band";

    private static final String NATIVE_BANDS = "audiofx.eq.native.bands";
    private static final String NATIVE_FREQS = "audiofx.eq.native.freqs";
    private static final String NATIVE_PRESET = "audiofx.eq.native.preset.";

    public static final int BANDS = 10;
    /** ISO octave centres, Hz. */
    public static final float[] FREQS_HZ = {
            31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
    };
    /** Upper edge of each band for DynamicsProcessing (geometric midpoints), Hz. */
    public static final float[] CUTOFFS_HZ = {
            44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 20000f
    };

    private TenBandEq() {
    }

    private static SharedPreferences global(Context c) {
        return Constants.getGlobalPrefs(c);
    }

    public static boolean isEnabled(Context c) {
        return global(c).getBoolean(PREF_ENABLED, false);
    }

    /** Only offered when the phone's own equaliser has fewer than 10 bands. */
    public static boolean isSupported(Context c) {
        final SharedPreferences g = global(c);
        final int nativeBands = isEnabled(c) ? g.getInt(NATIVE_BANDS, 5)
                : Integer.parseInt(g.getString(Constants.EQUALIZER_NUMBER_OF_BANDS, "5"));
        return nativeBands < BANDS;
    }

    private static float[] freqsHzFromMilliHz(String list) {
        final float[] mhz = EqUtils.stringBandsToFloats(list);
        final float[] hz = new float[mhz.length];
        for (int i = 0; i < mhz.length; i++) {
            hz[i] = mhz[i] / 1000f;
        }
        return hz;
    }

    private static String tenFreqsMilliHz() {
        final StringBuilder b = new StringBuilder();
        for (int i = 0; i < BANDS; i++) {
            if (i > 0) b.append(';');
            b.append((int) (FREQS_HZ[i] * 1000));
        }
        return b.toString();
    }

    /** Interpolate levels on a log-frequency axis; ends are held flat. */
    public static float[] interp(float[] srcHz, float[] src, float[] dstHz) {
        final float[] out = new float[dstHz.length];
        for (int i = 0; i < dstHz.length; i++) {
            final double f = Math.log(dstHz[i]);
            if (f <= Math.log(srcHz[0])) {
                out[i] = src[0];
                continue;
            }
            if (f >= Math.log(srcHz[srcHz.length - 1])) {
                out[i] = src[src.length - 1];
                continue;
            }
            for (int k = 0; k < srcHz.length - 1; k++) {
                final double a = Math.log(srcHz[k]);
                final double b = Math.log(srcHz[k + 1]);
                if (f >= a && f <= b) {
                    final double t = (f - a) / (b - a);
                    out[i] = (float) (src[k] + (src[k + 1] - src[k]) * t);
                    break;
                }
            }
        }
        return out;
    }

    private static String convert(String levels, float[] srcHz, float[] dstHz, boolean round) {
        if (levels == null) return null;
        try {
            final float[] v = EqUtils.stringBandsToFloats(levels);
            if (v.length != srcHz.length) return null;
            final float[] o = interp(srcHz, v, dstHz);
            if (round) {
                for (int i = 0; i < o.length; i++) o[i] = Math.round(o[i]);
            }
            return EqUtils.floatLevelsToString(o);
        } catch (Exception e) {
            return null;
        }
    }

    /** Converts per-output levels, the Custom preset and saved custom presets. */
    private static void convertUserLevels(Context c, float[] srcHz, float[] dstHz) {
        final SharedPreferences g = global(c);
        final String custom = convert(g.getString("custom", null), srcHz, dstHz, true);
        if (custom != null) {
            g.edit().putString("custom", custom).apply();
        }

        // saved custom presets: "name|l1;l2;...|locked"
        final SharedPreferences presets = c.getSharedPreferences("custom_presets", 0);
        final SharedPreferences.Editor pe = presets.edit();
        for (String name : presets.getString("preset_names", "").split("\\|")) {
            final String stored = presets.getString(name, null);
            if (stored == null) continue;
            final String[] parts = stored.split("\\|");
            if (parts.length != 3) continue;
            final String lv = convert(parts[1], srcHz, dstHz, false);
            if (lv != null) {
                pe.putString(name, parts[0] + "|" + lv + "|" + parts[2]);
            }
        }
        pe.apply();

        // every output's saved levels
        final File dir = new File(c.getDataDir(), "shared_prefs");
        final String[] files = dir.list();
        if (files == null) return;
        for (String f : files) {
            if (!f.endsWith(".xml")) continue;
            final String name = f.substring(0, f.length() - 4);
            final SharedPreferences p = c.getSharedPreferences(name, 0);
            final String lv = convert(p.getString(Constants.DEVICE_AUDIOFX_EQ_PRESET_LEVELS, null),
                    srcHz, dstHz, false);
            if (lv != null) {
                p.edit().putString(Constants.DEVICE_AUDIOFX_EQ_PRESET_LEVELS, lv).apply();
            }
        }
    }

    /**
     * Makes a level array match the current band count, converting on a log-frequency curve
     * if it was saved with another layout (e.g. 5 bands while 10-band mode is on).
     */
    public static float[] fit(Context c, float[] levels, int bands) {
        if (levels == null) return new float[bands];
        if (levels.length == bands) return levels;
        final SharedPreferences g = global(c);
        final float[] dstHz = freqsHzFromMilliHz(g.getString(Constants.EQUALIZER_CENTER_FREQS,
                tenFreqsMilliHz()));
        if (dstHz.length != bands) return java.util.Arrays.copyOf(levels, bands);
        float[] srcHz = null;
        if (levels.length == BANDS) {
            srcHz = FREQS_HZ;
        } else {
            final String nativeFreqs = g.getString(NATIVE_FREQS, null);
            if (nativeFreqs != null) {
                final float[] n = freqsHzFromMilliHz(nativeFreqs);
                if (n.length == levels.length) srcHz = n;
            }
        }
        if (srcHz == null) {
            // unknown layout: spread it evenly between 60 Hz and 14 kHz
            srcHz = new float[levels.length];
            for (int i = 0; i < levels.length; i++) {
                srcHz[i] = (float) (60 * Math.pow(14000 / 60.0,
                        levels.length == 1 ? 0 : i / (double) (levels.length - 1)));
            }
        }
        return interp(srcHz, levels, dstHz);
    }

    public static synchronized void setEnabled(Context c, boolean on) {
        final SharedPreferences g = global(c);
        if (on == isEnabled(c)) return;
        final int numPresets = Integer.parseInt(
                g.getString(Constants.EQUALIZER_NUMBER_OF_PRESETS, "0"));
        final SharedPreferences.Editor e = g.edit();
        if (on) {
            final int nativeBands = Integer.parseInt(
                    g.getString(Constants.EQUALIZER_NUMBER_OF_BANDS, "5"));
            final String nativeFreqs = g.getString(Constants.EQUALIZER_CENTER_FREQS, null);
            if (nativeFreqs == null || nativeBands >= BANDS) return;
            final float[] nativeHz = freqsHzFromMilliHz(nativeFreqs);

            // keep the native layout so switching back is exact
            e.putInt(NATIVE_BANDS, nativeBands).putString(NATIVE_FREQS, nativeFreqs);
            for (int i = 0; i < numPresets; i++) {
                final String p = g.getString(Constants.EQUALIZER_PRESET + i, null);
                if (p == null) continue;
                e.putString(NATIVE_PRESET + i, p);
                final String ten = convert(p, nativeHz, FREQS_HZ, true);
                if (ten != null) e.putString(Constants.EQUALIZER_PRESET + i, ten);
            }
            e.putString(Constants.EQUALIZER_NUMBER_OF_BANDS, String.valueOf(BANDS));
            e.putString(Constants.EQUALIZER_CENTER_FREQS, tenFreqsMilliHz());
            e.putBoolean(PREF_ENABLED, true);
            e.commit();
            convertUserLevels(c, nativeHz, FREQS_HZ);
        } else {
            final String nativeFreqs = g.getString(NATIVE_FREQS, null);
            if (nativeFreqs == null) {
                e.putBoolean(PREF_ENABLED, false).commit();
                return;
            }
            final float[] nativeHz = freqsHzFromMilliHz(nativeFreqs);
            for (int i = 0; i < numPresets; i++) {
                final String p = g.getString(NATIVE_PRESET + i, null);
                if (p != null) e.putString(Constants.EQUALIZER_PRESET + i, p);
            }
            e.putString(Constants.EQUALIZER_NUMBER_OF_BANDS,
                    String.valueOf(g.getInt(NATIVE_BANDS, nativeHz.length)));
            e.putString(Constants.EQUALIZER_CENTER_FREQS, nativeFreqs);
            e.putBoolean(PREF_ENABLED, false);
            e.commit();
            convertUserLevels(c, FREQS_HZ, nativeHz);
        }
    }

    /**
     * The service rewrites the native band layout when it (re)builds its defaults; put the
     * 10-band layout back if the user had it on.
     */
    public static synchronized void reapplyIfNeeded(Context c) {
        final SharedPreferences g = global(c);
        if (!isEnabled(c)) return;
        if (String.valueOf(BANDS).equals(g.getString(Constants.EQUALIZER_NUMBER_OF_BANDS, ""))) {
            return;
        }
        g.edit().putBoolean(PREF_ENABLED, false).commit();
        setEnabled(c, true);
    }
}
