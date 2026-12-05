package com.shoyuj.bond.elasticity;

import com.shoyuj.bond.pricing.BondSpec;
import com.shoyuj.bond.pricing.PricingEngine;
import com.shoyuj.bond.pricing.PricingResult;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Elasticity analytics covering both standard interpretations:
 * <ol>
 *   <li><b>Price elasticity to yield (analytic):</b> {@code e = (dP/P) / (dy/y) = -D_mod * y}.</li>
 *   <li><b>Price elasticity of demand (empirical log-log OLS):</b> fits {@code ln(Q) = a + b * ln(P)},
 *       where {@code b} is the estimated demand elasticity.</li>
 * </ol>
 */
public final class ElasticityModel {

    private ElasticityModel() {
    }

    /**
     * Observation pair of market price and demanded quantity.
     */
    public record Observation(double price, double quantity) {
        public Observation {
            if (!Double.isFinite(price) || price <= 0.0) {
                throw new IllegalArgumentException("price must be finite and strictly positive: " + price);
            }
            if (!Double.isFinite(quantity) || quantity <= 0.0) {
                throw new IllegalArgumentException("quantity must be finite and strictly positive: " + quantity);
            }
        }
    }

    /**
     * Ordinary least squares fit for {@code ln(Q) = intercept + elasticity * ln(P)}.
     */
    public record DemandElasticityFit(
            double intercept,
            double elasticity,
            double rSquared,
            int sampleCount
    ) {
    }

    /**
     * Analytic price elasticity of a bond with respect to yield: {@code -modifiedDuration * yield}.
     */
    public static double priceElasticityToYield(double modifiedDuration, double yield) {
        if (!Double.isFinite(modifiedDuration) || !Double.isFinite(yield)) {
            throw new IllegalArgumentException("modifiedDuration and yield must be finite");
        }
        return -modifiedDuration * yield;
    }

    /**
     * Computes analytic price elasticity with respect to yield directly from bond valuation.
     */
    public static double priceElasticityToYield(
            PricingEngine engine,
            BondSpec spec,
            LocalDate settlementDate,
            double yield
    ) {
        Objects.requireNonNull(engine, "engine must not be null");
        PricingResult result = engine.price(spec, settlementDate, yield);
        return priceElasticityToYield(result.risk().modifiedDuration(), yield);
    }

    /**
     * Fits the constant-elasticity demand curve {@code ln(Q) = a + b * ln(P)} by centered OLS.
     */
    public static DemandElasticityFit fitDemandElasticity(List<Observation> observations) {
        Objects.requireNonNull(observations, "observations must not be null");
        int n = observations.size();
        if (n < 2) {
            throw new IllegalArgumentException("At least 2 observations are required to fit demand elasticity");
        }
        double[] prices = new double[n];
        double[] quantities = new double[n];
        for (int i = 0; i < n; i++) {
            Observation obs = Objects.requireNonNull(observations.get(i), "observation must not be null");
            prices[i] = obs.price();
            quantities[i] = obs.quantity();
        }
        return fitDemandElasticity(prices, quantities);
    }

    /**
     * Fits the constant-elasticity demand curve {@code ln(Q) = a + b * ln(P)} by centered OLS.
     */
    public static DemandElasticityFit fitDemandElasticity(double[] prices, double[] quantities) {
        Objects.requireNonNull(prices, "prices must not be null");
        Objects.requireNonNull(quantities, "quantities must not be null");
        if (prices.length != quantities.length) {
            throw new IllegalArgumentException("prices and quantities must have the same length");
        }
        int n = prices.length;
        if (n < 2) {
            throw new IllegalArgumentException("At least 2 observations are required to fit demand elasticity");
        }

        double[] lnP = new double[n];
        double[] lnQ = new double[n];
        double sumX = 0.0;
        double sumY = 0.0;
        for (int i = 0; i < n; i++) {
            double p = prices[i];
            double q = quantities[i];
            if (!Double.isFinite(p) || p <= 0.0) {
                throw new IllegalArgumentException("All prices must be finite and strictly positive at index " + i);
            }
            if (!Double.isFinite(q) || q <= 0.0) {
                throw new IllegalArgumentException("All quantities must be finite and strictly positive at index " + i);
            }
            double x = Math.log(p);
            double y = Math.log(q);
            lnP[i] = x;
            lnQ[i] = y;
            sumX += x;
            sumY += y;
        }

        double meanX = sumX / n;
        double meanY = sumY / n;

        double sxx = 0.0;
        double sxy = 0.0;
        double syy = 0.0;
        for (int i = 0; i < n; i++) {
            double dx = lnP[i] - meanX;
            double dy = lnQ[i] - meanY;
            sxx += dx * dx;
            sxy += dx * dy;
            syy += dy * dy;
        }

        if (sxx <= 1e-18) {
            throw new IllegalArgumentException("Prices have zero variance; cannot identify demand elasticity");
        }

        double b = sxy / sxx;
        double a = meanY - b * meanX;
        double r2 = (syy <= 1e-18) ? 1.0 : Math.min(1.0, (sxy * sxy) / (sxx * syy));
        return new DemandElasticityFit(a, b, r2, n);
    }
}
