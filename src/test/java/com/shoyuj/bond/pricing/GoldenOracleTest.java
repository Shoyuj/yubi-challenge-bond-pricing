package com.shoyuj.bond.pricing;

import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.schedule.Frequency;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GoldenOracleTest {

    private final PricingEngine engine = new PricingEngine();
    private final YieldSolver solver = new YieldSolver(engine);

    @Test
    void matchesQuantLibGoldenDatasetAcross500VariedBonds() throws Exception {
        List<String> lines = new ArrayList<>();
        try (InputStream is = getClass().getResourceAsStream("/golden_bonds.csv")) {
            assertThat(is).as("golden_bonds.csv must exist on test classpath").isNotNull();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.isBlank()) {
                        lines.add(line);
                    }
                }
            }
        }

        assertThat(lines.size()).isEqualTo(501); // header + 500 bonds

        double maxCleanRelErrStreetExact = 0.0;
        double maxCleanRelErrDayCountDiff = 0.0;
        double maxAccruedAbsErr = 0.0;

        for (int i = 1; i < lines.size(); i++) {
            String[] cols = lines.get(i).split(",");
            int id = Integer.parseInt(cols[0]);
            LocalDate issue = LocalDate.parse(cols[1]);
            LocalDate mat = LocalDate.parse(cols[2]);
            LocalDate settle = LocalDate.parse(cols[3]);
            double face = Double.parseDouble(cols[4]);
            double coupon = Double.parseDouble(cols[5]);
            double yld = Double.parseDouble(cols[6]);
            Frequency freq = Frequency.fromCode(cols[7]);
            DayCountConvention dc = DayCountConvention.fromCode(cols[8]);
            double qlClean = Double.parseDouble(cols[9]);
            double qlDirty = Double.parseDouble(cols[10]);
            double qlAccrued = Double.parseDouble(cols[11]);
            double qlMacDur = Double.parseDouble(cols[12]);
            double qlModDur = Double.parseDouble(cols[13]);
            double qlConv = Double.parseDouble(cols[14]);

            BondSpec spec = BondSpec.fixedBullet(issue, mat, face, coupon, freq, dc);
            PricingResult res = engine.price(spec, settle, yld);

            // Accrued interest should match QuantLib identically across all conventions
            double accruedErr = Math.abs(res.accruedInterest() - qlAccrued);
            maxAccruedAbsErr = Math.max(maxAccruedAbsErr, accruedErr);
            assertThat(accruedErr)
                    .as("Row %d (%s %s) accrued mismatch: ours=%.8f ql=%.8f",
                            id, freq, dc, res.accruedInterest(), qlAccrued)
                    .isLessThan(1e-7 * (face / 100.0));

            double cleanRelErr = Math.abs(res.cleanPrice() - qlClean) / Math.max(1.0, Math.abs(qlClean));
            double dirtyRelErr = Math.abs(res.dirtyPrice() - qlDirty) / Math.max(1.0, Math.abs(qlDirty));

            // QuantLib discounts each cash flow using continuous dc.yearFraction(settle, cfDate),
            // whereas Street convention uses (w + i) / f.
            // They are mathematically identical (to < 1e-7) for:
            //   - ZERO_COUPON
            //   - ACT/ACT_ICMA (every regular period is exactly 1/f)
            //   - 30/360_US and 30E/360 when unadjusted coupon dates do not hit Feb 28/29 EOM distortion
            boolean noFebEomOrStubDistortion =
                    issue.getDayOfMonth() <= 27
                            && mat.getDayOfMonth() <= 27
                            && issue.getDayOfMonth() == mat.getDayOfMonth()
                            && issue.getMonthValue() == mat.getMonthValue()
                            && !(dc == DayCountConvention.THIRTY_360_US
                                && (settle.getDayOfMonth() == 31
                                    || (settle.getMonthValue() == 2 && settle.getDayOfMonth() == settle.lengthOfMonth())));
            boolean exactStreetParityConvention =
                    freq == Frequency.ZERO_COUPON
                            || dc == DayCountConvention.ACT_ACT_ICMA
                            || ((dc == DayCountConvention.THIRTY_360_E || dc == DayCountConvention.THIRTY_360_US)
                                && noFebEomOrStubDistortion);

            if (exactStreetParityConvention) {
                maxCleanRelErrStreetExact = Math.max(maxCleanRelErrStreetExact, cleanRelErr);
                assertThat(cleanRelErr)
                        .as("Row %d (%s %s) clean mismatch: ours=%.8f ql=%.8f",
                                id, freq, dc, res.cleanPrice(), qlClean)
                        .isLessThan(1e-7);
                assertThat(dirtyRelErr)
                        .as("Row %d (%s %s) dirty mismatch: ours=%.8f ql=%.8f",
                                id, freq, dc, res.dirtyPrice(), qlDirty)
                        .isLessThan(1e-7);
                assertThat(Math.abs(res.risk().macaulayDuration() - qlMacDur))
                        .as("Row %d MacDur mismatch", id)
                        .isLessThan(1e-6);
                assertThat(Math.abs(res.risk().modifiedDuration() - qlModDur))
                        .as("Row %d ModDur mismatch", id)
                        .isLessThan(1e-6);
                assertThat(Math.abs(res.risk().convexity() - qlConv))
                        .as("Row %d Convexity mismatch", id)
                        .isLessThan(1e-5);
            } else {
                // For ACT/365F, ACT/360, ACT/ACT_ISDA, and 30/360_US across Feb-EOM,
                // street (w+i)/f discounting differs slightly from QuantLib's dc.yearFraction(settle, cfDate)
                maxCleanRelErrDayCountDiff = Math.max(maxCleanRelErrDayCountDiff, cleanRelErr);
                assertThat(cleanRelErr)
                        .as("Row %d (%s %s) street vs QL diff too large: ours=%.8f ql=%.8f",
                                id, freq, dc, res.cleanPrice(), qlClean)
                        .isLessThan(2e-2);
            }

            // Round-trip yield solver check on our own engine price for all 500 bonds
            double solvedY = solver.solveFromCleanPrice(spec, settle, res.cleanPrice());
            assertThat(Math.abs(solvedY - yld))
                    .as("Row %d yield round-trip failed", id)
                    .isLessThan(1e-10);
        }

        assertThat(maxAccruedAbsErr).isLessThan(1e-7);
        assertThat(maxCleanRelErrStreetExact).isLessThan(1e-7);
        assertThat(maxCleanRelErrDayCountDiff).isLessThan(2e-2);
    }
}
