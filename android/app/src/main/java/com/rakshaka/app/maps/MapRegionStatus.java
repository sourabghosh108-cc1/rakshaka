package com.rakshaka.app.maps;

/**
 * Download and availability states for offline OpenStreetMap regions.
 */
public enum MapRegionStatus {
    NOT_DOWNLOADED("Not downloaded"),
    DOWNLOADING("Downloading"),
    DOWNLOADED("Available offline"),
    FAILED("Download failed");

    private final String label;

    MapRegionStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
