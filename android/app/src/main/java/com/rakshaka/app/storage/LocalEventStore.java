package com.rakshaka.app.storage;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.rakshaka.app.communication.ChannelType;
import com.rakshaka.app.communication.DeliveryStatus;
import com.rakshaka.app.communication.EmergencyMessage;
import com.rakshaka.app.core.OperationMode;
import com.rakshaka.app.emergency.EmergencyEvent;
import com.rakshaka.app.emergency.EmergencyState;
import com.rakshaka.app.location.LocationSnapshot;
import com.rakshaka.app.location.LocationStatus;
import com.rakshaka.app.mesh.ReceivedAlertRecord;
import com.rakshaka.app.telephony.EmergencyNumberEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * Thread-safe SQLite persistence layer for sessions, messages, received mesh alerts, and audit logs.
 */
public final class LocalEventStore {
    private final RakshakaDatabaseHelper dbHelper;

    public LocalEventStore(RakshakaDatabaseHelper dbHelper) {
        this.dbHelper = dbHelper;
    }

    public synchronized void upsertEmergencyEvent(EmergencyEvent event) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        LocationSnapshot loc = event.getLocationSnapshot();
        cv.put("event_id", event.getEventId());
        cv.put("state", event.getState().name());
        cv.put("operation_mode", event.getOperationMode().name());
        cv.put("activated_at_ms", event.getActivatedAtMs());
        cv.put("updated_at_ms", event.getUpdatedAtMs());
        cv.put("resolved_at_ms", event.getResolvedAtMs());
        cv.put("origin_latitude", event.getOriginLatitude());
        cv.put("origin_longitude", event.getOriginLongitude());
        cv.put("latitude", loc.getLatitude());
        cv.put("longitude", loc.getLongitude());
        cv.put("accuracy_m", loc.getAccuracyMeters());
        cv.put("location_timestamp_ms", loc.getTimestampMs());
        cv.put("location_status", loc.getStatus().name());
        cv.put("radius_m", event.getConfiguredRadiusMeters());
        cv.put("sequence_no", event.getSequenceNumber());
        cv.put("expires_at_ms", event.getExpiresAtMs());
        cv.put("trigger_source", event.getTriggerSource());
        cv.put("notes", event.getNotes());
        cv.put("integrity_hash", event.getIntegrityHash());
        db.insertWithOnConflict(RakshakaDatabaseHelper.TABLE_EMERGENCY_EVENTS,
                null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized EmergencyEvent getLatestActiveEvent(String localDeviceId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT * FROM " + RakshakaDatabaseHelper.TABLE_EMERGENCY_EVENTS
                        + " WHERE state = ? ORDER BY activated_at_ms DESC LIMIT 1",
                new String[]{EmergencyState.ACTIVE.name()})) {
            if (c.moveToFirst()) {
                return readEvent(c, localDeviceId);
            }
        }
        return null;
    }

    public synchronized List<EmergencyEvent> getEventHistory(int limit, String localDeviceId) {
        List<EmergencyEvent> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT * FROM " + RakshakaDatabaseHelper.TABLE_EMERGENCY_EVENTS
                        + " ORDER BY activated_at_ms DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) {
                list.add(readEvent(c, localDeviceId));
            }
        }
        return list;
    }

    private EmergencyEvent readEvent(Cursor c, String localDeviceId) {
        String eventId = c.getString(c.getColumnIndexOrThrow("event_id"));
        EmergencyState state = EmergencyState.valueOf(c.getString(c.getColumnIndexOrThrow("state")));
        OperationMode mode = OperationMode.valueOf(c.getString(c.getColumnIndexOrThrow("operation_mode")));
        long activatedAt = c.getLong(c.getColumnIndexOrThrow("activated_at_ms"));
        long updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at_ms"));
        long resolvedAt = c.getLong(c.getColumnIndexOrThrow("resolved_at_ms"));
        double origLat = c.getDouble(c.getColumnIndexOrThrow("origin_latitude"));
        double origLon = c.getDouble(c.getColumnIndexOrThrow("origin_longitude"));
        double lat = c.getDouble(c.getColumnIndexOrThrow("latitude"));
        double lon = c.getDouble(c.getColumnIndexOrThrow("longitude"));
        float acc = c.getFloat(c.getColumnIndexOrThrow("accuracy_m"));
        long locTs = c.getLong(c.getColumnIndexOrThrow("location_timestamp_ms"));
        LocationStatus locStatus = LocationStatus.valueOf(c.getString(c.getColumnIndexOrThrow("location_status")));
        int radiusM = c.getInt(c.getColumnIndexOrThrow("radius_m"));
        int seqNo = c.getInt(c.getColumnIndexOrThrow("sequence_no"));
        long expiresAt = c.getLong(c.getColumnIndexOrThrow("expires_at_ms"));
        String triggerSource = c.getString(c.getColumnIndexOrThrow("trigger_source"));
        String notes = c.getString(c.getColumnIndexOrThrow("notes"));
        String integrityHash = c.getString(c.getColumnIndexOrThrow("integrity_hash"));

        LocationSnapshot snap = new LocationSnapshot(locStatus, lat, lon, acc, locTs, "stored", "");
        return new EmergencyEvent(eventId, localDeviceId, state, mode, activatedAt, updatedAt,
                resolvedAt, origLat, origLon, snap, radiusM, seqNo, expiresAt,
                triggerSource, notes, integrityHash);
    }

    public synchronized void upsertMessage(EmergencyMessage msg, int attempts) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("message_id", msg.getMessageId());
        cv.put("event_id", msg.getEventId());
        cv.put("channel", msg.getPreferredChannel().name());
        cv.put("recipient_id", msg.getRecipientId());
        cv.put("payload_json", msg.getPayloadJson());
        cv.put("delivery_status", msg.getDeliveryStatus().name());
        cv.put("attempts", attempts);
        cv.put("created_at_ms", msg.getCreatedAtMs());
        cv.put("expires_at_ms", msg.getExpiresAtMs());
        db.insertWithOnConflict(RakshakaDatabaseHelper.TABLE_MESSAGE_QUEUE,
                null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized void updateMessageStatus(String messageId, DeliveryStatus status, int attempts) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("delivery_status", status.name());
        if (attempts >= 0) {
            cv.put("attempts", attempts);
        }
        db.update(RakshakaDatabaseHelper.TABLE_MESSAGE_QUEUE, cv,
                "message_id = ?", new String[]{messageId});
    }

    public synchronized List<EmergencyMessage> getRecentMessages(int limit) {
        List<EmergencyMessage> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT * FROM " + RakshakaDatabaseHelper.TABLE_MESSAGE_QUEUE
                        + " ORDER BY created_at_ms DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) {
                list.add(new EmergencyMessage(
                        c.getString(c.getColumnIndexOrThrow("message_id")),
                        c.getString(c.getColumnIndexOrThrow("event_id")),
                        "local",
                        c.getString(c.getColumnIndexOrThrow("recipient_id")),
                        ChannelType.valueOf(c.getString(c.getColumnIndexOrThrow("channel"))),
                        c.getString(c.getColumnIndexOrThrow("payload_json")),
                        DeliveryStatus.valueOf(c.getString(c.getColumnIndexOrThrow("delivery_status"))),
                        c.getLong(c.getColumnIndexOrThrow("created_at_ms")),
                        c.getLong(c.getColumnIndexOrThrow("expires_at_ms"))
                ));
            }
        }
        return list;
    }

    public synchronized void upsertReceivedAlert(ReceivedAlertRecord record) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("dedup_id", record.getDedupId());
        cv.put("session_id", record.getSessionId());
        cv.put("origin_device_id", record.getOriginDeviceId());
        cv.put("transport", record.getTransport());
        cv.put("status", record.getStatus());
        cv.put("latitude", record.getLatitude());
        cv.put("longitude", record.getLongitude());
        cv.put("accuracy_m", record.getAccuracyMeters());
        cv.put("distance_m", record.getDistanceMeters());
        cv.put("hop_count", record.getHopCount());
        cv.put("radius_m", record.getRadiusMeters());
        cv.put("received_at_ms", record.getReceivedAtMs());
        cv.put("expires_at_ms", record.getExpiresAtMs());
        cv.put("summary", record.getSummary());
        db.insertWithOnConflict(RakshakaDatabaseHelper.TABLE_RECEIVED_ALERTS,
                null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized List<ReceivedAlertRecord> getRecentReceivedAlerts(int limit) {
        List<ReceivedAlertRecord> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT * FROM " + RakshakaDatabaseHelper.TABLE_RECEIVED_ALERTS
                        + " ORDER BY received_at_ms DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) {
                list.add(new ReceivedAlertRecord(
                        c.getString(c.getColumnIndexOrThrow("dedup_id")),
                        c.getString(c.getColumnIndexOrThrow("session_id")),
                        c.getString(c.getColumnIndexOrThrow("origin_device_id")),
                        c.getString(c.getColumnIndexOrThrow("transport")),
                        c.getString(c.getColumnIndexOrThrow("status")),
                        c.getDouble(c.getColumnIndexOrThrow("latitude")),
                        c.getDouble(c.getColumnIndexOrThrow("longitude")),
                        c.getFloat(c.getColumnIndexOrThrow("accuracy_m")),
                        c.getFloat(c.getColumnIndexOrThrow("distance_m")),
                        c.getInt(c.getColumnIndexOrThrow("hop_count")),
                        c.getInt(c.getColumnIndexOrThrow("radius_m")),
                        c.getLong(c.getColumnIndexOrThrow("received_at_ms")),
                        c.getLong(c.getColumnIndexOrThrow("expires_at_ms")),
                        c.getString(c.getColumnIndexOrThrow("summary"))
                ));
            }
        }
        return list;
    }

    public synchronized List<EmergencyNumberEntry> getEmergencyNumbers() {
        List<EmergencyNumberEntry> entries = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT * FROM " + RakshakaDatabaseHelper.TABLE_EMERGENCY_NUMBERS
                        + " ORDER BY country_name ASC", null)) {
            while (c.moveToNext()) {
                entries.add(new EmergencyNumberEntry(
                        c.getString(c.getColumnIndexOrThrow("country_code")),
                        c.getString(c.getColumnIndexOrThrow("country_name")),
                        c.getString(c.getColumnIndexOrThrow("dial_number")),
                        c.getString(c.getColumnIndexOrThrow("service_type")),
                        c.getString(c.getColumnIndexOrThrow("source")),
                        c.getString(c.getColumnIndexOrThrow("verification_date")),
                        c.getInt(c.getColumnIndexOrThrow("is_verified")) == 1
                ));
            }
        }
        return entries;
    }

    public synchronized void appendAuditLog(String category, String message) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("timestamp_ms", System.currentTimeMillis());
        cv.put("category", category);
        cv.put("message", message);
        db.insert(RakshakaDatabaseHelper.TABLE_AUDIT_LOG, null, cv);
    }

    public synchronized List<AuditLogEntry> getRecentAuditLogs(int limit) {
        List<AuditLogEntry> entries = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT * FROM " + RakshakaDatabaseHelper.TABLE_AUDIT_LOG
                        + " ORDER BY id DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) {
                entries.add(new AuditLogEntry(
                        c.getLong(c.getColumnIndexOrThrow("id")),
                        c.getLong(c.getColumnIndexOrThrow("timestamp_ms")),
                        c.getString(c.getColumnIndexOrThrow("category")),
                        c.getString(c.getColumnIndexOrThrow("message"))
                ));
            }
        }
        return entries;
    }

    public synchronized boolean runStorageSelfTest() {
        try {
            appendAuditLog("DIAGNOSTIC", "SQLite read/write self-test executed");
            return !getEmergencyNumbers().isEmpty();
        } catch (Exception e) {
            return false;
        }
    }
}
