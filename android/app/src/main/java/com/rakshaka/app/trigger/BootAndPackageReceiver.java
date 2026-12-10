package com.rakshaka.app.trigger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.rakshaka.app.core.RakshakaApp;
import com.rakshaka.app.emergency.RakshakaGuardianService;

/**
 * Restarts Rakshaka's Guardian Foreground Service after device reboot or app update,
 * and resumes persisted emergency workflow if an active session existed prior to shutdown.
 */
public final class BootAndPackageReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            RakshakaGuardianService.startServiceCompat(context);
            if (context.getApplicationContext() instanceof RakshakaApp) {
                ((RakshakaApp) context.getApplicationContext())
                        .getServices()
                        .getEmergencyController()
                        .resumeRestoredEmergencyIfActive();
            }
        }
    }
}
