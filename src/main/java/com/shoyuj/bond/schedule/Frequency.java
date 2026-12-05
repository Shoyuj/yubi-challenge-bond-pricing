package com.shoyuj.bond.schedule;

import java.util.Locale;

/**
 * Coupon payment and compounding frequency.
 */
public enum Frequency {
    ANNUAL(1, 12),
    SEMI_ANNUAL(2, 6),
    QUARTERLY(4, 3),
    MONTHLY(12, 1),
    ZERO_COUPON(0, 0);

    private final int periodsPerYear;
    private final int monthsPerPeriod;

    Frequency(int periodsPerYear, int monthsPerPeriod) {
        this.periodsPerYear = periodsPerYear;
        this.monthsPerPeriod = monthsPerPeriod;
    }

    public int periodsPerYear() {
        return periodsPerYear;
    }

    public int monthsPerPeriod() {
        return monthsPerPeriod;
    }

    public boolean isZeroCoupon() {
        return this == ZERO_COUPON;
    }

    public static Frequency fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Frequency must not be blank");
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
        return switch (normalized) {
            case "ANNUAL", "A", "1" -> ANNUAL;
            case "SEMI_ANNUAL", "SEMIANNUAL", "SA", "2" -> SEMI_ANNUAL;
            case "QUARTERLY", "Q", "4" -> QUARTERLY;
            case "MONTHLY", "M", "12" -> MONTHLY;
            case "ZERO_COUPON", "ZERO", "Z", "0" -> ZERO_COUPON;
            default -> throw new IllegalArgumentException("Unknown frequency: " + code);
        };
    }
}
