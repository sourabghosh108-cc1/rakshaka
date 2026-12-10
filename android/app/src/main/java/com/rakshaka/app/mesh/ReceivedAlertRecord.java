package com.rakshaka.app.mesh;

/**
 * Persisted record of an incoming emergency alert received via BLE, Wi-Fi Direct, or Mesh.
 */
public final class ReceivedAlertRecord {
    private final String dedupId;
    private final String sessionId;
    private final String originDeviceId;
    private final String transport;
    private final String status;
    private final double latitude;
    private final double longitude;
    private final float accuracyMeters;
    private final float distanceMeters;
    private final int hopCount;
    private final int radiusMeters;
    private final long receivedAtMs;
    private final long expiresAtMs;
    private final String summary;

    public ReceivedAlertRecord(String dedupId, String sessionId, String originDeviceId,
                               String transport, String status, double latitude, double longitude,
                               float accuracyMeters, float distanceMeters, int hopCount,
                               int radiusMeters, long receivedAtMs, long expiresAtMs, String summary) {
        this.dedupId = dedupId;
        this.sessionId = sessionId;
        this.originDeviceId = originDeviceId;
        this.transport = transport;
        this.status = status;
        this.latitude = latitude;
        this.longitude = longitude;
        this.accuracyMeters = accuracyMeters;
        this.distanceMeters = distanceMeters;
        this.hopCount = hopCount;
        this.radiusMeters = radiusMeters;
        this.receivedAtMs = receivedAtMs;
        this.expiresAtMs = expiresAtMs;
        this.summary = summary;
    }

    public String getDedupId() {
        return dedupId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getOriginDeviceId() {
        return originDeviceId;
    }

    public String getTransport() {
        return transport;
    }

    public String getStatus() {
        return status;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public float getAccuracyMeters() {
        return accuracyMeters;
    }

    public float getDistanceMeters() {
        return distanceMeters;
    }

    public int getHopCount() {
        return hopCount;
    }

    public int getRadiusMeters() {
        return radiusMeters;
    }

    public long getReceivedAtMs() {
        return receivedAtMs;
    }

    public long getExpiresAtMs() {
        return expiresAtMs;
    }

    public String getSummary() {
        return summary;
    }
}
