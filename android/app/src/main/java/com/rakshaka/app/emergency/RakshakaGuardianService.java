package com.rakshaka.app.emergency;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.rakshaka.app.R;
import com.rakshaka.app.core.RakshakaApp;
import com.rakshaka.app.ui.MainActivity;

/**
 * Foreground Service keeping Rakshaka's hardware trigger monitoring and active
 * emergency execution alive in background and on lock screen.
 */
public final class RakshakaGuardianService extends Service {
    public static final String CHANNEL_GUARDIAN = "rakshaka_guardian_channel";
    public static final int NOTIFICATION_ID = 1001;
    public static final String ACTION_REFRESH_STATE = "com.rakshaka.app.REFRESH_GUARDIAN";

    private PowerManager.WakeLock activeWakeLock;

    public static void startServiceCompat(Context context) {
        Intent intent = new Intent(context.getApplicationContext(), RakshakaGuardianService.class)
                .setAction(ACTION_REFRESH_STATE);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context.getApplicationContext(), intent);
            } else {
                context.getApplicationContext().startService(intent);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureChannel();
        promoteForeground();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        promoteForeground();
        manageWakeLock();
        return START_STICKY;
    }

    private void promoteForeground() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            int fgsTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
            if (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    || hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                fgsTypes |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && hasPermission(Manifest.permission.BLUETOOTH_SCAN)
                    && hasPermission(Manifest.permission.BLUETOOTH_ADVERTISE)) {
                fgsTypes |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    && isEmergencyActive()
                    && hasPermission(Manifest.permission.RECORD_AUDIO)) {
                fgsTypes |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            }
            try {
                startForeground(NOTIFICATION_ID, notification, fgsTypes);
            } catch (Exception e) {
                try {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
                } catch (Exception ignored) {
                }
            }
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification() {
        boolean active = isEmergencyActive();
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = active
                ? "RAKSHAKA EMERGENCY ACTIVE"
                : "Rakshaka Guardian Monitoring";
        String text = active
                ? "SOS workflow running. Hold Volume DOWN 5s to stop everything."
                : "Hold Volume UP 5s to START SOS · Hold Volume DOWN 5s to STOP.";

        return new NotificationCompat.Builder(this, CHANNEL_GUARDIAN)
                .setSmallIcon(R.drawable.ic_sos)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(active ? NotificationCompat.PRIORITY_MAX : NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .setContentIntent(pi)
                .build();
    }

    private void manageWakeLock() {
        boolean active = isEmergencyActive();
        if (active) {
            if (activeWakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    activeWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Rakshaka:EmergencyLock");
                    activeWakeLock.setReferenceCounted(false);
                }
            }
            if (activeWakeLock != null && !activeWakeLock.isHeld()) {
                activeWakeLock.acquire(30 * 60_000L);
            }
        } else {
            if (activeWakeLock != null && activeWakeLock.isHeld()) {
                try {
                    activeWakeLock.release();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private boolean isEmergencyActive() {
        if (getApplication() instanceof RakshakaApp) {
            EmergencyState st = ((RakshakaApp) getApplication())
                    .getServices().getEmergencyController().getCurrentState();
            return st == EmergencyState.ACTIVE || st == EmergencyState.ACTIVATING;
        }
        return false;
    }

    private boolean hasPermission(String perm) {
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED;
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_GUARDIAN,
                        "Rakshaka Guardian Service",
                        NotificationManager.IMPORTANCE_LOW
                );
                ch.setDescription("Keeps hardware emergency trigger monitoring and active SOS workflows alive.");
                nm.createNotificationChannel(ch);
            }
        }
    }

    @Override
    public void onDestroy() {
        if (activeWakeLock != null && activeWakeLock.isHeld()) {
            try {
                activeWakeLock.release();
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
