package com.rakshaka.app.wifi;

import com.rakshaka.app.bluetooth.RadioStatus;
import com.rakshaka.app.mesh.MeshPacket;

/**
 * Contract for Rakshaka Wi-Fi Direct discovery, DNS-SD SOS advertising, and P2P socket exchange.
 */
public interface WifiDirectTransport {
    RadioStatus getStatus();
    boolean isWifiDirectSupported();
    int getConnectedPeerCount();
    int getDiscoveredPeerCount();
    void startEmergencyP2p(MeshPacket packet);
    void stopEmergencyP2p(MeshPacket cancellationPacket);
}
