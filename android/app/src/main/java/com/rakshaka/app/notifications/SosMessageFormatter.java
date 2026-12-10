package com.rakshaka.app.notifications;

import com.rakshaka.app.core.OperationMode;
import com.rakshaka.app.emergency.EmergencyEvent;
import com.rakshaka.app.location.LocationSnapshot;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Formats standardized emergency and cancellation messages using only real verified
 * location and session fields. Never hardcodes example coordinates.
 */
public final class SosMessageFormatter {
    private static final SimpleDateFormat TS_FORMAT =
            new SimpleDateFormat("dd MMM yyyy, HH:mm:ss z", Locale.getDefault());

    private SosMessageFormatter() {
    }

    public static String buildEmergencyMessage(EmergencyEvent event) {
        LocationSnapshot loc = event.getLocationSnapshot();
        String modeTag = event.getOperationMode() == OperationMode.DEVELOPMENT_TEST
                ? "[TESTING MODE] "
                : "";

        StringBuilder sb = new StringBuilder();
        sb.append(modeTag).append("RAKSHAKA EMERGENCY SOS\n\n");
        sb.append("HELP! I AM HERE. I NEED HELP.\n\n");
        sb.append("Session: ").append(event.getEventId()).append('\n');

        if (loc != null && loc.hasCoordinates()) {
            sb.append("My current location:\n");
            sb.append(String.format(Locale.US, "Latitude: %.6f\n", loc.getLatitude()));
            sb.append(String.format(Locale.US, "Longitude: %.6f\n", loc.getLongitude()));
            if (loc.getAccuracyMeters() > 0f) {
                sb.append(String.format(Locale.US, "Accuracy: +/- %.1f m (%s)\n",
                        loc.getAccuracyMeters(), loc.getStatus().getLabel()));
            } else {
                sb.append("Accuracy: Unknown (").append(loc.getStatus().getLabel()).append(")\n");
            }
            sb.append("Last updated: ").append(formatTime(loc.getTimestampMs())).append('\n');
            if (!loc.getReadableAddress().isEmpty()) {
                sb.append("Address: ").append(loc.getReadableAddress()).append('\n');
            }
            sb.append("\nGoogle Maps:\n").append(loc.toGoogleMapsUrl()).append('\n');
            sb.append("\nYou can copy the coordinates and paste them into Google Maps to locate me.");
        } else {
            sb.append("Location status: ").append(loc != null ? loc.getStatus().getLabel() : "Unavailable").append('\n');
            sb.append("Activated at: ").append(formatTime(event.getActivatedAtMs())).append('\n');
            sb.append("Updated coordinates will be sent automatically if GPS fix is acquired.");
        }
        return sb.toString();
    }

    public static String buildCancellationMessage(EmergencyEvent event) {
        String modeTag = event.getOperationMode() == OperationMode.DEVELOPMENT_TEST
                ? "[TESTING MODE] "
                : "";
        return modeTag + "RAKSHAKA EMERGENCY CANCELLED\n"
                + "Session " + event.getEventId() + " has been cancelled by the user at "
                + formatTime(System.currentTimeMillis()) + ". No further emergency assistance is requested.";
    }

    private static String formatTime(long ms) {
        if (ms <= 0L) {
            return "Unavailable";
        }
        return TS_FORMAT.format(new Date(ms));
    }
}
