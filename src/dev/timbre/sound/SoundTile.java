package dev.timbre.sound;

import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

public final class SoundTile extends TileService {
    @Override public void onStartListening() {
        super.onStartListening();
        refresh();
    }

    private void refresh() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean on = SoundService.isOn();
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel("声澜音效");
        if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(on ? "已开启" : "已关闭");
        tile.updateTile();
    }

    @Override public void onClick() {
        if (isLocked()) unlockAndRun(new Runnable() {
            @Override public void run() { toggle(); }
        });
        else toggle();
    }

    private void toggle() {
        try {
            if (!SoundService.isOn()) {
                startForegroundService(new Intent(this, SoundService.class).setAction("enable"));
            } else {
                SoundService.switchOff();
            }
            new Handler(getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() { refresh(); }
            }, 500);
        } catch (RuntimeException e) {
            Toast.makeText(this, "请打开声澜启动音效", Toast.LENGTH_SHORT).show();
        }
    }
}
