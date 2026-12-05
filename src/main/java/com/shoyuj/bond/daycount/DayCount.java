package com.shoyuj.bond.daycount;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;

/**
 * Day-count convention contract for measuring accrual days and year fractions.
 * Implementations must be stateless, immutable, and thread-safe.
 */
public interface DayCount {

    /**
     * Canonical short code identifying the convention (e.g., "30/360_US", "ACT/365F").
     */
    String code();

    /**
     * Returns the number of days between {@code start} (inclusive) and {@code end} (exclusive)
     * under this day-count convention. Returns a negative count if {@code end} is before {@code start}.
     */
    int days(LocalDate start, LocalDate end);

    /**
     * Computes the year fraction between {@code start} and {@code end} using {@code double}
     * arithmetic for the fast pricing path.
     *
     * @param start    accrual start date (inclusive)
     * @param end      accrual end date (exclusive)
     * @param refStart reference coupon period start (required by ACT/ACT ICMA; may be null otherwise)
     * @param refEnd   reference coupon period end (required by ACT/ACT ICMA; may be null otherwise)
     * @return year fraction as a double
     */
    double yearFraction(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd);

    /**
     * Convenience overload when reference period dates are not applicable.
     */
    default double yearFraction(LocalDate start, LocalDate end) {
        return yearFraction(start, end, null, null);
    }

    /**
     * Computes the year fraction using {@link BigDecimal} under the supplied {@link MathContext}
     * for the high-precision reference pricing path.
     */
    BigDecimal yearFractionDecimal(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd, MathContext mc);

    /**
     * Convenience decimal overload when reference period dates are not applicable.
     */
    default BigDecimal yearFractionDecimal(LocalDate start, LocalDate end, MathContext mc) {
        return yearFractionDecimal(start, end, null, null, mc);
    }
}
