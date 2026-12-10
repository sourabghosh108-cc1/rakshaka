package com.rakshaka.app.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.rakshaka.app.R;
import com.rakshaka.app.ai.ModelAssetResolver;
import com.rakshaka.app.core.FeatureCapability;
import com.rakshaka.app.core.OperationMode;
import com.rakshaka.app.core.RakshakaApp;
import com.rakshaka.app.core.ServiceContainer;
import com.rakshaka.app.databinding.FragmentSetupDiagnosticsBinding;
import com.rakshaka.app.proximity.ProximityPolicyStore;
import com.rakshaka.app.security.PermissionAuditor;
import com.rakshaka.app.telephony.EmergencyNumberEntry;
import com.rakshaka.app.trigger.RakshakaAccessibilityService;

import java.util.List;

/**
 * Initial setup, permissions, Testing/Production mode, centralized radius setter,
 * model file importer, and read-only system diagnostics.
 */
public final class SetupDiagnosticsFragment extends Fragment {
    private FragmentSetupDiagnosticsBinding binding;
    private ServiceContainer services;
    private ActivityResultLauncher<String[]> permissionLauncher;
    private ActivityResultLauncher<String[]> fileImportLauncher;
    private String pendingImportFilename;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    if (binding != null) {
                        refreshPermissionsSummary();
                    }
                });
        fileImportLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri != null && pendingImportFilename != null) {
                        importSelectedModel(uri, pendingImportFilename);
                    }
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSetupDiagnosticsBinding.inflate(inflater, container, false);
        services = ((RakshakaApp) requireActivity().getApplication()).getServices();

        setupTriggerAndPermissions();
        setupModeAndTestNumber();
        setupCountrySelector();
        setupProximitySlider();
        setupModelImporterAndWebhook();
        populateDiagnostics();
        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            refreshTriggerStatusText();
            refreshPermissionsSummary();
            refreshModelPathsInfo();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void setupTriggerAndPermissions() {
        refreshTriggerStatusText();
        refreshPermissionsSummary();

        binding.btnOpenAccessibility.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        binding.btnBatteryOptimization.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + requireContext().getPackageName()));
                    startActivity(i);
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            }
        });

        binding.btnRequestPermissions.setOnClickListener(v -> {
            String[] missing = services.getPermissionAuditor().getMissingRuntimePermissions();
            if (missing.length == 0) {
                Toast.makeText(requireContext(), "All audited runtime permissions granted.", Toast.LENGTH_SHORT).show();
            } else {
                permissionLauncher.launch(missing);
            }
        });
    }

    private void refreshTriggerStatusText() {
        boolean accEnabled = RakshakaAccessibilityService.isEnabledInSettings(requireContext());
        boolean batteryExempt = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) requireContext().getSystemService(android.content.Context.POWER_SERVICE);
            batteryExempt = pm != null && pm.isIgnoringBatteryOptimizations(requireContext().getPackageName());
        }
        binding.tvSetupTriggerStatus.setText(
                "Accessibility Key Trigger: " + (accEnabled ? "ENABLED" : "DISABLED (required for background/lock-screen Volume 5s)")
                        + "\nBattery Optimization Exempt: " + (batteryExempt ? "YES" : "NO (recommended)")
        );
    }

    private void refreshPermissionsSummary() {
        List<PermissionAuditor.PermissionCheckResult> checks = services.getPermissionAuditor().auditAll();
        StringBuilder sb = new StringBuilder();
        int granted = 0;
        for (PermissionAuditor.PermissionCheckResult r : checks) {
            if (r.isGranted()) {
                granted++;
            }
            sb.append(r.isGranted() ? "[GRANTED] " : "[DENIED]  ")
                    .append(r.getFeatureArea())
                    .append('\n');
        }
        binding.tvPermissionsSummary.setText(
                "Permissions (" + granted + "/" + checks.size() + " granted):\n" + sb.toString().trim());
    }

    private void setupModeAndTestNumber() {
        OperationMode mode = services.getEmergencyController().getOperationMode();
        binding.switchDevMode.setChecked(mode == OperationMode.DEVELOPMENT_TEST);
        binding.switchDevMode.setOnCheckedChangeListener((btn, checked) -> {
            OperationMode next = checked ? OperationMode.DEVELOPMENT_TEST : OperationMode.PRODUCTION;
            services.getEmergencyController().setOperationMode(next);
            updateRadiusLabel();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).updateModeBanner();
            }
        });

        binding.etDevTestNumber.setText(services.getEmergencyNumberDatabase().getDeveloperTestNumber());
        binding.btnSaveTestNumber.setOnClickListener(v -> {
            boolean saved = services.getEmergencyNumberDatabase()
                    .setDeveloperTestNumber(binding.etDevTestNumber.getText().toString());
            if (saved) {
                Toast.makeText(requireContext(), "Test number saved securely.", Toast.LENGTH_SHORT).show();
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).updateModeBanner();
                }
            } else {
                Toast.makeText(requireContext(),
                        "Blocked: 112/911 and public emergency numbers cannot be used in Testing Mode.",
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void setupCountrySelector() {
        String selected = services.getEmergencyNumberDatabase().getSelectedCountryCode();
        if ("US".equalsIgnoreCase(selected)) {
            binding.rbCountryUs.setChecked(true);
        } else if ("GB".equalsIgnoreCase(selected)) {
            binding.rbCountryGb.setChecked(true);
        } else {
            binding.rbCountryIn.setChecked(true);
        }
        refreshEmergencyNumberDetails();

        binding.rgCountrySelector.setOnCheckedChangeListener((group, checkedId) -> {
            String code = checkedId == R.id.rb_country_us ? "US"
                    : (checkedId == R.id.rb_country_gb ? "GB" : "IN");
            services.getEmergencyNumberDatabase().setSelectedCountryCode(code);
            refreshEmergencyNumberDetails();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).updateModeBanner();
            }
        });
    }

    private void refreshEmergencyNumberDetails() {
        EmergencyNumberEntry entry = services.getEmergencyNumberDatabase().getActiveEmergencyEntry();
        binding.tvEmergencyNumberDetails.setText(
                "Production Number: " + entry.getDialNumber() + " · " + entry.getServiceType()
                        + "\nSource: " + entry.getSource()
                        + " (Verified: " + entry.isVerified() + ", " + entry.getVerificationDate() + ")"
        );
    }

    private void setupProximitySlider() {
        int testMeters = services.getProximityPolicyStore().getConfiguredTestRadiusMeters();
        binding.sliderProximity.setValue((float) testMeters);
        updateRadiusLabel();

        binding.sliderProximity.addOnChangeListener((slider, value, fromUser) -> {
            int meters = ProximityPolicyStore.sanitizeMeters(Math.round(value));
            if (fromUser) {
                services.getProximityPolicyStore().setConfiguredTestRadiusMeters(meters);
            }
            updateRadiusLabel();
        });
    }

    private void updateRadiusLabel() {
        int testM = services.getProximityPolicyStore().getConfiguredTestRadiusMeters();
        int effM = services.getProximityPolicyStore().getEffectiveRadiusMeters(
                services.getEmergencyController().getOperationMode());
        binding.tvProximityValue.setText(
                "Testing Slider: " + testM + " m · Active Policy Radius: " + effM + " m (Prod target: 500 m)"
        );
    }

    private void setupModelImporterAndWebhook() {
        refreshModelPathsInfo();
        binding.btnImportGemma.setOnClickListener(v -> launchImport(ModelAssetResolver.MODEL_GEMMA_LITERTLM));
        binding.btnImportPiper.setOnClickListener(v -> launchImport(ModelAssetResolver.MODEL_PIPER_ONNX));
        binding.btnImportWhisperEnc.setOnClickListener(v -> launchImport(ModelAssetResolver.MODEL_WHISPER_ENCODER));
        binding.btnImportWhisperDec.setOnClickListener(v -> launchImport(ModelAssetResolver.MODEL_WHISPER_DECODER));

        binding.etWebhookUrl.setText(services.getNetworkBroadcaster().getWebhookUrl());
        binding.btnSaveWebhook.setOnClickListener(v -> {
            services.getNetworkBroadcaster().setWebhookUrl(binding.etWebhookUrl.getText().toString());
            Toast.makeText(requireContext(), "Webhook setting saved.", Toast.LENGTH_SHORT).show();
        });
    }

    private void launchImport(String targetFilename) {
        pendingImportFilename = targetFilename;
        fileImportLauncher.launch(new String[]{"*/*"});
    }

    private void importSelectedModel(Uri uri, String filename) {
        Toast.makeText(requireContext(), "Importing " + filename + "...", Toast.LENGTH_SHORT).show();
        services.getExecutors().diskIo().execute(() -> {
            try {
                boolean ok = services.getModelAssetResolver().importFromContentUri(uri, filename);
                services.getExecutors().runOnMainThread(() -> {
                    if (binding != null) {
                        services.getAiManager().refreshAvailability();
                        services.getVoiceManager().refreshAvailability();
                        refreshModelPathsInfo();
                        Toast.makeText(requireContext(),
                                ok ? "Imported " + filename : "Import failed.", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                services.getExecutors().runOnMainThread(() ->
                        Toast.makeText(requireContext(), "Import error: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void refreshModelPathsInfo() {
        ModelAssetResolver r = services.getModelAssetResolver();
        binding.tvModelPathsInfo.setText(
                "Model Dir: " + r.getExternalModelsDir().getAbsolutePath()
                        + "\n• Gemma 3 1B (.litertlm): " + fileStatus(r, ModelAssetResolver.MODEL_GEMMA_LITERTLM)
                        + "\n• Piper en_IN (.onnx): " + fileStatus(r, ModelAssetResolver.MODEL_PIPER_ONNX)
                        + "\n• Whisper Encoder (.onnx): " + fileStatus(r, ModelAssetResolver.MODEL_WHISPER_ENCODER)
                        + "\n• Whisper Decoder (.onnx): " + fileStatus(r, ModelAssetResolver.MODEL_WHISPER_DECODER)
        );
    }

    private String fileStatus(ModelAssetResolver r, String name) {
        java.io.File f = r.resolveModelFile(name);
        return (f.exists() && f.length() > 0) ? ("PRESENT (" + (f.length() / (1024 * 1024)) + " MB)") : "MISSING";
    }

    private void populateDiagnostics() {
        boolean cryptoOk = services.getSecurityManager().isKeystoreReady();
        boolean gpsHw = services.getLocationProvider().isGpsHardwareAvailable();
        boolean bleHw = services.getBleTransport().isBleSupported();
        boolean wfdHw = services.getWifiDirectTransport().isWifiDirectSupported();
        boolean telHw = services.getTelephonyManager().isTelephonyHardwareAvailable();

        binding.tvSystemDiagSummary.setText(
                "Device ID: " + services.getSecurityManager().getOrCreateDeviceId()
                        + "\nKeystore AES-256-GCM: " + (cryptoOk ? "READY" : "UNAVAILABLE")
                        + "\nHardware: GPS=" + gpsHw + " · BLE=" + bleHw + " · WiFi-Direct=" + wfdHw + " · Telephony=" + telHw
                        + "\nDefault Dialer Role: " + services.getTelephonyManager().isDefaultDialer()
                        + "\nNote: Functional testing is intentionally left to the user."
        );

        for (FeatureCapability cap : services.getModuleRegistry().getAllCapabilities()) {
            UiHelpers.addStatusCard(requireContext(), binding.layoutCapabilitiesList,
                    cap.getName(),
                    cap.getStatus().getLabel(),
                    R.color.accent_blue,
                    cap.getDetails());
        }
    }
}
