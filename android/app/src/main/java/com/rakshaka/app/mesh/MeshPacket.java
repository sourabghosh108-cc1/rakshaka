package com.rakshaka.app.mesh;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Transport-independent emergency packet carrying full SOS metadata,
 * geographic radius bounds, hop limit, deduplication key, and cancellation state.
 */
public final class MeshPacket {
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_CANCELLED = "CANCELLED";
    public static final String STATUS_EXPIRED = "EXPIRED";
    public static final int DEFAULT_MAX_HOPS = 5;

    private final String sessionId;
    private final String originDeviceId;
    private final long activatedAtMs;
    private final double originLatitude;
    private final double originLongitude;
    private final double latestLatitude;
    private final double latestLongitude;
    private final float accuracyMeters;
    private final long locationTimestampMs;
    private final int configuredRadiusMeters;
    private final int sequenceNumber;
    private final long expiresAtMs;
    private final int hopCount;
    private final int maxHops;
    private final String dedupId;
    private final String status;
    private final List<String> relayTrace;
    private final String readableLocation;
    private final String integrityHash;

    public MeshPacket(
            String sessionId,
            String originDeviceId,
            long activatedAtMs,
            double originLatitude,
            double originLongitude,
            double latestLatitude,
            double latestLongitude,
            float accuracyMeters,
            long locationTimestampMs,
            int configuredRadiusMeters,
            int sequenceNumber,
            long expiresAtMs,
            int hopCount,
            int maxHops,
            String dedupId,
            String status,
            List<String> relayTrace,
            String readableLocation,
            String integrityHash) {
        this.sessionId = sessionId;
        this.originDeviceId = originDeviceId;
        this.activatedAtMs = activatedAtMs;
        this.originLatitude = originLatitude;
        this.originLongitude = originLongitude;
        this.latestLatitude = latestLatitude;
        this.latestLongitude = latestLongitude;
        this.accuracyMeters = accuracyMeters;
        this.locationTimestampMs = locationTimestampMs;
        this.configuredRadiusMeters = configuredRadiusMeters;
        this.sequenceNumber = sequenceNumber;
        this.expiresAtMs = expiresAtMs;
        this.hopCount = hopCount;
        this.maxHops = maxHops;
        this.dedupId = dedupId;
        this.status = status;
        this.relayTrace = Collections.unmodifiableList(new ArrayList<>(relayTrace));
        this.readableLocation = readableLocation == null ? "" : readableLocation;
        this.integrityHash = integrityHash == null ? "" : integrityHash;
    }

    public String getSessionId() { return sessionId; }
    public String getOriginDeviceId() { return originDeviceId; }
    public long getActivatedAtMs() { return activatedAtMs; }
    public double getOriginLatitude() { return originLatitude; }
    public double getOriginLongitude() { return originLongitude; }
    public double getLatestLatitude() { return latestLatitude; }
    public double getLatestLongitude() { return latestLongitude; }
    public float getAccuracyMeters() { return accuracyMeters; }
    public long getLocationTimestampMs() { return locationTimestampMs; }
    public int getConfiguredRadiusMeters() { return configuredRadiusMeters; }
    public int getSequenceNumber() { return sequenceNumber; }
    public long getExpiresAtMs() { return expiresAtMs; }
    public int getHopCount() { return hopCount; }
    public int getMaxHops() { return maxHops; }
    public String getDedupId() { return dedupId; }
    public String getStatus() { return status; }
    public List<String> getRelayTrace() { return relayTrace; }
    public String getReadableLocation() { return readableLocation; }
    public String getIntegrityHash() { return integrityHash; }

    public boolean hasValidCoordinates() {
        return !(latestLatitude == 0.0 && latestLongitude == 0.0);
    }

    public MeshPacket nextHop(String relayDeviceId) {
        List<String> nextTrace = new ArrayList<>(relayTrace);
        nextTrace.add(relayDeviceId);
        return new MeshPacket(
                sessionId, originDeviceId, activatedAtMs,
                originLatitude, originLongitude, latestLatitude, latestLongitude,
                accuracyMeters, locationTimestampMs, configuredRadiusMeters,
                sequenceNumber, expiresAtMs, hopCount + 1, maxHops,
                dedupId, status, nextTrace, readableLocation, integrityHash
        );
    }

    public String toJsonString() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("sid", sessionId);
            obj.put("dev", originDeviceId);
            obj.put("act", activatedAtMs);
            obj.put("olat", originLatitude);
            obj.put("olon", originLongitude);
            obj.put("lat", latestLatitude);
            obj.put("lon", latestLongitude);
            obj.put("acc", accuracyMeters);
            obj.put("lts", locationTimestampMs);
            obj.put("rad", configuredRadiusMeters);
            obj.put("seq", sequenceNumber);
            obj.put("exp", expiresAtMs);
            obj.put("hop", hopCount);
            obj.put("max", maxHops);
            obj.put("did", dedupId);
            obj.put("sts", status);
            obj.put("loc", readableLocation);
            obj.put("sig", integrityHash);
            JSONArray trace = new JSONArray();
            for (String id : relayTrace) {
                trace.put(id);
            }
            obj.put("trc", trace);
        } catch (JSONException ignored) {
        }
        return obj.toString();
    }

    public static MeshPacket fromJsonString(String json) throws JSONException {
        JSONObject obj = new JSONObject(json);
        List<String> trace = new ArrayList<>();
        JSONArray arr = obj.optJSONArray("trc");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                trace.add(arr.optString(i));
            }
        }
        return new MeshPacket(
                obj.getString("sid"),
                obj.getString("dev"),
                obj.optLong("act", 0L),
                obj.optDouble("olat", 0.0),
                obj.optDouble("olon", 0.0),
                obj.optDouble("lat", 0.0),
                obj.optDouble("lon", 0.0),
                (float) obj.optDouble("acc", -1.0),
                obj.optLong("lts", 0L),
                obj.optInt("rad", 500),
                obj.optInt("seq", 1),
                obj.optLong("exp", 0L),
                obj.optInt("hop", 0),
                obj.optInt("max", DEFAULT_MAX_HOPS),
                obj.getString("did"),
                obj.optString("sts", STATUS_ACTIVE),
                trace,
                obj.optString("loc", ""),
                obj.optString("sig", "")
        );
    }
}
