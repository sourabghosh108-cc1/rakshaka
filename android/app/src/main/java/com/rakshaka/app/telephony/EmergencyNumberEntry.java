package com.rakshaka.app.telephony;

/**
 * Verified country-specific emergency telephone entry.
 */
public final class EmergencyNumberEntry {
    private final String countryCode;
    private final String countryName;
    private final String dialNumber;
    private final String serviceType;
    private final String source;
    private final String verificationDate;
    private final boolean verified;

    public EmergencyNumberEntry(String countryCode, String countryName, String dialNumber,
                                String serviceType, String source, String verificationDate,
                                boolean verified) {
        this.countryCode = countryCode;
        this.countryName = countryName;
        this.dialNumber = dialNumber;
        this.serviceType = serviceType;
        this.source = source;
        this.verificationDate = verificationDate;
        this.verified = verified;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public String getCountryName() {
        return countryName;
    }

    public String getDialNumber() {
        return dialNumber;
    }

    public String getServiceType() {
        return serviceType;
    }

    public String getSource() {
        return source;
    }

    public String getVerificationDate() {
        return verificationDate;
    }

    public boolean isVerified() {
        return verified;
    }
}
