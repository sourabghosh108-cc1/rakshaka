package com.rakshaka.app.core;

/**
 * Represents a single Rakshaka module capability, its target milestone, and honest validation status.
 */
public final class FeatureCapability {
    private final String id;
    private final String name;
    private final int milestone;
    private final CapabilityStatus status;
    private final String details;

    public FeatureCapability(String id, String name, int milestone, CapabilityStatus status, String details) {
        this.id = id;
        this.name = name;
        this.milestone = milestone;
        this.status = status;
        this.details = details;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getMilestone() {
        return milestone;
    }

    public CapabilityStatus getStatus() {
        return status;
    }

    public String getDetails() {
        return details;
    }
}
