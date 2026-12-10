package com.rakshaka.app.maps;

import java.util.List;

/**
 * Contract for downloadable offline map storage and rendering (Milestone 3).
 */
public interface OfflineMapProvider {
    List<MapRegion> getAvailableRegions();
    long getTotalOfflineStorageBytes();
    boolean isEngineReady();
}
