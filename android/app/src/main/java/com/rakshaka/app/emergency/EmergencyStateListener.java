package com.rakshaka.app.emergency;

/**
 * Listener notified on the main thread when deterministic emergency state changes.
 */
public interface EmergencyStateListener {
    void onEmergencyStateChanged(EmergencyState newState, EmergencyEvent activeEvent);
}
