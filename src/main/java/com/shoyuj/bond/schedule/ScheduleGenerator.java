package com.shoyuj.bond.schedule;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.calendar.HolidayCalendar;
import com.shoyuj.bond.daycount.DayCount;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Generates immutable bond cash-flow schedules backward from maturity.
 * <p>
 * Rules:
 * <ul>
 *   <li>Stepping backward from {@code maturityDate} in multiples of {@code 12 / frequency} months.</li>
 *   <li>End-of-month (EOM) preservation: if {@code maturityDate} is the last day of its month,
 *       all generated unadjusted period boundaries fall on the last day of their respective months.</li>
 *   <li>Short first stub: if stepping backward passes {@code issueDate}, the first period runs from
 *       {@code issueDate} to the first coupon date while retaining the notional regular period start in {@code refStart}.</li>
 *   <li>Separates unadjusted accrual dates from business-day adjusted {@code paymentDate}s.</li>
 * </ul>
 */
public final class ScheduleGenerator {

    private ScheduleGenerator() {
    }

    public static List<CashFlow> generate(
            LocalDate issueDate,
            LocalDate maturityDate,
            double faceValue,
            double couponRate,
            Frequency frequency,
            DayCount dayCount,
            HolidayCalendar calendar,
            BusinessDayConvention convention
    ) {
        return generate(issueDate, maturityDate, faceValue, couponRate, frequency, dayCount,
                calendar, convention, PrincipalType.BULLET);
    }

    public static List<CashFlow> generate(
            LocalDate issueDate,
            LocalDate maturityDate,
            double faceValue,
            double couponRate,
            Frequency frequency,
            DayCount dayCount,
            HolidayCalendar calendar,
            BusinessDayConvention convention,
            PrincipalType principalType
    ) {
        Objects.requireNonNull(issueDate, "issueDate must not be null");
        Objects.requireNonNull(maturityDate, "maturityDate must not be null");
        Objects.requireNonNull(frequency, "frequency must not be null");
        Objects.requireNonNull(dayCount, "dayCount must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");
        Objects.requireNonNull(convention, "convention must not be null");
        Objects.requireNonNull(principalType, "principalType must not be null");

        if (!maturityDate.isAfter(issueDate)) {
            throw new IllegalArgumentException("maturityDate must be strictly after issueDate");
        }
        if (faceValue <= 0.0) {
            throw new IllegalArgumentException("faceValue must be positive");
        }
        if (couponRate < 0.0) {
            throw new IllegalArgumentException("couponRate must be non-negative");
        }
        boolean isZeroFreq = frequency == Frequency.ZERO_COUPON;
        boolean isZeroPrincipal = principalType == PrincipalType.ZERO_COUPON;
        if (isZeroFreq != isZeroPrincipal) {
            throw new IllegalArgumentException(
                    "Inconsistent zero-coupon specification: frequency=" + frequency
                            + ", principalType=" + principalType);
        }
        if (isZeroPrincipal && couponRate != 0.0) {
            throw new IllegalArgumentException("Zero-coupon bond must have couponRate == 0.0, got: " + couponRate);
        }

        if (isZeroPrincipal) {
            LocalDate paymentDate = convention.adjust(maturityDate, calendar);
            return List.of(new CashFlow(
                    paymentDate,
                    issueDate,
                    maturityDate,
                    issueDate,
                    maturityDate,
                    0.0,
                    faceValue
            ));
        }

        int months = frequency.monthsPerPeriod();
        boolean eom = isEndOfMonth(maturityDate);

        // Generate unadjusted boundaries backward from maturity.
        List<LocalDate> reversedDates = new ArrayList<>();
        reversedDates.add(maturityDate);

        LocalDate notionalFirstStart = maturityDate;
        int step = 1;
        while (true) {
            LocalDate candidate = stepBackward(maturityDate, step * months, eom);
            if (!candidate.isAfter(issueDate)) {
                notionalFirstStart = candidate;
                reversedDates.add(issueDate);
                break;
            }
            reversedDates.add(candidate);
            step++;
        }

        Collections.reverse(reversedDates);
        int periodCount = reversedDates.size() - 1;
        List<CashFlow> flows = new ArrayList<>(periodCount);

        double remainingPrincipal = faceValue;
        double amortPrincipalPerPeriod = (principalType == PrincipalType.AMORTIZING)
                ? faceValue / periodCount
                : 0.0;

        for (int i = 0; i < periodCount; i++) {
            LocalDate accrualStart = reversedDates.get(i);
            LocalDate accrualEnd = reversedDates.get(i + 1);
            LocalDate refStart = (i == 0) ? notionalFirstStart : accrualStart;
            LocalDate refEnd = accrualEnd;
            LocalDate paymentDate = convention.adjust(accrualEnd, calendar);

            double yf = dayCount.yearFraction(accrualStart, accrualEnd, refStart, refEnd);
            double couponAmount = remainingPrincipal * couponRate * yf;

            double principalPayment;
            if (principalType == PrincipalType.AMORTIZING) {
                principalPayment = (i == periodCount - 1) ? remainingPrincipal : amortPrincipalPerPeriod;
            } else {
                principalPayment = (i == periodCount - 1) ? faceValue : 0.0;
            }
            remainingPrincipal -= principalPayment;

            flows.add(new CashFlow(
                    paymentDate,
                    accrualStart,
                    accrualEnd,
                    refStart,
                    refEnd,
                    couponAmount,
                    principalPayment
            ));
        }

        return Collections.unmodifiableList(flows);
    }

    private static boolean isEndOfMonth(LocalDate date) {
        return date.getDayOfMonth() == date.lengthOfMonth();
    }

    private static LocalDate stepBackward(LocalDate anchor, int monthsToSubtract, boolean preserveEom) {
        LocalDate shifted = anchor.minusMonths(monthsToSubtract);
        if (preserveEom) {
            return shifted.withDayOfMonth(shifted.lengthOfMonth());
        }
        return shifted;
    }
}
