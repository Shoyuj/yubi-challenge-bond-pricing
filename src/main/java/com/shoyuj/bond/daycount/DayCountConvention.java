package com.shoyuj.bond.daycount;

import java.util.Locale;

/**
 * Supported day-count conventions mapped to stateless {@link DayCount} implementations.
 */
public enum DayCountConvention {
    THIRTY_360_US(Thirty360US.INSTANCE),
    THIRTY_360_E(Thirty360E.INSTANCE),
    ACT_360(Act360.INSTANCE),
    ACT_365F(Act365F.INSTANCE),
    ACT_ACT_ISDA(ActActISDA.INSTANCE),
    ACT_ACT_ICMA(ActActICMA.INSTANCE);

    private final DayCount dayCount;

    DayCountConvention(DayCount dayCount) {
        this.dayCount = dayCount;
    }

    public DayCount dayCount() {
        return dayCount;
    }

    public DayCount dayCount(int periodsPerYear) {
        if (this == ACT_ACT_ICMA && periodsPerYear > 0) {
            return ActActICMA.forFrequency(periodsPerYear);
        }
        return dayCount;
    }

    public static DayCountConvention fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Day-count code must not be blank");
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
        return switch (normalized) {
            case "30/360", "30/360_US", "THIRTY_360_US", "30_360_US", "BOND_BASIS" -> THIRTY_360_US;
            case "30E/360", "THIRTY_360_E", "30E_360", "EUROBOND" -> THIRTY_360_E;
            case "ACT/360", "ACT_360", "ACTUAL/360" -> ACT_360;
            case "ACT/365F", "ACT_365F", "ACT/365", "ACTUAL/365F", "ACTUAL/365_FIXED" -> ACT_365F;
            case "ACT/ACT_ISDA", "ACT_ACT_ISDA", "ACTUAL/ACTUAL_ISDA" -> ACT_ACT_ISDA;
            case "ACT/ACT_ICMA", "ACT_ACT_ICMA", "ACTUAL/ACTUAL_ICMA", "ACT/ACT_ISMA" -> ACT_ACT_ICMA;
            default -> throw new IllegalArgumentException("Unknown day-count convention: " + code);
        };
    }
}
