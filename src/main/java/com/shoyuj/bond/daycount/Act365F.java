package com.shoyuj.bond.daycount;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Actual/365 Fixed (ACT/365F, English / Indian G-Sec convention variant).
 */
public final class Act365F implements DayCount {

    public static final Act365F INSTANCE = new Act365F();
    private static final BigDecimal BD_365 = BigDecimal.valueOf(365L);

    @Override
    public String code() {
        return "ACT/365F";
    }

    @Override
    public int days(LocalDate start, LocalDate end) {
        Objects.requireNonNull(start, "start must not be null");
        Objects.requireNonNull(end, "end must not be null");
        return Math.toIntExact(ChronoUnit.DAYS.between(start, end));
    }

    @Override
    public double yearFraction(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd) {
        return days(start, end) / 365.0;
    }

    @Override
    public BigDecimal yearFractionDecimal(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd, MathContext mc) {
        Objects.requireNonNull(mc, "mc must not be null");
        int d = days(start, end);
        return d == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(d).divide(BD_365, mc);
    }
}
