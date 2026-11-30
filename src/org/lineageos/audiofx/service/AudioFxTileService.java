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

/** LightningOS: Quick Settings tile that turns AudioFX on/off for the current output. */
public class AudioFxTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        refresh();
    }

    @Override
    public void onClick() {
        super.onClick();
        final MasterConfigControl config = MasterConfigControl.getInstance(this);
        config.setCurrentDeviceEnabled(!config.isCurrentDeviceEnabled());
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
        final boolean on = config.isCurrentDeviceEnabled();
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.qs_audiofx));
        tile.setSubtitle(on ? SoundSheet.profileLabel(this, SoundSheet.getProfile(config))
                : getString(R.string.qs_off));
        tile.updateTile();
    }
}
