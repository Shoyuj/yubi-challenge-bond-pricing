package com.shoyuj.bond.api;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.calendar.HolidayCalendars;
import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.pricing.BondSpec;
import com.shoyuj.bond.schedule.Frequency;
import com.shoyuj.bond.schedule.PrincipalType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDate;
import java.util.Locale;

public record YieldRequest(
        @NotNull(message = "issueDate is required") LocalDate issueDate,
        @NotNull(message = "maturityDate is required") LocalDate maturityDate,
        @NotNull(message = "settlementDate is required") LocalDate settlementDate,
        @NotNull(message = "faceValue is required") @Positive(message = "faceValue must be positive") Double faceValue,
        @NotNull(message = "couponRate is required") @PositiveOrZero(message = "couponRate must be non-negative") Double couponRate,
        @NotNull(message = "targetPrice is required") @Positive(message = "targetPrice must be positive") Double targetPrice,
        Boolean dirtyPrice,
        @NotBlank(message = "frequency is required") String frequency,
        @NotBlank(message = "dayCount is required") String dayCount,
        String calendar,
        String businessDayConvention,
        String principalType
) {
    public BondSpec toBondSpec() {
        Frequency freq = Frequency.fromCode(frequency);
        DayCountConvention dc = DayCountConvention.fromCode(dayCount);
        BusinessDayConvention bdc = (businessDayConvention == null || businessDayConvention.isBlank())
                ? BusinessDayConvention.UNADJUSTED
                : BusinessDayConvention.fromCode(businessDayConvention);
        PrincipalType pType = (principalType == null || principalType.isBlank())
                ? (freq == Frequency.ZERO_COUPON ? PrincipalType.ZERO_COUPON : PrincipalType.BULLET)
                : PrincipalType.valueOf(principalType.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        return new BondSpec(
                issueDate,
                maturityDate,
                faceValue,
                couponRate,
                freq,
                dc,
                HolidayCalendars.of(calendar),
                bdc,
                pType
        );
    }
}
