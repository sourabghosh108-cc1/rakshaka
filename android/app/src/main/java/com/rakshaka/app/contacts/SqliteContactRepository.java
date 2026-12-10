package com.rakshaka.app.contacts;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.rakshaka.app.security.SecurityManager;
import com.rakshaka.app.storage.RakshakaDatabaseHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Encrypted-at-rest SQLite repository for Trusted Contacts & Guardians.
 */
public final class SqliteContactRepository implements ContactRepository {
    private final RakshakaDatabaseHelper dbHelper;
    private final SecurityManager securityManager;

    public SqliteContactRepository(RakshakaDatabaseHelper dbHelper, SecurityManager securityManager) {
        this.dbHelper = dbHelper;
        this.securityManager = securityManager;
    }

    @Override
    public synchronized List<TrustedContact> getContactsOrderedByPriority() {
        List<TrustedContact> result = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT * FROM " + RakshakaDatabaseHelper.TABLE_TRUSTED_CONTACTS
                        + " ORDER BY priority ASC, created_at_ms ASC", null)) {
            while (c.moveToNext()) {
                String id = c.getString(c.getColumnIndexOrThrow("contact_id"));
                String name = c.getString(c.getColumnIndexOrThrow("name"));
                String storedPhone = c.getString(c.getColumnIndexOrThrow("phone_number"));
                String phone = decryptSafe(storedPhone);
                String roleStr = c.getString(c.getColumnIndexOrThrow("role"));
                TrustedContact.Role role = TrustedContact.Role.TRUSTED_CONTACT;
                try {
                    role = TrustedContact.Role.valueOf(roleStr);
                } catch (Exception ignored) {
                }
                int priority = c.getInt(c.getColumnIndexOrThrow("priority"));
                boolean sms = c.getInt(c.getColumnIndexOrThrow("notify_sms")) == 1;
                boolean wa = c.getInt(c.getColumnIndexOrThrow("notify_whatsapp")) == 1;
                boolean net = c.getInt(c.getColumnIndexOrThrow("notify_app")) == 1;
                result.add(new TrustedContact(id, name, phone, role, priority, sms, wa, net));
            }
        }
        return result;
    }

    @Override
    public synchronized int getContactCount() {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + RakshakaDatabaseHelper.TABLE_TRUSTED_CONTACTS, null)) {
            if (c.moveToFirst()) {
                return c.getInt(0);
            }
        }
        return 0;
    }

    @Override
    public synchronized void upsertContact(TrustedContact contact) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("contact_id", contact.getContactId());
        cv.put("name", contact.getName());
        cv.put("phone_number", encryptSafe(contact.getPhoneNumber()));
        cv.put("role", contact.getRole().name());
        cv.put("priority", contact.getPriority());
        cv.put("notify_sms", contact.isNotifySms() ? 1 : 0);
        cv.put("notify_app", contact.isNotifyNetwork() ? 1 : 0);
        cv.put("notify_whatsapp", contact.isNotifyWhatsApp() ? 1 : 0);
        cv.put("created_at_ms", System.currentTimeMillis());
        db.insertWithOnConflict(RakshakaDatabaseHelper.TABLE_TRUSTED_CONTACTS,
                null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    @Override
    public synchronized void deleteContact(String contactId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.delete(RakshakaDatabaseHelper.TABLE_TRUSTED_CONTACTS,
                "contact_id = ?", new String[]{contactId});
    }

    private String encryptSafe(String raw) {
        if (raw == null) {
            return "";
        }
        if (securityManager.isKeystoreReady()) {
            try {
                return "ENC:" + securityManager.encryptString(raw);
            } catch (Exception ignored) {
            }
        }
        return raw;
    }

    private String decryptSafe(String stored) {
        if (stored == null) {
            return "";
        }
        if (stored.startsWith("ENC:") && securityManager.isKeystoreReady()) {
            try {
                return securityManager.decryptString(stored.substring(4));
            } catch (Exception ignored) {
                return "[Protected]";
            }
        }
        return stored;
    }
}
