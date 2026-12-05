package com.shoyuj.bond.schedule;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Immutable cash flow record preserving both adjusted payment dates and unadjusted accrual boundaries.
 *
 * @param paymentDate  business-day adjusted payment date
 * @param accrualStart unadjusted accrual period start (inclusive)
 * @param accrualEnd   unadjusted accrual period end (exclusive)
 * @param refStart     notional regular period start (used for ACT/ACT ICMA stubs)
 * @param refEnd       notional regular period end (used for ACT/ACT ICMA stubs)
 * @param couponAmount coupon cash amount paid on {@code paymentDate}
 * @param principal    principal redemption paid on {@code paymentDate}
 */
public record CashFlow(
        LocalDate paymentDate,
        LocalDate accrualStart,
        LocalDate accrualEnd,
        LocalDate refStart,
        LocalDate refEnd,
        double couponAmount,
        double principal
) {
    public CashFlow {
        Objects.requireNonNull(paymentDate, "paymentDate must not be null");
        Objects.requireNonNull(accrualStart, "accrualStart must not be null");
        Objects.requireNonNull(accrualEnd, "accrualEnd must not be null");
        Objects.requireNonNull(refStart, "refStart must not be null");
        Objects.requireNonNull(refEnd, "refEnd must not be null");
        if (accrualEnd.isBefore(accrualStart)) {
            throw new IllegalArgumentException("accrualEnd must not precede accrualStart");
        }
    }

    /**
     * Canonical 5-argument constructor for regular periods where reference boundaries match accrual boundaries.
     */
    public CashFlow(
            LocalDate paymentDate,
            LocalDate accrualStart,
            LocalDate accrualEnd,
            double couponAmount,
            double principal
    ) {
        this(paymentDate, accrualStart, accrualEnd, accrualStart, accrualEnd, couponAmount, principal);
    }

    public double totalAmount() {
        return couponAmount + principal;
    }

    public boolean isStub() {
        return !accrualStart.equals(refStart) || !accrualEnd.equals(refEnd);
    }
}
