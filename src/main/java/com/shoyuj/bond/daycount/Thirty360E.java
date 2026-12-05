package com.shoyuj.bond.daycount;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 30E/360 (Eurobond Basis / ISDA 2006 Section 4.16(g)).
 * <p>
 * Both D1 == 31 and D2 == 31 are clamped independently to 30.
 */
public final class Thirty360E implements DayCount {

    public static final Thirty360E INSTANCE = new Thirty360E();
    private static final BigDecimal BD_360 = BigDecimal.valueOf(360L);

    @Override
    public String code() {
        return "30E/360";
    }

    @Override
    public int days(LocalDate start, LocalDate end) {
        Objects.requireNonNull(start, "start must not be null");
        Objects.requireNonNull(end, "end must not be null");
        if (start.equals(end)) {
            return 0;
        }
        if (end.isBefore(start)) {
            return -days(end, start);
        }

        int d1 = Math.min(start.getDayOfMonth(), 30);
        int d2 = Math.min(end.getDayOfMonth(), 30);

        return 360 * (end.getYear() - start.getYear())
                + 30 * (end.getMonthValue() - start.getMonthValue())
                + (d2 - d1);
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
