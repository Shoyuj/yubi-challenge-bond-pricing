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
    void matchesStreetAndQuantLibGoldenDatasetAcrossAll500VariedBonds() throws Exception {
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

        double maxStreetCleanRelErr = 0.0;
        double maxStreetDirtyRelErr = 0.0;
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

            double streetClean = Double.parseDouble(cols[15]);
            double streetDirty = Double.parseDouble(cols[16]);
            double streetMacDur = Double.parseDouble(cols[17]);
            double streetModDur = Double.parseDouble(cols[18]);
            double streetConv = Double.parseDouble(cols[19]);

            BondSpec spec = BondSpec.fixedBullet(issue, mat, face, coupon, freq, dc);
            PricingResult res = engine.price(spec, settle, yld);

            // 1. Strict 1e-9 parity across ALL 500 bonds against the independent street oracle
            double accruedErr = Math.abs(res.accruedInterest() - qlAccrued);
            maxAccruedAbsErr = Math.max(maxAccruedAbsErr, accruedErr);
            assertThat(accruedErr)
                    .as("Row %d (%s %s) accrued mismatch", id, freq, dc)
                    .isLessThan(1e-8 * (face / 100.0));

            double streetCleanRelErr = Math.abs(res.cleanPrice() - streetClean) / Math.max(1.0, Math.abs(streetClean));
            double streetDirtyRelErr = Math.abs(res.dirtyPrice() - streetDirty) / Math.max(1.0, Math.abs(streetDirty));
            maxStreetCleanRelErr = Math.max(maxStreetCleanRelErr, streetCleanRelErr);
            maxStreetDirtyRelErr = Math.max(maxStreetDirtyRelErr, streetDirtyRelErr);

            assertThat(streetCleanRelErr)
                    .as("Row %d (%s %s) street clean mismatch: ours=%.12f oracle=%.12f",
                            id, freq, dc, res.cleanPrice(), streetClean)
                    .isLessThan(1e-9);
            assertThat(streetDirtyRelErr)
                    .as("Row %d (%s %s) street dirty mismatch: ours=%.12f oracle=%.12f",
                            id, freq, dc, res.dirtyPrice(), streetDirty)
                    .isLessThan(1e-9);
            assertThat(Math.abs(res.risk().macaulayDuration() - streetMacDur))
                    .as("Row %d (%s %s) street MacDur mismatch", id, freq, dc)
                    .isLessThan(1e-8);
            assertThat(Math.abs(res.risk().modifiedDuration() - streetModDur))
                    .as("Row %d (%s %s) street ModDur mismatch", id, freq, dc)
                    .isLessThan(1e-8);
            assertThat(Math.abs(res.risk().convexity() - streetConv))
                    .as("Row %d (%s %s) street Convexity mismatch", id, freq, dc)
                    .isLessThan(1e-7);

            // 2. Exact parity with QuantLib continuous-year-fraction yield where conventions coincide
            boolean noFebEomOrStubDistortion =
                    issue.getDayOfMonth() <= 27
                            && mat.getDayOfMonth() <= 27
                            && issue.getDayOfMonth() == mat.getDayOfMonth()
                            && issue.getMonthValue() == mat.getMonthValue()
                            && !(dc == DayCountConvention.THIRTY_360_US
                                && (settle.getDayOfMonth() == 31
                                    || (settle.getMonthValue() == 2 && settle.getDayOfMonth() == settle.lengthOfMonth())));
            boolean exactQlParity =
                    freq == Frequency.ZERO_COUPON
                            || dc == DayCountConvention.ACT_ACT_ICMA
                            || ((dc == DayCountConvention.THIRTY_360_E || dc == DayCountConvention.THIRTY_360_US)
                                && noFebEomOrStubDistortion);

            if (exactQlParity) {
                double qlCleanRelErr = Math.abs(res.cleanPrice() - qlClean) / Math.max(1.0, Math.abs(qlClean));
                double qlDirtyRelErr = Math.abs(res.dirtyPrice() - qlDirty) / Math.max(1.0, Math.abs(qlDirty));
                assertThat(qlCleanRelErr).as("Row %d QL clean mismatch", id).isLessThan(1e-7);
                assertThat(qlDirtyRelErr).as("Row %d QL dirty mismatch", id).isLessThan(1e-7);
                assertThat(Math.abs(res.risk().macaulayDuration() - qlMacDur)).isLessThan(1e-6);
                assertThat(Math.abs(res.risk().modifiedDuration() - qlModDur)).isLessThan(1e-6);
                assertThat(Math.abs(res.risk().convexity() - qlConv)).isLessThan(1e-5);
            }

            // 3. Yield solver round-trip across all 500 bonds
            double solvedY = solver.solveFromCleanPrice(spec, settle, res.cleanPrice());
            assertThat(Math.abs(solvedY - yld))
                    .as("Row %d yield round-trip failed", id)
                    .isLessThan(1e-10);
        }

        assertThat(maxAccruedAbsErr).isLessThan(1e-8);
        assertThat(maxStreetCleanRelErr).isLessThan(1e-9);
        assertThat(maxStreetDirtyRelErr).isLessThan(1e-9);
    }
}
