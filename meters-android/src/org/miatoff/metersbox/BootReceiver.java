package org.miatoff.metersbox;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Auto-start on device boot (v3.1.0): when the 상태 화면 toggle is ON,
 * start the collector service as soon as BOOT_COMPLETED arrives, using
 * the last device the collector ran with (or a bonded OBDLink).
 *
 * Android 12+ may refuse a foreground-service start from the boot
 * broadcast; then fall back to opening the app, whose own auto-start
 * (same toggle) starts the collector. On boxes that also block
 * background activity starts, neither path fires and the user opens
 * RaceLink manually — unverified on a real box.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !"android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            return;
        }
        if (!CollectorService.autoStartEnabled(context)) return;
        if (CollectorService.startIfAutoStart(context)) return;
        // No known device yet, or FGS start refused: open the app so its
        // auto-start / device picker can take it from there.
        try {
            Intent open = new Intent(context, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(open);
        } catch (RuntimeException ignored) {
            // Background activity start blocked; nothing else to do.
        }
    }
}
