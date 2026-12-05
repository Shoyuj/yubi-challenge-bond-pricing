package com.shoyuj.bond.pricing;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.calendar.HolidayCalendars;
import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.schedule.CashFlow;
import com.shoyuj.bond.schedule.Frequency;
import com.shoyuj.bond.schedule.PrincipalType;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BondProperties {

    private final PricingEngine engine = new PricingEngine();
    private final YieldSolver solver = new YieldSolver(engine);

    @Provide
    Arbitrary<BondSpec> standardBonds() {
        Arbitrary<LocalDate> issues = Arbitraries.integers().between(2020, 2025)
                .flatMap(y -> Arbitraries.integers().between(1, 12)
                        .flatMap(m -> Arbitraries.integers().between(1, 28)
                                .map(d -> LocalDate.of(y, m, d))));
        Arbitrary<Integer> tenors = Arbitraries.of(1, 2, 3, 5, 10, 15, 20);
        Arbitrary<Double> faces = Arbitraries.of(100.0, 1000.0);
        Arbitrary<Double> coupons = Arbitraries.doubles().between(0.01, 0.15).ofScale(4);
        Arbitrary<Frequency> freqs = Arbitraries.of(
                Frequency.ANNUAL, Frequency.SEMI_ANNUAL, Frequency.QUARTERLY, Frequency.MONTHLY);
        Arbitrary<DayCountConvention> dcs = Arbitraries.of(DayCountConvention.values());

        return Combinators.combine(issues, tenors, faces, coupons, freqs, dcs)
                .as((issue, years, face, coupon, freq, dc) -> BondSpec.fixedBullet(
                        issue, issue.plusYears(years), face, coupon, freq, dc));
    }

    @Provide
    Arbitrary<Double> yields() {
        return Arbitraries.doubles().between(-0.10, 0.25).ofScale(4);
    }

    @Property(tries = 150)
    void priceIsStrictlyDecreasingInYield(
            @ForAll("standardBonds") BondSpec spec,
            @ForAll("yields") double y1,
            @ForAll("yields") double y2
    ) {
        if (Math.abs(y1 - y2) < 1e-4) {
            return;
        }
        double lo = Math.min(y1, y2);
        double hi = Math.max(y1, y2);
        LocalDate settle = spec.issueDate().plusDays(45);
        if (!settle.isBefore(spec.maturityDate())) {
            settle = spec.issueDate();
        }

        PricingResult pLo = engine.price(spec, settle, lo);
        PricingResult pHi = engine.price(spec, settle, hi);

        assertThat(pLo.dirtyPrice()).isGreaterThan(pHi.dirtyPrice());
        assertThat(pLo.cleanPrice()).isGreaterThan(pHi.cleanPrice());
    }

    @Property(tries = 150)
    void convexityIsPositiveForStandardBulletBond(
            @ForAll("standardBonds") BondSpec spec,
            @ForAll("yields") double y
    ) {
        LocalDate settle = spec.issueDate().plusDays(30);
        if (!settle.isBefore(spec.maturityDate())) {
            settle = spec.issueDate();
        }
        PricingResult res = engine.price(spec, settle, y);
        assertThat(res.risk().convexity()).isPositive();
        assertThat(res.risk().macaulayDuration()).isPositive();
        assertThat(res.risk().modifiedDuration()).isPositive();
    }

    @Property(tries = 100)
    void yieldEqualsCouponOnCouponDateGivesPar(
            @ForAll("parEligibleBonds") BondSpec spec
    ) {
        List<CashFlow> flows = engine.schedule(spec);
        // Settle on a regular coupon date (or issueDate when no stub exists)
        LocalDate settle = flows.get(0).accrualStart();
        PricingResult res = engine.price(spec, settle, spec.couponRate());

        assertThat(res.accruedInterest()).isCloseTo(0.0, within(1e-12));
        assertThat(res.cleanPrice()).isCloseTo(spec.faceValue(), within(1e-9));
        assertThat(res.dirtyPrice()).isCloseTo(spec.faceValue(), within(1e-9));
    }

    @Provide
    Arbitrary<BondSpec> parEligibleBonds() {
        Arbitrary<LocalDate> issues = Arbitraries.integers().between(2020, 2025)
                .flatMap(y -> Arbitraries.integers().between(1, 12)
                        .flatMap(m -> Arbitraries.integers().between(1, 27)
                                .map(d -> LocalDate.of(y, m, d))));
        Arbitrary<Integer> tenors = Arbitraries.of(1, 2, 5, 10);
        Arbitrary<Double> coupons = Arbitraries.doubles().between(0.01, 0.14).ofScale(4);
        Arbitrary<Frequency> freqs = Arbitraries.of(
                Frequency.ANNUAL, Frequency.SEMI_ANNUAL, Frequency.QUARTERLY);
        Arbitrary<DayCountConvention> dcs = Arbitraries.of(
                DayCountConvention.THIRTY_360_US,
                DayCountConvention.THIRTY_360_E,
                DayCountConvention.ACT_ACT_ICMA);

        return Combinators.combine(issues, tenors, coupons, freqs, dcs)
                .as((issue, years, coupon, freq, dc) -> BondSpec.fixedBullet(
                        issue, issue.plusYears(years), 100.0, coupon, freq, dc));
    }

    @Property(tries = 120)
    void priceYieldRoundTripRecoversOriginalYield(
            @ForAll("standardBonds") BondSpec spec,
            @ForAll("yields") double y
    ) {
        LocalDate settle = spec.issueDate().plusDays(40);
        if (!settle.isBefore(spec.maturityDate())) {
            settle = spec.issueDate();
        }
        PricingResult res = engine.price(spec, settle, y);
        double solved = solver.solveFromCleanPrice(spec, settle, res.cleanPrice());
        assertThat(solved).isCloseTo(y, within(1e-10));
    }

    @Property(tries = 150)
    void dirtyMinusAccruedEqualsCleanAlways(
            @ForAll("standardBonds") BondSpec spec,
            @ForAll("yields") double y
    ) {
        LocalDate settle = spec.issueDate().plusDays(75);
        if (!settle.isBefore(spec.maturityDate())) {
            settle = spec.issueDate();
        }
        PricingResult res = engine.price(spec, settle, y);
        assertThat(res.dirtyPrice() - res.accruedInterest()).isCloseTo(res.cleanPrice(), within(1e-12));
    }

    @Property(tries = 150)
    void cashFlowsSumToPrincipalPlusTotalCoupons(
            @ForAll("standardBonds") BondSpec spec
    ) {
        List<CashFlow> flows = engine.schedule(spec);
        double principalSum = flows.stream().mapToDouble(CashFlow::principal).sum();
        double couponSum = flows.stream().mapToDouble(CashFlow::couponAmount).sum();
        double totalSum = flows.stream().mapToDouble(CashFlow::totalAmount).sum();

        assertThat(principalSum).isCloseTo(spec.faceValue(), within(1e-9));
        assertThat(totalSum).isCloseTo(principalSum + couponSum, within(1e-9));
        assertThat(spec.principalType()).isEqualTo(PrincipalType.BULLET);
        assertThat(spec.calendar()).isEqualTo(HolidayCalendars.weekendsOnly());
        assertThat(spec.businessDayConvention()).isEqualTo(BusinessDayConvention.UNADJUSTED);
    }
}
