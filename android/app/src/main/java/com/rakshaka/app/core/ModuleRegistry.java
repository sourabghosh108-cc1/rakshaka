package com.rakshaka.app.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tracks honest implementation status (never claiming untested features passed).
 */
public final class ModuleRegistry {
    private final Map<String, FeatureCapability> capabilities = new LinkedHashMap<>();

    public ModuleRegistry() {
        registerDefaults();
    }

    private void registerDefaults() {
        register(new FeatureCapability("trigger", "5s Volume UP / Volume DOWN Hardware Trigger", 1,
                CapabilityStatus.IMPLEMENTED, "AccessibilityService key filter + Activity dispatch + Guardian FGS"));
        register(new FeatureCapability("controller", "Central Deterministic Emergency Controller", 1,
                CapabilityStatus.IMPLEMENTED, "IDLE->ACTIVATING->ACTIVE->CANCELLING->RESOLVED state machine"));
        register(new FeatureCapability("gps", "Offline Hardware GPS & Universal Coordinate Links", 1,
                CapabilityStatus.IMPLEMENTED, "Android LocationManager GPS/Network + Google Maps URLs"));
        register(new FeatureCapability("ble", "BLE Service Broadcast, GATT Server & Scanner", 1,
                CapabilityStatus.IMPLEMENTED, "0xA911 20-byte frame + GATT read/ACK (requires compatible receiver)"));
        register(new FeatureCapability("wifi", "Wi-Fi Direct DNS-SD & P2P TCP Exchange", 1,
                CapabilityStatus.IMPLEMENTED, "WifiP2pManager _rakshaka_sos._tcp + port 48765"));
        register(new FeatureCapability("mesh", "Multi-Hop Mesh Relay & Radius Policy", 1,
                CapabilityStatus.IMPLEMENTED, "Dedup, hop<=5, expiry, boundary check, cancellation propagation"));
        register(new FeatureCapability("messaging", "SMS, WhatsApp Intent & Optional Webhook", 1,
                CapabilityStatus.IMPLEMENTED, "Multipart SMS with Sent/Delivered tracking + wa.me confirm"));
        register(new FeatureCapability("telephony", "Emergency Calling & Testing Mode (+917602591642)", 1,
                CapabilityStatus.IMPLEMENTED, "ACTION_CALL/DIAL + CallState + Speakerphone acoustic AI routing"));
        register(new FeatureCapability("ai_voice", "Gemma 3 1B (LiteRT-LM 0.20.1) & sherpa-onnx Voice", 1,
                CapabilityStatus.IMPLEMENTED, "Native AARs integrated; models loaded from external/app storage"));
    }

    public synchronized void register(FeatureCapability capability) {
        capabilities.put(capability.getId(), capability);
    }

    public synchronized List<FeatureCapability> getAllCapabilities() {
        return Collections.unmodifiableList(new ArrayList<>(capabilities.values()));
    }
}
