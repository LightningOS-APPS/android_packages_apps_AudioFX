/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * LightningOS: headphone correction curves from AutoEq (github.com/jaakkopasanen/AutoEq,
 * MIT, (c) Jaakko Pasanen). 10-band results on the same ISO bands as {@link TenBandEq}, one
 * entry per model (best measurement source kept), bundled as res/raw/autoeq.tsv.
 */
public final class HeadphoneCorrection {

    public static final class Model {
        public final String name;
        public final char type;   // 'o' over-ear, 'i' in-ear, 'e' earbud
        public final String source;
        public final float[] gains;

        Model(String name, char type, String source, float[] gains) {
            this.name = name;
            this.type = type;
            this.source = source;
            this.gains = gains;
        }
    }

    private static List<Model> sModels;
    private static Map<String, Model> sByName;

    private HeadphoneCorrection() {
    }

    public static synchronized List<Model> models(Context c) {
        if (sModels != null) return sModels;
        final List<Model> list = new ArrayList<>(6200);
        final Map<String, Model> map = new HashMap<>(8192);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                c.getResources().openRawResource(R.raw.autoeq), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                final String[] p = line.split("\t");
                if (p.length != 4) continue;
                final String[] g = p[3].split(",");
                if (g.length != TenBandEq.BANDS) continue;
                final float[] gains = new float[g.length];
                for (int i = 0; i < g.length; i++) gains[i] = Float.parseFloat(g[i]);
                final Model m = new Model(p[0], p[1].isEmpty() ? ' ' : p[1].charAt(0), p[2],
                        gains);
                list.add(m);
                map.put(m.name, m);
            }
        } catch (Exception e) {
            // no data: correction just stays unavailable
        }
        sModels = list;
        sByName = map;
        return list;
    }

    public static Model find(Context c, String name) {
        if (name == null) return null;
        models(c);
        return sByName.get(name);
    }

    /** Correction in dB per 10-band region, scaled by strength (0-100), or null. */
    public static float[] gainsFor(Context c, String name, int strength) {
        final Model m = find(c, name);
        if (m == null || strength <= 0) return null;
        final float k = Math.min(100, strength) / 100f;
        final float[] out = new float[m.gains.length];
        for (int i = 0; i < out.length; i++) out[i] = m.gains[i] * k;
        return out;
    }
}
