package com.rakshaka.app.notifications;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.rakshaka.app.R;
import com.rakshaka.app.ui.MainActivity;

/**
 * Posts high-priority local emergency alerts (nearby SOS received, WhatsApp confirm action,
 * and cancellation updates) without claiming unverified external delivery.
 */
public final class SosNotificationPoster {
    public static final String CHANNEL_NEARBY_SOS = "rakshaka_nearby_sos";
    public static final String CHANNEL_WHATSAPP_ACTION = "rakshaka_whatsapp_action";

    private final Context context;
    private final NotificationManager manager;

    public SosNotificationPoster(Context context) {
        this.context = context.getApplicationContext();
        this.manager = (NotificationManager) this.context.getSystemService(Context.NOTIFICATION_SERVICE);
        ensureChannels();
    }

    private void ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager != null) {
            NotificationChannel sosChannel = new NotificationChannel(
                    CHANNEL_NEARBY_SOS,
                    "Nearby Emergency SOS Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            sosChannel.setDescription("High-priority alerts when a nearby SOS signal is received.");
            manager.createNotificationChannel(sosChannel);

            NotificationChannel waChannel = new NotificationChannel(
                    CHANNEL_WHATSAPP_ACTION,
                    "WhatsApp SOS Confirmations",
                    NotificationManager.IMPORTANCE_HIGH
            );
            waChannel.setDescription("Prompts to confirm sending pre-filled WhatsApp emergency messages.");
            manager.createNotificationChannel(waChannel);
        }
    }

    public void postNearbyEmergencyAlert(int notificationId, String title, String body, String mapsUrl) {
        if (manager == null) {
            return;
        }
        Intent openApp = new Intent(context, MainActivity.class);
        PendingIntent contentPi = PendingIntent.getActivity(
                context, notificationId, openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_NEARBY_SOS)
                .setSmallIcon(R.drawable.ic_sos)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(contentPi);

        if (mapsUrl != null && mapsUrl.startsWith("http")) {
            Intent mapIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(mapsUrl));
            PendingIntent mapPi = PendingIntent.getActivity(
                    context, notificationId + 1000, mapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(R.drawable.ic_status, "Open Map", mapPi);
        }

        try {
            manager.notify(notificationId, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public void postWhatsAppConfirmAction(int notificationId, String contactName, Intent waIntent) {
        if (manager == null) {
            return;
        }
        PendingIntent waPi = PendingIntent.getActivity(
                context, notificationId, waIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_WHATSAPP_ACTION)
                .setSmallIcon(R.drawable.ic_sos)
                .setContentTitle("WhatsApp SOS Ready: " + contactName)
                .setContentText("Tap to open WhatsApp and confirm sending SOS message.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(waPi);

        try {
            manager.notify(notificationId, builder.build());
        } catch (SecurityException ignored) {
        }
    }
}
