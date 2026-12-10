package com.rakshaka.app.communication;

/**
 * Canonical emergency message envelope shared across internet, SMS, BLE, Wi-Fi Direct, and mesh.
 */
public final class EmergencyMessage {
    private final String messageId;
    private final String eventId;
    private final String senderDeviceId;
    private final String recipientId;
    private final ChannelType preferredChannel;
    private final String payloadJson;
    private final DeliveryStatus deliveryStatus;
    private final long createdAtMs;
    private final long expiresAtMs;

    public EmergencyMessage(String messageId, String eventId, String senderDeviceId,
                            String recipientId, ChannelType preferredChannel,
                            String payloadJson, DeliveryStatus deliveryStatus,
                            long createdAtMs, long expiresAtMs) {
        this.messageId = messageId;
        this.eventId = eventId;
        this.senderDeviceId = senderDeviceId;
        this.recipientId = recipientId;
        this.preferredChannel = preferredChannel;
        this.payloadJson = payloadJson;
        this.deliveryStatus = deliveryStatus;
        this.createdAtMs = createdAtMs;
        this.expiresAtMs = expiresAtMs;
    }

    public String getMessageId() {
        return messageId;
    }

    public String getEventId() {
        return eventId;
    }

    public String getSenderDeviceId() {
        return senderDeviceId;
    }

    public String getRecipientId() {
        return recipientId;
    }

    public ChannelType getPreferredChannel() {
        return preferredChannel;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public DeliveryStatus getDeliveryStatus() {
        return deliveryStatus;
    }

    public long getCreatedAtMs() {
        return createdAtMs;
    }

    public long getExpiresAtMs() {
        return expiresAtMs;
    }
}
