package com.rakshaka.app.notifications;

import com.rakshaka.app.communication.CommunicationChannel;

/**
 * Marker interface for notification channels (App-to-App, SMS, WhatsApp) in Milestone 6.
 */
public interface NotificationChannelProvider extends CommunicationChannel {
    boolean requiresUserConfirmation();
}
