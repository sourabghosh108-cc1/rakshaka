package com.rakshaka.app.security;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

/**
 * Audits Android runtime permissions accurately per API level without claiming
 * ungranted capabilities are available.
 */
public final class PermissionAuditor {

    public static final class PermissionCheckResult {
        private final String permission;
        private final String featureArea;
        private final boolean granted;
        private final boolean requiredOnThisApi;

        public PermissionCheckResult(String permission, String featureArea, boolean granted, boolean requiredOnThisApi) {
            this.permission = permission;
            this.featureArea = featureArea;
            this.granted = granted;
            this.requiredOnThisApi = requiredOnThisApi;
        }

        public String getPermission() {
            return permission;
        }

        public String getFeatureArea() {
            return featureArea;
        }

        public boolean isGranted() {
            return granted;
        }

        public boolean isRequiredOnThisApi() {
            return requiredOnThisApi;
        }
    }

    private final Context context;

    public PermissionAuditor(Context context) {
        this.context = context.getApplicationContext();
    }

    public List<PermissionCheckResult> auditAll() {
        List<PermissionCheckResult> results = new ArrayList<>();
        results.add(check(Manifest.permission.ACCESS_FINE_LOCATION, "GPS Location", true));
        results.add(check(Manifest.permission.ACCESS_COARSE_LOCATION, "Coarse Location", true));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            results.add(check(Manifest.permission.POST_NOTIFICATIONS, "Emergency Alerts UI", true));
            results.add(check(Manifest.permission.NEARBY_WIFI_DEVICES, "Wi-Fi Direct (Android 13+)", true));
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            results.add(check(Manifest.permission.BLUETOOTH_SCAN, "BLE Scanning (Android 12+)", true));
            results.add(check(Manifest.permission.BLUETOOTH_ADVERTISE, "BLE Advertising (Android 12+)", true));
            results.add(check(Manifest.permission.BLUETOOTH_CONNECT, "BLE Connection (Android 12+)", true));
        }

        results.add(check(Manifest.permission.SEND_SMS, "Emergency SMS", true));
        results.add(check(Manifest.permission.RECORD_AUDIO, "Offline Voice / STT", true));
        results.add(check(Manifest.permission.CALL_PHONE, "Telephony Test / Emergency Call", true));
        results.add(check(Manifest.permission.READ_PHONE_STATE, "Cellular Network State", true));
        return results;
    }

    public String[] getMissingRuntimePermissions() {
        List<String> missing = new ArrayList<>();
        for (PermissionCheckResult r : auditAll()) {
            if (r.isRequiredOnThisApi() && !r.isGranted()) {
                missing.add(r.getPermission());
            }
        }
        return missing.toArray(new String[0]);
    }

    private PermissionCheckResult check(String permission, String area, boolean required) {
        boolean granted = ContextCompat.checkSelfPermission(context, permission)
                == PackageManager.PERMISSION_GRANTED;
        return new PermissionCheckResult(permission, area, granted, required);
    }
}
