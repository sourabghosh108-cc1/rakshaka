package com.rakshaka.app.location;

/**
 * Explicit location freshness states so stale or unavailable positions
 * are never presented as current.
 */
public enum LocationStatus {
    UNAVAILABLE("Location unavailable"),
    SEARCHING("Searching GPS satellites"),
    FRESH("GPS fix current"),
    STALE("Location stale (cached)");

    private final String label;

    LocationStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
