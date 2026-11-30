/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.fragment;

import android.app.Activity;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.lineageos.audiofx.HeadphoneCorrection;
import org.lineageos.audiofx.R;
import org.lineageos.audiofx.activity.MasterConfigControl;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** LightningOS: searchable list of AutoEq headphone models (plus "Off"). */
public final class HeadphonePickerDialog {

    private HeadphonePickerDialog() {
    }

    private static String typeLabel(Context c, char t) {
        switch (t) {
            case 'o': return c.getString(R.string.hp_type_over);
            case 'i': return c.getString(R.string.hp_type_in);
            case 'e': return c.getString(R.string.hp_type_earbud);
            default: return "";
        }
    }

    /** @param onPicked receives the model name, or null for "Off" */
    public static void show(Activity activity, Consumer<String> onPicked) {
        final Context ctx = new ContextThemeWrapper(activity,
                com.google.android.material.R.style.Theme_Material3_DynamicColors_Dark);
        final float d = activity.getResources().getDisplayMetrics().density;
        final List<HeadphoneCorrection.Model> all = HeadphoneCorrection.models(activity);
        final List<HeadphoneCorrection.Model> shown = new ArrayList<>(all);

        final LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (20 * d), (int) (8 * d), (int) (20 * d), 0);

        final EditText search = new EditText(ctx);
        search.setHint(R.string.hp_search);
        search.setSingleLine(true);
        root.addView(search);

        final ListView list = new ListView(ctx);
        list.setDivider(null);
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (420 * d)));

        final androidx.appcompat.app.AlertDialog[] dialog = new androidx.appcompat.app.AlertDialog[1];
        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size() + 1;
            }

            @Override
            public Object getItem(int position) {
                return position == 0 ? null : shown.get(position - 1);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                LinearLayout row = (LinearLayout) convert;
                if (row == null) {
                    row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding((int) (4 * d), (int) (10 * d), (int) (4 * d), (int) (10 * d));
                    TextView a = new TextView(ctx);
                    a.setTextSize(16);
                    a.setTextColor(ctx.getColor(R.color.lfx_on_surface));
                    TextView b = new TextView(ctx);
                    b.setTextSize(13);
                    b.setTextColor(ctx.getColor(R.color.lfx_on_surface_variant));
                    row.addView(a);
                    row.addView(b);
                }
                final TextView a = (TextView) row.getChildAt(0);
                final TextView b = (TextView) row.getChildAt(1);
                if (position == 0) {
                    a.setText(R.string.hp_off);
                    b.setText(R.string.hp_off_summary);
                } else {
                    final HeadphoneCorrection.Model m = shown.get(position - 1);
                    a.setText(m.name);
                    final String t = typeLabel(ctx, m.type);
                    b.setText(t.isEmpty() ? m.source : t + " · " + m.source);
                }
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            onPicked.accept(pos == 0 ? null : shown.get(pos - 1).name);
            if (dialog[0] != null) dialog[0].dismiss();
        });

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                final String[] words = s.toString().toLowerCase(Locale.ROOT).trim().split("\\s+");
                shown.clear();
                for (HeadphoneCorrection.Model m : all) {
                    final String n = m.name.toLowerCase(Locale.ROOT);
                    boolean ok = true;
                    for (String w : words) {
                        if (!w.isEmpty() && !n.contains(w)) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) shown.add(m);
                }
                adapter.notifyDataSetChanged();
            }
        });

        // Bluetooth headsets: start with their name in the search box
        final AudioDeviceInfo dev = MasterConfigControl.getInstance(activity).getCurrentDevice();
        if (dev != null && dev.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                && dev.getProductName() != null) {
            search.setText(dev.getProductName().toString());
            search.setSelection(search.getText().length());
        }

        dialog[0] = new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.hp_correction)
                .setView(root)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
