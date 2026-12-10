package com.rakshaka.app.telephony;

import android.content.Context;
import android.content.SharedPreferences;

import com.rakshaka.app.security.SecurityManager;
import com.rakshaka.app.storage.LocalEventStore;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Offline country-specific emergency number configuration and Testing Mode override.
 * Default Testing Mode destination is pre-configured to +917602591642.
 * Public emergency numbers (112, 911, etc.) are strictly blocked in Testing Mode.
 */
public final class EmergencyNumberDatabase {
    public static final String DEFAULT_TEST_NUMBER = "+917602591642";

    private static final String PREFS = "rakshaka_telephony_prefs";
    private static final String KEY_COUNTRY = "selected_country_code";
    private static final String KEY_TEST_NUMBER_ENC = "dev_test_phone_enc";
    private static final String DEFAULT_COUNTRY = "IN";

    private static final Set<String> BLOCKED_PUBLIC_EMERGENCY_NUMBERS = new HashSet<>(Arrays.asList(
            "112", "911", "100", "101", "102", "108", "999", "000", "110", "119", "1091", "181"
    ));

    private final LocalEventStore eventStore;
    private final SecurityManager securityManager;
    private final SharedPreferences prefs;

    public EmergencyNumberDatabase(Context context, LocalEventStore eventStore, SecurityManager securityManager) {
        this.eventStore = eventStore;
        this.securityManager = securityManager;
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureDefaultTestNumber();
    }

    private void ensureDefaultTestNumber() {
        String existing = securityManager.getEncryptedPreference(KEY_TEST_NUMBER_ENC, null);
        if (existing == null || existing.trim().isEmpty()) {
            securityManager.putEncryptedPreference(KEY_TEST_NUMBER_ENC, DEFAULT_TEST_NUMBER);
        }
    }

    public List<EmergencyNumberEntry> getAllEntries() {
        return eventStore.getEmergencyNumbers();
    }

    public String getSelectedCountryCode() {
        return prefs.getString(KEY_COUNTRY, DEFAULT_COUNTRY);
    }

    public void setSelectedCountryCode(String countryCode) {
        prefs.edit().putString(KEY_COUNTRY, countryCode).apply();
    }

    public EmergencyNumberEntry getActiveEmergencyEntry() {
        String selected = getSelectedCountryCode();
        for (EmergencyNumberEntry entry : getAllEntries()) {
            if (entry.getCountryCode().equalsIgnoreCase(selected)) {
                return entry;
            }
        }
        return new EmergencyNumberEntry(
                "UNVERIFIED",
                "Unknown",
                "",
                "None",
                "No verified entry matched",
                "N/A",
                false
        );
    }

    public String getDeveloperTestNumber() {
        String val = securityManager.getEncryptedPreference(KEY_TEST_NUMBER_ENC, DEFAULT_TEST_NUMBER);
        return (val == null || val.trim().isEmpty()) ? DEFAULT_TEST_NUMBER : val;
    }

    public boolean setDeveloperTestNumber(String phoneNumber) {
        if (phoneNumber == null) {
            return false;
        }
        String digits = phoneNumber.replaceAll("[^0-9+]", "").trim();
        if (digits.isEmpty()) {
            return false;
        }
        String numericOnly = digits.replace("+", "");
        if (BLOCKED_PUBLIC_EMERGENCY_NUMBERS.contains(numericOnly) || numericOnly.length() < 6) {
            return false;
        }
        securityManager.putEncryptedPreference(KEY_TEST_NUMBER_ENC, digits);
        return true;
    }
}
