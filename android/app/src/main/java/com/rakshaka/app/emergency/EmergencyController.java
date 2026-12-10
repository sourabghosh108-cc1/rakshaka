package com.rakshaka.app.emergency;

import android.content.Context;
import android.content.SharedPreferences;

import com.rakshaka.app.ai.VerifiedEmergencyBriefing;
import com.rakshaka.app.bluetooth.BleTransport;
import com.rakshaka.app.communication.CommunicationOrchestrator;
import com.rakshaka.app.core.AppExecutors;
import com.rakshaka.app.core.OperationMode;
import com.rakshaka.app.location.LocationProvider;
import com.rakshaka.app.location.LocationSnapshot;
import com.rakshaka.app.mesh.MeshPacket;
import com.rakshaka.app.mesh.MeshRelayEngine;
import com.rakshaka.app.proximity.ProximityPolicyStore;
import com.rakshaka.app.security.SecurityManager;
import com.rakshaka.app.storage.LocalEventStore;
import com.rakshaka.app.telephony.EmergencyNumberDatabase;
import com.rakshaka.app.telephony.EmergencyNumberEntry;
import com.rakshaka.app.telephony.TelephonyEmergencyManager;
import com.rakshaka.app.voice.RakshakaVoiceManager;
import com.rakshaka.app.wifi.WifiDirectTransport;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Single deterministic central controller coordinating every Rakshaka emergency subsystem:
 * IDLE -> ACTIVATING -> ACTIVE -> CANCELLING -> RESOLVED (IDLE).
 */
public final class EmergencyController {
    private static final String PREFS = "rakshaka_controller_prefs";
    private static final String KEY_OPERATION_MODE = "operation_mode";
    private static final long SESSION_TTL_MS = 30 * 60_000L;
    private static final long LOCATION_REBROADCAST_INTERVAL_MS = 15_000L;

    private final Context context;
    private final SharedPreferences prefs;
    private final LocalEventStore eventStore;
    private final SecurityManager securityManager;
    private final LocationProvider locationProvider;
    private final ProximityPolicyStore proximityPolicyStore;
    private final EmergencyNumberDatabase emergencyNumberDatabase;
    private final BleTransport bleTransport;
    private final WifiDirectTransport wifiDirectTransport;
    private final MeshRelayEngine meshRelayEngine;
    private final CommunicationOrchestrator communicationOrchestrator;
    private final TelephonyEmergencyManager telephonyManager;
    private final RakshakaVoiceManager voiceManager;
    private final AppExecutors executors;

    private final List<EmergencyStateListener> listeners = new CopyOnWriteArrayList<>();

    private OperationMode operationMode;
    private EmergencyState currentState = EmergencyState.IDLE;
    private EmergencyEvent activeEvent = null;
    private long lastRebroadcastMs = 0L;

    private final LocationProvider.Listener locationListener = new LocationProvider.Listener() {
        @Override
        public void onLocationUpdated(LocationSnapshot snapshot) {
            onEmergencyLocationUpdate(snapshot);
        }
    };

    public EmergencyController(
            Context context,
            LocalEventStore eventStore,
            SecurityManager securityManager,
            LocationProvider locationProvider,
            ProximityPolicyStore proximityPolicyStore,
            EmergencyNumberDatabase emergencyNumberDatabase,
            BleTransport bleTransport,
            WifiDirectTransport wifiDirectTransport,
            MeshRelayEngine meshRelayEngine,
            CommunicationOrchestrator communicationOrchestrator,
            TelephonyEmergencyManager telephonyManager,
            RakshakaVoiceManager voiceManager,
            AppExecutors executors) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.eventStore = eventStore;
        this.securityManager = securityManager;
        this.locationProvider = locationProvider;
        this.proximityPolicyStore = proximityPolicyStore;
        this.emergencyNumberDatabase = emergencyNumberDatabase;
        this.bleTransport = bleTransport;
        this.wifiDirectTransport = wifiDirectTransport;
        this.meshRelayEngine = meshRelayEngine;
        this.communicationOrchestrator = communicationOrchestrator;
        this.telephonyManager = telephonyManager;
        this.voiceManager = voiceManager;
        this.executors = executors;

        String savedMode = prefs.getString(KEY_OPERATION_MODE, OperationMode.DEVELOPMENT_TEST.name());
        try {
            this.operationMode = OperationMode.valueOf(savedMode);
        } catch (IllegalArgumentException e) {
            this.operationMode = OperationMode.DEVELOPMENT_TEST;
        }

        wireCallbacks();
        restorePersistedState();
    }

    private void wireCallbacks() {
        telephonyManager.setCallOffHookListener(new TelephonyEmergencyManager.CallOffHookListener() {
            @Override
            public void onCallBecameOffHook() {
                if (currentState == EmergencyState.ACTIVE) {
                    voiceManager.startEmergencyVoiceSession(() -> buildVerifiedBriefing());
                }
            }

            @Override
            public void onCallEnded() {
                voiceManager.stopEmergencyVoiceSession();
            }
        });

        meshRelayEngine.setRelayHook(packet -> {
            // Relay received packet across local transports if active
            try {
                bleTransport.startEmergencyBroadcastAndScan(packet);
            } catch (Exception ignored) {
            }
            try {
                wifiDirectTransport.startEmergencyP2p(packet);
            } catch (Exception ignored) {
            }
        });
    }

    private synchronized void restorePersistedState() {
        String devId = securityManager.getOrCreateDeviceId();
        EmergencyEvent persistedActive = eventStore.getLatestActiveEvent(devId);
        if (persistedActive != null) {
            if (persistedActive.getExpiresAtMs() > 0 && System.currentTimeMillis() > persistedActive.getExpiresAtMs()) {
                // Expired prior session; mark resolved cleanly
                EmergencyEvent expired = new EmergencyEvent(
                        persistedActive.getEventId(), devId, EmergencyState.RESOLVED,
                        persistedActive.getOperationMode(), persistedActive.getActivatedAtMs(),
                        System.currentTimeMillis(), System.currentTimeMillis(),
                        persistedActive.getOriginLatitude(), persistedActive.getOriginLongitude(),
                        persistedActive.getLocationSnapshot(), persistedActive.getConfiguredRadiusMeters(),
                        persistedActive.getSequenceNumber(), persistedActive.getExpiresAtMs(),
                        persistedActive.getTriggerSource(), "Expired across restart",
                        persistedActive.getIntegrityHash()
                );
                eventStore.upsertEmergencyEvent(expired);
                this.currentState = EmergencyState.IDLE;
                this.activeEvent = null;
            } else {
                this.activeEvent = persistedActive;
                this.currentState = EmergencyState.ACTIVE;
                eventStore.appendAuditLog("EMERGENCY",
                        "Restored active session across restart: " + persistedActive.getEventId());
            }
        }
    }

    public synchronized void resumeRestoredEmergencyIfActive() {
        if (currentState == EmergencyState.ACTIVE && activeEvent != null) {
            startSubsystemsConcurrently(activeEvent, false);
        }
    }

    public synchronized OperationMode getOperationMode() {
        return operationMode;
    }

    public synchronized void setOperationMode(OperationMode mode) {
        if (mode == null || mode == this.operationMode) {
            return;
        }
        this.operationMode = mode;
        prefs.edit().putString(KEY_OPERATION_MODE, mode.name()).apply();
        eventStore.appendAuditLog("MODE", "Switched to " + mode.getDisplayName());
        notifyListeners();
    }

    public synchronized EmergencyState getCurrentState() {
        return currentState;
    }

    public synchronized EmergencyEvent getActiveEvent() {
        return activeEvent;
    }

    /**
     * Triggered exclusively by holding physical Volume UP for 5 seconds.
     * Repeated activations never create duplicate sessions.
     */
    public synchronized EmergencyEvent activateEmergency(String triggerSource, String notes) {
        if (currentState == EmergencyState.ACTIVE || currentState == EmergencyState.ACTIVATING) {
            if (activeEvent != null) {
                eventStore.appendAuditLog("EMERGENCY",
                        "Duplicate SOS trigger ignored; active session: " + activeEvent.getEventId());
                return activeEvent;
            }
        }

        currentState = EmergencyState.ACTIVATING;
        notifyListeners();

        long now = System.currentTimeMillis();
        String deviceId = securityManager.getOrCreateDeviceId();
        String eventId = "EMG-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.US);
        int radiusM = proximityPolicyStore.getEffectiveRadiusMeters(operationMode);
        LocationSnapshot initialLoc = locationProvider.getCurrentSnapshot();
        double origLat = initialLoc.hasCoordinates() ? initialLoc.getLatitude() : 0.0;
        double origLon = initialLoc.hasCoordinates() ? initialLoc.getLongitude() : 0.0;

        String safeNotes = notes == null ? "" : notes.trim();
        String safeSource = triggerSource == null ? "hardware_volume_up_5s" : triggerSource;
        String hash = securityManager.sha256Hex(
                eventId + "|" + deviceId + "|" + operationMode.name() + "|" + now + "|" + radiusM);

        EmergencyEvent event = new EmergencyEvent(
                eventId, deviceId, EmergencyState.ACTIVE, operationMode,
                now, now, 0L, origLat, origLon, initialLoc,
                radiusM, 1, now + SESSION_TTL_MS,
                safeSource, safeNotes, hash
        );

        activeEvent = event;
        currentState = EmergencyState.ACTIVE;
        lastRebroadcastMs = now;
        eventStore.upsertEmergencyEvent(event);
        eventStore.appendAuditLog("EMERGENCY_START",
                "Activated " + eventId + " via " + safeSource + " (" + operationMode.getDisplayName()
                        + ", radius=" + radiusM + "m)");

        RakshakaGuardianService.startServiceCompat(context);
        notifyListeners();
        startSubsystemsConcurrently(event, true);
        return event;
    }

    private void startSubsystemsConcurrently(EmergencyEvent event, boolean placeCall) {
        // 1. Hardware GPS tracking
        executors.runOnMainThread(() -> {
            try {
                locationProvider.addListener(locationListener);
                locationProvider.startUpdates();
            } catch (Exception ignored) {
            }
        });

        // 2. Immediate Emergency / Test Call workflow (does not wait for BLE or internet)
        if (placeCall) {
            executors.runOnMainThread(() -> {
                try {
                    telephonyManager.initiateEmergencyCall(event.getOperationMode());
                } catch (Exception ignored) {
                }
            });
        }

        // 3. Offline BLE, Wi-Fi Direct, and Mesh Relay
        MeshPacket packet = buildMeshPacket(event, MeshPacket.STATUS_ACTIVE);
        executors.diskIo().execute(() -> {
            try {
                meshRelayEngine.setActive(true);
                meshRelayEngine.publishLocalPacket(packet);
            } catch (Exception ignored) {
            }
            try {
                bleTransport.startEmergencyBroadcastAndScan(packet);
            } catch (Exception ignored) {
            }
            try {
                wifiDirectTransport.startEmergencyP2p(packet);
            } catch (Exception ignored) {
            }
        });

        // 4. Trusted Contacts & Guardians (SMS, WhatsApp confirm, optional webhook)
        try {
            communicationOrchestrator.dispatchEmergencyNotifications(event);
        } catch (Exception ignored) {
        }

        // 5. Pre-warm local AI & Voice engines in background so ready when call goes OFFHOOK
        executors.diskIo().execute(() -> {
            try {
                voiceManager.initializeSherpaEnginesIfPresent();
            } catch (Exception ignored) {
            }
        });
    }

    /**
     * Triggered exclusively by holding physical Volume DOWN for 5 seconds.
     * Safe to invoke repeatedly.
     */
    public synchronized EmergencyEvent cancelEmergency(String triggerSource) {
        if (currentState == EmergencyState.IDLE || currentState == EmergencyState.CANCELLING || activeEvent == null) {
            currentState = EmergencyState.IDLE;
            notifyListeners();
            return null;
        }

        currentState = EmergencyState.CANCELLING;
        notifyListeners();

        EmergencyEvent closing = activeEvent;
        long now = System.currentTimeMillis();
        int cancelSeq = closing.getSequenceNumber() + 1;
        String hash = securityManager.sha256Hex(closing.getEventId() + "|CANCELLED|" + now);

        EmergencyEvent cancelledEvent = new EmergencyEvent(
                closing.getEventId(), closing.getOriginDeviceId(), EmergencyState.RESOLVED,
                closing.getOperationMode(), closing.getActivatedAtMs(), now, now,
                closing.getOriginLatitude(), closing.getOriginLongitude(),
                closing.getLocationSnapshot(), closing.getConfiguredRadiusMeters(),
                cancelSeq, closing.getExpiresAtMs(),
                closing.getTriggerSource(), "Cancelled via " + triggerSource, hash
        );

        // Stop GPS
        executors.runOnMainThread(() -> {
            try {
                locationProvider.removeListener(locationListener);
                locationProvider.stopUpdates();
            } catch (Exception ignored) {
            }
        });

        // Stop AI & Voice and active call audio
        try {
            voiceManager.stopEmergencyVoiceSession();
        } catch (Exception ignored) {
        }
        try {
            telephonyManager.cancelActiveCallHandling();
        } catch (Exception ignored) {
        }

        // Stop SMS retries and notify contacts of cancellation
        try {
            communicationOrchestrator.dispatchCancellationNotifications(cancelledEvent);
        } catch (Exception ignored) {
        }

        // Propagate CANCELLED packet to BLE, Wi-Fi Direct, and Mesh peers then shut down
        MeshPacket cancelPacket = buildMeshPacket(cancelledEvent, MeshPacket.STATUS_CANCELLED);
        executors.diskIo().execute(() -> {
            try {
                meshRelayEngine.publishLocalPacket(cancelPacket);
                meshRelayEngine.clearCancelledSession(cancelledEvent.getEventId());
                meshRelayEngine.setActive(false);
            } catch (Exception ignored) {
            }
            try {
                bleTransport.stopEmergencyBroadcast(cancelPacket);
            } catch (Exception ignored) {
            }
            try {
                wifiDirectTransport.stopEmergencyP2p(cancelPacket);
            } catch (Exception ignored) {
            }
        });

        eventStore.upsertEmergencyEvent(cancelledEvent);
        eventStore.appendAuditLog("EMERGENCY_STOP",
                "Cancelled and resolved " + cancelledEvent.getEventId() + " via " + triggerSource);

        activeEvent = null;
        currentState = EmergencyState.IDLE;
        RakshakaGuardianService.startServiceCompat(context);
        notifyListeners();
        return cancelledEvent;
    }

    private synchronized void onEmergencyLocationUpdate(LocationSnapshot newLoc) {
        if (currentState != EmergencyState.ACTIVE || activeEvent == null || !newLoc.hasCoordinates()) {
            return;
        }
        long now = System.currentTimeMillis();
        double origLat = activeEvent.getOriginLatitude() == 0.0 ? newLoc.getLatitude() : activeEvent.getOriginLatitude();
        double origLon = activeEvent.getOriginLongitude() == 0.0 ? newLoc.getLongitude() : activeEvent.getOriginLongitude();
        int nextSeq = activeEvent.getSequenceNumber() + 1;

        EmergencyEvent updated = new EmergencyEvent(
                activeEvent.getEventId(), activeEvent.getOriginDeviceId(),
                EmergencyState.ACTIVE, activeEvent.getOperationMode(),
                activeEvent.getActivatedAtMs(), now, 0L,
                origLat, origLon, newLoc,
                activeEvent.getConfiguredRadiusMeters(), nextSeq,
                activeEvent.getExpiresAtMs(), activeEvent.getTriggerSource(),
                activeEvent.getNotes(), activeEvent.getIntegrityHash()
        );
        activeEvent = updated;
        eventStore.upsertEmergencyEvent(updated);
        notifyListeners();

        if (now - lastRebroadcastMs >= LOCATION_REBROADCAST_INTERVAL_MS) {
            lastRebroadcastMs = now;
            MeshPacket pkt = buildMeshPacket(updated, MeshPacket.STATUS_ACTIVE);
            executors.diskIo().execute(() -> {
                meshRelayEngine.publishLocalPacket(pkt);
                bleTransport.startEmergencyBroadcastAndScan(pkt);
                wifiDirectTransport.startEmergencyP2p(pkt);
            });
        }
    }

    private MeshPacket buildMeshPacket(EmergencyEvent e, String packetStatus) {
        LocationSnapshot loc = e.getLocationSnapshot();
        double lat = loc != null && loc.hasCoordinates() ? loc.getLatitude() : 0.0;
        double lon = loc != null && loc.hasCoordinates() ? loc.getLongitude() : 0.0;
        float acc = loc != null ? loc.getAccuracyMeters() : -1f;
        long lts = loc != null ? loc.getTimestampMs() : 0L;
        String addr = loc != null ? loc.getReadableAddress() : "";
        String dedupId = e.getEventId() + "#" + e.getSequenceNumber();
        return new MeshPacket(
                e.getEventId(), e.getOriginDeviceId(), e.getActivatedAtMs(),
                e.getOriginLatitude(), e.getOriginLongitude(),
                lat, lon, acc, lts, e.getConfiguredRadiusMeters(),
                e.getSequenceNumber(), e.getExpiresAtMs(),
                0, MeshPacket.DEFAULT_MAX_HOPS,
                dedupId, packetStatus,
                Collections.singletonList(e.getOriginDeviceId()),
                addr, e.getIntegrityHash()
        );
    }

    public synchronized VerifiedEmergencyBriefing buildVerifiedBriefing() {
        LocationSnapshot snap = activeEvent != null
                ? activeEvent.getLocationSnapshot()
                : locationProvider.getCurrentSnapshot();
        String locationSummary;
        if (snap != null && snap.hasCoordinates()) {
            String base = String.format(Locale.US, "Latitude %.5f, Longitude %.5f, accuracy %.0f metres",
                    snap.getLatitude(), snap.getLongitude(), Math.max(0f, snap.getAccuracyMeters()));
            if (!snap.getReadableAddress().isEmpty()) {
                base += ", near " + snap.getReadableAddress();
            }
            locationSummary = base;
        } else {
            locationSummary = "UNKNOWN (GPS fix not yet acquired)";
        }
        long activatedAt = activeEvent != null ? activeEvent.getActivatedAtMs() : 0L;
        return new VerifiedEmergencyBriefing("UNKNOWN", locationSummary, "UNKNOWN", "UNKNOWN", activatedAt);
    }

    public EmergencyNumberEntry getSelectedEmergencyNumber() {
        return emergencyNumberDatabase.getActiveEmergencyEntry();
    }

    public void addListener(EmergencyStateListener listener) {
        listeners.add(listener);
    }

    public void removeListener(EmergencyStateListener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners() {
        final EmergencyState stateSnapshot = currentState;
        final EmergencyEvent eventSnapshot = activeEvent;
        executors.runOnMainThread(() -> {
            for (EmergencyStateListener listener : listeners) {
                listener.onEmergencyStateChanged(stateSnapshot, eventSnapshot);
            }
        });
    }
}
