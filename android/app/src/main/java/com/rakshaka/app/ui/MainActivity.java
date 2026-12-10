package com.rakshaka.app.ui;

import android.os.Bundle;
import android.view.KeyEvent;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.rakshaka.app.BuildConfig;
import com.rakshaka.app.R;
import com.rakshaka.app.core.OperationMode;
import com.rakshaka.app.core.RakshakaApp;
import com.rakshaka.app.core.ServiceContainer;
import com.rakshaka.app.databinding.ActivityMainBinding;
import com.rakshaka.app.emergency.EmergencyEvent;
import com.rakshaka.app.emergency.EmergencyState;
import com.rakshaka.app.emergency.EmergencyStateListener;
import com.rakshaka.app.trigger.VolumeHoldDetector;

/**
 * Integrated host activity for configuration, status monitoring, and foreground
 * hardware Volume UP / Volume DOWN 5-second hold detection.
 */
public final class MainActivity extends AppCompatActivity implements EmergencyStateListener {
    private ActivityMainBinding binding;
    private ServiceContainer services;
    private VolumeHoldDetector foregroundVolumeDetector;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        services = ((RakshakaApp) getApplication()).getServices();
        String deviceId = services.getSecurityManager().getOrCreateDeviceId();
        binding.tvHeaderMeta.setText("v" + BuildConfig.VERSION_NAME + " · " + deviceId);

        foregroundVolumeDetector = new VolumeHoldDetector(this, new VolumeHoldDetector.TriggerCallback() {
            @Override
            public void onVolumeUpHeldFiveSeconds() {
                services.getEmergencyController().activateEmergency("foreground_volume_up_5s", "");
            }

            @Override
            public void onVolumeDownHeldFiveSeconds() {
                services.getEmergencyController().cancelEmergency("foreground_volume_down_5s");
            }
        });

        updateModeBanner();
        setupNavigation(savedInstanceState == null);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (foregroundVolumeDetector != null) {
            foregroundVolumeDetector.handleKeyEvent(event);
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onStart() {
        super.onStart();
        services.getEmergencyController().addListener(this);
        updateModeBanner();
    }

    @Override
    protected void onStop() {
        services.getEmergencyController().removeListener(this);
        if (foregroundVolumeDetector != null) {
            foregroundVolumeDetector.reset();
        }
        super.onStop();
    }

    @Override
    public void onEmergencyStateChanged(EmergencyState newState, EmergencyEvent activeEvent) {
        updateModeBanner();
    }

    public void updateModeBanner() {
        OperationMode mode = services.getEmergencyController().getOperationMode();
        if (mode == OperationMode.DEVELOPMENT_TEST) {
            String testNum = services.getEmergencyNumberDatabase().getDeveloperTestNumber();
            binding.tvModeBanner.setText("TESTING MODE · Test Call: " + testNum + " (112/911 blocked)");
            binding.tvModeBanner.setTextColor(ContextCompat.getColor(this, R.color.status_warn));
        } else {
            String dest = services.getEmergencyNumberDatabase().getActiveEmergencyEntry().getDialNumber();
            binding.tvModeBanner.setText("PRODUCTION MODE · Emergency Dest: " + dest);
            binding.tvModeBanner.setTextColor(ContextCompat.getColor(this, R.color.accent_blue));
        }
    }

    private void setupNavigation(boolean loadInitial) {
        binding.bottomNav.setOnItemSelectedListener(item -> {
            Fragment target;
            int id = item.getItemId();
            if (id == R.id.nav_home) {
                target = new OverviewFragment();
            } else if (id == R.id.nav_contacts) {
                target = new ContactsFragment();
            } else if (id == R.id.nav_comms) {
                target = new CommsAndAiFragment();
            } else if (id == R.id.nav_setup) {
                target = new SetupDiagnosticsFragment();
            } else {
                return false;
            }
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.fragment_container, target)
                    .commit();
            return true;
        });

        if (loadInitial) {
            binding.bottomNav.setSelectedItemId(R.id.nav_home);
        }
    }
}
