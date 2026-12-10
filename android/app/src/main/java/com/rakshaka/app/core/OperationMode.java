package com.rakshaka.app.core;

/**
 * Separates controlled development testing from production emergency workflows.
 */
public enum OperationMode {
    DEVELOPMENT_TEST("Development Test Mode"),
    PRODUCTION("Production Mode");

    private final String displayName;

    OperationMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
