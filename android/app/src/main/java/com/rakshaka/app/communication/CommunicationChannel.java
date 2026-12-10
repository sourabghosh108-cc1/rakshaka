package com.rakshaka.app.communication;

/**
 * Contract for any concrete transport pathway orchestrated by CommunicationManager.
 */
public interface CommunicationChannel {
    ChannelType getChannelType();
    boolean isAvailable();
    DeliveryStatus send(EmergencyMessage message);
}
