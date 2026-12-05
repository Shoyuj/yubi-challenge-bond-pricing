package com.shoyuj.bond.elasticity;

import com.shoyuj.bond.daycount.DayCountConvention;
import com.shoyuj.bond.pricing.BondSpec;
import com.shoyuj.bond.pricing.PricingEngine;
import com.shoyuj.bond.pricing.PricingResult;
import com.shoyuj.bond.schedule.Frequency;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ElasticityModelTest {

    @Test
    void analyticYieldElasticityMatchesFiniteDifference() {
        PricingEngine engine = new PricingEngine();
        BondSpec spec = BondSpec.fixedBullet(
                LocalDate.of(2024, 1, 15),
                LocalDate.of(2034, 1, 15),
                100.0,
                0.06,
                Frequency.SEMI_ANNUAL,
                DayCountConvention.ACT_ACT_ICMA
        );
        LocalDate settle = LocalDate.of(2024, 4, 15);
        double y = 0.07;

        double analytic = ElasticityModel.priceElasticityToYield(engine, spec, settle, y);

        double dy = 1e-6;
        PricingResult p0 = engine.price(spec, settle, y);
        PricingResult pUp = engine.price(spec, settle, y + dy);
        double fd = ((pUp.dirtyPrice() - p0.dirtyPrice()) / p0.dirtyPrice()) / (dy / y);

        assertThat(analytic).isCloseTo(fd, within(1e-4));
        assertThat(analytic).isNegative();
    }

    @Test
    void empiricalDemandElasticityRecoversKnownSyntheticSlope() {
        // Synthetic constant-elasticity data: Q = 5000 * P^(-1.75) * exp(noise)
        double trueA = Math.log(5000.0);
        double trueB = -1.75;
        int n = 40;
        double[] prices = new double[n];
        double[] quantities = new double[n];
        Random rng = new Random(12345L);
        for (int i = 0; i < n; i++) {
            double p = 85.0 + i * 0.8;
            double noise = rng.nextGaussian() * 0.005;
            prices[i] = p;
            quantities[i] = Math.exp(trueA + trueB * Math.log(p) + noise);
        }

        ElasticityModel.DemandElasticityFit fit = ElasticityModel.fitDemandElasticity(prices, quantities);
        assertThat(fit.elasticity()).isCloseTo(trueB, within(0.02));
        assertThat(fit.intercept()).isCloseTo(trueA, within(0.1));
        assertThat(fit.rSquared()).isGreaterThan(0.99);
        assertThat(fit.sampleCount()).isEqualTo(n);
    }

    @Test
    void demandElasticityValidatesInputs() {
        assertThatThrownBy(() -> ElasticityModel.fitDemandElasticity(new double[]{100.0, 100.0}, new double[]{10.0, 20.0}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("zero variance");
        assertThatThrownBy(() -> ElasticityModel.fitDemandElasticity(new double[]{-1.0, 2.0}, new double[]{10.0, 20.0}))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
