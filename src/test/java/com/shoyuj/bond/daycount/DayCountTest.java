package com.shoyuj.bond.daycount;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class DayCountTest {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final double TOL = 1e-12;

    @Test
    void thirty360US_endOfFebruaryAndMonthEnds() {
        DayCount dc = Thirty360US.INSTANCE;

        // End-of-Feb rule: Feb 28 (non-leap) to Mar 31 -> D1 becomes 30, then D2=31 becomes 30 -> 30 days
        assertThat(dc.days(LocalDate.of(2023, 2, 28), LocalDate.of(2023, 3, 31))).isEqualTo(30);
        // Leap year Feb 29 to Mar 31 -> D1 becomes 30, D2=31 becomes 30 -> 30 days
        assertThat(dc.days(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 31))).isEqualTo(30);
        // Both end-of-Feb across years: 2023-02-28 to 2024-02-29 -> 360 days
        assertThat(dc.days(LocalDate.of(2023, 2, 28), LocalDate.of(2024, 2, 29))).isEqualTo(360);
        // Feb 28 to Mar 1 in non-leap and leap year: D1 becomes 30, D2 is 1 -> 30*(1) + (1-30) = 1 day
        assertThat(dc.days(LocalDate.of(2023, 2, 28), LocalDate.of(2023, 3, 1))).isEqualTo(1);
        assertThat(dc.days(LocalDate.of(2024, 2, 28), LocalDate.of(2024, 3, 1))).isEqualTo(3);
        assertThat(dc.days(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 1))).isEqualTo(1);
        // Jan 31 to Mar 31 -> D1=30, D2=30 -> 60 days
        assertThat(dc.days(LocalDate.of(2023, 1, 31), LocalDate.of(2023, 3, 31))).isEqualTo(60);
        // Jan 29 to Mar 31 -> D1=29 (<30), D2 stays 31 -> 30*2 + (31-29) = 62 days
        assertThat(dc.days(LocalDate.of(2023, 1, 29), LocalDate.of(2023, 3, 31))).isEqualTo(62);
        // Jan 30 to Mar 31 -> D1=30, D2 becomes 30 -> 60 days
        assertThat(dc.days(LocalDate.of(2023, 1, 30), LocalDate.of(2023, 3, 31))).isEqualTo(60);

        // End-of-Feb to Aug 31 (actual month-end) is 180/360 = 0.5; Feb 28 to Aug 28 is 178/360
        assertThat(dc.yearFraction(LocalDate.of(2023, 2, 28), LocalDate.of(2023, 8, 31)))
                .isCloseTo(0.5, within(TOL));
        assertThat(dc.yearFraction(LocalDate.of(2023, 2, 28), LocalDate.of(2023, 8, 28)))
                .isCloseTo(178.0 / 360.0, within(TOL));
    }

    @Test
    void thirty360E_eurobondRules() {
        DayCount dc = Thirty360E.INSTANCE;

        // No end-of-Feb rule in 30E/360: Feb 28 -> Mar 31 has D1=28, D2=30 -> 32 days
        assertThat(dc.days(LocalDate.of(2023, 2, 28), LocalDate.of(2023, 3, 31))).isEqualTo(32);
        // Leap Feb 29 -> Mar 31: D1=29, D2=30 -> 31 days
        assertThat(dc.days(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 31))).isEqualTo(31);
        // Jan 29 -> Mar 31: D2 independently clamped to 30 -> 30*2 + (30-29) = 61 days
        assertThat(dc.days(LocalDate.of(2023, 1, 29), LocalDate.of(2023, 3, 31))).isEqualTo(61);
        assertThat(dc.days(LocalDate.of(2023, 1, 31), LocalDate.of(2023, 3, 31))).isEqualTo(60);
    }

    @Test
    void act360_and_act365F() {
        LocalDate d1 = LocalDate.of(2023, 2, 28);
        LocalDate d2 = LocalDate.of(2023, 3, 1);
        LocalDate leapD1 = LocalDate.of(2024, 2, 28);
        LocalDate leapD2 = LocalDate.of(2024, 3, 1);

        assertThat(Act360.INSTANCE.days(d1, d2)).isEqualTo(1);
        assertThat(Act360.INSTANCE.days(leapD1, leapD2)).isEqualTo(2);
        assertThat(Act360.INSTANCE.yearFraction(LocalDate.of(2023, 1, 1), LocalDate.of(2023, 7, 1)))
                .isCloseTo(181.0 / 360.0, within(TOL));

        assertThat(Act365F.INSTANCE.days(leapD1, leapD2)).isEqualTo(2);
        assertThat(Act365F.INSTANCE.yearFraction(LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1)))
                .isCloseTo(366.0 / 365.0, within(TOL));
    }

    @Test
    void actActISDA_yearBoundaries() {
        DayCount dc = ActActISDA.INSTANCE;

        // Pure non-leap year
        assertThat(dc.yearFraction(LocalDate.of(2023, 1, 1), LocalDate.of(2024, 1, 1)))
                .isCloseTo(1.0, within(TOL));
        // Pure leap year
        assertThat(dc.yearFraction(LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1)))
                .isCloseTo(1.0, within(TOL));
        // Spanning 2023 (365) and 2024 (366)
        // 2023-07-01 to 2024-01-01 = 184 days / 365
        // 2024-01-01 to 2024-07-01 = 182 days / 366
        double expected = (184.0 / 365.0) + (182.0 / 366.0);
        assertThat(dc.yearFraction(LocalDate.of(2023, 7, 1), LocalDate.of(2024, 7, 1)))
                .isCloseTo(expected, within(TOL));

        // Multi-year span 2022-06-15 to 2025-03-10
        double multiExpected = (200.0 / 365.0) + 1.0 + 1.0 + (68.0 / 365.0);
        assertThat(dc.yearFraction(LocalDate.of(2022, 6, 15), LocalDate.of(2025, 3, 10)))
                .isCloseTo(multiExpected, within(TOL));
    }

    @Test
    void actActICMA_regularAndStubPeriods() {
        DayCount semiAnnual = ActActICMA.forFrequency(2);

        LocalDate refStart = LocalDate.of(2024, 1, 15);
        LocalDate refEnd = LocalDate.of(2024, 7, 15); // 182 days in leap year

        // Full regular semi-annual period must be exactly 0.5 regardless of 181 vs 184 days
        assertThat(semiAnnual.yearFraction(refStart, refEnd, refStart, refEnd))
                .isCloseTo(0.5, within(TOL));

        // Partial accrual within period
        LocalDate settle = LocalDate.of(2024, 4, 15); // 91 days from Jan 15
        assertThat(semiAnnual.yearFraction(refStart, settle, refStart, refEnd))
                .isCloseTo(0.5 * (91.0 / 182.0), within(TOL));

        // Inferred frequency (INSTANCE)
        assertThat(ActActICMA.INSTANCE.yearFraction(refStart, settle, refStart, refEnd))
                .isCloseTo(0.5 * (91.0 / 182.0), within(TOL));

        // Short first stub: issue 2024-03-15, first coupon 2024-07-15, notional refStart 2024-01-15
        LocalDate issue = LocalDate.of(2024, 3, 15); // 122 days to Jul 15
        assertThat(semiAnnual.yearFraction(issue, refEnd, refStart, refEnd))
                .isCloseTo(0.5 * (122.0 / 182.0), within(TOL));
    }

    @Test
    void decimalAndDoubleParityAcrossAllConventions() {
        LocalDate s = LocalDate.of(2023, 11, 15);
        LocalDate e = LocalDate.of(2024, 4, 15);
        LocalDate rStart = LocalDate.of(2023, 11, 15);
        LocalDate rEnd = LocalDate.of(2024, 5, 15);

        for (DayCountConvention conv : DayCountConvention.values()) {
            DayCount dc = conv.dayCount(2);
            double dVal = dc.yearFraction(s, e, rStart, rEnd);
            BigDecimal bdVal = dc.yearFractionDecimal(s, e, rStart, rEnd, MC);
            assertThat(bdVal.doubleValue())
                    .as("Parity for %s", dc.code())
                    .isCloseTo(dVal, within(1e-14));
            assertThat(dc.days(s, s)).isZero();
            assertThat(dc.yearFraction(s, s, rStart, rEnd)).isZero();
            assertThat(dc.days(e, s)).isEqualTo(-dc.days(s, e));
        }
    }
}
