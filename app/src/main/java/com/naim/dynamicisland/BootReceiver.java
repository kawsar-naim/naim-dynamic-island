package com.naim.dynamicisland;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        boolean enabled = context.getSharedPreferences("island", Context.MODE_PRIVATE).getBoolean("enabled", false);
        if (!enabled || !Settings.canDrawOverlays(context)) return;
        Intent service = new Intent(context, IslandService.class);
        service.setAction(IslandService.ACTION_START);
        try {
            context.startForegroundService(service);
        } catch (RuntimeException ignored) {
            // Some Android versions block this start; the island can be started from the app.
        }
    }
}
