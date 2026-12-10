package com.rakshaka.app.location;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.rakshaka.app.core.AppExecutors;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Offline-capable hardware GPS + Android LocationManager tracker.
 * Explicitly separates FRESH fixes from STALE cached positions and never fabricates coordinates.
 */
public final class HardwareLocationManager implements LocationProvider {
    private static final long STALE_THRESHOLD_MS = 60_000L;
    private static final long MIN_TIME_MS = 3_000L;
    private static final float MIN_DISTANCE_M = 2.0f;

    private final Context context;
    private final LocationManager locationManager;
    private final AppExecutors executors;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private volatile LocationSnapshot latestSnapshot = LocationSnapshot.unavailable();
    private volatile boolean trackingActive = false;

    private final LocationListener androidLocationListener = new LocationListener() {
        @Override
        public void onLocationChanged(@NonNull Location location) {
            handleNewLocation(location, false);
        }

        @Override
        public void onProviderEnabled(@NonNull String provider) {
        }

        @Override
        public void onProviderDisabled(@NonNull String provider) {
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }
    };

    public HardwareLocationManager(Context context, AppExecutors executors) {
        this.context = context.getApplicationContext();
        this.locationManager = (LocationManager) this.context.getSystemService(Context.LOCATION_SERVICE);
        this.executors = executors;
        refreshLastKnownSnapshot();
    }

    @Override
    public LocationSnapshot getCurrentSnapshot() {
        LocationSnapshot snap = latestSnapshot;
        if (snap.getStatus() == LocationStatus.FRESH) {
            long ageMs = System.currentTimeMillis() - snap.getTimestampMs();
            if (ageMs > STALE_THRESHOLD_MS) {
                snap = new LocationSnapshot(
                        LocationStatus.STALE,
                        snap.getLatitude(),
                        snap.getLongitude(),
                        snap.getAccuracyMeters(),
                        snap.getTimestampMs(),
                        snap.getProvider(),
                        snap.getReadableAddress()
                );
                latestSnapshot = snap;
            }
        }
        return snap;
    }

    @SuppressLint("MissingPermission")
    @Override
    public synchronized void startUpdates() {
        if (!hasLocationPermission() || locationManager == null) {
            latestSnapshot = LocationSnapshot.unavailable();
            notifyListeners();
            return;
        }
        refreshLastKnownSnapshot();
        if (trackingActive) {
            return;
        }
        try {
            if (!latestSnapshot.hasCoordinates()) {
                latestSnapshot = new LocationSnapshot(
                        LocationStatus.SEARCHING, 0.0, 0.0, -1f, System.currentTimeMillis(), "gps", "");
                notifyListeners();
            }
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        MIN_TIME_MS,
                        MIN_DISTANCE_M,
                        androidLocationListener,
                        Looper.getMainLooper()
                );
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        MIN_TIME_MS,
                        MIN_DISTANCE_M,
                        androidLocationListener,
                        Looper.getMainLooper()
                );
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                locationManager.requestLocationUpdates(
                        LocationManager.FUSED_PROVIDER,
                        MIN_TIME_MS,
                        MIN_DISTANCE_M,
                        androidLocationListener,
                        Looper.getMainLooper()
                );
            }
            trackingActive = true;
        } catch (Exception ignored) {
            trackingActive = false;
        }
    }

    @SuppressLint("MissingPermission")
    @Override
    public synchronized void stopUpdates() {
        if (locationManager != null && trackingActive) {
            try {
                locationManager.removeUpdates(androidLocationListener);
            } catch (Exception ignored) {
            }
        }
        trackingActive = false;
    }

    @SuppressLint("MissingPermission")
    public void refreshLastKnownSnapshot() {
        if (!hasLocationPermission() || locationManager == null) {
            return;
        }
        Location best = null;
        for (String provider : new String[]{
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location candidate = locationManager.getLastKnownLocation(provider);
                if (candidate != null && (best == null || candidate.getTime() > best.getTime())) {
                    best = candidate;
                }
            } catch (Exception ignored) {
            }
        }
        if (best != null) {
            handleNewLocation(best, true);
        }
    }

    private void handleNewLocation(Location loc, boolean fromCache) {
        long ageMs = Math.max(0L, System.currentTimeMillis() - loc.getTime());
        LocationStatus status = (fromCache || ageMs > STALE_THRESHOLD_MS)
                ? LocationStatus.STALE
                : LocationStatus.FRESH;
        String currentAddr = latestSnapshot.getReadableAddress();
        latestSnapshot = new LocationSnapshot(
                status,
                loc.getLatitude(),
                loc.getLongitude(),
                loc.hasAccuracy() ? loc.getAccuracy() : -1f,
                loc.getTime(),
                loc.getProvider(),
                currentAddr
        );
        notifyListeners();
        resolveAddressAsync(loc.getLatitude(), loc.getLongitude(), loc.getTime());
    }

    private void resolveAddressAsync(double lat, double lon, long ts) {
        if (!Geocoder.isPresent()) {
            return;
        }
        executors.diskIo().execute(() -> {
            try {
                Geocoder geocoder = new Geocoder(context, Locale.getDefault());
                List<Address> list = geocoder.getFromLocation(lat, lon, 1);
                if (list != null && !list.isEmpty()) {
                    Address a = list.get(0);
                    String line = a.getAddressLine(0);
                    if (line != null && !line.trim().isEmpty()) {
                        LocationSnapshot cur = latestSnapshot;
                        if (cur.getTimestampMs() == ts) {
                            latestSnapshot = new LocationSnapshot(
                                    cur.getStatus(),
                                    cur.getLatitude(),
                                    cur.getLongitude(),
                                    cur.getAccuracyMeters(),
                                    cur.getTimestampMs(),
                                    cur.getProvider(),
                                    line.trim()
                            );
                            notifyListeners();
                        }
                    }
                }
            } catch (Exception ignored) {
                // Geocoder often requires network; silently keep coordinates without blocking offline GPS
            }
        });
    }

    @Override
    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    @Override
    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners() {
        final LocationSnapshot snapshot = latestSnapshot;
        executors.runOnMainThread(() -> {
            for (Listener l : listeners) {
                l.onLocationUpdated(snapshot);
            }
        });
    }

    @Override
    public boolean isGpsHardwareAvailable() {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS);
    }

    @Override
    public boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public boolean isLocationServiceEnabled() {
        if (locationManager == null) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return locationManager.isLocationEnabled();
        }
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                || locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
    }
}
