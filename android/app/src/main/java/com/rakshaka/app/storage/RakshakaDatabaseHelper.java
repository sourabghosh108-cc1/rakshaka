package com.rakshaka.app.storage;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * Local offline-first SQLite schema for Rakshaka.
 */
public final class RakshakaDatabaseHelper extends SQLiteOpenHelper {
    public static final String DB_NAME = "rakshaka_offline.db";
    public static final int DB_VERSION = 2;

    public static final String TABLE_EMERGENCY_EVENTS = "emergency_events";
    public static final String TABLE_TRUSTED_CONTACTS = "trusted_contacts";
    public static final String TABLE_MESSAGE_QUEUE = "message_queue";
    public static final String TABLE_EMERGENCY_NUMBERS = "emergency_numbers";
    public static final String TABLE_RECEIVED_ALERTS = "received_alerts";
    public static final String TABLE_AUDIT_LOG = "audit_log";

    public RakshakaDatabaseHelper(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_EMERGENCY_EVENTS + " ("
                + "event_id TEXT PRIMARY KEY,"
                + "state TEXT NOT NULL,"
                + "operation_mode TEXT NOT NULL,"
                + "activated_at_ms INTEGER NOT NULL,"
                + "updated_at_ms INTEGER NOT NULL,"
                + "resolved_at_ms INTEGER NOT NULL,"
                + "origin_latitude REAL NOT NULL DEFAULT 0,"
                + "origin_longitude REAL NOT NULL DEFAULT 0,"
                + "latitude REAL NOT NULL,"
                + "longitude REAL NOT NULL,"
                + "accuracy_m REAL NOT NULL,"
                + "location_timestamp_ms INTEGER NOT NULL,"
                + "location_status TEXT NOT NULL,"
                + "radius_m INTEGER NOT NULL DEFAULT 500,"
                + "sequence_no INTEGER NOT NULL DEFAULT 1,"
                + "expires_at_ms INTEGER NOT NULL DEFAULT 0,"
                + "trigger_source TEXT NOT NULL,"
                + "notes TEXT NOT NULL,"
                + "integrity_hash TEXT NOT NULL"
                + ")");

        db.execSQL("CREATE TABLE " + TABLE_TRUSTED_CONTACTS + " ("
                + "contact_id TEXT PRIMARY KEY,"
                + "name TEXT NOT NULL,"
                + "phone_number TEXT NOT NULL,"
                + "role TEXT NOT NULL DEFAULT 'TRUSTED_CONTACT',"
                + "priority INTEGER NOT NULL,"
                + "notify_sms INTEGER NOT NULL,"
                + "notify_app INTEGER NOT NULL,"
                + "notify_whatsapp INTEGER NOT NULL,"
                + "created_at_ms INTEGER NOT NULL"
                + ")");

        db.execSQL("CREATE TABLE " + TABLE_MESSAGE_QUEUE + " ("
                + "message_id TEXT PRIMARY KEY,"
                + "event_id TEXT NOT NULL,"
                + "channel TEXT NOT NULL,"
                + "recipient_id TEXT NOT NULL,"
                + "payload_json TEXT NOT NULL,"
                + "delivery_status TEXT NOT NULL,"
                + "attempts INTEGER NOT NULL,"
                + "created_at_ms INTEGER NOT NULL,"
                + "expires_at_ms INTEGER NOT NULL"
                + ")");

        db.execSQL("CREATE TABLE " + TABLE_EMERGENCY_NUMBERS + " ("
                + "country_code TEXT PRIMARY KEY,"
                + "country_name TEXT NOT NULL,"
                + "dial_number TEXT NOT NULL,"
                + "service_type TEXT NOT NULL,"
                + "source TEXT NOT NULL,"
                + "verification_date TEXT NOT NULL,"
                + "is_verified INTEGER NOT NULL"
                + ")");

        db.execSQL("CREATE TABLE " + TABLE_RECEIVED_ALERTS + " ("
                + "dedup_id TEXT PRIMARY KEY,"
                + "session_id TEXT NOT NULL,"
                + "origin_device_id TEXT NOT NULL,"
                + "transport TEXT NOT NULL,"
                + "status TEXT NOT NULL,"
                + "latitude REAL NOT NULL,"
                + "longitude REAL NOT NULL,"
                + "accuracy_m REAL NOT NULL,"
                + "distance_m REAL NOT NULL,"
                + "hop_count INTEGER NOT NULL,"
                + "radius_m INTEGER NOT NULL,"
                + "received_at_ms INTEGER NOT NULL,"
                + "expires_at_ms INTEGER NOT NULL,"
                + "summary TEXT NOT NULL"
                + ")");

        db.execSQL("CREATE TABLE " + TABLE_AUDIT_LOG + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "timestamp_ms INTEGER NOT NULL,"
                + "category TEXT NOT NULL,"
                + "message TEXT NOT NULL"
                + ")");

        seedEmergencyNumbers(db);
    }

    private void seedEmergencyNumbers(SQLiteDatabase db) {
        insertEmergencyNumber(db, "IN", "India", "112",
                "National Single Emergency Number (ERSS)",
                "Ministry of Home Affairs, Government of India (112.gov.in)",
                "2026-12-09", 1);

        insertEmergencyNumber(db, "US", "United States", "911",
                "Emergency Services (Police / Fire / EMS)",
                "Federal Communications Commission (fcc.gov/911)",
                "2026-12-09", 1);

        insertEmergencyNumber(db, "GB", "United Kingdom", "999",
                "Emergency Services (Police / Fire / Ambulance)",
                "GOV.UK Emergency Services Guidance",
                "2026-12-09", 1);
    }

    private void insertEmergencyNumber(SQLiteDatabase db, String code, String name, String number,
                                       String serviceType, String source, String verifiedDate,
                                       int isVerified) {
        ContentValues cv = new ContentValues();
        cv.put("country_code", code);
        cv.put("country_name", name);
        cv.put("dial_number", number);
        cv.put("service_type", serviceType);
        cv.put("source", source);
        cv.put("verification_date", verifiedDate);
        cv.put("is_verified", isVerified);
        db.insertWithOnConflict(TABLE_EMERGENCY_NUMBERS, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            try {
                db.execSQL("ALTER TABLE " + TABLE_EMERGENCY_EVENTS + " ADD COLUMN origin_latitude REAL NOT NULL DEFAULT 0");
                db.execSQL("ALTER TABLE " + TABLE_EMERGENCY_EVENTS + " ADD COLUMN origin_longitude REAL NOT NULL DEFAULT 0");
                db.execSQL("ALTER TABLE " + TABLE_EMERGENCY_EVENTS + " ADD COLUMN radius_m INTEGER NOT NULL DEFAULT 500");
                db.execSQL("ALTER TABLE " + TABLE_EMERGENCY_EVENTS + " ADD COLUMN sequence_no INTEGER NOT NULL DEFAULT 1");
                db.execSQL("ALTER TABLE " + TABLE_EMERGENCY_EVENTS + " ADD COLUMN expires_at_ms INTEGER NOT NULL DEFAULT 0");
            } catch (Exception ignored) {
            }
            try {
                db.execSQL("ALTER TABLE " + TABLE_TRUSTED_CONTACTS + " ADD COLUMN role TEXT NOT NULL DEFAULT 'TRUSTED_CONTACT'");
            } catch (Exception ignored) {
            }
            db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_RECEIVED_ALERTS + " ("
                    + "dedup_id TEXT PRIMARY KEY,"
                    + "session_id TEXT NOT NULL,"
                    + "origin_device_id TEXT NOT NULL,"
                    + "transport TEXT NOT NULL,"
                    + "status TEXT NOT NULL,"
                    + "latitude REAL NOT NULL,"
                    + "longitude REAL NOT NULL,"
                    + "accuracy_m REAL NOT NULL,"
                    + "distance_m REAL NOT NULL,"
                    + "hop_count INTEGER NOT NULL,"
                    + "radius_m INTEGER NOT NULL,"
                    + "received_at_ms INTEGER NOT NULL,"
                    + "expires_at_ms INTEGER NOT NULL,"
                    + "summary TEXT NOT NULL"
                    + ")");
            seedEmergencyNumbers(db);
        }
    }
}
