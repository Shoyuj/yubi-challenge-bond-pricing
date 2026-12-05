package com.shoyuj.bond.pricing;

import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.schedule.Frequency;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class PricingEngineTest {

    private final PricingEngine engine = new PricingEngine();
    private final YieldSolver solver = new YieldSolver(engine);

    @Test
    void bigDecimalMath_powAndExpAgreeWithAnalyticValues() {
        MathContext mc = MathContext.DECIMAL128;
        BigDecimal sqrt2 = BigDecimalMath.pow(BigDecimal.valueOf(2), new BigDecimal("0.5"), mc);
        assertThat(sqrt2.doubleValue()).isCloseTo(Math.sqrt(2.0), within(1e-15));

        BigDecimal frac = BigDecimalMath.pow(new BigDecimal("1.035"), new BigDecimal("-0.5"), mc);
        assertThat(frac.doubleValue()).isCloseTo(Math.pow(1.035, -0.5), within(1e-15));
    }

    @Test
    void fastDoubleAndDecimal128ParityAcrossConventions() {
        LocalDate issue = LocalDate.of(2024, 1, 15);
        LocalDate mat = LocalDate.of(2034, 1, 15);
        LocalDate settle = LocalDate.of(2024, 4, 15);

        for (DayCountConvention conv : DayCountConvention.values()) {
            BondSpec spec = BondSpec.fixedBullet(issue, mat, 100.0, 0.065, Frequency.SEMI_ANNUAL, conv);
            for (double y : new double[]{-0.02, 0.0, 0.065, 0.12}) {
                PricingResult fast = engine.price(spec, settle, y);
                PricingResult exact = engine.priceExact(spec, settle, y);

                assertThat(fast.cleanPrice())
                        .as("Clean price parity for %s y=%s", conv, y)
                        .isCloseTo(exact.cleanPrice(), within(1e-9));
                assertThat(fast.dirtyPrice())
                        .as("Dirty price parity for %s y=%s", conv, y)
                        .isCloseTo(exact.dirtyPrice(), within(1e-9));
                assertThat(fast.accruedInterest())
                        .as("Accrued parity for %s y=%s", conv, y)
                        .isCloseTo(exact.accruedInterest(), within(1e-11));
                assertThat(fast.risk().modifiedDuration())
                        .as("ModDur parity for %s y=%s", conv, y)
                        .isCloseTo(exact.risk().modifiedDuration(), within(1e-9));
                assertThat(fast.risk().convexity())
                        .as("Convexity parity for %s y=%s", conv, y)
                        .isCloseTo(exact.risk().convexity(), within(1e-8));
            }
        }
    }

    @Test
    void yieldSolver_handlesNegativeYieldsAndNoSolution() {
        BondSpec spec = BondSpec.fixedBullet(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2029, 1, 15),
                100.0,
                0.05,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_US
        );
        LocalDate settle = LocalDate.of(2024, 4, 15);

        double negYield = -0.035;
        PricingResult negRes = engine.price(spec, settle, negYield);
        double solved = solver.solveFromCleanPrice(spec, settle, negRes.cleanPrice());
        assertThat(solved).isCloseTo(negYield, within(1e-11));

        // Price impossibly high (above y = -0.5 yield bound) -> NoSolutionException
        assertThatThrownBy(() -> solver.solveFromCleanPrice(spec, settle, 1_000_000.0))
                .isInstanceOf(NoSolutionException.class);
        // Negative price -> NoSolutionException
        assertThatThrownBy(() -> solver.solveFromCleanPrice(spec, settle, -5.0))
                .isInstanceOf(NoSolutionException.class);
    }

    @Test
    void zeroCouponAndAmortizingAndSettlementAtMaturity() {
        BondSpec zcb = BondSpec.zeroCoupon(
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2029, 1, 1),
                100.0,
                DayCountConvention.ACT_365F
        );
        LocalDate settle = LocalDate.of(2024, 1, 1);
        PricingResult zcbRes = engine.price(zcb, settle, 0.07);
        PricingResult zcbExact = engine.priceExact(zcb, settle, 0.07);
        assertThat(zcbRes.cleanPrice()).isCloseTo(zcbExact.cleanPrice(), within(1e-11));
        assertThat(zcbRes.accruedInterest()).isZero();
        assertThat(solver.solveFromCleanPrice(zcb, settle, zcbRes.cleanPrice())).isCloseTo(0.07, within(1e-11));

        // Settlement == maturity rejected uniformly across price(), priceExact(), and YieldSolver
        LocalDate mat = LocalDate.of(2029, 1, 1);
        assertThatThrownBy(() -> engine.price(zcb, mat, 0.05))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("strictly before maturityDate");
        assertThatThrownBy(() -> engine.priceExact(zcb, mat, 0.05))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("strictly before maturityDate");
        assertThatThrownBy(() -> solver.solveFromCleanPrice(zcb, mat, 100.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("strictly before maturityDate");
    }

    @Test
    void rejectsInconsistentZeroCouponSpecs() {
        assertThatThrownBy(() -> new BondSpec(
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2029, 1, 1),
                100.0,
                0.05,
                Frequency.ZERO_COUPON,
                DayCountConvention.ACT_365F,
                com.shoyuj.bond.calendar.HolidayCalendars.weekendsOnly(),
                com.shoyuj.bond.calendar.BusinessDayConvention.UNADJUSTED,
                com.shoyuj.bond.schedule.PrincipalType.ZERO_COUPON))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("couponRate == 0.0");

        assertThatThrownBy(() -> new BondSpec(
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2029, 1, 1),
                100.0,
                0.05,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.ACT_365F,
                com.shoyuj.bond.calendar.HolidayCalendars.weekendsOnly(),
                com.shoyuj.bond.calendar.BusinessDayConvention.UNADJUSTED,
                com.shoyuj.bond.schedule.PrincipalType.ZERO_COUPON))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Inconsistent zero-coupon");
    }

    @Test
    void caffeineCache_evictsIncrementallyWithoutClearCliff() {
        PricingEngine cacheEngine = new PricingEngine(16_384);
        LocalDate issue = LocalDate.of(2024, 1, 15);
        LocalDate settle = LocalDate.of(2024, 4, 15);
        for (int i = 0; i < 20_000; i++) {
            BondSpec spec = BondSpec.fixedBullet(
                    issue,
                    issue.plusYears(2 + (i % 20)),
                    100.0 + (i % 100),
                    0.04 + (i * 1e-6),
                    Frequency.SEMI_ANNUAL,
                    DayCountConvention.THIRTY_360_US
            );
            cacheEngine.price(spec, settle, 0.05);
        }
        // Caffeine W-TinyLFU retains bounded working set (16,384) instead of wiping to 0
        cacheEngine.cleanUpCache();
        assertThat(cacheEngine.estimatedCacheSize()).isEqualTo(16_384L);
    }
}
