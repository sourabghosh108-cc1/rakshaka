package com.rakshaka.app.maps;

/**
 * Represents a downloadable offline geographic region (e.g. West Bengal, India).
 */
public final class MapRegion {
    private final String regionId;
    private final String displayName;
    private final String country;
    private final MapRegionStatus status;
    private final long sizeBytes;
    private final long updatedAtMs;

    public MapRegion(String regionId, String displayName, String country,
                     MapRegionStatus status, long sizeBytes, long updatedAtMs) {
        this.regionId = regionId;
        this.displayName = displayName;
        this.country = country;
        this.status = status;
        this.sizeBytes = sizeBytes;
        this.updatedAtMs = updatedAtMs;
    }

    public String getRegionId() {
        return regionId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getCountry() {
        return country;
    }

    public MapRegionStatus getStatus() {
        return status;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public long getUpdatedAtMs() {
        return updatedAtMs;
    }
}
