package com.shoyuj.bond.bench;

import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.pricing.BondSpec;
import com.shoyuj.bond.pricing.PricingEngine;
import com.shoyuj.bond.pricing.PricingResult;
import com.shoyuj.bond.pricing.YieldSolver;
import com.shoyuj.bond.schedule.Frequency;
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
 * JMH microbenchmarks measuring single-bond latency (p50, p99) across fast-path,
 * uncached schedule generation, naive DECIMAL128 baseline, and yield solver.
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
    private BondSpec bond10Y;
    private LocalDate settlement;
    private double yield;
    private double cleanPrice;

    @Setup
    public void setup() {
        cachedEngine = new PricingEngine();
        uncachedEngine = PricingEngine.uncached();
        solver = new YieldSolver(cachedEngine);
        bond10Y = BondSpec.fixedBullet(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2034, 1, 15),
                100.0,
                0.065,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.ACT_ACT_ICMA
        );
        settlement = LocalDate.of(2024, 4, 15);
        yield = 0.071;
        // Warm cache once for cached benchmark
        PricingResult res = cachedEngine.price(bond10Y, settlement, yield);
        cleanPrice = res.cleanPrice();
    }

    @Benchmark
    public void fastPathCached(Blackhole bh) {
        bh.consume(cachedEngine.price(bond10Y, settlement, yield));
    }

    @Benchmark
    public void fastPathUncached(Blackhole bh) {
        bh.consume(uncachedEngine.price(bond10Y, settlement, yield));
    }

    @Benchmark
    public void naiveDecimal128Baseline(Blackhole bh) {
        bh.consume(uncachedEngine.priceExact(bond10Y, settlement, yield));
    }

    @Benchmark
    public void yieldSolverCached(Blackhole bh) {
        bh.consume(solver.solveFromCleanPrice(bond10Y, settlement, cleanPrice));
    }
}
