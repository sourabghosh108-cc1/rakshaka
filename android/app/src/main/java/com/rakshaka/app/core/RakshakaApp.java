package com.rakshaka.app.core;

import android.app.Application;

import com.rakshaka.app.BuildConfig;
import com.rakshaka.app.emergency.RakshakaGuardianService;

/**
 * Application entry point initializing Rakshaka subsystems and ensuring
 * the Guardian Foreground Service starts to monitor emergency triggers.
 */
public final class RakshakaApp extends Application {
    private ServiceContainer services;

    @Override
    public void onCreate() {
        super.onCreate();
        services = new ServiceContainer(this);
        String deviceId = services.getSecurityManager().getOrCreateDeviceId();
        services.getLocalEventStore().appendAuditLog(
                "APP_BOOT",
                "Rakshaka v" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE
                        + ") started on device " + deviceId
        );
        RakshakaGuardianService.startServiceCompat(this);
        services.getEmergencyController().resumeRestoredEmergencyIfActive();
        services.getBleTransport().startPassiveScanningIfPermitted();
    }

    public ServiceContainer getServices() {
        return services;
    }
}
