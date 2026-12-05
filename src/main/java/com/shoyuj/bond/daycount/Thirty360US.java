package com.shoyuj.bond.daycount;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Month;
import java.util.Objects;

/**
 * 30/360 US (SIA / US Bond Basis with end-of-February rule).
 * <p>
 * Rules for {@code start <= end}:
 * <ol>
 *   <li>If both {@code start} and {@code end} are the last day of February, set D2 = 30.</li>
 *   <li>If {@code start} is the last day of February, set D1 = 30.</li>
 *   <li>If D2 == 31 and (D1 == 30 or D1 == 31), set D2 = 30.</li>
 *   <li>If D1 == 31, set D1 = 30.</li>
 * </ol>
 */
public final class Thirty360US implements DayCount {

    public static final Thirty360US INSTANCE = new Thirty360US();
    private static final BigDecimal BD_360 = BigDecimal.valueOf(360L);

    @Override
    public String code() {
        return "30/360_US";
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

        int y1 = start.getYear();
        int m1 = start.getMonthValue();
        int d1 = start.getDayOfMonth();

        int y2 = end.getYear();
        int m2 = end.getMonthValue();
        int d2 = end.getDayOfMonth();

        boolean startEndOfFeb = isEndOfFeb(start);
        boolean endEndOfFeb = isEndOfFeb(end);

        if (startEndOfFeb && endEndOfFeb) {
            d2 = 30;
        }
        if (startEndOfFeb) {
            d1 = 30;
        }
        if (d2 == 31 && (d1 == 30 || d1 == 31)) {
            d2 = 30;
        }
        if (d1 == 31) {
            d1 = 30;
        }

        return 360 * (y2 - y1) + 30 * (m2 - m1) + (d2 - d1);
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

    private static boolean isEndOfFeb(LocalDate date) {
        return date.getMonth() == Month.FEBRUARY && date.getDayOfMonth() == date.lengthOfMonth();
    }
}
