package com.rakshaka.app.trigger;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.KeyEvent;

/**
 * Shared deterministic 5-second continuous hold detector for physical Volume UP (START)
 * and Volume DOWN (STOP) buttons. Preserves normal short volume presses.
 */
public final class VolumeHoldDetector {
    public static final long HOLD_DURATION_MS = 5_000L;

    public interface TriggerCallback {
        void onVolumeUpHeldFiveSeconds();
        void onVolumeDownHeldFiveSeconds();
    }

    private final Context context;
    private final TriggerCallback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean volUpPressed = false;
    private boolean volDownPressed = false;
    private boolean volUpTriggered = false;
    private boolean volDownTriggered = false;

    private final Runnable volUpRunnable;
    private final Runnable volDownRunnable;

    public VolumeHoldDetector(Context context, TriggerCallback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
        this.volUpRunnable = () -> {
            if (volUpPressed && !volUpTriggered) {
                volUpTriggered = true;
                vibratePulse(180);
                this.callback.onVolumeUpHeldFiveSeconds();
            }
        };
        this.volDownRunnable = () -> {
            if (volDownPressed && !volDownTriggered) {
                volDownTriggered = true;
                vibratePulse(280);
                this.callback.onVolumeDownHeldFiveSeconds();
            }
        };
    }

    /**
     * Processes physical volume key events. Returns false so short presses keep normal OS behavior,
     * while firing trigger callbacks if held continuously for 5000 ms.
     */
    public synchronized boolean handleKeyEvent(KeyEvent event) {
        if (event == null) {
            return false;
        }
        int code = event.getKeyCode();
        int action = event.getAction();

        if (code == KeyEvent.KEYCODE_VOLUME_UP) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (!volUpPressed && event.getRepeatCount() == 0) {
                    volUpPressed = true;
                    volUpTriggered = false;
                    handler.removeCallbacks(volUpRunnable);
                    handler.postDelayed(volUpRunnable, HOLD_DURATION_MS);
                }
            } else if (action == KeyEvent.ACTION_UP) {
                volUpPressed = false;
                handler.removeCallbacks(volUpRunnable);
            }
        } else if (code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (!volDownPressed && event.getRepeatCount() == 0) {
                    volDownPressed = true;
                    volDownTriggered = false;
                    handler.removeCallbacks(volDownRunnable);
                    handler.postDelayed(volDownRunnable, HOLD_DURATION_MS);
                }
            } else if (action == KeyEvent.ACTION_UP) {
                volDownPressed = false;
                handler.removeCallbacks(volDownRunnable);
            }
        }
        return false;
    }

    public synchronized void reset() {
        volUpPressed = false;
        volDownPressed = false;
        volUpTriggered = false;
        volDownTriggered = false;
        handler.removeCallbacks(volUpRunnable);
        handler.removeCallbacks(volDownRunnable);
    }

    @SuppressWarnings("deprecation")
    private void vibratePulse(long millis) {
        try {
            Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(millis);
            }
        } catch (Exception ignored) {
        }
    }
}
