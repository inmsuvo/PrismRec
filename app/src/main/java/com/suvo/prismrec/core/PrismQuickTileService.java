package com.suvo.prismrec.core;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.suvo.prismrec.R;
import com.suvo.prismrec.ui.QuickRecordActivity;

public final class PrismQuickTileService extends TileService {

    public static void requestSync(Context context) {
        if (context == null) return;
        try {
            TileService.requestListeningState(
                context.getApplicationContext(),
                new ComponentName(context.getApplicationContext(), PrismQuickTileService.class)
            );
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        syncTileUi();
    }

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        syncTileUi();
    }

    @Override
    @SuppressLint("StartActivityAndCollapseDeprecated")
    public void onClick() {
        super.onClick();
        if (RecordingService.isRecordingActive()) {
            Intent stopIntent = new Intent(this, RecordingService.class)
                .setAction(RecordingService.ACTION_STOP);
            try {
                startService(stopIntent);
            } catch (Throwable ignored) {
            }
            updateTileState(false);
            return;
        }

        Runnable launchStart = () -> {
            Intent intent = new Intent(this, QuickRecordActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    PendingIntent pi = PendingIntent.getActivity(
                        this,
                        2026,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                    );
                    startActivityAndCollapse(pi);
                } else {
                    startActivityAndCollapse(intent);
                }
            } catch (Throwable ignored) {
                try {
                    startActivity(intent);
                } catch (Throwable ignored2) {
                }
            }
        };

        if (isLocked()) {
            unlockAndRun(launchStart);
        } else {
            launchStart.run();
        }
    }

    private void syncTileUi() {
        updateTileState(RecordingService.isRecordingActive());
    }

    private void updateTileState(boolean recording) {
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_qs_tile));
        tile.setState(recording ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(recording ? "Stop PrismRec" : "PrismRec");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(recording ? "Recording..." : "Tap to record");
        }
        tile.updateTile();
    }
}
