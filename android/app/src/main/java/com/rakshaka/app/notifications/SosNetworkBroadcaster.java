package com.rakshaka.app.notifications;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import com.rakshaka.app.communication.ChannelType;
import com.rakshaka.app.communication.CommunicationChannel;
import com.rakshaka.app.communication.DeliveryStatus;
import com.rakshaka.app.communication.EmergencyMessage;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Optional free internet/LAN webhook notification channel (no paid cloud APIs).
 * Only attempts HTTP POST when a custom endpoint URL is configured and network is available.
 */
public final class SosNetworkBroadcaster implements CommunicationChannel {
    private static final String PREFS = "rakshaka_network_prefs";
    private static final String KEY_WEBHOOK_URL = "custom_sos_webhook_url";

    private final Context context;
    private final SharedPreferences prefs;

    public SosNetworkBroadcaster(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getWebhookUrl() {
        return prefs.getString(KEY_WEBHOOK_URL, "");
    }

    public void setWebhookUrl(String url) {
        prefs.edit().putString(KEY_WEBHOOK_URL, url == null ? "" : url.trim()).apply();
    }

    @Override
    public ChannelType getChannelType() {
        return ChannelType.INTERNET;
    }

    @Override
    public boolean isAvailable() {
        String url = getWebhookUrl();
        if (url.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://"))) {
            return false;
        }
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return false;
        }
        Network active = cm.getActiveNetwork();
        NetworkCapabilities caps = active != null ? cm.getNetworkCapabilities(active) : null;
        return caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
    }

    @Override
    public DeliveryStatus send(EmergencyMessage message) {
        if (!isAvailable()) {
            return DeliveryStatus.QUEUED;
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(getWebhookUrl());
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            byte[] bytes = message.getPayloadJson().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            int code = conn.getResponseCode();
            return (code >= 200 && code < 300) ? DeliveryStatus.DELIVERED : DeliveryStatus.FAILED;
        } catch (Exception e) {
            return DeliveryStatus.FAILED;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
