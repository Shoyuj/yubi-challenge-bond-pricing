package com.shoyuj.bond.api;

import com.shoyuj.bond.pricing.PricingEngine;
import com.shoyuj.bond.pricing.YieldSolver;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class BondPricingApplication {

    public static void main(String[] args) {
        SpringApplication.run(BondPricingApplication.class, args);
    }

    @Bean
    public PricingEngine pricingEngine() {
        return new PricingEngine();
    }

    @Bean
    public YieldSolver yieldSolver(PricingEngine pricingEngine) {
        return new YieldSolver(pricingEngine);
    }
}
