package com.shoyuj.bond.schedule;

/**
 * Principal repayment structure for a bond schedule.
 */
public enum PrincipalType {
    /**
     * Full face value repaid at maturity.
     */
    BULLET,
    /**
     * No intermediate coupons; full face value repaid at maturity.
     */
    ZERO_COUPON,
    /**
     * Equal principal amortization across every coupon period.
     */
    AMORTIZING
}
