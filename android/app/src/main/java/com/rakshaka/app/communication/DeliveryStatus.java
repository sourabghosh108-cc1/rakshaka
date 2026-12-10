package com.rakshaka.app.communication;

/**
 * Honest message lifecycle states; queuing or attempting transmission
 * must never be reported as delivered.
 */
public enum DeliveryStatus {
    QUEUED("Message queued"),
    SENT("Message sent"),
    DELIVERED("Message delivered"),
    DELIVERY_UNCONFIRMED("Delivery unconfirmed"),
    FAILED("Transmission failed");

    private final String label;

    DeliveryStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
