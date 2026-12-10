package com.rakshaka.app.contacts;

/**
 * Trusted emergency contact or guardian with priority and notification pathways.
 */
public final class TrustedContact {
    public enum Role {
        TRUSTED_CONTACT("Trusted Contact"),
        GUARDIAN("Guardian");

        private final String label;

        Role(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private final String contactId;
    private final String name;
    private final String phoneNumber;
    private final Role role;
    private final int priority;
    private final boolean notifySms;
    private final boolean notifyWhatsApp;
    private final boolean notifyNetwork;

    public TrustedContact(String contactId, String name, String phoneNumber, Role role,
                          int priority, boolean notifySms, boolean notifyWhatsApp,
                          boolean notifyNetwork) {
        this.contactId = contactId;
        this.name = name;
        this.phoneNumber = phoneNumber;
        this.role = role == null ? Role.TRUSTED_CONTACT : role;
        this.priority = Math.max(1, Math.min(5, priority));
        this.notifySms = notifySms;
        this.notifyWhatsApp = notifyWhatsApp;
        this.notifyNetwork = notifyNetwork;
    }

    public String getContactId() {
        return contactId;
    }

    public String getName() {
        return name;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public Role getRole() {
        return role;
    }

    public int getPriority() {
        return priority;
    }

    public boolean isNotifySms() {
        return notifySms;
    }

    public boolean isNotifyWhatsApp() {
        return notifyWhatsApp;
    }

    public boolean isNotifyNetwork() {
        return notifyNetwork;
    }
}
