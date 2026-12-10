package com.rakshaka.app.proximity;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import com.rakshaka.app.core.OperationMode;

/**
 * Centralized radius and distance policy shared by BLE, Wi-Fi Direct, Mesh Relay,
 * and nearby-responder notifications.
 */
public final class ProximityPolicyStore {
    public static final int MIN_METERS = 5;
    public static final int MAX_METERS = 500;
    public static final int DEFAULT_TEST_METERS = 50;
    public static final int PRODUCTION_TARGET_METERS = 500;
    public static final int STEP_METERS = 5;

    private static final String PREFS = "rakshaka_proximity_prefs";
    private static final String KEY_TEST_RADIUS_M = "radio_proximity_meters";

    private final SharedPreferences prefs;

    public ProximityPolicyStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public int getConfiguredTestRadiusMeters() {
        int raw = prefs.getInt(KEY_TEST_RADIUS_M, DEFAULT_TEST_METERS);
        return sanitizeMeters(raw);
    }

    public void setConfiguredTestRadiusMeters(int meters) {
        prefs.edit().putInt(KEY_TEST_RADIUS_M, sanitizeMeters(meters)).apply();
    }

    /**
     * Centralized effective radius governed by OperationMode:
     * Production uses 500 m; Testing Mode uses the configured 5 m - 500 m value.
     */
    public int getEffectiveRadiusMeters(OperationMode mode) {
        if (mode == OperationMode.PRODUCTION) {
            return PRODUCTION_TARGET_METERS;
        }
        return getConfiguredTestRadiusMeters();
    }

    public static int sanitizeMeters(int meters) {
        int clamped = Math.max(MIN_METERS, Math.min(MAX_METERS, meters));
        return Math.max(MIN_METERS, (clamped / STEP_METERS) * STEP_METERS);
    }

    /**
     * Computes approximate geodesic distance in metres between two WGS-84 points.
     */
    public static float calculateDistanceMeters(double lat1, double lon1, double lat2, double lon2) {
        float[] results = new float[1];
        Location.distanceBetween(lat1, lon1, lat2, lon2, results);
        return results[0];
    }
}
