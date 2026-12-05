package com.shoyuj.bond.bench;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.calendar.HolidayCalendar;
import com.shoyuj.bond.calendar.HolidayCalendars;
import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.pricing.BondSpec;
import com.shoyuj.bond.pricing.PricingEngine;
import com.shoyuj.bond.pricing.PricingResult;
import com.shoyuj.bond.schedule.Frequency;
import com.shoyuj.bond.schedule.PrincipalType;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Throughput harness evaluating 1,000,000 bond valuations across 1, 4, and 8 threads
 * with real holiday calendars, an uncached DECIMAL128 baseline, and a 20,000-distinct-bond
 * cache-overflow stress test verifying smooth LRU eviction (no clear() cliff).
 */
public final class BatchThroughputHarness {

    private static final int WARM_UNIVERSE = 2_000;
    private static final int OVERFLOW_UNIVERSE = 20_000;
    private static final int TOTAL_BONDS = 1_000_000;
    private static final int BASELINE_SAMPLE = 50_000;

    private BatchThroughputHarness() {
    }

    public static void main(String[] args) throws Exception {
        printEnvironment();

        PortfolioDataset warmSet = buildDataset(WARM_UNIVERSE, 2026L);
        PortfolioDataset overflowSet = buildDataset(OVERFLOW_UNIVERSE, 2027L);

        PricingEngine cachedEngine = new PricingEngine();
        PricingEngine uncachedEngine = PricingEngine.uncached();

        // Warmup JIT and schedule cache
        double sink = 0.0;
        for (int i = 0; i < 40_000; i++) {
            int idx = i % WARM_UNIVERSE;
            PricingResult r = cachedEngine.price(warmSet.specs[idx], warmSet.settles[idx], warmSet.yields[idx]);
            sink += r.cleanPrice();
        }
        for (int i = 0; i < 2_000; i++) {
            int idx = i % WARM_UNIVERSE;
            sink += uncachedEngine.priceExact(warmSet.specs[idx], warmSet.settles[idx], warmSet.yields[idx]).cleanPrice();
        }

        // 1. Naive BigDecimal (DECIMAL128) uncached baseline on 1 thread
        long tBase0 = System.nanoTime();
        for (int i = 0; i < BASELINE_SAMPLE; i++) {
            int idx = i % WARM_UNIVERSE;
            sink += uncachedEngine.priceExact(warmSet.specs[idx], warmSet.settles[idx], warmSet.yields[idx]).cleanPrice();
        }
        long baseNanos = System.nanoTime() - tBase0;
        double baseThroughput = BASELINE_SAMPLE / (baseNanos / 1e9);
        System.out.printf(Locale.ROOT,
                "Baseline (uncached DECIMAL128, 1 thread, %,d bonds): %.2f ms | %,.0f bonds/sec%n",
                BASELINE_SAMPLE, baseNanos / 1e6, baseThroughput);

        // 2. Fast double path (uncached) on 1 thread
        long tUncached0 = System.nanoTime();
        for (int i = 0; i < 200_000; i++) {
            int idx = i % WARM_UNIVERSE;
            sink += uncachedEngine.price(warmSet.specs[idx], warmSet.settles[idx], warmSet.yields[idx]).cleanPrice();
        }
        long uncachedNanos = System.nanoTime() - tUncached0;
        double uncachedThroughput = 200_000 / (uncachedNanos / 1e9);
        System.out.printf(Locale.ROOT,
                "Fast double (uncached schedule, 1 thread, 200,000 bonds): %.2f ms | %,.0f bonds/sec (%.1fx vs baseline)%n",
                uncachedNanos / 1e6, uncachedThroughput, uncachedThroughput / baseThroughput);

        // 3. Fast double path (cached, 2,000 distinct bonds) at 1, 4, 8 threads
        for (int threads : new int[]{1, 4, 8}) {
            long elapsedNanos = runParallel(cachedEngine, warmSet, TOTAL_BONDS, threads);
            double throughput = TOTAL_BONDS / (elapsedNanos / 1e9);
            System.out.printf(Locale.ROOT,
                    "Fast double (LRU cached, 2k distinct, %d thread%s, %,d bonds): %.2f ms | %,.0f bonds/sec (%.1fx vs baseline)%n",
                    threads, threads == 1 ? "" : "s", TOTAL_BONDS, elapsedNanos / 1e6, throughput, throughput / baseThroughput);
        }

        // 4. Cache overflow check: 16,000 distinct vs 20,000 distinct (cache cap 16,384)
        PricingEngine overflowEngine16k = new PricingEngine();
        PortfolioDataset set16k = buildDataset(16_000, 3001L);
        long t16k = runParallel(overflowEngine16k, set16k, 200_000, 1);

        PricingEngine overflowEngine20k = new PricingEngine();
        long t20k = runParallel(overflowEngine20k, overflowSet, 200_000, 1);
        System.out.printf(Locale.ROOT,
                "Cache-pressure check (1 thread, 200k calls): 16k distinct = %.1f ns/call | 20k distinct = %.1f ns/call%n",
                (double) t16k / 200_000, (double) t20k / 200_000);

        if (sink == Double.NEGATIVE_INFINITY) {
            System.out.println(sink);
        }
    }

    private static PortfolioDataset buildDataset(int count, long seed) {
        BondSpec[] specs = new BondSpec[count];
        LocalDate[] settles = new LocalDate[count];
        double[] yields = new double[count];

        Random rng = new Random(seed);
        DayCountConvention[] dcs = DayCountConvention.values();
        Frequency[] freqs = {Frequency.ANNUAL, Frequency.SEMI_ANNUAL, Frequency.QUARTERLY, Frequency.MONTHLY};
        HolidayCalendar[] cals = {HolidayCalendars.india(), HolidayCalendars.us(), HolidayCalendars.weekendsOnly()};
        BusinessDayConvention[] bdcs = {
                BusinessDayConvention.MODIFIED_FOLLOWING,
                BusinessDayConvention.FOLLOWING,
                BusinessDayConvention.UNADJUSTED
        };

        for (int i = 0; i < count; i++) {
            LocalDate issue = LocalDate.of(2020 + (i % 5), 1 + (i % 12), 1 + (i % 27));
            int tenor = 2 + (i % 29);
            LocalDate mat = issue.plusYears(tenor);
            Frequency freq = freqs[i % freqs.length];
            DayCountConvention dc = dcs[i % dcs.length];
            HolidayCalendar cal = cals[i % cals.length];
            BusinessDayConvention bdc = bdcs[i % bdcs.length];
            double coupon = 0.02 + rng.nextDouble() * 0.09;
            specs[i] = new BondSpec(issue, mat, 100.0, coupon, freq, dc, cal, bdc, PrincipalType.BULLET);
            settles[i] = issue.plusDays(15 + rng.nextInt(300));
            yields[i] = -0.01 + rng.nextDouble() * 0.13;
        }
        return new PortfolioDataset(specs, settles, yields);
    }

    private static long runParallel(
            PricingEngine engine,
            PortfolioDataset ds,
            int totalBonds,
            int threads
    ) throws Exception {
        int universe = ds.specs.length;
        if (threads == 1) {
            long start = System.nanoTime();
            double sum = 0.0;
            for (int i = 0; i < totalBonds; i++) {
                int idx = i % universe;
                sum += engine.price(ds.specs[idx], ds.settles[idx], ds.yields[idx]).cleanPrice();
            }
            if (Double.isNaN(sum)) {
                throw new IllegalStateException();
            }
            return System.nanoTime() - start;
        }

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            int chunk = totalBonds / threads;
            List<Callable<Double>> tasks = new ArrayList<>(threads);
            for (int t = 0; t < threads; t++) {
                int from = t * chunk;
                int to = (t == threads - 1) ? totalBonds : from + chunk;
                tasks.add(() -> {
                    double local = 0.0;
                    for (int i = from; i < to; i++) {
                        int idx = i % universe;
                        local += engine.price(ds.specs[idx], ds.settles[idx], ds.yields[idx]).cleanPrice();
                    }
                    return local;
                });
            }
            long start = System.nanoTime();
            List<Future<Double>> futures = pool.invokeAll(tasks);
            for (Future<Double> f : futures) {
                f.get();
            }
            return System.nanoTime() - start;
        } finally {
            pool.shutdownNow();
        }
    }

    private static void printEnvironment() {
        String cpu = readCpuModel();
        int cores = Runtime.getRuntime().availableProcessors();
        String jvm = System.getProperty("java.vm.name") + " " + System.getProperty("java.version");
        List<String> vmArgs = ManagementFactory.getRuntimeMXBean().getInputArguments();
        System.out.println("=== Benchmark Environment ===");
        System.out.println("CPU: " + cpu + " (" + cores + " logical cores)");
        System.out.println("JVM: " + jvm);
        System.out.println("VM Flags: " + vmArgs);
        System.out.println("Dataset: 2,000 distinct bonds (IN/US/Weekends calendars x 4 freqs x 6 day-counts x 2y-30y tenors), 1,000,000 valuations");
        System.out.println("-----------------------------");
    }

    private static String readCpuModel() {
        try {
            Process p = new ProcessBuilder("sysctl", "-n", "machdep.cpu.brand_string").start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line = br.readLine();
                if (line != null && !line.isBlank()) {
                    return line.trim();
                }
            }
        } catch (Exception ignored) {
        }
        return System.getProperty("os.arch");
    }

    private record PortfolioDataset(BondSpec[] specs, LocalDate[] settles, double[] yields) {
    }
}
