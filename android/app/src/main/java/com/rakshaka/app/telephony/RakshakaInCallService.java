package com.rakshaka.app.telephony;

import android.telecom.Call;
import android.telecom.InCallService;

import com.rakshaka.app.core.RakshakaApp;

/**
 * Optional InCallService when the user grants Rakshaka the Default Phone/Dialer role.
 * Reports actual telecom call state transitions to TelephonyEmergencyManager.
 */
public final class RakshakaInCallService extends InCallService {
    @Override
    public void onCallAdded(Call call) {
        super.onCallAdded(call);
        if (getApplication() instanceof RakshakaApp) {
            TelephonyEmergencyManager mgr = ((RakshakaApp) getApplication())
                    .getServices().getTelephonyManager();
            mgr.onInCallAdded(call);
        }
    }

    @Override
    public void onCallRemoved(Call call) {
        super.onCallRemoved(call);
        if (getApplication() instanceof RakshakaApp) {
            TelephonyEmergencyManager mgr = ((RakshakaApp) getApplication())
                    .getServices().getTelephonyManager();
            mgr.onInCallRemoved(call);
        }
    }
}
