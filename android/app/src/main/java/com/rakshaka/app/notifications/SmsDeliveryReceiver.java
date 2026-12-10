package com.rakshaka.app.notifications;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.SmsManager;

import com.rakshaka.app.communication.DeliveryStatus;
import com.rakshaka.app.core.RakshakaApp;
import com.rakshaka.app.storage.LocalEventStore;

/**
 * Receives real Android SMS sent and delivery broadcasts and updates message_queue honestly.
 */
public final class SmsDeliveryReceiver extends BroadcastReceiver {
    public static final String ACTION_SMS_SENT = "com.rakshaka.app.SMS_SENT";
    public static final String ACTION_SMS_DELIVERED = "com.rakshaka.app.SMS_DELIVERED";
    public static final String EXTRA_MESSAGE_ID = "message_id";
    public static final String EXTRA_RECIPIENT = "recipient";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !(context.getApplicationContext() instanceof RakshakaApp)) {
            return;
        }
        LocalEventStore store = ((RakshakaApp) context.getApplicationContext())
                .getServices().getLocalEventStore();
        String messageId = intent.getStringExtra(EXTRA_MESSAGE_ID);
        String recipient = intent.getStringExtra(EXTRA_RECIPIENT);
        String action = intent.getAction();
        int resultCode = getResultCode();

        if (messageId == null) {
            return;
        }

        if (ACTION_SMS_SENT.equals(action)) {
            if (resultCode == Activity.RESULT_OK) {
                store.updateMessageStatus(messageId, DeliveryStatus.SENT, -1);
                store.appendAuditLog("SMS_SENT", "SMS sent to " + recipient + " (" + messageId + ")");
            } else {
                String reason = resultCode == SmsManager.RESULT_ERROR_NO_SERVICE ? "No cellular service"
                        : resultCode == SmsManager.RESULT_ERROR_RADIO_OFF ? "Radio off"
                        : "SMS send failed code=" + resultCode;
                store.updateMessageStatus(messageId, DeliveryStatus.FAILED, -1);
                store.appendAuditLog("SMS_FAIL", "SMS to " + recipient + " failed: " + reason);
            }
        } else if (ACTION_SMS_DELIVERED.equals(action)) {
            if (resultCode == Activity.RESULT_OK) {
                store.updateMessageStatus(messageId, DeliveryStatus.DELIVERED, -1);
                store.appendAuditLog("SMS_DELIVERED", "Carrier confirmed SMS delivery to " + recipient);
            } else {
                store.updateMessageStatus(messageId, DeliveryStatus.DELIVERY_UNCONFIRMED, -1);
            }
        }
    }
}
