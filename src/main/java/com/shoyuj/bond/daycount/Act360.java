package com.shoyuj.bond.daycount;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Actual/360 (Money Market / French convention).
 */
public final class Act360 implements DayCount {

    public static final Act360 INSTANCE = new Act360();
    private static final BigDecimal BD_360 = BigDecimal.valueOf(360L);

    @Override
    public String code() {
        return "ACT/360";
    }

    @Override
    public int days(LocalDate start, LocalDate end) {
        Objects.requireNonNull(start, "start must not be null");
        Objects.requireNonNull(end, "end must not be null");
        return Math.toIntExact(ChronoUnit.DAYS.between(start, end));
    }

    @Override
    public double yearFraction(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd) {
        return days(start, end) / 360.0;
    }

    @Override
    public BigDecimal yearFractionDecimal(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd, MathContext mc) {
        Objects.requireNonNull(mc, "mc must not be null");
        int d = days(start, end);
        return d == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(d).divide(BD_360, mc);
    }
}
