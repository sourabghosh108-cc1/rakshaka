package com.rakshaka.app.emergency;

/**
 * Deterministic central state machine:
 * IDLE -> ACTIVATING -> ACTIVE -> CANCELLING -> RESOLVED (returns to IDLE cleanly).
 */
public enum EmergencyState {
    IDLE("System Ready"),
    ACTIVATING("Activating Emergency Workflow"),
    ACTIVE("Emergency Workflow Active"),
    CANCELLING("Cancelling & Propagating Stop"),
    RESOLVED("Resolved");

    private final String label;

    EmergencyState(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
