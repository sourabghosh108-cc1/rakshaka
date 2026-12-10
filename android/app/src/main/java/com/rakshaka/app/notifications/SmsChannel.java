package com.rakshaka.app.notifications;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.telephony.SmsManager;

import androidx.core.content.ContextCompat;

import com.rakshaka.app.communication.ChannelType;
import com.rakshaka.app.communication.CommunicationChannel;
import com.rakshaka.app.communication.DeliveryStatus;
import com.rakshaka.app.communication.EmergencyMessage;

import java.util.ArrayList;

/**
 * Cellular SMS pathway using Android SmsManager with real sent/delivery PendingIntents.
 * Does not depend on mobile internet.
 */
public final class SmsChannel implements CommunicationChannel {
    private final Context context;

    public SmsChannel(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public ChannelType getChannelType() {
        return ChannelType.SMS;
    }

    @Override
    public boolean isAvailable() {
        boolean hasHw = context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
        boolean hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS)
                == PackageManager.PERMISSION_GRANTED;
        return hasHw && hasPerm;
    }

    @Override
    public DeliveryStatus send(EmergencyMessage message) {
        if (!isAvailable()) {
            return DeliveryStatus.FAILED;
        }
        String phone = message.getRecipientId();
        if (phone == null || phone.trim().isEmpty()) {
            return DeliveryStatus.FAILED;
        }
        try {
            SmsManager smsManager = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    ? context.getSystemService(SmsManager.class)
                    : SmsManager.getDefault();
            if (smsManager == null) {
                return DeliveryStatus.FAILED;
            }
            ArrayList<String> parts = smsManager.divideMessage(message.getPayloadJson());
            ArrayList<PendingIntent> sentIntents = new ArrayList<>();
            ArrayList<PendingIntent> deliveryIntents = new ArrayList<>();

            for (int i = 0; i < parts.size(); i++) {
                int reqCode = (message.getMessageId() + "#" + i).hashCode();
                Intent sentIntent = new Intent(context, SmsDeliveryReceiver.class)
                        .setAction(SmsDeliveryReceiver.ACTION_SMS_SENT)
                        .putExtra(SmsDeliveryReceiver.EXTRA_MESSAGE_ID, message.getMessageId())
                        .putExtra(SmsDeliveryReceiver.EXTRA_RECIPIENT, phone);
                sentIntents.add(PendingIntent.getBroadcast(context, reqCode, sentIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

                Intent delivIntent = new Intent(context, SmsDeliveryReceiver.class)
                        .setAction(SmsDeliveryReceiver.ACTION_SMS_DELIVERED)
                        .putExtra(SmsDeliveryReceiver.EXTRA_MESSAGE_ID, message.getMessageId())
                        .putExtra(SmsDeliveryReceiver.EXTRA_RECIPIENT, phone);
                deliveryIntents.add(PendingIntent.getBroadcast(context, reqCode + 10_000, delivIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }

            smsManager.sendMultipartTextMessage(phone, null, parts, sentIntents, deliveryIntents);
            // Transmission handed to modem; actual confirmation arrives asynchronously via SmsDeliveryReceiver
            return DeliveryStatus.DELIVERY_UNCONFIRMED;
        } catch (Exception e) {
            return DeliveryStatus.FAILED;
        }
    }
}
