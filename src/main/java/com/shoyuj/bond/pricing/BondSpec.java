package com.shoyuj.bond.pricing;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.calendar.HolidayCalendar;
import com.shoyuj.bond.calendar.HolidayCalendars;
import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.schedule.Frequency;
import com.shoyuj.bond.schedule.PrincipalType;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Immutable specification of a fixed-income bond instrument.
 */
public record BondSpec(
        LocalDate issueDate,
        LocalDate maturityDate,
        double faceValue,
        double couponRate,
        Frequency frequency,
        DayCountConvention dayCount,
        HolidayCalendar calendar,
        BusinessDayConvention businessDayConvention,
        PrincipalType principalType
) {
    public BondSpec {
        Objects.requireNonNull(issueDate, "issueDate must not be null");
        Objects.requireNonNull(maturityDate, "maturityDate must not be null");
        Objects.requireNonNull(frequency, "frequency must not be null");
        Objects.requireNonNull(dayCount, "dayCount must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");
        Objects.requireNonNull(businessDayConvention, "businessDayConvention must not be null");
        Objects.requireNonNull(principalType, "principalType must not be null");

        if (!maturityDate.isAfter(issueDate)) {
            throw new IllegalArgumentException(
                    "maturityDate (" + maturityDate + ") must be strictly after issueDate (" + issueDate + ")");
        }
        if (!Double.isFinite(faceValue) || faceValue <= 0.0) {
            throw new IllegalArgumentException("faceValue must be finite and positive: " + faceValue);
        }
        if (!Double.isFinite(couponRate) || couponRate < 0.0) {
            throw new IllegalArgumentException("couponRate must be finite and non-negative: " + couponRate);
        }
        boolean isZeroFreq = frequency == Frequency.ZERO_COUPON;
        boolean isZeroPrincipal = principalType == PrincipalType.ZERO_COUPON;
        if (isZeroFreq != isZeroPrincipal) {
            throw new IllegalArgumentException(
                    "Inconsistent zero-coupon specification: frequency=" + frequency
                            + ", principalType=" + principalType);
        }
        if (isZeroPrincipal && couponRate != 0.0) {
            throw new IllegalArgumentException(
                    "Zero-coupon bond must have couponRate == 0.0, got: " + couponRate);
        }
    }

    public static BondSpec fixedBullet(
            LocalDate issueDate,
            LocalDate maturityDate,
            double faceValue,
            double couponRate,
            Frequency frequency,
            DayCountConvention dayCount
    ) {
        return new BondSpec(
                issueDate,
                maturityDate,
                faceValue,
                couponRate,
                frequency,
                dayCount,
                HolidayCalendars.weekendsOnly(),
                BusinessDayConvention.UNADJUSTED,
                frequency == Frequency.ZERO_COUPON ? PrincipalType.ZERO_COUPON : PrincipalType.BULLET
        );
    }

    public static BondSpec zeroCoupon(
            LocalDate issueDate,
            LocalDate maturityDate,
            double faceValue,
            DayCountConvention dayCount
    ) {
        return new BondSpec(
                issueDate,
                maturityDate,
                faceValue,
                0.0,
                Frequency.ZERO_COUPON,
                dayCount,
                HolidayCalendars.weekendsOnly(),
                BusinessDayConvention.UNADJUSTED,
                PrincipalType.ZERO_COUPON
        );
    }
}
