package com.rakshaka.app.storage;

/**
 * Immutable local diagnostic/audit log entry.
 */
public final class AuditLogEntry {
    private final long id;
    private final long timestampMs;
    private final String category;
    private final String message;

    public AuditLogEntry(long id, long timestampMs, String category, String message) {
        this.id = id;
        this.timestampMs = timestampMs;
        this.category = category;
        this.message = message;
    }

    public long getId() {
        return id;
    }

    public long getTimestampMs() {
        return timestampMs;
    }

    public String getCategory() {
        return category;
    }

    public String getMessage() {
        return message;
    }
}
