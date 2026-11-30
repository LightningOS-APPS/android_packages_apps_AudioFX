/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.backends;

/**
 * LightningOS: ISO 226:2003 equal-loudness contours, used for volume-dependent loudness
 * compensation (the Fletcher-Munson effect: at low volume we hear less bass and treble).
 */
public final class Iso226 {

    private static final float[] F = {
            20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f, 200f, 250f, 315f, 400f,
            500f, 630f, 800f, 1000f, 1250f, 1600f, 2000f, 2500f, 3150f, 4000f, 5000f, 6300f,
            8000f, 10000f, 12500f
    };
    private static final double[] AF = {
            0.532, 0.506, 0.480, 0.455, 0.432, 0.409, 0.387, 0.367, 0.349, 0.330, 0.315, 0.301,
            0.288, 0.276, 0.267, 0.259, 0.253, 0.250, 0.246, 0.244, 0.243, 0.243, 0.243, 0.242,
            0.242, 0.245, 0.254, 0.271, 0.301
    };
    private static final double[] LU = {
            -31.6, -27.2, -23.0, -19.1, -15.9, -13.0, -10.3, -8.1, -6.2, -4.5, -3.1, -2.0, -1.1,
            -0.4, 0.0, 0.3, 0.5, 0.0, -2.7, -4.1, -1.0, 1.7, 2.5, 1.2, -2.1, -7.1, -11.2, -10.7,
            -3.1
    };
    private static final double[] TF = {
            78.5, 68.7, 59.5, 51.1, 44.0, 37.5, 31.5, 26.5, 22.1, 17.9, 14.4, 11.4, 8.6, 6.2,
            4.4, 3.0, 2.2, 2.4, 3.5, 1.7, -1.3, -4.2, -6.0, -5.4, -1.5, 6.0, 12.6, 13.9, 12.3
    };

    private Iso226() {
    }

    /** Sound pressure level (dB SPL) for loudness level {@code phon} at table point i. */
    private static double spl(int i, double phon) {
        final double af = 4.47e-3 * (Math.pow(10, 0.025 * phon) - 1.15)
                + Math.pow(0.4 * Math.pow(10, ((TF[i] + LU[i]) / 10.0) - 9), AF[i]);
        return (10.0 / AF[i]) * Math.log10(af) - LU[i] + 94.0;
    }

    /** SPL at any frequency, interpolated on a log-frequency axis. */
    public static double spl(float hz, double phon) {
        if (hz <= F[0]) return spl(0, phon);
        if (hz >= F[F.length - 1]) return spl(F.length - 1, phon);
        for (int i = 0; i < F.length - 1; i++) {
            if (hz >= F[i] && hz <= F[i + 1]) {
                final double t = (Math.log(hz) - Math.log(F[i]))
                        / (Math.log(F[i + 1]) - Math.log(F[i]));
                return spl(i, phon) + (spl(i + 1, phon) - spl(i, phon)) * t;
            }
        }
        return spl(17, phon);
    }

    /**
     * Gain per frequency so that listening at {@code phon} sounds balanced like {@code refPhon}:
     * how much more each frequency needs (relative to 1 kHz) at the quiet level than at the
     * reference. Only boosts, capped at {@code maxDb}.
     */
    public static float[] compensation(double phon, double refPhon, float[] hz, float maxDb) {
        final float[] out = new float[hz.length];
        final double k = spl(1000f, phon);
        final double kRef = spl(1000f, refPhon);
        for (int i = 0; i < hz.length; i++) {
            final double need = (spl(hz[i], phon) - k) - (spl(hz[i], refPhon) - kRef);
            out[i] = (float) Math.max(0, Math.min(maxDb, need));
        }
        return out;
    }
}
