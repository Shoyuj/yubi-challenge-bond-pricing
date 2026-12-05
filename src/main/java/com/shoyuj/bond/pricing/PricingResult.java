package com.shoyuj.bond.pricing;

/**
 * Immutable bond valuation output.
 */
public record PricingResult(
        double cleanPrice,
        double dirtyPrice,
        double accruedInterest,
        Risk risk,
        int remainingCashFlows,
        boolean settledAtMaturity
) {
}
