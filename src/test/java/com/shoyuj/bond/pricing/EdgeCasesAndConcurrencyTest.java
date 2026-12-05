package com.shoyuj.bond.pricing;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.calendar.HolidayCalendars;
import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.schedule.CashFlow;
import com.shoyuj.bond.schedule.Frequency;
import com.shoyuj.bond.schedule.PrincipalType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class EdgeCasesAndConcurrencyTest {

    private final PricingEngine engine = new PricingEngine();
    private final YieldSolver solver = new YieldSolver(engine);

    @Test
    void edgeCases_feb29_monthEnd_holiday_couponDate_100Year_highCoupon_negativeYield() {
        // 1. Feb 29 maturity + month-end EOM rule
        BondSpec feb29 = BondSpec.fixedBullet(
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2028, 2, 29),
                100.0,
                0.05,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.ACT_ACT_ICMA
        );
        List<CashFlow> feb29Flows = engine.schedule(feb29);
        assertThat(feb29Flows).hasSize(8);
        assertThat(feb29Flows.get(0).accrualEnd()).isEqualTo(LocalDate.of(2024, 8, 31));
        assertThat(feb29Flows.get(1).accrualEnd()).isEqualTo(LocalDate.of(2025, 2, 28));

        // 2. Settlement on a holiday (Jan 26 Indian Republic Day)
        BondSpec indiaBond = new BondSpec(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2029, 1, 15),
                100.0,
                0.072,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_E,
                HolidayCalendars.india(),
                BusinessDayConvention.MODIFIED_FOLLOWING,
                PrincipalType.BULLET
        );
        PricingResult holidaySettle = engine.price(indiaBond, LocalDate.of(2024, 1, 26), 0.07);
        assertThat(holidaySettle.cleanPrice()).isPositive();
        assertThat(holidaySettle.accruedInterest()).isPositive();

        // 3. Settlement on a coupon date
        PricingResult onCouponDate = engine.price(indiaBond, LocalDate.of(2024, 7, 15), 0.072);
        assertThat(onCouponDate.accruedInterest()).isZero();
        assertThat(onCouponDate.cleanPrice()).isCloseTo(100.0, within(1e-10));

        // 4. Negative yield
        PricingResult neg = engine.price(feb29, LocalDate.of(2024, 5, 15), -0.04);
        assertThat(neg.cleanPrice()).isGreaterThan(100.0);
        assertThat(solver.solveFromCleanPrice(feb29, LocalDate.of(2024, 5, 15), neg.cleanPrice()))
                .isCloseTo(-0.04, within(1e-11));

        // 5. Very long maturity (100 years)
        BondSpec century = BondSpec.fixedBullet(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2124, 1, 15),
                100.0,
                0.06,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_US
        );
        PricingResult centuryFast = engine.price(century, LocalDate.of(2024, 4, 15), 0.065);
        PricingResult centuryExact = engine.priceExact(century, LocalDate.of(2024, 4, 15), 0.065);
        assertThat(centuryFast.cleanPrice()).isCloseTo(centuryExact.cleanPrice(), within(1e-8));
        assertThat(centuryFast.remainingCashFlows()).isEqualTo(200);

        // 6. Very high coupon (50%)
        BondSpec highCoupon = BondSpec.fixedBullet(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2029, 1, 15),
                100.0,
                0.50,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_US
        );
        PricingResult highRes = engine.price(highCoupon, LocalDate.of(2024, 4, 15), 0.10);
        assertThat(solver.solveFromCleanPrice(highCoupon, LocalDate.of(2024, 4, 15), highRes.cleanPrice()))
                .isCloseTo(0.10, within(1e-10));
    }

    @Test
    void invalidInputs_throwClearExceptions() {
        BondSpec spec = BondSpec.fixedBullet(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2029, 1, 15),
                100.0,
                0.06,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_US
        );

        assertThatThrownBy(() -> engine.price(spec, LocalDate.of(2029, 1, 16), 0.05))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("strictly before maturityDate");

        assertThatThrownBy(() -> engine.price(spec, LocalDate.of(2024, 1, 14), 0.05))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("precede issueDate");

        assertThatThrownBy(() -> BondSpec.fixedBullet(
                LocalDate.of(2029, 1, 15),
                LocalDate.of(2024, 1, 15),
                100.0, 0.06, Frequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_US))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void determinismAndConcurrency_100RunsOn1And16ThreadsAreIdentical() throws Exception {
        List<BondSpec> specs = new ArrayList<>();
        List<LocalDate> settles = new ArrayList<>();
        List<Double> yields = new ArrayList<>();

        DayCountConvention[] dcs = DayCountConvention.values();
        Frequency[] freqs = {Frequency.ANNUAL, Frequency.SEMI_ANNUAL, Frequency.QUARTERLY, Frequency.MONTHLY};
        for (int i = 0; i < 64; i++) {
            LocalDate issue = LocalDate.of(2020 + (i % 4), 1 + (i % 12), 1 + (i % 27));
            LocalDate mat = issue.plusYears(2 + (i % 15));
            specs.add(BondSpec.fixedBullet(issue, mat, 100.0, 0.03 + 0.001 * i, freqs[i % freqs.length], dcs[i % dcs.length]));
            settles.add(issue.plusDays(15 + i * 3L));
            yields.add(0.02 + 0.0015 * i);
        }

        List<PricingResult> baseline = runBatch(specs, settles, yields);

        // 100 single-threaded runs
        for (int run = 0; run < 100; run++) {
            assertThat(runBatch(specs, settles, yields)).isEqualTo(baseline);
        }

        // 100 runs across 16 concurrent threads
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            List<Callable<List<PricingResult>>> tasks = new ArrayList<>(100);
            for (int run = 0; run < 100; run++) {
                tasks.add(() -> runBatch(specs, settles, yields));
            }
            List<Future<List<PricingResult>>> futures = pool.invokeAll(tasks);
            for (Future<List<PricingResult>> future : futures) {
                assertThat(future.get()).isEqualTo(baseline);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private List<PricingResult> runBatch(List<BondSpec> specs, List<LocalDate> settles, List<Double> yields) {
        List<PricingResult> out = new ArrayList<>(specs.size());
        for (int i = 0; i < specs.size(); i++) {
            out.add(engine.price(specs.get(i), settles.get(i), yields.get(i)));
        }
        return out;
    }
}
