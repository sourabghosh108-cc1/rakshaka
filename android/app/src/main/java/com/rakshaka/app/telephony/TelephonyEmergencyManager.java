package com.rakshaka.app.telephony;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.TelecomManager;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;

import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import com.rakshaka.app.core.OperationMode;
import com.rakshaka.app.storage.LocalEventStore;

/**
 * Manages emergency call destination selection, call initiation, honest call state tracking,
 * and acoustic speakerphone routing for Rakshaka AI voice output.
 */
public final class TelephonyEmergencyManager implements TelephonyManagerContract {
    public enum CallState {
        IDLE("Idle"),
        CALL_INITIATED("Call Intent Dispatched (unconfirmed)"),
        DIALER_OPENED("Dialer Opened (requires manual tap)"),
        RINGING("Ringing"),
        OFFHOOK_ACTIVE("Call Connected / Off-Hook"),
        ENDED("Call Ended"),
        BLOCKED_NO_PERMISSION("Blocked (Permission/Hardware missing)");

        private final String label;

        CallState(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public interface CallOffHookListener {
        void onCallBecameOffHook();
        void onCallEnded();
    }

    private final Context context;
    private final EmergencyNumberDatabase numberDatabase;
    private final LocalEventStore eventStore;
    private final TelephonyManager telephonyManager;
    private final AudioManager audioManager;

    private volatile CallState callState = CallState.IDLE;
    private volatile String lastDialedTarget = "";
    private volatile Call activeInCall;
    private volatile CallOffHookListener offHookListener;
    private volatile boolean monitoringRegistered = false;

    private TelephonyCallback api31Callback;
    @SuppressWarnings("deprecation")
    private PhoneStateListener legacyPhoneListener;

    public TelephonyEmergencyManager(Context context,
                                     EmergencyNumberDatabase numberDatabase,
                                     LocalEventStore eventStore) {
        this.context = context.getApplicationContext();
        this.numberDatabase = numberDatabase;
        this.eventStore = eventStore;
        this.telephonyManager = (TelephonyManager) this.context.getSystemService(Context.TELEPHONY_SERVICE);
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
    }

    public void setCallOffHookListener(CallOffHookListener listener) {
        this.offHookListener = listener;
    }

    public CallState getCallState() {
        return callState;
    }

    public String getLastDialedTarget() {
        return lastDialedTarget;
    }

    public String resolveDestinationNumber(OperationMode mode) {
        if (mode == OperationMode.DEVELOPMENT_TEST) {
            return numberDatabase.getDeveloperTestNumber();
        }
        EmergencyNumberEntry entry = numberDatabase.getActiveEmergencyEntry();
        if (entry != null && entry.isVerified() && !entry.getDialNumber().isEmpty()) {
            return entry.getDialNumber();
        }
        return "112";
    }

    public synchronized void initiateEmergencyCall(OperationMode mode) {
        if (!isTelephonyHardwareAvailable()) {
            callState = CallState.BLOCKED_NO_PERMISSION;
            eventStore.appendAuditLog("TELEPHONY", "Telephony hardware not present on this device.");
            return;
        }

        String destination = resolveDestinationNumber(mode);
        // Safety guard: never allow 112/911 during Testing Mode
        if (mode == OperationMode.DEVELOPMENT_TEST && ("112".equals(destination) || "911".equals(destination))) {
            destination = EmergencyNumberDatabase.DEFAULT_TEST_NUMBER;
        }
        lastDialedTarget = destination;
        registerCallStateObserver();

        boolean hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
                == PackageManager.PERMISSION_GRANTED;

        try {
            if (hasCallPerm) {
                Intent callIntent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(destination)));
                callIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(callIntent);
                callState = CallState.CALL_INITIATED;
                eventStore.appendAuditLog("TELEPHONY",
                        "Dispatched ACTION_CALL to " + destination + " (" + mode.getDisplayName() + ")");
            } else {
                Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(destination)));
                dialIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(dialIntent);
                callState = CallState.DIALER_OPENED;
                eventStore.appendAuditLog("TELEPHONY",
                        "CALL_PHONE denied; opened dialer for " + destination);
            }
        } catch (Exception e) {
            callState = CallState.BLOCKED_NO_PERMISSION;
            eventStore.appendAuditLog("TELEPHONY_ERR", "Call launch failed: " + e.getMessage());
        }
    }

    public synchronized void cancelActiveCallHandling() {
        unregisterCallStateObserver();
        if (activeInCall != null) {
            try {
                activeInCall.disconnect();
            } catch (Exception ignored) {
            }
            activeInCall = null;
        }
        restoreAudioRouting();
        callState = CallState.ENDED;
    }

    public void onInCallAdded(Call call) {
        this.activeInCall = call;
        if (call != null) {
            call.registerCallback(new Call.Callback() {
                @Override
                public void onStateChanged(Call c, int state) {
                    if (state == Call.STATE_ACTIVE) {
                        handleOffHook();
                    } else if (state == Call.STATE_DISCONNECTED) {
                        handleEnded();
                    }
                }
            });
        }
    }

    public void onInCallRemoved(Call call) {
        if (this.activeInCall == call) {
            this.activeInCall = null;
        }
        handleEnded();
    }

    private void handleOffHook() {
        callState = CallState.OFFHOOK_ACTIVE;
        enableSpeakerphoneForAi();
        eventStore.appendAuditLog("TELEPHONY",
                "Call OFFHOOK_ACTIVE; speakerphone enabled for acoustic AI speech path.");
        if (offHookListener != null) {
            offHookListener.onCallBecameOffHook();
        }
    }

    private void handleEnded() {
        if (callState != CallState.ENDED) {
            callState = CallState.ENDED;
            restoreAudioRouting();
            if (offHookListener != null) {
                offHookListener.onCallEnded();
            }
        }
    }

    private void enableSpeakerphoneForAi() {
        if (audioManager == null) {
            return;
        }
        try {
            audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
            audioManager.setSpeakerphoneOn(true);
            int maxCall = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL);
            audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, maxCall, 0);
        } catch (Exception ignored) {
        }
    }

    private void restoreAudioRouting() {
        if (audioManager == null) {
            return;
        }
        try {
            audioManager.setSpeakerphoneOn(false);
            audioManager.setMode(AudioManager.MODE_NORMAL);
        } catch (Exception ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private void registerCallStateObserver() {
        if (monitoringRegistered || telephonyManager == null) {
            return;
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                registerApi31Callback();
            } else {
                legacyPhoneListener = new PhoneStateListener() {
                    @Override
                    public void onCallStateChanged(int state, String phoneNumber) {
                        onSystemCallState(state);
                    }
                };
                telephonyManager.listen(legacyPhoneListener, PhoneStateListener.LISTEN_CALL_STATE);
            }
            monitoringRegistered = true;
        } catch (Exception ignored) {
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private void registerApi31Callback() {
        CallStateCallback cb = new CallStateCallback();
        api31Callback = cb;
        telephonyManager.registerTelephonyCallback(context.getMainExecutor(), cb);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private final class CallStateCallback extends TelephonyCallback implements TelephonyCallback.CallStateListener {
        @Override
        public void onCallStateChanged(int state) {
            onSystemCallState(state);
        }
    }

    private void onSystemCallState(int state) {
        if (state == TelephonyManager.CALL_STATE_RINGING) {
            callState = CallState.RINGING;
        } else if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
            handleOffHook();
        } else if (state == TelephonyManager.CALL_STATE_IDLE) {
            if (callState == CallState.OFFHOOK_ACTIVE || callState == CallState.RINGING) {
                handleEnded();
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void unregisterCallStateObserver() {
        if (!monitoringRegistered || telephonyManager == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && api31Callback != null) {
                telephonyManager.unregisterTelephonyCallback(api31Callback);
                api31Callback = null;
            } else if (legacyPhoneListener != null) {
                telephonyManager.listen(legacyPhoneListener, PhoneStateListener.LISTEN_NONE);
                legacyPhoneListener = null;
            }
        } catch (Exception ignored) {
        }
        monitoringRegistered = false;
    }

    public boolean isDefaultDialer() {
        TelecomManager tm = (TelecomManager) context.getSystemService(Context.TELECOM_SERVICE);
        if (tm == null) {
            return false;
        }
        return context.getPackageName().equals(tm.getDefaultDialerPackage());
    }

    @Override
    public boolean isTelephonyHardwareAvailable() {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
    }

    @Override
    public boolean isTwoWayAiCallAudioSupported() {
        // Honest Android platform reality: non-system apps cannot inject into cellular uplink directly
        return false;
    }

    @Override
    public String getLimitationNotice() {
        return "Android restricts cellular uplink audio injection (VOICE_UPLINK) to system/telephony firmware. "
                + "Rakshaka switches to speakerphone on OFFHOOK so the AI voice plays acoustically into the mic.";
    }
}
