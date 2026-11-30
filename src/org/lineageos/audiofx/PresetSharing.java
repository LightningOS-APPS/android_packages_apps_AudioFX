/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.lineageos.audiofx.activity.MasterConfigControl;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** LightningOS: export / import custom EQ presets as a small JSON file. */
public final class PresetSharing {

    public static final int REQ_EXPORT = 7101;
    public static final int REQ_IMPORT = 7102;

    private PresetSharing() {
    }

    public static void startExport(Activity a) {
        if (Constants.getCustomPresets(a).isEmpty()) {
            Toast.makeText(a, R.string.presets_none_to_export, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "audiofx-presets.json");
        a.startActivityForResult(i, REQ_EXPORT);
    }

    public static void startImport(Activity a) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        a.startActivityForResult(i, REQ_IMPORT);
    }

    /** @return true if the result belonged to us */
    public static boolean onActivityResult(Activity a, int requestCode, int resultCode,
            Intent data) {
        if (requestCode != REQ_EXPORT && requestCode != REQ_IMPORT) {
            return false;
        }
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return true;
        }
        if (requestCode == REQ_EXPORT) {
            doExport(a, data.getData());
        } else {
            doImport(a, data.getData());
        }
        return true;
    }

    private static void doExport(Activity a, Uri uri) {
        try {
            JSONArray arr = new JSONArray();
            for (Preset p : Constants.getCustomPresets(a)) {
                arr.put(p.toString());
            }
            JSONObject root = new JSONObject();
            root.put("app", "AudioFX");
            root.put("version", 1);
            root.put("presets", arr);
            try (OutputStream out = a.getContentResolver().openOutputStream(uri, "wt")) {
                out.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Toast.makeText(a, a.getString(R.string.presets_exported, arr.length()),
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(a, R.string.presets_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private static void doImport(Activity a, Uri uri) {
        try {
            StringBuilder sb = new StringBuilder();
            try (InputStream in = a.getContentResolver().openInputStream(uri);
                 BufferedReader r = new BufferedReader(
                         new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            JSONArray arr = new JSONObject(sb.toString()).getJSONArray("presets");

            final MasterConfigControl config = MasterConfigControl.getInstance(a);
            final int bands = config.getEqualizerManager().getNumBands();
            final List<Preset> presets = Constants.getCustomPresets(a);
            final Set<String> names = new HashSet<>();
            for (Preset p : presets) {
                names.add(p.getName());
            }
            int added = 0;
            for (int i = 0; i < arr.length(); i++) {
                Preset.CustomPreset p = Preset.CustomPreset.fromString(arr.getString(i));
                if (p == null || p.getLevels() == null || p.getLevels().length != bands
                        || names.contains(p.getName())) {
                    continue;
                }
                presets.add(p);
                names.add(p.getName());
                added++;
            }
            Constants.saveCustomPresets(a, presets);
            config.getEqualizerManager().applyDefaults();
            config.getCallbacks().notifyPresetsChanged();
            Toast.makeText(a, a.getString(R.string.presets_imported, added),
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(a, R.string.presets_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
