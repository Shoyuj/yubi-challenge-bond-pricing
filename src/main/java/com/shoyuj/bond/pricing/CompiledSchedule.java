package com.shoyuj.bond.pricing;

import com.shoyuj.bond.schedule.CashFlow;

import java.util.List;

/**
 * Immutable compiled bond schedule storing both rich {@link CashFlow} records and
 * flat primitive arrays for zero-allocation hot-path pricing.
 */
final class CompiledSchedule {

    final List<CashFlow> cashFlows;
    final int count;
    final long[] accrualStartEpochs;
    final long[] accrualEndEpochs;
    final double[] couponAmounts;
    final double[] principalAmounts;
    final double[] totalAmounts;

    CompiledSchedule(List<CashFlow> cashFlows) {
        this.cashFlows = cashFlows;
        this.count = cashFlows.size();
        this.accrualStartEpochs = new long[count];
        this.accrualEndEpochs = new long[count];
        this.couponAmounts = new double[count];
        this.principalAmounts = new double[count];
        this.totalAmounts = new double[count];
        for (int i = 0; i < count; i++) {
            CashFlow cf = cashFlows.get(i);
            accrualStartEpochs[i] = cf.accrualStart().toEpochDay();
            accrualEndEpochs[i] = cf.accrualEnd().toEpochDay();
            couponAmounts[i] = cf.couponAmount();
            principalAmounts[i] = cf.principal();
            totalAmounts[i] = cf.couponAmount() + cf.principal();
        }
    }

    /**
     * Finds the index of the first cash flow whose {@code accrualEnd} is strictly after {@code settlementEpoch}.
     */
    int findCurrentPeriodIndex(long settlementEpoch) {
        int lo = 0;
        int hi = count - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (accrualEndEpochs[mid] <= settlementEpoch) {
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return lo;
    }
}
