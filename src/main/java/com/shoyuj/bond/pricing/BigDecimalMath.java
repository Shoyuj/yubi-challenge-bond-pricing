package com.shoyuj.bond.pricing;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * High-precision {@link BigDecimal} transcendental helpers for the {@code DECIMAL128} reference pricing path.
 * Uses argument reduction and Taylor series convergence without delegating to {@link Math#pow}.
 */
final class BigDecimalMath {

    // 45 digits of precision so DECIMAL128 (34 digits) intermediate rounding never accumulates error
    private static final MathContext WORK_MC = new MathContext(45);
    private static final BigDecimal TWO = BigDecimal.valueOf(2L);
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal LN_2 = new BigDecimal("0.693147180559945309417232121458176568075500134");
    private static final BigDecimal EPSILON = new BigDecimal("1e-42");

    private BigDecimalMath() {
    }

    /**
     * Computes {@code base^exponent} for {@code base > 0}.
     */
    static BigDecimal pow(BigDecimal base, BigDecimal exponent, MathContext mc) {
        if (base.signum() <= 0) {
            throw new IllegalArgumentException("Base must be positive for fractional power: " + base);
        }
        if (exponent.signum() == 0) {
            return BigDecimal.ONE;
        }
        if (base.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ONE;
        }
        BigDecimal lnBase = ln(base);
        BigDecimal product = exponent.multiply(lnBase, WORK_MC);
        return exp(product).round(mc);
    }

    /**
     * Computes {@code base^n} for integer {@code n} via binary exponentiation.
     */
    static BigDecimal powInt(BigDecimal base, int n, MathContext mc) {
        if (n == 0) {
            return BigDecimal.ONE;
        }
        if (n < 0) {
            return BigDecimal.ONE.divide(powInt(base, -n, WORK_MC), mc);
        }
        BigDecimal result = BigDecimal.ONE;
        BigDecimal cur = base;
        int exp = n;
        while (exp > 0) {
            if ((exp & 1) == 1) {
                result = result.multiply(cur, WORK_MC);
            }
            exp >>= 1;
            if (exp > 0) {
                cur = cur.multiply(cur, WORK_MC);
            }
        }
        return result.round(mc);
    }

    static BigDecimal ln(BigDecimal x) {
        if (x.signum() <= 0) {
            throw new IllegalArgumentException("ln argument must be positive: " + x);
        }
        int k = 0;
        BigDecimal scaled = x;
        BigDecimal upper = new BigDecimal("1.5");
        BigDecimal lower = new BigDecimal("0.75");
        while (scaled.compareTo(upper) > 0) {
            scaled = scaled.multiply(HALF, WORK_MC);
            k++;
        }
        while (scaled.compareTo(lower) < 0) {
            scaled = scaled.multiply(TWO, WORK_MC);
            k--;
        }

        // ln(s) = 2 * (u + u^3/3 + u^5/5 + ...), u = (s - 1)/(s + 1)
        BigDecimal u = scaled.subtract(BigDecimal.ONE, WORK_MC)
                .divide(scaled.add(BigDecimal.ONE, WORK_MC), WORK_MC);
        BigDecimal u2 = u.multiply(u, WORK_MC);
        BigDecimal term = u;
        BigDecimal sum = u;
        int denom = 1;
        while (term.abs().compareTo(EPSILON) > 0) {
            denom += 2;
            term = term.multiply(u2, WORK_MC);
            sum = sum.add(term.divide(BigDecimal.valueOf(denom), WORK_MC), WORK_MC);
        }
        BigDecimal lnScaled = TWO.multiply(sum, WORK_MC);
        if (k == 0) {
            return lnScaled;
        }
        return lnScaled.add(LN_2.multiply(BigDecimal.valueOf(k), WORK_MC), WORK_MC);
    }

    static BigDecimal exp(BigDecimal z) {
        if (z.signum() == 0) {
            return BigDecimal.ONE;
        }
        // z = m * ln(2) + r, with |r| <= ln(2)/2
        BigDecimal mReal = z.divide(LN_2, WORK_MC);
        int m = mReal.setScale(0, java.math.RoundingMode.HALF_EVEN).intValueExact();
        BigDecimal r = z.subtract(LN_2.multiply(BigDecimal.valueOf(m), WORK_MC), WORK_MC);

        BigDecimal sum = BigDecimal.ONE;
        BigDecimal term = BigDecimal.ONE;
        int k = 1;
        while (term.abs().compareTo(EPSILON) > 0) {
            term = term.multiply(r, WORK_MC).divide(BigDecimal.valueOf(k), WORK_MC);
            sum = sum.add(term, WORK_MC);
            k++;
        }
        if (m == 0) {
            return sum;
        }
        if (m > 0) {
            return sum.multiply(powInt(TWO, m, WORK_MC), WORK_MC);
        } else {
            return sum.divide(powInt(TWO, -m, WORK_MC), WORK_MC);
        }
    }
}
