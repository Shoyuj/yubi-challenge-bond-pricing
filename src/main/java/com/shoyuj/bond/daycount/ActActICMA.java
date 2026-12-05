package com.shoyuj.bond.daycount;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Actual/Actual ICMA (ISMA / ISDA 2006 Section 4.16(c)).
 * <p>
 * Within a single reference coupon period {@code [refStart, refEnd]} of frequency {@code f}:
 * <pre>
 *   yearFraction = actualDays(start, end) / (f * actualDays(refStart, refEnd))
 * </pre>
 * Multi-period spans (e.g., long stubs) are split across notional regular periods.
 */
public final class ActActICMA implements DayCount {

    public static final ActActICMA INSTANCE = new ActActICMA(0);
    private static final BigDecimal BD_12 = BigDecimal.valueOf(12L);

    private final int periodsPerYear;

    public ActActICMA() {
        this(0);
    }

    /**
     * Constructs an ACT/ACT ICMA convention with an explicit coupon frequency.
     *
     * @param periodsPerYear coupon periods per year (e.g., 1, 2, 4, 12), or 0 to infer from reference dates
     */
    public ActActICMA(int periodsPerYear) {
        if (periodsPerYear < 0 || (periodsPerYear > 0 && 12 % periodsPerYear != 0)) {
            throw new IllegalArgumentException("periodsPerYear must be 0 or divide 12, got: " + periodsPerYear);
        }
        this.periodsPerYear = periodsPerYear;
    }

    public static ActActICMA forFrequency(int periodsPerYear) {
        return new ActActICMA(periodsPerYear);
    }

    @Override
    public String code() {
        return "ACT/ACT_ICMA";
    }

    @Override
    public int days(LocalDate start, LocalDate end) {
        Objects.requireNonNull(start, "start must not be null");
        Objects.requireNonNull(end, "end must not be null");
        return Math.toIntExact(ChronoUnit.DAYS.between(start, end));
    }

    @Override
    public double yearFraction(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd) {
        Objects.requireNonNull(start, "start must not be null");
        Objects.requireNonNull(end, "end must not be null");
        if (start.equals(end)) {
            return 0.0;
        }
        if (end.isBefore(start)) {
            return -yearFraction(end, start, refStart, refEnd);
        }

        LocalDate rStart = (refStart != null) ? refStart : start;
        LocalDate rEnd = (refEnd != null) ? refEnd : end;
        long refDays = ChronoUnit.DAYS.between(rStart, rEnd);
        if (refDays <= 0) {
            throw new IllegalArgumentException("Reference period end must be after start: " + rStart + " .. " + rEnd);
        }

        int months = resolveMonths(refDays);
        double refPeriodYears = months / 12.0;

        if (!end.isAfter(rEnd) && !start.isBefore(rStart)) {
            long actDays = ChronoUnit.DAYS.between(start, end);
            return refPeriodYears * ((double) actDays / (double) refDays);
        }

        // General multi-period / stub fallback matching QuantLib ISMA decomposition
        double sum = 0.0;
        LocalDate curStart = rStart;
        LocalDate curEnd = rEnd;
        boolean eom = isEndOfMonth(rStart) && isEndOfMonth(rEnd);

        // Step backwards if start is before curStart
        while (start.isBefore(curStart)) {
            LocalDate prevStart = addMonths(curStart, -months, eom);
            LocalDate subEnd = end.isBefore(curStart) ? end : curStart;
            if (subEnd.isAfter(start)) {
                LocalDate subStart = start.isAfter(prevStart) ? start : prevStart;
                if (subEnd.isAfter(subStart)) {
                    long segRefDays = ChronoUnit.DAYS.between(prevStart, curStart);
                    sum += refPeriodYears * ((double) ChronoUnit.DAYS.between(subStart, subEnd) / (double) segRefDays);
                }
            }
            curEnd = curStart;
            curStart = prevStart;
        }

        // Reset forward scan from initial [rStart, rEnd] if needed
        curStart = rStart;
        curEnd = rEnd;
        while (curEnd.isBefore(end)) {
            if (!start.isAfter(curEnd)) {
                LocalDate subStart = start.isAfter(curStart) ? start : curStart;
                long segRefDays = ChronoUnit.DAYS.between(curStart, curEnd);
                sum += refPeriodYears * ((double) ChronoUnit.DAYS.between(subStart, curEnd) / (double) segRefDays);
            }
            curStart = curEnd;
            curEnd = addMonths(curStart, months, eom);
        }

        if (!end.isBefore(curStart)) {
            LocalDate subStart = start.isAfter(curStart) ? start : curStart;
            if (end.isAfter(subStart)) {
                long segRefDays = ChronoUnit.DAYS.between(curStart, curEnd);
                sum += refPeriodYears * ((double) ChronoUnit.DAYS.between(subStart, end) / (double) segRefDays);
            }
        }
        return sum;
    }

    @Override
    public BigDecimal yearFractionDecimal(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd, MathContext mc) {
        Objects.requireNonNull(start, "start must not be null");
        Objects.requireNonNull(end, "end must not be null");
        Objects.requireNonNull(mc, "mc must not be null");
        if (start.equals(end)) {
            return BigDecimal.ZERO;
        }
        if (end.isBefore(start)) {
            return yearFractionDecimal(end, start, refStart, refEnd, mc).negate(mc);
        }

        LocalDate rStart = (refStart != null) ? refStart : start;
        LocalDate rEnd = (refEnd != null) ? refEnd : end;
        long refDays = ChronoUnit.DAYS.between(rStart, rEnd);
        if (refDays <= 0) {
            throw new IllegalArgumentException("Reference period end must be after start: " + rStart + " .. " + rEnd);
        }

        int months = resolveMonths(refDays);
        BigDecimal refPeriodYears = BigDecimal.valueOf(months).divide(BD_12, mc);

        if (!end.isAfter(rEnd) && !start.isBefore(rStart)) {
            long actDays = ChronoUnit.DAYS.between(start, end);
            return refPeriodYears
                    .multiply(BigDecimal.valueOf(actDays), mc)
                    .divide(BigDecimal.valueOf(refDays), mc);
        }

        BigDecimal sum = BigDecimal.ZERO;
        LocalDate curStart = rStart;
        LocalDate curEnd = rEnd;
        boolean eom = isEndOfMonth(rStart) && isEndOfMonth(rEnd);

        while (start.isBefore(curStart)) {
            LocalDate prevStart = addMonths(curStart, -months, eom);
            LocalDate subEnd = end.isBefore(curStart) ? end : curStart;
            if (subEnd.isAfter(start)) {
                LocalDate subStart = start.isAfter(prevStart) ? start : prevStart;
                if (subEnd.isAfter(subStart)) {
                    long segRefDays = ChronoUnit.DAYS.between(prevStart, curStart);
                    BigDecimal frac = refPeriodYears
                            .multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(subStart, subEnd)), mc)
                            .divide(BigDecimal.valueOf(segRefDays), mc);
                    sum = sum.add(frac, mc);
                }
            }
            curEnd = curStart;
            curStart = prevStart;
        }

        curStart = rStart;
        curEnd = rEnd;
        while (curEnd.isBefore(end)) {
            if (!start.isAfter(curEnd)) {
                LocalDate subStart = start.isAfter(curStart) ? start : curStart;
                long segRefDays = ChronoUnit.DAYS.between(curStart, curEnd);
                BigDecimal frac = refPeriodYears
                        .multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(subStart, curEnd)), mc)
                        .divide(BigDecimal.valueOf(segRefDays), mc);
                sum = sum.add(frac, mc);
            }
            curStart = curEnd;
            curEnd = addMonths(curStart, months, eom);
        }

        if (!end.isBefore(curStart)) {
            LocalDate subStart = start.isAfter(curStart) ? start : curStart;
            if (end.isAfter(subStart)) {
                long segRefDays = ChronoUnit.DAYS.between(curStart, curEnd);
                BigDecimal frac = refPeriodYears
                        .multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(subStart, end)), mc)
                        .divide(BigDecimal.valueOf(segRefDays), mc);
                sum = sum.add(frac, mc);
            }
        }
        return sum;
    }

    private int resolveMonths(long refDays) {
        if (periodsPerYear > 0) {
            return 12 / periodsPerYear;
        }
        int months = (int) Math.round(12.0 * refDays / 365.0);
        return Math.max(1, months);
    }

    private static boolean isEndOfMonth(LocalDate date) {
        return date.getDayOfMonth() == date.lengthOfMonth();
    }

    private static LocalDate addMonths(LocalDate date, int months, boolean preserveEom) {
        LocalDate shifted = date.plusMonths(months);
        if (preserveEom) {
            return shifted.withDayOfMonth(shifted.lengthOfMonth());
        }
        return shifted;
    }
}
