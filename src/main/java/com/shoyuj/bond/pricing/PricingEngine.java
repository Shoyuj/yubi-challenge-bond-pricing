package com.shoyuj.bond.pricing;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.daycount.DayCount;
import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.schedule.CashFlow;
import com.shoyuj.bond.schedule.Frequency;
import com.shoyuj.bond.schedule.PrincipalType;
import com.shoyuj.bond.schedule.ScheduleGenerator;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stateless, thread-safe bond pricing engine providing:
 * <ul>
 *   <li>A zero-allocation {@code double} fast path for high-throughput pricing and batch evaluation.</li>
 *   <li>A {@link BigDecimal} ({@link MathContext#DECIMAL128}) reference path for high-precision parity verification.</li>
 * </ul>
 */
public final class PricingEngine {

    public static final MathContext REFERENCE_MC = MathContext.DECIMAL128;
    private static final int DEFAULT_MAX_CACHE_ENTRIES = 16_384;

    private final boolean cacheEnabled;
    private final int maxCacheEntries;
    private final ConcurrentHashMap<ScheduleKey, CompiledSchedule> scheduleCache;

    public PricingEngine() {
        this(true, DEFAULT_MAX_CACHE_ENTRIES);
    }

    private PricingEngine(boolean cacheEnabled, int maxCacheEntries) {
        this.cacheEnabled = cacheEnabled;
        this.maxCacheEntries = maxCacheEntries;
        this.scheduleCache = cacheEnabled ? new ConcurrentHashMap<>() : null;
    }

    public static PricingEngine uncached() {
        return new PricingEngine(false, 0);
    }

    public List<CashFlow> schedule(BondSpec spec) {
        Objects.requireNonNull(spec, "spec must not be null");
        return getCompiledSchedule(spec).cashFlows;
    }

    /**
     * Fast {@code double} valuation path.
     */
    public PricingResult price(BondSpec spec, LocalDate settlementDate, double yield) {
        validateInputs(spec, settlementDate);
        if (!Double.isFinite(yield)) {
            throw new IllegalArgumentException("yield must be finite: " + yield);
        }

        if (settlementDate.equals(spec.maturityDate())) {
            return new PricingResult(0.0, 0.0, 0.0, Risk.ZERO, 0, true);
        }

        DayCount dc = spec.dayCount().dayCount(spec.frequency().periodsPerYear());
        if (spec.principalType() == PrincipalType.ZERO_COUPON || spec.frequency() == Frequency.ZERO_COUPON) {
            return priceZeroCouponFast(spec, settlementDate, yield, dc);
        }

        int f = spec.frequency().periodsPerYear();
        double base = 1.0 + yield / f;
        if (base <= 0.0) {
            throw new IllegalArgumentException("Yield " + yield + " makes (1 + y/f) <= 0 for frequency " + f);
        }

        CompiledSchedule compiled = getCompiledSchedule(spec);
        int startIdx = compiled.findCurrentPeriodIndex(settlementDate.toEpochDay());
        if (startIdx >= compiled.count) {
            return new PricingResult(0.0, 0.0, 0.0, Risk.ZERO, 0, true);
        }

        CashFlow current = compiled.cashFlows.get(startIdx);
        double periodYf = dc.yearFraction(current.accrualStart(), current.accrualEnd(), current.refStart(), current.refEnd());
        double accruedYf = dc.yearFraction(current.accrualStart(), settlementDate, current.refStart(), current.refEnd());
        double remainingYf = dc.yearFraction(settlementDate, current.accrualEnd(), current.refStart(), current.refEnd());
        double notionalPeriodYf = current.isStub()
                ? dc.yearFraction(current.refStart(), current.refEnd(), current.refStart(), current.refEnd())
                : periodYf;

        double w = remainingYf / notionalPeriodYf;
        double accrued = current.isStub()
                ? spec.faceValue() * spec.couponRate() * accruedYf
                : compiled.couponAmounts[startIdx] * (accruedYf / periodYf);

        double invBase = 1.0 / base;
        double df = Math.pow(base, -w);
        double invF = 1.0 / f;

        double dirtyPrice = 0.0;
        double macNum = 0.0;
        double convNum = 0.0;

        int remainingCount = compiled.count - startIdx;
        double[] totals = compiled.totalAmounts;
        for (int i = 0; i < remainingCount; i++) {
            double cfAmount = totals[startIdx + i];
            double pv = cfAmount * df;
            double t = (w + i) * invF;
            dirtyPrice += pv;
            macNum += t * pv;
            convNum += t * (t + invF) * pv;
            df *= invBase;
        }

        double cleanPrice = dirtyPrice - accrued;
        Risk risk = computeRisk(dirtyPrice, macNum, convNum, base);
        return new PricingResult(cleanPrice, dirtyPrice, accrued, risk, remainingCount, false);
    }

    /**
     * High-precision {@link BigDecimal} ({@link MathContext#DECIMAL128}) reference valuation path.
     */
    public PricingResult priceExact(BondSpec spec, LocalDate settlementDate, double yield) {
        if (!Double.isFinite(yield)) {
            throw new IllegalArgumentException("yield must be finite: " + yield);
        }
        return priceExact(spec, settlementDate, BigDecimal.valueOf(yield));
    }

    /**
     * High-precision {@link BigDecimal} ({@link MathContext#DECIMAL128}) reference valuation path.
     */
    public PricingResult priceExact(BondSpec spec, LocalDate settlementDate, BigDecimal yield) {
        validateInputs(spec, settlementDate);
        Objects.requireNonNull(yield, "yield must not be null");

        if (settlementDate.equals(spec.maturityDate())) {
            return new PricingResult(0.0, 0.0, 0.0, Risk.ZERO, 0, true);
        }

        DayCount dc = spec.dayCount().dayCount(spec.frequency().periodsPerYear());
        if (spec.principalType() == PrincipalType.ZERO_COUPON || spec.frequency() == Frequency.ZERO_COUPON) {
            return priceZeroCouponExact(spec, settlementDate, yield, dc);
        }

        MathContext mc = REFERENCE_MC;
        int f = spec.frequency().periodsPerYear();
        BigDecimal fBd = BigDecimal.valueOf(f);
        BigDecimal base = BigDecimal.ONE.add(yield.divide(fBd, mc), mc);
        if (base.signum() <= 0) {
            throw new IllegalArgumentException("Yield " + yield + " makes (1 + y/f) <= 0 for frequency " + f);
        }

        CompiledSchedule compiled = getCompiledSchedule(spec);
        int startIdx = compiled.findCurrentPeriodIndex(settlementDate.toEpochDay());
        if (startIdx >= compiled.count) {
            return new PricingResult(0.0, 0.0, 0.0, Risk.ZERO, 0, true);
        }

        BigDecimal faceBd = BigDecimal.valueOf(spec.faceValue());
        BigDecimal couponRateBd = BigDecimal.valueOf(spec.couponRate());
        int totalPeriods = compiled.count;

        // Recompute cash flows in DECIMAL128 to prevent double truncation in schedule coupons
        BigDecimal[] decimalCoupons = new BigDecimal[totalPeriods];
        BigDecimal[] decimalPrincipals = new BigDecimal[totalPeriods];
        BigDecimal remainingPrincipal = faceBd;
        BigDecimal amortPerPeriod = (spec.principalType() == PrincipalType.AMORTIZING)
                ? faceBd.divide(BigDecimal.valueOf(totalPeriods), mc)
                : BigDecimal.ZERO;

        for (int i = 0; i < totalPeriods; i++) {
            CashFlow cf = compiled.cashFlows.get(i);
            BigDecimal yf = dc.yearFractionDecimal(cf.accrualStart(), cf.accrualEnd(), cf.refStart(), cf.refEnd(), mc);
            decimalCoupons[i] = remainingPrincipal.multiply(couponRateBd, mc).multiply(yf, mc);
            if (spec.principalType() == PrincipalType.AMORTIZING) {
                decimalPrincipals[i] = (i == totalPeriods - 1) ? remainingPrincipal : amortPerPeriod;
            } else {
                decimalPrincipals[i] = (i == totalPeriods - 1) ? faceBd : BigDecimal.ZERO;
            }
            remainingPrincipal = remainingPrincipal.subtract(decimalPrincipals[i], mc);
        }

        CashFlow current = compiled.cashFlows.get(startIdx);
        BigDecimal periodYf = dc.yearFractionDecimal(current.accrualStart(), current.accrualEnd(), current.refStart(), current.refEnd(), mc);
        BigDecimal accruedYf = dc.yearFractionDecimal(current.accrualStart(), settlementDate, current.refStart(), current.refEnd(), mc);
        BigDecimal remainingYf = dc.yearFractionDecimal(settlementDate, current.accrualEnd(), current.refStart(), current.refEnd(), mc);
        BigDecimal notionalPeriodYf = current.isStub()
                ? dc.yearFractionDecimal(current.refStart(), current.refEnd(), current.refStart(), current.refEnd(), mc)
                : periodYf;

        BigDecimal w = remainingYf.divide(notionalPeriodYf, mc);
        BigDecimal accrued = current.isStub()
                ? faceBd.multiply(couponRateBd, mc).multiply(accruedYf, mc)
                : decimalCoupons[startIdx].multiply(accruedYf, mc).divide(periodYf, mc);

        BigDecimal invBase = BigDecimal.ONE.divide(base, mc);
        BigDecimal df = BigDecimalMath.pow(base, w.negate(mc), mc);
        BigDecimal invF = BigDecimal.ONE.divide(fBd, mc);

        BigDecimal dirtyPrice = BigDecimal.ZERO;
        BigDecimal macNum = BigDecimal.ZERO;
        BigDecimal convNum = BigDecimal.ZERO;

        int remainingCount = totalPeriods - startIdx;
        for (int i = 0; i < remainingCount; i++) {
            int idx = startIdx + i;
            BigDecimal cfAmount = decimalCoupons[idx].add(decimalPrincipals[idx], mc);
            BigDecimal pv = cfAmount.multiply(df, mc);
            BigDecimal t = w.add(BigDecimal.valueOf(i), mc).multiply(invF, mc);
            dirtyPrice = dirtyPrice.add(pv, mc);
            macNum = macNum.add(t.multiply(pv, mc), mc);
            convNum = convNum.add(t.multiply(t.add(invF, mc), mc).multiply(pv, mc), mc);
            df = df.multiply(invBase, mc);
        }

        BigDecimal cleanPrice = dirtyPrice.subtract(accrued, mc);
        Risk risk = computeRiskExact(dirtyPrice, macNum, convNum, base, mc);
        return new PricingResult(
                cleanPrice.doubleValue(),
                dirtyPrice.doubleValue(),
                accrued.doubleValue(),
                risk,
                remainingCount,
                false
        );
    }

    private PricingResult priceZeroCouponFast(BondSpec spec, LocalDate settlementDate, double yield, DayCount dc) {
        double base = 1.0 + yield;
        if (base <= 0.0) {
            throw new IllegalArgumentException("Yield " + yield + " makes (1 + y) <= 0 for zero-coupon bond");
        }
        DayCount zcbDc = (spec.dayCount() == DayCountConvention.ACT_ACT_ICMA) ? com.shoyuj.bond.daycount.ActActICMA.forFrequency(1) : dc;
        LocalDate refEnd = spec.maturityDate();
        LocalDate refStart = refEnd.minusYears(1);
        double t = zcbDc.yearFraction(settlementDate, spec.maturityDate(), refStart, refEnd);
        double dirty = spec.faceValue() * Math.pow(base, -t);
        double macDur = t;
        double modDur = t / base;
        double conv = t * (t + 1.0) / (base * base);
        double dv01 = modDur * dirty * 0.0001;
        return new PricingResult(dirty, dirty, 0.0, new Risk(macDur, modDur, conv, dv01), 1, false);
    }

    private PricingResult priceZeroCouponExact(BondSpec spec, LocalDate settlementDate, BigDecimal yield, DayCount dc) {
        MathContext mc = REFERENCE_MC;
        BigDecimal base = BigDecimal.ONE.add(yield, mc);
        if (base.signum() <= 0) {
            throw new IllegalArgumentException("Yield " + yield + " makes (1 + y) <= 0 for zero-coupon bond");
        }
        DayCount zcbDc = (spec.dayCount() == DayCountConvention.ACT_ACT_ICMA) ? com.shoyuj.bond.daycount.ActActICMA.forFrequency(1) : dc;
        LocalDate refEnd = spec.maturityDate();
        LocalDate refStart = refEnd.minusYears(1);
        BigDecimal t = zcbDc.yearFractionDecimal(settlementDate, spec.maturityDate(), refStart, refEnd, mc);
        BigDecimal df = BigDecimalMath.pow(base, t.negate(mc), mc);
        BigDecimal dirty = BigDecimal.valueOf(spec.faceValue()).multiply(df, mc);
        BigDecimal macDur = t;
        BigDecimal modDur = t.divide(base, mc);
        BigDecimal conv = t.multiply(t.add(BigDecimal.ONE, mc), mc).divide(base.multiply(base, mc), mc);
        BigDecimal dv01 = modDur.multiply(dirty, mc).multiply(new BigDecimal("0.0001"), mc);
        return new PricingResult(
                dirty.doubleValue(),
                dirty.doubleValue(),
                0.0,
                new Risk(macDur.doubleValue(), modDur.doubleValue(), conv.doubleValue(), dv01.doubleValue()),
                1,
                false
        );
    }

    private static Risk computeRisk(double dirtyPrice, double macNum, double convNum, double base) {
        if (dirtyPrice <= 0.0) {
            return Risk.ZERO;
        }
        double macDur = macNum / dirtyPrice;
        double modDur = macDur / base;
        double convexity = convNum / (dirtyPrice * base * base);
        double dv01 = modDur * dirtyPrice * 0.0001;
        return new Risk(macDur, modDur, convexity, dv01);
    }

    private static Risk computeRiskExact(
            BigDecimal dirtyPrice,
            BigDecimal macNum,
            BigDecimal convNum,
            BigDecimal base,
            MathContext mc
    ) {
        if (dirtyPrice.signum() <= 0) {
            return Risk.ZERO;
        }
        BigDecimal macDur = macNum.divide(dirtyPrice, mc);
        BigDecimal modDur = macDur.divide(base, mc);
        BigDecimal convexity = convNum.divide(dirtyPrice.multiply(base, mc).multiply(base, mc), mc);
        BigDecimal dv01 = modDur.multiply(dirtyPrice, mc).multiply(new BigDecimal("0.0001"), mc);
        return new Risk(macDur.doubleValue(), modDur.doubleValue(), convexity.doubleValue(), dv01.doubleValue());
    }

    private static void validateInputs(BondSpec spec, LocalDate settlementDate) {
        Objects.requireNonNull(spec, "spec must not be null");
        Objects.requireNonNull(settlementDate, "settlementDate must not be null");
        if (settlementDate.isBefore(spec.issueDate())) {
            throw new IllegalArgumentException(
                    "settlementDate (" + settlementDate + ") cannot precede issueDate (" + spec.issueDate() + ")");
        }
        if (settlementDate.isAfter(spec.maturityDate())) {
            throw new IllegalArgumentException(
                    "settlementDate (" + settlementDate + ") cannot be after maturityDate (" + spec.maturityDate() + ")");
        }
    }

    private CompiledSchedule getCompiledSchedule(BondSpec spec) {
        if (!cacheEnabled) {
            return compileSchedule(spec);
        }
        ScheduleKey key = ScheduleKey.from(spec);
        CompiledSchedule cached = scheduleCache.get(key);
        if (cached != null) {
            return cached;
        }
        if (scheduleCache.size() >= maxCacheEntries) {
            scheduleCache.clear();
        }
        return scheduleCache.computeIfAbsent(key, k -> compileSchedule(spec));
    }

    private static CompiledSchedule compileSchedule(BondSpec spec) {
        DayCount dc = spec.dayCount().dayCount(spec.frequency().periodsPerYear());
        List<CashFlow> flows = ScheduleGenerator.generate(
                spec.issueDate(),
                spec.maturityDate(),
                spec.faceValue(),
                spec.couponRate(),
                spec.frequency(),
                dc,
                spec.calendar(),
                spec.businessDayConvention(),
                spec.principalType()
        );
        return new CompiledSchedule(flows);
    }

    private record ScheduleKey(
            LocalDate issueDate,
            LocalDate maturityDate,
            double faceValue,
            double couponRate,
            Frequency frequency,
            DayCountConvention dayCount,
            String calendarName,
            Set<LocalDate> holidays,
            BusinessDayConvention businessDayConvention,
            PrincipalType principalType
    ) {
        static ScheduleKey from(BondSpec spec) {
            return new ScheduleKey(
                    spec.issueDate(),
                    spec.maturityDate(),
                    spec.faceValue(),
                    spec.couponRate(),
                    spec.frequency(),
                    spec.dayCount(),
                    spec.calendar().name(),
                    spec.calendar().holidays(),
                    spec.businessDayConvention(),
                    spec.principalType()
            );
        }
    }
}
