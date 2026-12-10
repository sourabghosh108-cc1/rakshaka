package com.rakshaka.app.location;

/**
 * Immutable location snapshot preserving coordinates, accuracy, provider,
 * optional readable address, and explicit freshness status.
 */
public final class LocationSnapshot {
    private final LocationStatus status;
    private final double latitude;
    private final double longitude;
    private final float accuracyMeters;
    private final long timestampMs;
    private final String provider;
    private final String readableAddress;

    public LocationSnapshot(
            LocationStatus status,
            double latitude,
            double longitude,
            float accuracyMeters,
            long timestampMs,
            String provider,
            String readableAddress) {
        this.status = status;
        this.latitude = latitude;
        this.longitude = longitude;
        this.accuracyMeters = accuracyMeters;
        this.timestampMs = timestampMs;
        this.provider = provider == null ? "none" : provider;
        this.readableAddress = readableAddress == null ? "" : readableAddress;
    }

    public LocationSnapshot(
            LocationStatus status,
            double latitude,
            double longitude,
            float accuracyMeters,
            long timestampMs,
            String provider) {
        this(status, latitude, longitude, accuracyMeters, timestampMs, provider, "");
    }

    public static LocationSnapshot unavailable() {
        return new LocationSnapshot(LocationStatus.UNAVAILABLE, 0.0, 0.0, -1f, 0L, "none", "");
    }

    public LocationStatus getStatus() {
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

    public long getTimestampMs() {
        return timestampMs;
    }

    public String getProvider() {
        return provider;
    }

    public String getReadableAddress() {
        return readableAddress;
    }

    public boolean hasCoordinates() {
        return status == LocationStatus.FRESH || status == LocationStatus.STALE;
    }

    public String toGoogleMapsUrl() {
        if (!hasCoordinates()) {
            return "Unavailable";
        }
        return String.format(java.util.Locale.US, "https://maps.google.com/?q=%.6f,%.6f", latitude, longitude);
    }
}
