package com.rakshaka.app.emergency;

import com.rakshaka.app.core.OperationMode;
import com.rakshaka.app.location.LocationSnapshot;

/**
 * Shared emergency session record used across GPS, BLE, Wi-Fi Direct, Mesh,
 * Messaging, Calling, and Rakshaka AI.
 */
public final class EmergencyEvent {
    private final String eventId;
    private final String originDeviceId;
    private final EmergencyState state;
    private final OperationMode operationMode;
    private final long activatedAtMs;
    private final long updatedAtMs;
    private final long resolvedAtMs;
    private final double originLatitude;
    private final double originLongitude;
    private final LocationSnapshot locationSnapshot;
    private final int configuredRadiusMeters;
    private final int sequenceNumber;
    private final long expiresAtMs;
    private final String triggerSource;
    private final String notes;
    private final String integrityHash;

    public EmergencyEvent(
            String eventId,
            String originDeviceId,
            EmergencyState state,
            OperationMode operationMode,
            long activatedAtMs,
            long updatedAtMs,
            long resolvedAtMs,
            double originLatitude,
            double originLongitude,
            LocationSnapshot locationSnapshot,
            int configuredRadiusMeters,
            int sequenceNumber,
            long expiresAtMs,
            String triggerSource,
            String notes,
            String integrityHash) {
        this.eventId = eventId;
        this.originDeviceId = originDeviceId;
        this.state = state;
        this.operationMode = operationMode;
        this.activatedAtMs = activatedAtMs;
        this.updatedAtMs = updatedAtMs;
        this.resolvedAtMs = resolvedAtMs;
        this.originLatitude = originLatitude;
        this.originLongitude = originLongitude;
        this.locationSnapshot = locationSnapshot;
        this.configuredRadiusMeters = configuredRadiusMeters;
        this.sequenceNumber = sequenceNumber;
        this.expiresAtMs = expiresAtMs;
        this.triggerSource = triggerSource;
        this.notes = notes;
        this.integrityHash = integrityHash;
    }

    public String getEventId() {
        return eventId;
    }

    public String getOriginDeviceId() {
        return originDeviceId;
    }

    public EmergencyState getState() {
        return state;
    }

    public OperationMode getOperationMode() {
        return operationMode;
    }

    public long getActivatedAtMs() {
        return activatedAtMs;
    }

    public long getUpdatedAtMs() {
        return updatedAtMs;
    }

    public long getResolvedAtMs() {
        return resolvedAtMs;
    }

    public double getOriginLatitude() {
        return originLatitude;
    }

    public double getOriginLongitude() {
        return originLongitude;
    }

    public LocationSnapshot getLocationSnapshot() {
        return locationSnapshot;
    }

    public int getConfiguredRadiusMeters() {
        return configuredRadiusMeters;
    }

    public int getSequenceNumber() {
        return sequenceNumber;
    }

    public long getExpiresAtMs() {
        return expiresAtMs;
    }

    public String getTriggerSource() {
        return triggerSource;
    }

    public String getNotes() {
        return notes;
    }

    public String getIntegrityHash() {
        return integrityHash;
    }
}
