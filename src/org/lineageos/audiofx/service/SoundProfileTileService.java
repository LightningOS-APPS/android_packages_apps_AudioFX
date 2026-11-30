/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.audiofx.service;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import org.lineageos.audiofx.R;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.fragment.SoundSheet;

/** LightningOS: Quick Settings tile that cycles Music → Movie → Game → Voice. */
public class SoundProfileTileService extends TileService {

    private static final String[] CYCLE = {
            SoundSheet.PROFILE_MUSIC, SoundSheet.PROFILE_MOVIE,
            SoundSheet.PROFILE_GAME, SoundSheet.PROFILE_VOICE
    };

    @Override
    public void onStartListening() {
        super.onStartListening();
        refresh();
    }

    @Override
    public void onClick() {
        super.onClick();
        final MasterConfigControl config = MasterConfigControl.getInstance(this);
        final String current = SoundSheet.getProfile(config);
        int next = 0;
        for (int i = 0; i < CYCLE.length; i++) {
            if (CYCLE[i].equals(current)) {
                next = (i + 1) % CYCLE.length;
                break;
            }
        }
        SoundSheet.applyProfile(config, CYCLE[next]);
        AudioFxService.requestUpdate(this, AudioFxService.ALL_CHANGED);
        org.lineageos.audiofx.widget.AudioFxWidget.updateAll(this);
        refresh();
    }

    private void refresh() {
        final Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        final MasterConfigControl config = MasterConfigControl.getInstance(this);
        tile.setState(config.isCurrentDeviceEnabled() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.qs_sound_profile));
        tile.setSubtitle(SoundSheet.profileLabel(this, SoundSheet.getProfile(config)));
        tile.updateTile();
    }
}
