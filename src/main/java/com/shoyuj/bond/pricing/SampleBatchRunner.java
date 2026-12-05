package com.shoyuj.bond.pricing;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.calendar.HolidayCalendars;
import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.elasticity.ElasticityModel;
import com.shoyuj.bond.schedule.Frequency;
import com.shoyuj.bond.schedule.PrincipalType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java CLI runner for end-to-end sample evaluation in {@code make run} and Docker.
 * Reads a CSV of bond specifications, prices each on both {@code double} and {@code DECIMAL128} paths,
 * verifies yield round-trip &amp; numerical parity invariants, and prints results.
 */
public final class SampleBatchRunner {

    private SampleBatchRunner() {
    }

    public static void main(String[] args) throws IOException {
        Path csvPath = Path.of(args.length > 0 ? args[0] : "data/sample_bonds.csv");
        if (!Files.exists(csvPath)) {
            throw new IllegalArgumentException("Sample CSV not found: " + csvPath.toAbsolutePath());
        }

        List<String> lines = Files.readAllLines(csvPath, StandardCharsets.UTF_8);
        PricingEngine engine = new PricingEngine();
        YieldSolver solver = new YieldSolver(engine);

        System.out.println("=== Bond Pricing Engine: Sample Evaluation ===");
        System.out.printf(Locale.ROOT,
                "%-12s %-11s %-12s %11s %11s %9s %9s %9s %11s %12s%n",
                "BondID", "Freq", "DayCount", "Clean", "Dirty", "Accrued", "ModDur", "Conv", "SolvedYTM", "ParityErr");

        long t0 = System.nanoTime();
        int count = 0;
        double maxParityErr = 0.0;
        double maxRoundTripErr = 0.0;

        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] c = line.split(",");
            String id = c[0].trim();
            LocalDate issue = LocalDate.parse(c[1].trim());
            LocalDate mat = LocalDate.parse(c[2].trim());
            LocalDate settle = LocalDate.parse(c[3].trim());
            double face = Double.parseDouble(c[4].trim());
            double coupon = Double.parseDouble(c[5].trim());
            double yld = Double.parseDouble(c[6].trim());
            Frequency freq = Frequency.fromCode(c[7].trim());
            DayCountConvention dc = DayCountConvention.fromCode(c[8].trim());
            String calCode = c.length > 9 ? c[9].trim() : "WEEKENDS_ONLY";
            BusinessDayConvention bdc = c.length > 10 ? BusinessDayConvention.fromCode(c[10].trim()) : BusinessDayConvention.UNADJUSTED;
            PrincipalType pType = (freq == Frequency.ZERO_COUPON) ? PrincipalType.ZERO_COUPON : PrincipalType.BULLET;

            BondSpec spec = new BondSpec(
                    issue, mat, face, coupon, freq, dc, HolidayCalendars.of(calCode), bdc, pType);

            PricingResult fast = engine.price(spec, settle, yld);
            PricingResult exact = engine.priceExact(spec, settle, yld);
            double parityErr = Math.abs(fast.cleanPrice() - exact.cleanPrice()) / Math.max(1.0, Math.abs(exact.cleanPrice()));
            maxParityErr = Math.max(maxParityErr, parityErr);

            double solvedYtm = fast.settledAtMaturity() ? yld : solver.solveFromCleanPrice(spec, settle, fast.cleanPrice());
            double rtErr = fast.settledAtMaturity() ? 0.0 : Math.abs(solvedYtm - yld);
            maxRoundTripErr = Math.max(maxRoundTripErr, rtErr);

            double elast = ElasticityModel.priceElasticityToYield(fast.risk().modifiedDuration(), yld);
            if (!Double.isFinite(elast)) {
                throw new IllegalStateException("Non-finite elasticity for " + id);
            }

            System.out.printf(Locale.ROOT,
                    "%-12s %-11s %-12s %11.6f %11.6f %9.6f %9.4f %9.4f %11.8f %12.3e%n",
                    id, freq.name(), dc.dayCount().code(),
                    fast.cleanPrice(), fast.dirtyPrice(), fast.accruedInterest(),
                    fast.risk().modifiedDuration(), fast.risk().convexity(),
                    solvedYtm, parityErr);
            count++;
        }

        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        System.out.printf(Locale.ROOT,
                "Evaluated %d bonds in %d ms | Max double/DECIMAL128 rel err: %.3e | Max YTM round-trip err: %.3e%n",
                count, elapsedMs, maxParityErr, maxRoundTripErr);
    }
}
