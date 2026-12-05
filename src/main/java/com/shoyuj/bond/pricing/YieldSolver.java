package com.shoyuj.bond.pricing;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Yield-to-maturity solver using analytic Newton-Raphson safeguarded by bisection.
 * <p>
 * Maintains a strict monotonic bracket {@code [lo, hi]} (default {@code [-0.5, 5.0]}) and
 * falls back to bisection whenever a Newton step exits the bracket or encounters a flat derivative.
 */
public final class YieldSolver {

    public static final double DEFAULT_MIN_YIELD = -0.5;
    public static final double DEFAULT_MAX_YIELD = 5.0;
    public static final double DEFAULT_PRICE_TOLERANCE = 1e-12;
    public static final int DEFAULT_MAX_ITERATIONS = 100;

    private final PricingEngine engine;
    private final double minYield;
    private final double maxYield;
    private final double priceTolerance;
    private final int maxIterations;

    public YieldSolver(PricingEngine engine) {
        this(engine, DEFAULT_MIN_YIELD, DEFAULT_MAX_YIELD, DEFAULT_PRICE_TOLERANCE, DEFAULT_MAX_ITERATIONS);
    }

    public YieldSolver(
            PricingEngine engine,
            double minYield,
            double maxYield,
            double priceTolerance,
            int maxIterations
    ) {
        this.engine = Objects.requireNonNull(engine, "engine must not be null");
        if (minYield >= maxYield) {
            throw new IllegalArgumentException("minYield must be less than maxYield");
        }
        if (priceTolerance <= 0.0) {
            throw new IllegalArgumentException("priceTolerance must be positive");
        }
        if (maxIterations <= 0) {
            throw new IllegalArgumentException("maxIterations must be positive");
        }
        this.minYield = minYield;
        this.maxYield = maxYield;
        this.priceTolerance = priceTolerance;
        this.maxIterations = maxIterations;
    }

    public double solveFromCleanPrice(BondSpec spec, LocalDate settlementDate, double targetCleanPrice) {
        return solve(spec, settlementDate, targetCleanPrice, false);
    }

    public double solveFromDirtyPrice(BondSpec spec, LocalDate settlementDate, double targetDirtyPrice) {
        return solve(spec, settlementDate, targetDirtyPrice, true);
    }

    private double solve(BondSpec spec, LocalDate settlementDate, double targetPrice, boolean dirty) {
        Objects.requireNonNull(spec, "spec must not be null");
        Objects.requireNonNull(settlementDate, "settlementDate must not be null");
        if (!Double.isFinite(targetPrice)) {
            throw new IllegalArgumentException("targetPrice must be finite: " + targetPrice);
        }
        if (settlementDate.isBefore(spec.issueDate())) {
            throw new IllegalArgumentException(
                    "settlementDate (" + settlementDate + ") cannot precede issueDate (" + spec.issueDate() + ")");
        }
        if (!settlementDate.isBefore(spec.maturityDate())) {
            throw new IllegalArgumentException(
                    "settlementDate (" + settlementDate + ") must be strictly before maturityDate (" + spec.maturityDate() + ")");
        }

        double lo = minYield;
        double hi = maxYield;

        PricingResult atLo = engine.price(spec, settlementDate, lo);
        PricingResult atHi = engine.price(spec, settlementDate, hi);
        double priceAtLo = dirty ? atLo.dirtyPrice() : atLo.cleanPrice();
        double priceAtHi = dirty ? atHi.dirtyPrice() : atHi.cleanPrice();

        if (Math.abs(priceAtLo - targetPrice) <= priceTolerance) {
            return lo;
        }
        if (Math.abs(priceAtHi - targetPrice) <= priceTolerance) {
            return hi;
        }

        if (targetPrice > priceAtLo || targetPrice < priceAtHi) {
            throw new NoSolutionException(String.format(
                    "Target %s price %.6f is outside achievable range [%.6f, %.6f] for yield bracket [%.2f, %.2f]",
                    dirty ? "dirty" : "clean", targetPrice, priceAtHi, priceAtLo, lo, hi));
        }

        // Initial guess: coupon rate if strictly inside (lo, hi), else midpoint
        double y = (spec.couponRate() > lo && spec.couponRate() < hi)
                ? spec.couponRate()
                : 0.5 * (lo + hi);

        for (int iter = 0; iter < maxIterations; iter++) {
            PricingResult res = engine.price(spec, settlementDate, y);
            double price = dirty ? res.dirtyPrice() : res.cleanPrice();
            double diff = price - targetPrice;

            if (Math.abs(diff) <= priceTolerance) {
                return y;
            }

            if (diff > 0.0) {
                // Price decreases strictly with yield -> root > y
                lo = y;
            } else {
                hi = y;
            }

            if (hi - lo <= 1e-14) {
                return 0.5 * (lo + hi);
            }

            // Analytic derivative: dP/dy = -P_dirty * D_mod
            double derivative = -res.dirtyPrice() * res.risk().modifiedDuration();
            double candidate = (Math.abs(derivative) > 1e-18) ? (y - diff / derivative) : Double.NaN;

            if (Double.isFinite(candidate) && candidate > lo && candidate < hi) {
                y = candidate;
            } else {
                y = 0.5 * (lo + hi);
            }
        }

        PricingResult finalRes = engine.price(spec, settlementDate, y);
        double finalPrice = dirty ? finalRes.dirtyPrice() : finalRes.cleanPrice();
        if (Math.abs(finalPrice - targetPrice) <= priceTolerance * 100.0) {
            return y;
        }
        throw new NoSolutionException("Yield solver did not converge within " + maxIterations + " iterations");
    }
}
