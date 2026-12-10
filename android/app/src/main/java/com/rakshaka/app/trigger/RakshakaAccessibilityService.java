package com.rakshaka.app.trigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import com.rakshaka.app.core.RakshakaApp;
import com.rakshaka.app.emergency.EmergencyController;

/**
 * System-wide AccessibilityService receiving physical Volume UP / Volume DOWN key events
 * while Rakshaka is in the background or on the lock screen (when screen is awake).
 * Does not inspect window text or user content.
 */
public final class RakshakaAccessibilityService extends AccessibilityService {
    private static volatile boolean serviceRunning = false;
    private VolumeHoldDetector holdDetector;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        serviceRunning = true;
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
            setServiceInfo(info);
        }
        holdDetector = new VolumeHoldDetector(this, new VolumeHoldDetector.TriggerCallback() {
            @Override
            public void onVolumeUpHeldFiveSeconds() {
                EmergencyController controller = getController();
                if (controller != null) {
                    controller.activateEmergency("hardware_volume_up_5s", "");
                }
            }

            @Override
            public void onVolumeDownHeldFiveSeconds() {
                EmergencyController controller = getController();
                if (controller != null) {
                    controller.cancelEmergency("hardware_volume_down_5s");
                }
            }
        });
        if (getApplication() instanceof RakshakaApp) {
            ((RakshakaApp) getApplication()).getServices().getLocalEventStore()
                    .appendAuditLog("TRIGGER", "RakshakaAccessibilityService connected for hardware volume holds.");
        }
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (holdDetector != null) {
            return holdDetector.handleKeyEvent(event);
        }
        return super.onKeyEvent(event);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Intentionally unused; we only listen for Volume UP/DOWN key events.
    }

    @Override
    public void onInterrupt() {
        if (holdDetector != null) {
            holdDetector.reset();
        }
    }

    @Override
    public void onDestroy() {
        serviceRunning = false;
        if (holdDetector != null) {
            holdDetector.reset();
        }
        super.onDestroy();
    }

    private EmergencyController getController() {
        if (getApplication() instanceof RakshakaApp) {
            return ((RakshakaApp) getApplication()).getServices().getEmergencyController();
        }
        return null;
    }

    public static boolean isEnabledInSettings(Context context) {
        if (serviceRunning) {
            return true;
        }
        try {
            String enabled = Settings.Secure.getString(
                    context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) {
                return false;
            }
            String expected = new ComponentName(context, RakshakaAccessibilityService.class).flattenToString();
            return enabled.contains(expected);
        } catch (Exception e) {
            return false;
        }
    }
}
