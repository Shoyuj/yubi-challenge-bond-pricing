package com.shoyuj.bond.pricing;

/**
 * First- and second-order interest rate risk sensitivities.
 *
 * @param macaulayDuration Macaulay duration in years
 * @param modifiedDuration Modified duration in years
 * @param convexity        Convexity in years^2
 * @param dv01             Dollar value of 1 basis point (modifiedDuration * dirtyPrice * 0.0001)
 */
public record Risk(
        double macaulayDuration,
        double modifiedDuration,
        double convexity,
        double dv01
) {
    public static final Risk ZERO = new Risk(0.0, 0.0, 0.0, 0.0);
}
