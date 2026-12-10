package com.rakshaka.app.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.rakshaka.app.R;
import com.rakshaka.app.ai.AiRuntimeStatus;
import com.rakshaka.app.core.RakshakaApp;
import com.rakshaka.app.core.ServiceContainer;
import com.rakshaka.app.databinding.FragmentCommsAiBinding;
import com.rakshaka.app.mesh.ReceivedAlertRecord;

import java.util.List;
import java.util.Locale;

/**
 * Displays incoming nearby SOS alerts (with calculated distance), BLE/Wi-Fi Direct/Mesh
 * compatibility status, and local Gemma 3 1B + sherpa-onnx Whisper/Piper status.
 */
public final class CommsAndAiFragment extends Fragment {
    private FragmentCommsAiBinding binding;
    private ServiceContainer services;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentCommsAiBinding.inflate(inflater, container, false);
        services = ((RakshakaApp) requireActivity().getApplication()).getServices();
        renderStatus();
        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            services.getAiManager().refreshAvailability();
            services.getVoiceManager().refreshAvailability();
            renderStatus();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void renderStatus() {
        // Keep header views (first 2 children), clear dynamic cards below
        while (binding.layoutCommsAiContainer.getChildCount() > 2) {
            binding.layoutCommsAiContainer.removeViewAt(2);
        }

        // 1. Received Nearby Emergency Alerts
        List<ReceivedAlertRecord> alerts = services.getLocalEventStore().getRecentReceivedAlerts(10);
        if (alerts.isEmpty()) {
            UiHelpers.addStatusCard(requireContext(), binding.layoutCommsAiContainer,
                    "Nearby Received SOS Alerts",
                    "None",
                    R.color.status_neutral,
                    "No nearby SOS broadcasts received yet via BLE, Wi-Fi Direct, or Mesh Relay.");
        } else {
            for (ReceivedAlertRecord r : alerts) {
                int color = "CANCELLED".equals(r.getStatus()) ? R.color.status_warn : R.color.status_error;
                String dist = r.getDistanceMeters() >= 0f
                        ? String.format(Locale.US, "~%.0f m away", r.getDistanceMeters())
                        : "Distance unknown";
                UiHelpers.addStatusCard(requireContext(), binding.layoutCommsAiContainer,
                        "SOS " + r.getSessionId() + " (" + dist + ")",
                        r.getStatus() + " · " + r.getTransport(),
                        color,
                        r.getSummary() + "\nHop: " + r.getHopCount()
                                + " · Radius limit: " + r.getRadiusMeters() + " m"
                                + " · Received: " + UiHelpers.formatTimestamp(r.getReceivedAtMs())
                );
            }
        }

        // 2. BLE + Wi-Fi Direct + Mesh Status & Ordinary-Phone Compatibility Notice
        UiHelpers.addStatusCard(requireContext(), binding.layoutCommsAiContainer,
                "Offline Radio & Mesh Relay",
                services.getBleTransport().getStatus().getLabel(),
                R.color.accent_blue,
                "BLE Supported: " + services.getBleTransport().isBleSupported()
                        + " · BT Enabled: " + services.getBleTransport().isBluetoothEnabled()
                        + " · BLE Devices Seen: " + services.getBleTransport().getNearbyBleDevicesSeenCount()
                        + " · Rakshaka Peers: " + services.getBleTransport().getDiscoveredRakshakaPeersCount()
                        + "\nWi-Fi Direct: " + services.getWifiDirectTransport().getStatus().getLabel()
                        + " (Discovered: " + services.getWifiDirectTransport().getDiscoveredPeerCount()
                        + ", Connected: " + services.getWifiDirectTransport().getConnectedPeerCount() + ")"
                        + "\nMesh Relayed: " + services.getMeshRelayEngine().getRelayedPacketCount()
                        + " · Store-Forward Cache: " + services.getMeshRelayEngine().getStoredForwardQueueSize()
                        + "\n\nCompatibility Note: " + services.getBleTransport().getLastCompatibilityNote()
                        + " Wi-Fi Direct DNS-SD & TCP exchange require compatible software on the receiving device."
        );

        // 3. Rakshaka AI (Gemma 3 1B via LiteRT-LM 0.20.1) & Voice (sherpa-onnx)
        AiRuntimeStatus aiStatus = services.getAiManager().getStatus();
        int aiColor = aiStatus == AiRuntimeStatus.READY ? R.color.status_ok
                : (aiStatus == AiRuntimeStatus.ERROR ? R.color.status_error : R.color.status_warn);
        UiHelpers.addStatusCard(requireContext(), binding.layoutCommsAiContainer,
                "Rakshaka AI (Gemma 3 1B · LiteRT-LM 0.19.1)",
                aiStatus.name(),
                aiColor,
                services.getAiManager().getStatusDetail()
        );

        UiHelpers.addStatusCard(requireContext(), binding.layoutCommsAiContainer,
                "Offline Voice Pipeline (sherpa-onnx)",
                "STT: " + services.getVoiceManager().getStatus().name()
                        + " · TTS: " + services.getVoiceManager().getTtsStatus().name(),
                services.getVoiceManager().isOfflineReady() ? R.color.status_ok : R.color.status_warn,
                "STT Model: Whisper Tiny INT8 (tiny-encoder.int8.onnx + tiny-decoder.int8.onnx)\n"
                        + "TTS Model: Piper Indian English (en_IN-dataset=spicor-english-base=ljspeech-epochs=1089.onnx)\n"
                        + "Android Built-in en-IN Fallback Ready: " + services.getVoiceManager().isAndroidFallbackTtsReady()
                        + "\nCall Audio Note: " + services.getTelephonyManager().getLimitationNotice()
        );
    }
}
