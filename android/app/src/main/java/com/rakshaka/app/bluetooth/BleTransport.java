package com.rakshaka.app.bluetooth;

import com.rakshaka.app.mesh.MeshPacket;

/**
 * Contract for Rakshaka BLE advertising, GATT exchange, and scanning.
 */
public interface BleTransport {
    RadioStatus getStatus();
    boolean isBleSupported();
    boolean isBluetoothEnabled();
    int getDiscoveredRakshakaPeersCount();
    int getNearbyBleDevicesSeenCount();
    String getLastCompatibilityNote();
    void startEmergencyBroadcastAndScan(MeshPacket packet);
    void startPassiveScanningIfPermitted();
    void stopEmergencyBroadcast(MeshPacket cancellationPacket);
}
