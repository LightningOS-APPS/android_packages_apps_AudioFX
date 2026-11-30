/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.service.AudioFxService;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * LightningOS: back up / restore every AudioFX setting (global prefs, presets and each
 * output's settings) as one JSON file.
 */
public final class SettingsBackup {

    public static final int REQ_BACKUP = 7103;
    public static final int REQ_RESTORE = 7104;

    private SettingsBackup() {
    }

    public static void startBackup(Activity a) {
        a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "audiofx-backup.json"), REQ_BACKUP);
    }

    public static void startRestore(Activity a) {
        a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*"), REQ_RESTORE);
    }

    public static boolean onActivityResult(Activity a, int requestCode, int resultCode,
            Intent data) {
        if (requestCode != REQ_BACKUP && requestCode != REQ_RESTORE) {
            return false;
        }
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return true;
        }
        if (requestCode == REQ_BACKUP) {
            backup(a, data.getData());
        } else {
            restore(a, data.getData());
        }
        return true;
    }

    private static String[] prefFiles(Activity a) {
        final String[] files = new File(a.getDataDir(), "shared_prefs").list();
        if (files == null) return new String[0];
        final String[] names = new String[files.length];
        int n = 0;
        for (String f : files) {
            if (f.endsWith(".xml")) names[n++] = f.substring(0, f.length() - 4);
        }
        return java.util.Arrays.copyOf(names, n);
    }

    private static void backup(Activity a, Uri uri) {
        try {
            final JSONObject files = new JSONObject();
            for (String name : prefFiles(a)) {
                final JSONObject entries = new JSONObject();
                for (Map.Entry<String, ?> e : a.getSharedPreferences(name, 0).getAll().entrySet()) {
                    final Object v = e.getValue();
                    final JSONObject item = new JSONObject();
                    if (v instanceof Boolean) {
                        item.put("t", "b").put("v", v);
                    } else if (v instanceof Integer) {
                        item.put("t", "i").put("v", v);
                    } else if (v instanceof Long) {
                        item.put("t", "l").put("v", v);
                    } else if (v instanceof Float) {
                        item.put("t", "f").put("v", (double) (Float) v);
                    } else if (v instanceof String) {
                        item.put("t", "s").put("v", v);
                    } else if (v instanceof Set) {
                        item.put("t", "ss").put("v", new JSONArray((Set<?>) v));
                    } else {
                        continue;
                    }
                    entries.put(e.getKey(), item);
                }
                files.put(name, entries);
            }
            final JSONObject root = new JSONObject()
                    .put("app", "AudioFX").put("kind", "settings").put("version", 1)
                    .put("files", files);
            try (OutputStream out = a.getContentResolver().openOutputStream(uri, "wt")) {
                out.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Toast.makeText(a, R.string.backup_done, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(a, R.string.presets_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private static void restore(Activity a, Uri uri) {
        try {
            final StringBuilder sb = new StringBuilder();
            try (InputStream in = a.getContentResolver().openInputStream(uri);
                 BufferedReader r = new BufferedReader(
                         new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            final JSONObject root = new JSONObject(sb.toString());
            if (!"settings".equals(root.optString("kind"))) {
                Toast.makeText(a, R.string.backup_wrong_file, Toast.LENGTH_SHORT).show();
                return;
            }
            final JSONObject files = root.getJSONObject("files");
            final Iterator<String> names = files.keys();
            while (names.hasNext()) {
                final String name = names.next();
                final JSONObject entries = files.getJSONObject(name);
                final SharedPreferences.Editor e = a.getSharedPreferences(name, 0).edit().clear();
                final Iterator<String> keys = entries.keys();
                while (keys.hasNext()) {
                    final String key = keys.next();
                    final JSONObject item = entries.getJSONObject(key);
                    switch (item.getString("t")) {
                        case "b": e.putBoolean(key, item.getBoolean("v")); break;
                        case "i": e.putInt(key, item.getInt("v")); break;
                        case "l": e.putLong(key, item.getLong("v")); break;
                        case "f": e.putFloat(key, (float) item.getDouble("v")); break;
                        case "s": e.putString(key, item.getString("v")); break;
                        case "ss": {
                            final JSONArray arr = item.getJSONArray("v");
                            final Set<String> set = new HashSet<>();
                            for (int i = 0; i < arr.length(); i++) set.add(arr.getString(i));
                            e.putStringSet(key, set);
                            break;
                        }
                    }
                }
                e.commit();
            }
            final MasterConfigControl config = MasterConfigControl.getInstance(a);
            config.getEqualizerManager().applyDefaults();
            config.updateService(AudioFxService.ALL_CHANGED);
            org.lineageos.audiofx.widget.AudioFxWidget.updateAll(a);
            org.lineageos.audiofx.widget.EqWidget.updateAll(a);
            Toast.makeText(a, R.string.restore_done, Toast.LENGTH_SHORT).show();
            a.recreate();
        } catch (Exception e) {
            Toast.makeText(a, R.string.presets_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
