package com.rakshaka.app.core;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight shared thread pools for disk I/O and UI thread callbacks.
 */
public final class AppExecutors {
    private final ExecutorService diskIo;
    private final Handler mainThreadHandler;

    public AppExecutors() {
        this.diskIo = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "rakshaka-disk-io");
            t.setPriority(Thread.NORM_PRIORITY);
            return t;
        });
        this.mainThreadHandler = new Handler(Looper.getMainLooper());
    }

    public ExecutorService diskIo() {
        return diskIo;
    }

    public void runOnMainThread(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            mainThreadHandler.post(action);
        }
    }
}
