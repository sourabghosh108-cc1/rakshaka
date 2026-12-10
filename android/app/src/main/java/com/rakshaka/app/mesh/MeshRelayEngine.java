package com.rakshaka.app.mesh;

import java.util.List;

/**
 * Contract for store-and-forward application-level multi-hop relay.
 */
public interface MeshRelayEngine {
    interface TransportRelayHook {
        void onRelayPacketRequested(MeshPacket packet);
    }

    void setActive(boolean active);
    boolean isActive();
    int getRelayedPacketCount();
    int getStoredForwardQueueSize();
    void publishLocalPacket(MeshPacket packet);
    void onPacketReceived(MeshPacket packet, String transportName);
    void setRelayHook(TransportRelayHook hook);
    List<MeshPacket> getStoreAndForwardPackets();
    void clearCancelledSession(String sessionId);
}
