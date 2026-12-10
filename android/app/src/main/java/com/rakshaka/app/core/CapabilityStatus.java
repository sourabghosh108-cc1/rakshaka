package com.rakshaka.app.core;

/**
 * Standardized validation lifecycle defined in Section 28 of the Rakshaka specification.
 * Statuses must never be skipped.
 */
public enum CapabilityStatus {
    NOT_IMPLEMENTED(1, "1. Not implemented"),
    IMPLEMENTED(2, "2. Implemented"),
    WORKS_IN_EMULATOR(3, "3. Works in emulator"),
    WORKS_ON_PHYSICAL_DEVICE(4, "4. Works on physical device"),
    TESTED_REALISTIC(5, "5. Tested under realistic conditions"),
    VALIDATED_DEPLOYMENT(6, "6. Validated for intended deployment");

    private final int level;
    private final String label;

    CapabilityStatus(int level, String label) {
        this.level = level;
        this.label = label;
    }

    public int getLevel() {
        return level;
    }

    public String getLabel() {
        return label;
    }
}
