package com.rakshaka.app;

import com.rakshaka.app.proximity.ProximityPolicyStore;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ProximityPolicyUnitTest {
    @Test
    public void sanitizeMeters_clampsAndRoundsToFiveMeterSteps() {
        assertEquals(5, ProximityPolicyStore.sanitizeMeters(0));
        assertEquals(5, ProximityPolicyStore.sanitizeMeters(5));
        assertEquals(5, ProximityPolicyStore.sanitizeMeters(9));
        assertEquals(10, ProximityPolicyStore.sanitizeMeters(10));
        assertEquals(250, ProximityPolicyStore.sanitizeMeters(253));
        assertEquals(500, ProximityPolicyStore.sanitizeMeters(500));
        assertEquals(500, ProximityPolicyStore.sanitizeMeters(999));
    }
}
