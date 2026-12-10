package com.rakshaka.app.ai;

/**
 * Deterministic verified briefing passed from EmergencyController to the AI engine.
 * Unknown fields remain explicitly "UNKNOWN" so the AI never fabricates facts.
 */
public final class VerifiedEmergencyBriefing {
    public static final String STANDARD_OPENING_STATEMENT =
            "Hello. This is Rakshaka, an automated emergency assistance system. "
                    + "An emergency alert has been activated. I am calling on behalf of a "
                    + "person who may be unable to communicate. I will provide their "
                    + "verified information as it becomes available.";

    private final String personName;
    private final String verifiedLocationSummary;
    private final String emergencyType;
    private final String knownInjuries;
    private final long activatedAtMs;

    public VerifiedEmergencyBriefing(String personName, String verifiedLocationSummary,
                                     String emergencyType, String knownInjuries,
                                     long activatedAtMs) {
        this.personName = personName == null || personName.trim().isEmpty() ? "UNKNOWN" : personName;
        this.verifiedLocationSummary = verifiedLocationSummary == null || verifiedLocationSummary.trim().isEmpty()
                ? "UNKNOWN" : verifiedLocationSummary;
        this.emergencyType = emergencyType == null || emergencyType.trim().isEmpty() ? "UNKNOWN" : emergencyType;
        this.knownInjuries = knownInjuries == null || knownInjuries.trim().isEmpty() ? "UNKNOWN" : knownInjuries;
        this.activatedAtMs = activatedAtMs;
    }

    public String getPersonName() {
        return personName;
    }

    public String getVerifiedLocationSummary() {
        return verifiedLocationSummary;
    }

    public String getEmergencyType() {
        return emergencyType;
    }

    public String getKnownInjuries() {
        return knownInjuries;
    }

    public long getActivatedAtMs() {
        return activatedAtMs;
    }
}
