package com.rakshaka.app.mesh;

import com.rakshaka.app.location.LocationProvider;
import com.rakshaka.app.location.LocationSnapshot;
import com.rakshaka.app.notifications.SosNotificationPoster;
import com.rakshaka.app.proximity.ProximityPolicyStore;
import com.rakshaka.app.storage.LocalEventStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Application-level multi-hop mesh relay engine with deduplication, loop protection,
 * expiration enforcement, geographic boundary enforcement, and cancellation propagation.
 */
public final class MeshRelayManager implements MeshRelayEngine {
    private static final int MAX_DEDUP_CACHE = 500;

    private final String localDeviceId;
    private final LocationProvider locationProvider;
    private final LocalEventStore eventStore;
    private final SosNotificationPoster notificationPoster;

    private final Set<String> seenDedupIds = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, MeshPacket> storeForwardCache = Collections.synchronizedMap(new LinkedHashMap<>());
    private final AtomicInteger relayedCount = new AtomicInteger(0);

    private volatile boolean active = false;
    private volatile TransportRelayHook relayHook;

    public MeshRelayManager(String localDeviceId, LocationProvider locationProvider,
                            LocalEventStore eventStore, SosNotificationPoster notificationPoster) {
        this.localDeviceId = localDeviceId;
        this.locationProvider = locationProvider;
        this.eventStore = eventStore;
        this.notificationPoster = notificationPoster;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    @Override
    public boolean isActive() {
        return active;
    }

    @Override
    public int getRelayedPacketCount() {
        return relayedCount.get();
    }

    @Override
    public int getStoredForwardQueueSize() {
        purgeExpired();
        return storeForwardCache.size();
    }

    @Override
    public void setRelayHook(TransportRelayHook hook) {
        this.relayHook = hook;
    }

    @Override
    public void publishLocalPacket(MeshPacket packet) {
        if (packet == null) {
            return;
        }
        seenDedupIds.add(packet.getDedupId());
        if (MeshPacket.STATUS_CANCELLED.equals(packet.getStatus())) {
            storeForwardCache.remove(packet.getSessionId());
        } else {
            storeForwardCache.put(packet.getSessionId(), packet);
        }
    }

    @Override
    public void onPacketReceived(MeshPacket packet, String transportName) {
        if (packet == null || packet.getDedupId() == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (packet.getExpiresAtMs() > 0 && now > packet.getExpiresAtMs()) {
            eventStore.appendAuditLog("MESH", "Dropped expired packet " + packet.getDedupId());
            return;
        }
        if (localDeviceId.equals(packet.getOriginDeviceId())) {
            return;
        }
        if (seenDedupIds.contains(packet.getDedupId())) {
            return;
        }
        if (packet.getRelayTrace().contains(localDeviceId)) {
            return;
        }
        if (seenDedupIds.size() > MAX_DEDUP_CACHE) {
            seenDedupIds.clear();
        }
        seenDedupIds.add(packet.getDedupId());

        // Compute receiver-to-origin distance using real GPS if available
        LocationSnapshot myLoc = locationProvider.getCurrentSnapshot();
        float distanceM = -1f;
        if (myLoc.hasCoordinates() && packet.hasValidCoordinates()) {
            distanceM = ProximityPolicyStore.calculateDistanceMeters(
                    packet.getLatestLatitude(), packet.getLatestLongitude(),
                    myLoc.getLatitude(), myLoc.getLongitude());
        }

        // Enforce geographic boundary: never relay outside packet's configured radius
        boolean withinBoundary = distanceM < 0f || distanceM <= packet.getConfiguredRadiusMeters();

        String mapsUrl = packet.hasValidCoordinates()
                ? String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f",
                packet.getLatestLatitude(), packet.getLatestLongitude())
                : "Unavailable";

        String distanceLine;
        if (distanceM >= 0f) {
            String accNote = myLoc.getAccuracyMeters() > 0
                    ? String.format(Locale.US, " (GPS accuracy +/- %.0fm)", myLoc.getAccuracyMeters())
                    : "";
            distanceLine = String.format(Locale.US,
                    "She is approximately %.0f metres from your location%s.", distanceM, accNote);
        } else {
            distanceLine = "Approximate distance unavailable (local GPS fix missing).";
        }

        String summary;
        if (MeshPacket.STATUS_CANCELLED.equals(packet.getStatus())) {
            summary = "Emergency session " + packet.getSessionId() + " has been CANCELLED.";
            storeForwardCache.remove(packet.getSessionId());
            notificationPoster.postNearbyEmergencyAlert(
                    packet.getSessionId().hashCode(),
                    "Rakshaka: Emergency Cancelled",
                    summary,
                    null
            );
        } else {
            String coordsText = packet.hasValidCoordinates()
                    ? String.format(Locale.US, "%.6f, %.6f",
                    packet.getLatestLatitude(), packet.getLatestLongitude())
                    : "Coordinates pending";
            summary = "EMERGENCY — HELP NEEDED NEAR YOU.\n\n"
                    + "A woman nearby needs assistance. " + distanceLine + "\n\n"
                    + "Please help her if it is safe to do so.\n\n"
                    + "Location: " + coordsText + "\n"
                    + "Google Maps: " + mapsUrl;

            if (withinBoundary) {
                notificationPoster.postNearbyEmergencyAlert(
                        packet.getSessionId().hashCode(),
                        "EMERGENCY — HELP NEEDED NEAR YOU",
                        summary,
                        mapsUrl
                );
            }
        }

        eventStore.upsertReceivedAlert(new ReceivedAlertRecord(
                packet.getDedupId(),
                packet.getSessionId(),
                packet.getOriginDeviceId(),
                transportName,
                packet.getStatus(),
                packet.getLatestLatitude(),
                packet.getLatestLongitude(),
                packet.getAccuracyMeters(),
                distanceM,
                packet.getHopCount(),
                packet.getConfiguredRadiusMeters(),
                now,
                packet.getExpiresAtMs(),
                summary
        ));

        eventStore.appendAuditLog("MESH_RX",
                "Received " + packet.getStatus() + " packet " + packet.getDedupId()
                        + " via " + transportName + " (hop " + packet.getHopCount()
                        + ", withinRadius=" + withinBoundary + ")");

        // Relay only if within hop limit and within configured geographic boundary
        if (withinBoundary && packet.getHopCount() < packet.getMaxHops()) {
            MeshPacket next = packet.nextHop(localDeviceId);
            if (MeshPacket.STATUS_CANCELLED.equals(packet.getStatus())) {
                storeForwardCache.remove(packet.getSessionId());
            } else {
                storeForwardCache.put(packet.getSessionId(), next);
            }
            relayedCount.incrementAndGet();
            TransportRelayHook hook = relayHook;
            if (hook != null) {
                hook.onRelayPacketRequested(next);
            }
        }
    }

    @Override
    public List<MeshPacket> getStoreAndForwardPackets() {
        purgeExpired();
        return new ArrayList<>(storeForwardCache.values());
    }

    @Override
    public void clearCancelledSession(String sessionId) {
        storeForwardCache.remove(sessionId);
    }

    private void purgeExpired() {
        long now = System.currentTimeMillis();
        synchronized (storeForwardCache) {
            storeForwardCache.entrySet().removeIf(e ->
                    e.getValue().getExpiresAtMs() > 0 && now > e.getValue().getExpiresAtMs());
        }
    }
}
