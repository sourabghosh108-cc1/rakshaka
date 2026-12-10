package com.rakshaka.app.location;

/**
 * Contract for obtaining and observing real Android hardware location.
 */
public interface LocationProvider {
    interface Listener {
        void onLocationUpdated(LocationSnapshot snapshot);
    }

    LocationSnapshot getCurrentSnapshot();
    void startUpdates();
    void stopUpdates();
    void addListener(Listener listener);
    void removeListener(Listener listener);
    boolean isGpsHardwareAvailable();
    boolean hasLocationPermission();
    boolean isLocationServiceEnabled();
}
