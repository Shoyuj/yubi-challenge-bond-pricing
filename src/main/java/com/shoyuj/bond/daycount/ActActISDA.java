package com.shoyuj.bond.daycount;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Actual/Actual ISDA (ISDA 2006 Section 4.16(b)).
 * Splits the accrual interval at January 1 boundaries and divides each calendar-year
 * portion by 365 or 366 depending on whether that year is a leap year.
 */
public final class ActActISDA implements DayCount {

    public static final ActActISDA INSTANCE = new ActActISDA();
    private static final BigDecimal BD_365 = BigDecimal.valueOf(365L);
    private static final BigDecimal BD_366 = BigDecimal.valueOf(366L);

    @Override
    public String code() {
        return "ACT/ACT_ISDA";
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

        int y1 = start.getYear();
        int y2 = end.getYear();
        double dib1 = Year.isLeap(y1) ? 366.0 : 365.0;
        if (y1 == y2) {
            return ChronoUnit.DAYS.between(start, end) / dib1;
        }

        LocalDate jan1Next = LocalDate.of(y1 + 1, 1, 1);
        LocalDate jan1End = LocalDate.of(y2, 1, 1);
        double dib2 = Year.isLeap(y2) ? 366.0 : 365.0;

        double sum = ChronoUnit.DAYS.between(start, jan1Next) / dib1;
        sum += (y2 - y1 - 1);
        sum += ChronoUnit.DAYS.between(jan1End, end) / dib2;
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

        int y1 = start.getYear();
        int y2 = end.getYear();
        BigDecimal dib1 = Year.isLeap(y1) ? BD_366 : BD_365;
        if (y1 == y2) {
            return BigDecimal.valueOf(ChronoUnit.DAYS.between(start, end)).divide(dib1, mc);
        }

        LocalDate jan1Next = LocalDate.of(y1 + 1, 1, 1);
        LocalDate jan1End = LocalDate.of(y2, 1, 1);
        BigDecimal dib2 = Year.isLeap(y2) ? BD_366 : BD_365;

        BigDecimal firstPart = BigDecimal.valueOf(ChronoUnit.DAYS.between(start, jan1Next)).divide(dib1, mc);
        BigDecimal wholeYears = BigDecimal.valueOf(y2 - y1 - 1L);
        BigDecimal lastPart = BigDecimal.valueOf(ChronoUnit.DAYS.between(jan1End, end)).divide(dib2, mc);
        return firstPart.add(wholeYears, mc).add(lastPart, mc);
    }
}
