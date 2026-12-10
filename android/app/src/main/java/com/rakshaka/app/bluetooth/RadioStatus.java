package com.rakshaka.app.bluetooth;

/**
 * Shared radio link states for BLE and Wi-Fi Direct UI reporting.
 */
public enum RadioStatus {
    CONNECTED("Connected"),
    DISCONNECTED("Disconnected"),
    SEARCHING("Searching"),
    RELAYING("Relaying"),
    UNAVAILABLE("Not implemented / Unavailable");

    private final String label;

    RadioStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
