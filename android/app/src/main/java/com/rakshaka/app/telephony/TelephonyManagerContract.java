package com.rakshaka.app.telephony;

/**
 * Contract for Android telephony integration and controlled test calling (Milestone 11).
 */
public interface TelephonyManagerContract {
    boolean isTelephonyHardwareAvailable();
    boolean isTwoWayAiCallAudioSupported();
    String getLimitationNotice();
}
