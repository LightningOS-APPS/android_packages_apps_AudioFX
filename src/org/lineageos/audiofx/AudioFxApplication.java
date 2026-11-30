/*
 * SPDX-FileCopyrightText: 2014 The CyanogenMod Project
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.audiofx;

import android.app.Application;

public class AudioFxApplication extends Application {

    private static final String TAG = AudioFxApplication.class.getSimpleName();
    private static final boolean DEBUG = false;

    @Override
    public void onCreate() {
        super.onCreate();
        // LightningOS dev build: copy crash traces to the clipboard
        if (getPackageName().endsWith(".dev")) {
            final Thread.UncaughtExceptionHandler prev =
                    Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                try {
                    java.io.StringWriter sw = new java.io.StringWriter();
                    e.printStackTrace(new java.io.PrintWriter(sw));
                    ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                            .setPrimaryClip(android.content.ClipData.newPlainText(
                                    "AudioFX crash", sw.toString()));
                } catch (Throwable ignored) { }
                if (prev != null) prev.uncaughtException(t, e);
            });
        }
    }
}
