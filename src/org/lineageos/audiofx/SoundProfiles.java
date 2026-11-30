/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx;

import android.content.SharedPreferences;
import android.media.audiofx.AudioEffect;

import java.util.HashSet;
import java.util.Set;

/** LightningOS: sound profile values and per-app profile lookup, shared by UI and service. */
public final class SoundProfiles {

    public static final String PROFILE_CUSTOM = "custom";
    public static final String PROFILE_MUSIC = "music";
    public static final String PROFILE_MOVIE = "movie";
    public static final String PROFILE_GAME = "game";
    public static final String PROFILE_VOICE = "voice";

    /** Global (not per-device) prefs. */
    public static final String GLOBAL_PERAPP_AUTO = "audiofx.perapp.auto";
    public static final String GLOBAL_APP_PROFILE_PREFIX = "audiofx.app_profile.";
    public static final String GLOBAL_SEEN_APPS = "audiofx.seen_apps";

    private SoundProfiles() {
    }

    /** bass %, virtualiser %, loudness %, leveller (0/1), dialogue (0/1); null for custom. */
    public static int[] values(String profile) {
        if (profile == null) {
            return null;
        }
        switch (profile) {
            case PROFILE_MUSIC:
                return new int[]{40, 30, 15, 0, 0};
            case PROFILE_MOVIE:
                return new int[]{50, 60, 30, 1, 1};
            case PROFILE_GAME:
                return new int[]{35, 70, 20, 0, 0};
            case PROFILE_VOICE:
                return new int[]{0, 0, 40, 1, 1};
            default:
                return null;
        }
    }

    /** Profile picked automatically from what the app says it's playing. */
    public static String forContentType(int contentType) {
        switch (contentType) {
            case AudioEffect.CONTENT_TYPE_MOVIE:
                return PROFILE_MOVIE;
            case AudioEffect.CONTENT_TYPE_GAME:
                return PROFILE_GAME;
            default:
                return null;
        }
    }

    public static String getAppProfile(SharedPreferences global, String pkg) {
        return pkg == null ? null : global.getString(GLOBAL_APP_PROFILE_PREFIX + pkg, null);
    }

    public static void setAppProfile(SharedPreferences global, String pkg, String profile) {
        final SharedPreferences.Editor e = global.edit();
        if (profile == null) {
            e.remove(GLOBAL_APP_PROFILE_PREFIX + pkg);
        } else {
            e.putString(GLOBAL_APP_PROFILE_PREFIX + pkg, profile);
        }
        e.apply();
    }

    /**
     * The profile that overrides the device settings for one app's audio, or null to just
     * follow the device. An explicit per-app choice wins over the automatic one.
     */
    public static String effectiveProfile(SharedPreferences global, String pkg, int contentType) {
        final String chosen = getAppProfile(global, pkg);
        if (chosen != null) {
            return chosen;
        }
        if (global.getBoolean(GLOBAL_PERAPP_AUTO, true)) {
            return forContentType(contentType);
        }
        return null;
    }

    public static void rememberApp(SharedPreferences global, String pkg) {
        if (pkg == null) {
            return;
        }
        final Set<String> seen = global.getStringSet(GLOBAL_SEEN_APPS, new HashSet<>());
        if (seen.contains(pkg)) {
            return;
        }
        final Set<String> copy = new HashSet<>(seen);
        copy.add(pkg);
        global.edit().putStringSet(GLOBAL_SEEN_APPS, copy).apply();
    }

    public static Set<String> seenApps(SharedPreferences global) {
        return new HashSet<>(global.getStringSet(GLOBAL_SEEN_APPS, new HashSet<>()));
    }
}
