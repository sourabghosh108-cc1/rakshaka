package com.rakshaka.app.notifications;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import com.rakshaka.app.communication.ChannelType;
import com.rakshaka.app.communication.CommunicationChannel;
import com.rakshaka.app.communication.DeliveryStatus;
import com.rakshaka.app.communication.EmergencyMessage;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Officially supported WhatsApp integration using wa.me deep-link intent with
 * user confirmation notification. Never automates WhatsApp silently or claims
 * unverified background delivery.
 */
public final class WhatsAppChannel implements CommunicationChannel {
    private final Context context;
    private final SosNotificationPoster notificationPoster;

    public WhatsAppChannel(Context context, SosNotificationPoster notificationPoster) {
        this.context = context.getApplicationContext();
        this.notificationPoster = notificationPoster;
    }

    @Override
    public ChannelType getChannelType() {
        return ChannelType.WHATSAPP;
    }

    @Override
    public boolean isAvailable() {
        PackageManager pm = context.getPackageManager();
        return isPackageInstalled(pm, "com.whatsapp") || isPackageInstalled(pm, "com.whatsapp.w4b");
    }

    private boolean isPackageInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @Override
    public DeliveryStatus send(EmergencyMessage message) {
        if (!isAvailable()) {
            return DeliveryStatus.FAILED;
        }
        try {
            String digits = message.getRecipientId().replaceAll("[^0-9]", "");
            if (digits.isEmpty()) {
                return DeliveryStatus.FAILED;
            }
            String encoded = URLEncoder.encode(message.getPayloadJson(), StandardCharsets.UTF_8.name());
            Uri uri = Uri.parse("https://wa.me/" + digits + "?text=" + encoded);
            Intent waIntent = new Intent(Intent.ACTION_VIEW, uri);
            waIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            notificationPoster.postWhatsAppConfirmAction(
                    message.getMessageId().hashCode(),
                    message.getRecipientId(),
                    waIntent
            );
            // User must tap and confirm send in WhatsApp; never mark as DELIVERED
            return DeliveryStatus.DELIVERY_UNCONFIRMED;
        } catch (Exception e) {
            return DeliveryStatus.FAILED;
        }
    }
}
