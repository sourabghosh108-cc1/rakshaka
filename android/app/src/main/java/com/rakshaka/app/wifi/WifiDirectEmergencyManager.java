package com.rakshaka.app.wifi;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.NetworkInfo;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pDeviceList;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo;
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest;
import android.os.Build;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import com.rakshaka.app.bluetooth.RadioStatus;
import com.rakshaka.app.core.AppExecutors;
import com.rakshaka.app.mesh.MeshPacket;
import com.rakshaka.app.mesh.MeshRelayEngine;
import com.rakshaka.app.storage.LocalEventStore;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Real Android Wi-Fi Direct peer discovery, DNS-SD local emergency record publishing,
 * and TCP socket MeshPacket exchange on port 48765.
 */
public final class WifiDirectEmergencyManager implements WifiDirectTransport {
    private static final String SERVICE_INSTANCE = "_rakshaka_sos";
    private static final String SERVICE_TYPE = "_rakshaka_sos._tcp";
    private static final int P2P_PORT = 48765;

    private final Context context;
    private final WifiP2pManager manager;
    private final WifiP2pManager.Channel channel;
    private final MeshRelayEngine meshRelayEngine;
    private final LocalEventStore eventStore;
    private final AppExecutors executors;

    private volatile RadioStatus status = RadioStatus.DISCONNECTED;
    private volatile int discoveredPeers = 0;
    private volatile int connectedPeers = 0;
    private volatile MeshPacket activePacket;
    private volatile ServerSocket serverSocket;
    private volatile boolean receiverRegistered = false;
    private volatile boolean running = false;

    private final BroadcastReceiver p2pReceiver = new BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        @Override
        public void onReceive(Context ctx, Intent intent) {
            String action = intent.getAction();
            if (WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION.equals(action) && hasP2pPermission()) {
                manager.requestPeers(channel, (WifiP2pDeviceList peers) -> {
                    discoveredPeers = peers.getDeviceList().size();
                    if (running && connectedPeers == 0 && !peers.getDeviceList().isEmpty()) {
                        for (WifiP2pDevice dev : peers.getDeviceList()) {
                            connectToPeer(dev);
                            break;
                        }
                    }
                });
            } else if (WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(action)) {
                NetworkInfo netInfo = intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO);
                if (netInfo != null && netInfo.isConnected()) {
                    connectedPeers = 1;
                    status = RadioStatus.CONNECTED;
                    manager.requestConnectionInfo(channel, WifiDirectEmergencyManager.this::onConnectionInfo);
                } else {
                    connectedPeers = 0;
                    if (running) {
                        status = RadioStatus.SEARCHING;
                    }
                }
            }
        }
    };

    public WifiDirectEmergencyManager(Context context, MeshRelayEngine meshRelayEngine,
                                      LocalEventStore eventStore, AppExecutors executors) {
        this.context = context.getApplicationContext();
        this.manager = (WifiP2pManager) this.context.getSystemService(Context.WIFI_P2P_SERVICE);
        this.channel = manager != null
                ? manager.initialize(this.context, Looper.getMainLooper(), null)
                : null;
        this.meshRelayEngine = meshRelayEngine;
        this.eventStore = eventStore;
        this.executors = executors;
    }

    @Override
    public RadioStatus getStatus() {
        return status;
    }

    @Override
    public boolean isWifiDirectSupported() {
        return manager != null && channel != null
                && context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT);
    }

    @Override
    public int getConnectedPeerCount() {
        return connectedPeers;
    }

    @Override
    public int getDiscoveredPeerCount() {
        return discoveredPeers;
    }

    @SuppressLint("MissingPermission")
    @Override
    public synchronized void startEmergencyP2p(MeshPacket packet) {
        this.activePacket = packet;
        if (!isWifiDirectSupported()) {
            status = RadioStatus.UNAVAILABLE;
            return;
        }
        if (!hasP2pPermission()) {
            status = RadioStatus.UNAVAILABLE;
            eventStore.appendAuditLog("WIFI_P2P", "Wi-Fi Direct permission missing.");
            return;
        }
        running = true;
        status = RadioStatus.SEARCHING;
        registerReceiverIfNeeded();
        startSocketServer();

        Map<String, String> txt = new HashMap<>();
        txt.put("sid", packet.getSessionId());
        txt.put("sts", packet.getStatus());
        txt.put("lat", String.format(Locale.US, "%.5f", packet.getLatestLatitude()));
        txt.put("lon", String.format(Locale.US, "%.5f", packet.getLatestLongitude()));
        txt.put("rad", String.valueOf(packet.getConfiguredRadiusMeters()));
        txt.put("seq", String.valueOf(packet.getSequenceNumber()));

        WifiP2pDnsSdServiceInfo serviceInfo = WifiP2pDnsSdServiceInfo.newInstance(
                SERVICE_INSTANCE, SERVICE_TYPE, txt);
        manager.clearLocalServices(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                manager.addLocalService(channel, serviceInfo, new WifiP2pManager.ActionListener() {
                    @Override
                    public void onSuccess() {
                        eventStore.appendAuditLog("WIFI_P2P", "Published Wi-Fi Direct DNS-SD SOS service");
                    }

                    @Override
                    public void onFailure(int reason) {
                    }
                });
            }

            @Override
            public void onFailure(int reason) {
            }
        });

        manager.setDnsSdResponseListeners(channel,
                (instanceName, registrationType, srcDevice) -> {},
                (fullDomainName, record, srcDevice) -> {
                    if (record != null && record.containsKey("sid")) {
                        try {
                            String sid = record.get("sid");
                            String sts = record.get("sts");
                            double lat = Double.parseDouble(record.getOrDefault("lat", "0"));
                            double lon = Double.parseDouble(record.getOrDefault("lon", "0"));
                            int rad = Integer.parseInt(record.getOrDefault("rad", "500"));
                            int seq = Integer.parseInt(record.getOrDefault("seq", "1"));
                            MeshPacket pkt = new MeshPacket(
                                    sid, "WFD-" + srcDevice.deviceAddress,
                                    System.currentTimeMillis(), lat, lon, lat, lon,
                                    -1f, System.currentTimeMillis(), rad, seq,
                                    System.currentTimeMillis() + 30 * 60_000L, 0,
                                    MeshPacket.DEFAULT_MAX_HOPS, sid + "#" + seq,
                                    sts, java.util.List.of("WFD-" + srcDevice.deviceAddress), "", ""
                            );
                            meshRelayEngine.onPacketReceived(pkt, "WiFi-Direct-DNS-SD");
                        } catch (Exception ignored) {
                        }
                    }
                });

        manager.clearServiceRequests(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                manager.addServiceRequest(channel, WifiP2pDnsSdServiceRequest.newInstance(), null);
                manager.discoverServices(channel, null);
                manager.discoverPeers(channel, null);
            }

            @Override
            public void onFailure(int reason) {
            }
        });
    }

    @SuppressLint("MissingPermission")
    @Override
    public synchronized void stopEmergencyP2p(MeshPacket cancellationPacket) {
        running = false;
        this.activePacket = cancellationPacket;
        if (manager != null && channel != null && hasP2pPermission()) {
            try {
                manager.clearLocalServices(channel, null);
                manager.stopPeerDiscovery(channel, null);
                manager.removeGroup(channel, null);
            } catch (Exception ignored) {
            }
        }
        closeSocketServer();
        unregisterReceiverIfNeeded();
        connectedPeers = 0;
        status = RadioStatus.DISCONNECTED;
    }

    @SuppressLint("MissingPermission")
    private void connectToPeer(WifiP2pDevice device) {
        if (!hasP2pPermission()) {
            return;
        }
        WifiP2pConfig config = new WifiP2pConfig();
        config.deviceAddress = device.deviceAddress;
        manager.connect(channel, config, null);
    }

    private void onConnectionInfo(WifiP2pInfo info) {
        if (info == null || !info.groupFormed) {
            return;
        }
        MeshPacket pkt = activePacket;
        if (!info.isGroupOwner && info.groupOwnerAddress != null && pkt != null) {
            executors.diskIo().execute(() -> sendPacketOverTcp(info.groupOwnerAddress.getHostAddress(), pkt));
        }
    }

    private void sendPacketOverTcp(String host, MeshPacket packet) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, P2P_PORT), 4000);
            PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out.println(packet.toJsonString());
            String ack = in.readLine();
            if (ack != null && ack.startsWith("ACK:")) {
                eventStore.appendAuditLog("WIFI_P2P", "Wi-Fi Direct peer ACK received: " + ack);
            }
        } catch (Exception ignored) {
        }
    }

    private void startSocketServer() {
        if (serverSocket != null) {
            return;
        }
        executors.diskIo().execute(() -> {
            try (ServerSocket ss = new ServerSocket(P2P_PORT)) {
                serverSocket = ss;
                while (running && !ss.isClosed()) {
                    try (Socket client = ss.accept();
                         BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream()));
                         PrintWriter out = new PrintWriter(client.getOutputStream(), true)) {
                        String line = in.readLine();
                        if (line != null) {
                            MeshPacket incoming = MeshPacket.fromJsonString(line);
                            meshRelayEngine.onPacketReceived(incoming, "WiFi-Direct-TCP");
                            out.println("ACK:" + incoming.getSessionId());
                        }
                        MeshPacket outgoing = activePacket;
                        if (outgoing != null) {
                            out.println(outgoing.toJsonString());
                        }
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            } finally {
                serverSocket = null;
            }
        });
    }

    private void closeSocketServer() {
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (Exception ignored) {
            }
            serverSocket = null;
        }
    }

    private void registerReceiverIfNeeded() {
        if (!receiverRegistered) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION);
            filter.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION);
            filter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
            context.registerReceiver(p2pReceiver, filter);
            receiverRegistered = true;
        }
    }

    private void unregisterReceiverIfNeeded() {
        if (receiverRegistered) {
            try {
                context.unregisterReceiver(p2pReceiver);
            } catch (Exception ignored) {
            }
            receiverRegistered = false;
        }
    }

    private boolean hasP2pPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }
}
