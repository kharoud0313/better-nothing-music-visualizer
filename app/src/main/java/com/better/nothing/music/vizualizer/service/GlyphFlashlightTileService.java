package com.better.nothing.music.vizualizer.service;

import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.better.nothing.music.vizualizer.model.DeviceProfile;

/**
 * Quick Settings tile for toggling the independent Glyph Flashlight.
 */
public class GlyphFlashlightTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        refresh();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (GlyphFlashlightService.isActive()) {
            GlyphFlashlightService.requestStop(this);
            refresh(false);
        } else {
            Intent startIntent = new Intent(this, GlyphFlashlightService.class);
            startIntent.setAction(GlyphFlashlightService.ACTION_START);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(startIntent);
            } else {
                startService(startIntent);
            }
            refresh(true);
        }
    }

    private void refresh() {
        refresh(GlyphFlashlightService.isActive());
    }

    private void refresh(boolean active) {
        Tile tile = getQsTile();
        if (tile == null) return;

        boolean glyphAvailable = DeviceProfile.detectDevice() != DeviceProfile.DEVICE_UNKNOWN;
        if (!glyphAvailable) {
            tile.setState(Tile.STATE_UNAVAILABLE);
        } else {
            tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        }
        tile.setLabel("Glyph Flashlight");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(active ? "On" : "Off");
        }
        tile.updateTile();
    }
}
