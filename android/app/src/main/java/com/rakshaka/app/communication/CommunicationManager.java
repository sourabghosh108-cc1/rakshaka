package com.rakshaka.app.communication;

import java.util.List;

/**
 * Central communication orchestration contract (implemented in Milestone 5).
 */
public interface CommunicationManager {
    void enqueueMessage(EmergencyMessage message);
    List<EmergencyMessage> getQueuedMessages();
    int getPendingQueueCount();
    void registerChannel(CommunicationChannel channel);
}
