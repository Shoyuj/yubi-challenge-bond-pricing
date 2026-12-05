package com.shoyuj.bond.bench;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.calendar.HolidayCalendars;
import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.pricing.BondSpec;
import com.shoyuj.bond.pricing.PricingEngine;
import com.shoyuj.bond.pricing.PricingResult;
import com.shoyuj.bond.pricing.YieldSolver;
import com.shoyuj.bond.schedule.Frequency;
import com.shoyuj.bond.schedule.PrincipalType;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

import java.time.LocalDate;
import java.util.concurrent.TimeUnit;

/**
 * JMH microbenchmarks measuring single-bond latency (p50, p99) across weekends-only,
 * India holiday calendar + Modified Following, uncached schedule generation,
 * naive DECIMAL128 baseline, and yield solver.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.SampleTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 2, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 3, time = 2, timeUnit = TimeUnit.SECONDS)
@Fork(value = 1, jvmArgsAppend = {"-Xms512m", "-Xmx512m"})
public class PricingJmhBenchmark {

    private PricingEngine cachedEngine;
    private PricingEngine uncachedEngine;
    private YieldSolver solver;
    private BondSpec bondWeekendsOnly;
    private BondSpec bondIndiaAdjusted;
    private LocalDate settlement;
    private double yield;
    private double cleanPrice;

    @Setup
    public void setup() {
        cachedEngine = new PricingEngine();
        uncachedEngine = PricingEngine.uncached();
        solver = new YieldSolver(cachedEngine);
        bondWeekendsOnly = BondSpec.fixedBullet(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2034, 1, 15),
                100.0,
                0.065,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.ACT_ACT_ICMA
        );
        bondIndiaAdjusted = new BondSpec(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2034, 1, 15),
                100.0,
                0.0718,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_E,
                HolidayCalendars.india(),
                BusinessDayConvention.MODIFIED_FOLLOWING,
                PrincipalType.BULLET
        );
        settlement = LocalDate.of(2024, 4, 15);
        yield = 0.071;
        PricingResult res = cachedEngine.price(bondIndiaAdjusted, settlement, yield);
        cleanPrice = res.cleanPrice();
        cachedEngine.price(bondWeekendsOnly, settlement, yield);
    }

    @Benchmark
    public void fastPathCachedWeekendsOnly(Blackhole bh) {
        bh.consume(cachedEngine.price(bondWeekendsOnly, settlement, yield));
    }

    @Benchmark
    public void fastPathCachedIndiaCalendar(Blackhole bh) {
        bh.consume(cachedEngine.price(bondIndiaAdjusted, settlement, yield));
    }

    @Benchmark
    public void fastPathUncachedIndiaCalendar(Blackhole bh) {
        bh.consume(uncachedEngine.price(bondIndiaAdjusted, settlement, yield));
    }

    @Benchmark
    public void naiveDecimal128Baseline(Blackhole bh) {
        bh.consume(uncachedEngine.priceExact(bondIndiaAdjusted, settlement, yield));
    }

    @Benchmark
    public void yieldSolverCachedIndiaCalendar(Blackhole bh) {
        bh.consume(solver.solveFromCleanPrice(bondIndiaAdjusted, settlement, cleanPrice));
    }
}
