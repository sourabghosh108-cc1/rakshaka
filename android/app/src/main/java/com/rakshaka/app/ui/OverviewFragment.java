package com.rakshaka.app.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.rakshaka.app.R;
import com.rakshaka.app.core.RakshakaApp;
import com.rakshaka.app.core.ServiceContainer;
import com.rakshaka.app.databinding.FragmentOverviewBinding;
import com.rakshaka.app.emergency.EmergencyEvent;
import com.rakshaka.app.emergency.EmergencyState;
import com.rakshaka.app.emergency.EmergencyStateListener;
import com.rakshaka.app.location.LocationProvider;
import com.rakshaka.app.location.LocationSnapshot;
import com.rakshaka.app.storage.AuditLogEntry;
import com.rakshaka.app.trigger.RakshakaAccessibilityService;

import java.util.List;
import java.util.Locale;

/**
 * Central read-only status overview showing live emergency session state,
 * physical Volume UP/DOWN 5s trigger readiness, GPS coordinates, call/AI state,
 * and persisted session & audit history.
 */
public final class OverviewFragment extends Fragment implements EmergencyStateListener, LocationProvider.Listener {
    private FragmentOverviewBinding binding;
    private ServiceContainer services;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentOverviewBinding.inflate(inflater, container, false);
        services = ((RakshakaApp) requireActivity().getApplication()).getServices();
        refreshAll();
        return binding.getRoot();
    }

    @Override
    public void onStart() {
        super.onStart();
        services.getEmergencyController().addListener(this);
        services.getLocationProvider().addListener(this);
        refreshAll();
    }

    @Override
    public void onStop() {
        services.getEmergencyController().removeListener(this);
        services.getLocationProvider().removeListener(this);
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    @Override
    public void onEmergencyStateChanged(EmergencyState newState, EmergencyEvent activeEvent) {
        if (binding != null) {
            refreshAll();
        }
    }

    @Override
    public void onLocationUpdated(LocationSnapshot snapshot) {
        if (binding != null) {
            refreshLocationCard();
        }
    }

    private void refreshAll() {
        refreshSessionCard();
        refreshTriggerHealth();
        refreshLocationCard();
        refreshCallAndAiCard();
        refreshHistoryList();
    }

    private void refreshSessionCard() {
        EmergencyState state = services.getEmergencyController().getCurrentState();
        EmergencyEvent active = services.getEmergencyController().getActiveEvent();
        binding.tvOverviewState.setText(state.getLabel().toUpperCase(Locale.US));

        if (state == EmergencyState.ACTIVE && active != null) {
            binding.tvOverviewState.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_error));
            binding.tvOverviewSessionDetail.setText(
                    "Session: " + active.getEventId()
                            + " · Mode: " + active.getOperationMode().getDisplayName()
                            + "\nRadius: " + active.getConfiguredRadiusMeters() + " m · Seq #" + active.getSequenceNumber()
                            + "\nActivated: " + UiHelpers.formatTimestamp(active.getActivatedAtMs())
                            + "\nTrigger: " + active.getTriggerSource()
            );
        } else if (state == EmergencyState.ACTIVATING || state == EmergencyState.CANCELLING) {
            binding.tvOverviewState.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_warn));
            binding.tvOverviewSessionDetail.setText("Transition in progress...");
        } else {
            binding.tvOverviewState.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_ok));
            binding.tvOverviewSessionDetail.setText(
                    "Central Emergency Controller idle. Radius policy: "
                            + services.getProximityPolicyStore().getEffectiveRadiusMeters(
                            services.getEmergencyController().getOperationMode()) + " m."
            );
        }
    }

    private void refreshTriggerHealth() {
        boolean accEnabled = RakshakaAccessibilityService.isEnabledInSettings(requireContext());
        if (accEnabled) {
            binding.tvTriggerHealth.setText("Background/Lock-Screen Accessibility Trigger: ENABLED");
            binding.tvTriggerHealth.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_ok));
        } else {
            binding.tvTriggerHealth.setText(
                    "Accessibility Trigger NOT enabled — currently Volume UP/DOWN 5s only works while Rakshaka is open. Enable in Setup & Diag.");
            binding.tvTriggerHealth.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_warn));
        }
    }

    private void refreshLocationCard() {
        LocationSnapshot loc = services.getLocationProvider().getCurrentSnapshot();
        if (loc.hasCoordinates()) {
            StringBuilder sb = new StringBuilder();
            sb.append("Status: ").append(loc.getStatus().getLabel()).append(" (").append(loc.getProvider()).append(")\n");
            sb.append(String.format(Locale.US, "Lat: %.6f · Lon: %.6f\n", loc.getLatitude(), loc.getLongitude()));
            sb.append(String.format(Locale.US, "Accuracy: +/- %.1f m · Updated: %s\n",
                    loc.getAccuracyMeters(), UiHelpers.formatTimestamp(loc.getTimestampMs())));
            if (!loc.getReadableAddress().isEmpty()) {
                sb.append("Address: ").append(loc.getReadableAddress()).append('\n');
            }
            sb.append("Maps: ").append(loc.toGoogleMapsUrl());
            binding.tvOverviewLocation.setText(sb.toString());
        } else {
            binding.tvOverviewLocation.setText(
                    "Status: " + loc.getStatus().getLabel()
                            + "\nGPS Permission: " + services.getLocationProvider().hasLocationPermission()
                            + " · Location Service Enabled: " + services.getLocationProvider().isLocationServiceEnabled()
            );
        }
    }

    private void refreshCallAndAiCard() {
        String dest = services.getTelephonyManager().resolveDestinationNumber(
                services.getEmergencyController().getOperationMode());
        binding.tvOverviewCallAi.setText(
                "Call Destination: " + dest
                        + "\nCall State: " + services.getTelephonyManager().getCallState().getLabel()
                        + "\nRakshaka AI: " + services.getAiManager().getStatus().getLabel()
                        + "\nSTT: " + services.getVoiceManager().getStatus().getLabel()
                        + " · TTS: " + services.getVoiceManager().getTtsStatus().getLabel()
        );
    }

    private void refreshHistoryList() {
        binding.layoutOverviewHistory.removeAllViews();
        String devId = services.getSecurityManager().getOrCreateDeviceId();
        List<EmergencyEvent> events = services.getLocalEventStore().getEventHistory(10, devId);
        for (EmergencyEvent ev : events) {
            int color = ev.getState() == EmergencyState.ACTIVE ? R.color.status_error : R.color.status_ok;
            UiHelpers.addStatusCard(requireContext(), binding.layoutOverviewHistory,
                    ev.getEventId() + " (" + ev.getOperationMode().getDisplayName() + ")",
                    ev.getState().getLabel(),
                    color,
                    "Activated: " + UiHelpers.formatTimestamp(ev.getActivatedAtMs())
                            + (ev.getResolvedAtMs() > 0 ? "\nClosed: " + UiHelpers.formatTimestamp(ev.getResolvedAtMs()) : "")
                            + "\nTrigger: " + ev.getTriggerSource()
            );
        }

        List<AuditLogEntry> logs = services.getLocalEventStore().getRecentAuditLogs(15);
        for (AuditLogEntry log : logs) {
            UiHelpers.addStatusCard(requireContext(), binding.layoutOverviewHistory,
                    log.getCategory(),
                    UiHelpers.formatTimestamp(log.getTimestampMs()),
                    R.color.accent_blue,
                    log.getMessage()
            );
        }
    }
}
