package com.rakshaka.app.bluetooth;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.ParcelUuid;

import androidx.core.content.ContextCompat;

import com.rakshaka.app.core.AppExecutors;
import com.rakshaka.app.mesh.MeshPacket;
import com.rakshaka.app.mesh.MeshRelayEngine;
import com.rakshaka.app.storage.LocalEventStore;

import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Real Android BLE transport combining:
 * 1) Compact 20-byte legacy-compatible BLE Service Data broadcast (fits 31-byte limit)
 * 2) GATT Server exposing full JSON emergency packet + human-readable SOS + ACK write
 * 3) BLE Scanner discovering Rakshaka service frames and querying GATT peers
 */
public final class BleEmergencyManager implements BleTransport {
    public static final ParcelUuid RAKSHAKA_SERVICE_UUID =
            ParcelUuid.fromString("0000A911-0000-1000-8000-00805F9B34FB");
    public static final UUID RAKSHAKA_SOS_CHAR_UUID =
            UUID.fromString("0000A912-0000-1000-8000-00805F9B34FB");

    private final Context context;
    private final String localDeviceId;
    private final BluetoothManager bluetoothManager;
    private final MeshRelayEngine meshRelayEngine;
    private final LocalEventStore eventStore;
    private final AppExecutors executors;

    private final Set<String> seenAllBleAddresses = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<String> seenRakshakaPeers = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<String> gattQueriedAddresses = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private volatile RadioStatus status = RadioStatus.DISCONNECTED;
    private volatile MeshPacket activePacket;
    private volatile BluetoothLeAdvertiser advertiser;
    private volatile BluetoothLeScanner scanner;
    private volatile BluetoothGattServer gattServer;
    private volatile boolean advertisingActive = false;
    private volatile boolean scanningActive = false;
    private volatile String compatibilityNote =
            "Ordinary Android phones do not show system alerts from raw BLE packets without a compatible receiver app.";

    private final AdvertiseCallback advertiseCallback = new AdvertiseCallback() {
        @Override
        public void onStartSuccess(AdvertiseSettings settingsInEffect) {
            advertisingActive = true;
            updateRadioStatus();
            eventStore.appendAuditLog("BLE", "BLE SOS advertisement started (16-bit service 0xA911)");
        }

        @Override
        public void onStartFailure(int errorCode) {
            advertisingActive = false;
            compatibilityNote = "BLE advertising failed (code " + errorCode + ")";
            eventStore.appendAuditLog("BLE", "BLE advertise failed: errorCode=" + errorCode);
            updateRadioStatus();
        }
    };

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            if (result == null || result.getDevice() == null) {
                return;
            }
            String addr = result.getDevice().getAddress();
            seenAllBleAddresses.add(addr);
            if (result.getScanRecord() == null) {
                return;
            }
            byte[] serviceData = result.getScanRecord().getServiceData(RAKSHAKA_SERVICE_UUID);
            if (serviceData != null && serviceData.length >= 20 && serviceData[0] == 'R' && serviceData[1] == 'K') {
                seenRakshakaPeers.add(addr);
                parseCompactFrameAndNotify(serviceData, addr);
                if (!gattQueriedAddresses.contains(addr)) {
                    gattQueriedAddresses.add(addr);
                    connectGattForFullPayload(result.getDevice());
                }
            }
        }
    };

    public BleEmergencyManager(Context context, String localDeviceId,
                               MeshRelayEngine meshRelayEngine, LocalEventStore eventStore,
                               AppExecutors executors) {
        this.context = context.getApplicationContext();
        this.localDeviceId = localDeviceId;
        this.bluetoothManager = (BluetoothManager) this.context.getSystemService(Context.BLUETOOTH_SERVICE);
        this.meshRelayEngine = meshRelayEngine;
        this.eventStore = eventStore;
        this.executors = executors;
    }

    @Override
    public RadioStatus getStatus() {
        return status;
    }

    @Override
    public boolean isBleSupported() {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE);
    }

    @Override
    public boolean isBluetoothEnabled() {
        BluetoothAdapter adapter = bluetoothManager != null ? bluetoothManager.getAdapter() : null;
        return adapter != null && adapter.isEnabled();
    }

    @Override
    public int getDiscoveredRakshakaPeersCount() {
        return seenRakshakaPeers.size();
    }

    @Override
    public int getNearbyBleDevicesSeenCount() {
        return seenAllBleAddresses.size();
    }

    @Override
    public String getLastCompatibilityNote() {
        return compatibilityNote;
    }

    @SuppressLint("MissingPermission")
    @Override
    public synchronized void startEmergencyBroadcastAndScan(MeshPacket packet) {
        this.activePacket = packet;
        if (!isBleSupported() || bluetoothManager == null) {
            status = RadioStatus.UNAVAILABLE;
            compatibilityNote = "BLE hardware not supported on this device.";
            return;
        }
        BluetoothAdapter adapter = bluetoothManager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            status = RadioStatus.UNAVAILABLE;
            compatibilityNote = "Bluetooth is turned off; enable Bluetooth so BLE SOS can broadcast.";
            eventStore.appendAuditLog("BLE", compatibilityNote);
            return;
        }
        if (!hasAdvertisePermission() || !hasScanPermission() || !hasConnectPermission()) {
            status = RadioStatus.UNAVAILABLE;
            compatibilityNote = "BLE runtime permissions missing.";
            eventStore.appendAuditLog("BLE", compatibilityNote);
            return;
        }

        ensureGattServerStarted();
        startAdvertisingInternal(adapter, packet);
        startScanningInternal(adapter, ScanSettings.SCAN_MODE_LOW_LATENCY);
    }

    @SuppressLint("MissingPermission")
    @Override
    public synchronized void startPassiveScanningIfPermitted() {
        if (!isBleSupported() || !isBluetoothEnabled() || !hasScanPermission()) {
            return;
        }
        BluetoothAdapter adapter = bluetoothManager.getAdapter();
        if (adapter != null) {
            startScanningInternal(adapter, ScanSettings.SCAN_MODE_LOW_POWER);
        }
    }

    @SuppressLint("MissingPermission")
    @Override
    public synchronized void stopEmergencyBroadcast(MeshPacket cancellationPacket) {
        BluetoothAdapter adapter = bluetoothManager != null ? bluetoothManager.getAdapter() : null;
        if (cancellationPacket != null && adapter != null && adapter.isEnabled()
                && hasAdvertisePermission()) {
            // Broadcast short cancellation burst before stopping advertising
            this.activePacket = cancellationPacket;
            startAdvertisingInternal(adapter, cancellationPacket);
            executors.diskIo().execute(() -> {
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException ignored) {
                }
                stopAdvertisingAndGatt();
            });
        } else {
            stopAdvertisingAndGatt();
        }
    }

    @SuppressLint("MissingPermission")
    private synchronized void stopAdvertisingAndGatt() {
        if (advertiser != null && advertisingActive && hasAdvertisePermission()) {
            try {
                advertiser.stopAdvertising(advertiseCallback);
            } catch (Exception ignored) {
            }
        }
        advertisingActive = false;
        if (gattServer != null && hasConnectPermission()) {
            try {
                gattServer.close();
            } catch (Exception ignored) {
            }
            gattServer = null;
        }
        activePacket = null;
        updateRadioStatus();
    }

    @SuppressLint("MissingPermission")
    private void startAdvertisingInternal(BluetoothAdapter adapter, MeshPacket packet) {
        advertiser = adapter.getBluetoothLeAdvertiser();
        if (advertiser == null) {
            compatibilityNote = "Device BLE peripheral advertising not supported by chipset.";
            eventStore.appendAuditLog("BLE", compatibilityNote);
            return;
        }
        if (advertisingActive) {
            try {
                advertiser.stopAdvertising(advertiseCallback);
            } catch (Exception ignored) {
            }
            advertisingActive = false;
        }

        byte[] compact = encodeCompactFrame(packet);
        AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(true)
                .build();

        AdvertiseData data = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceData(RAKSHAKA_SERVICE_UUID, compact)
                .build();

        AdvertiseData scanResponse = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceUuid(RAKSHAKA_SERVICE_UUID)
                .build();

        try {
            advertiser.startAdvertising(settings, data, scanResponse, advertiseCallback);
        } catch (Exception e) {
            compatibilityNote = "BLE advertise exception: " + e.getMessage();
        }
    }

    @SuppressLint("MissingPermission")
    private void startScanningInternal(BluetoothAdapter adapter, int mode) {
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            return;
        }
        if (scanningActive) {
            try {
                scanner.stopScan(scanCallback);
            } catch (Exception ignored) {
            }
            scanningActive = false;
        }
        ScanSettings settings = new ScanSettings.Builder().setScanMode(mode).build();
        try {
            scanner.startScan(null, settings, scanCallback);
            scanningActive = true;
            updateRadioStatus();
        } catch (Exception ignored) {
        }
    }

    @SuppressLint("MissingPermission")
    private void ensureGattServerStarted() {
        if (gattServer != null || !hasConnectPermission()) {
            return;
        }
        gattServer = bluetoothManager.openGattServer(context, new BluetoothGattServerCallback() {
            @Override
            public void onCharacteristicReadRequest(BluetoothDevice device, int requestId, int offset,
                                                    BluetoothGattCharacteristic characteristic) {
                if (RAKSHAKA_SOS_CHAR_UUID.equals(characteristic.getUuid())) {
                    MeshPacket pkt = activePacket;
                    byte[] full = pkt != null
                            ? pkt.toJsonString().getBytes(StandardCharsets.UTF_8)
                            : "{}".getBytes(StandardCharsets.UTF_8);
                    byte[] slice;
                    if (offset >= full.length) {
                        slice = new byte[0];
                    } else {
                        int len = Math.min(512, full.length - offset);
                        slice = new byte[len];
                        System.arraycopy(full, offset, slice, 0, len);
                    }
                    gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice);
                } else {
                    gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, 0, null);
                }
            }

            @Override
            public void onCharacteristicWriteRequest(BluetoothDevice device, int requestId,
                                                     BluetoothGattCharacteristic characteristic,
                                                     boolean preparedWrite, boolean responseNeeded,
                                                     int offset, byte[] value) {
                if (value != null && value.length > 0) {
                    String ack = new String(value, StandardCharsets.UTF_8);
                    eventStore.appendAuditLog("BLE_ACK",
                            "Peer " + device.getAddress() + " sent BLE write: " + ack);
                }
                if (responseNeeded) {
                    gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, value);
                }
            }
        });

        if (gattServer != null) {
            BluetoothGattService service = new BluetoothGattService(
                    RAKSHAKA_SERVICE_UUID.getUuid(), BluetoothGattService.SERVICE_TYPE_PRIMARY);
            BluetoothGattCharacteristic ch = new BluetoothGattCharacteristic(
                    RAKSHAKA_SOS_CHAR_UUID,
                    BluetoothGattCharacteristic.PROPERTY_READ | BluetoothGattCharacteristic.PROPERTY_WRITE,
                    BluetoothGattCharacteristic.PERMISSION_READ | BluetoothGattCharacteristic.PERMISSION_WRITE
            );
            service.addCharacteristic(ch);
            gattServer.addService(service);
        }
    }

    @SuppressLint("MissingPermission")
    private void connectGattForFullPayload(BluetoothDevice device) {
        if (!hasConnectPermission()) {
            return;
        }
        device.connectGatt(context, false, new BluetoothGattCallback() {
            @Override
            public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices();
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    gatt.close();
                }
            }

            @Override
            public void onServicesDiscovered(BluetoothGatt gatt, int status) {
                BluetoothGattService svc = gatt.getService(RAKSHAKA_SERVICE_UUID.getUuid());
                if (svc != null) {
                    BluetoothGattCharacteristic ch = svc.getCharacteristic(RAKSHAKA_SOS_CHAR_UUID);
                    if (ch != null) {
                        gatt.readCharacteristic(ch);
                        return;
                    }
                }
                gatt.disconnect();
            }

            @Override
            public void onCharacteristicRead(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.getValue() != null) {
                    try {
                        String json = new String(characteristic.getValue(), StandardCharsets.UTF_8);
                        MeshPacket pkt = MeshPacket.fromJsonString(json);
                        meshRelayEngine.onPacketReceived(pkt, "BLE-GATT");
                        characteristic.setValue(("ACK:" + localDeviceId).getBytes(StandardCharsets.UTF_8));
                        gatt.writeCharacteristic(characteristic);
                    } catch (Exception ignored) {
                    }
                }
                gatt.disconnect();
            }
        });
    }

    private void parseCompactFrameAndNotify(byte[] data, String addr) {
        ByteBuffer buf = ByteBuffer.wrap(data);
        buf.get(); // 'R'
        buf.get(); // 'K'
        byte statusByte = buf.get();
        int seq = buf.get() & 0xFF;
        double lat = buf.getInt() / 100_000.0;
        double lon = buf.getInt() / 100_000.0;
        int acc = buf.getShort() & 0xFFFF;
        int rad = buf.getShort() & 0xFFFF;
        int hop = buf.get() & 0xFF;
        byte[] sidBytes = new byte[3];
        buf.get(sidBytes);
        String shortSid = String.format("%02X%02X%02X", sidBytes[0], sidBytes[1], sidBytes[2]);

        String pktStatus = (statusByte == 2) ? MeshPacket.STATUS_CANCELLED : MeshPacket.STATUS_ACTIVE;
        String sessionId = "BLE-" + shortSid;
        String dedupId = sessionId + "#" + seq;
        MeshPacket compactPkt = new MeshPacket(
                sessionId,
                "BLE-" + addr,
                System.currentTimeMillis(),
                lat, lon, lat, lon,
                acc, System.currentTimeMillis(),
                rad, seq, System.currentTimeMillis() + 30 * 60_000L,
                hop, MeshPacket.DEFAULT_MAX_HOPS,
                dedupId, pktStatus, List.of("BLE-" + addr),
                "", ""
        );
        meshRelayEngine.onPacketReceived(compactPkt, "BLE-ADV");
    }

    private static byte[] encodeCompactFrame(MeshPacket p) {
        ByteBuffer buf = ByteBuffer.allocate(20);
        buf.put((byte) 'R');
        buf.put((byte) 'K');
        buf.put((byte) (MeshPacket.STATUS_CANCELLED.equals(p.getStatus()) ? 2 : 1));
        buf.put((byte) (p.getSequenceNumber() & 0xFF));
        buf.putInt((int) Math.round(p.getLatestLatitude() * 100_000.0));
        buf.putInt((int) Math.round(p.getLatestLongitude() * 100_000.0));
        buf.putShort((short) Math.max(0, Math.min(65535, Math.round(p.getAccuracyMeters()))));
        buf.putShort((short) Math.max(5, Math.min(500, p.getConfiguredRadiusMeters())));
        buf.put((byte) (p.getHopCount() & 0xFF));
        int h = p.getSessionId().hashCode();
        buf.put((byte) ((h >> 16) & 0xFF));
        buf.put((byte) ((h >> 8) & 0xFF));
        buf.put((byte) (h & 0xFF));
        return buf.array();
    }

    private void updateRadioStatus() {
        if (advertisingActive) {
            status = RadioStatus.RELAYING;
        } else if (scanningActive) {
            status = RadioStatus.SEARCHING;
        } else {
            status = RadioStatus.DISCONNECTED;
        }
    }

    private boolean hasAdvertisePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private boolean hasScanPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasConnectPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }
}
