package com.shoyuj.bond.api;

import com.shoyuj.bond.pricing.BondSpec;
import com.shoyuj.bond.pricing.PricingEngine;
import com.shoyuj.bond.pricing.PricingResult;
import com.shoyuj.bond.pricing.YieldSolver;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Thin REST controller delegating all financial computation to the stateless core engine.
 */
@RestController
public class BondPricingController {

    private final PricingEngine engine;
    private final YieldSolver solver;

    public BondPricingController(PricingEngine engine, YieldSolver solver) {
        this.engine = engine;
        this.solver = solver;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "engine", "BondPricingEngine",
                "precisionModes", List.of("double", "DECIMAL128")
        );
    }

    @PostMapping("/price")
    public PriceResponse price(@Valid @RequestBody PriceRequest request) {
        BondSpec spec = request.toBondSpec();
        boolean useExact = Boolean.TRUE.equals(request.exactDecimal());
        PricingResult result = useExact
                ? engine.priceExact(spec, request.settlementDate(), request.yield())
                : engine.price(spec, request.settlementDate(), request.yield());
        return PriceResponse.from(result, request.yield());
    }

    @PostMapping("/price/batch")
    public BatchPriceResponse priceBatch(@Valid @RequestBody BatchPriceRequest request) {
        long start = System.nanoTime();
        List<PriceResponse> results = request.bonds().parallelStream()
                .map(req -> {
                    BondSpec spec = req.toBondSpec();
                    PricingResult res = Boolean.TRUE.equals(req.exactDecimal())
                            ? engine.priceExact(spec, req.settlementDate(), req.yield())
                            : engine.price(spec, req.settlementDate(), req.yield());
                    return PriceResponse.from(res, req.yield());
                })
                .toList();
        long elapsed = System.nanoTime() - start;
        return new BatchPriceResponse(results.size(), elapsed, results);
    }

    @PostMapping("/yield")
    public YieldResponse solveYield(@Valid @RequestBody YieldRequest request) {
        BondSpec spec = request.toBondSpec();
        boolean dirty = Boolean.TRUE.equals(request.dirtyPrice());
        double ytm = dirty
                ? solver.solveFromDirtyPrice(spec, request.settlementDate(), request.targetPrice())
                : solver.solveFromCleanPrice(spec, request.settlementDate(), request.targetPrice());
        PricingResult valuation = engine.price(spec, request.settlementDate(), ytm);
        return new YieldResponse(ytm, PriceResponse.from(valuation, ytm));
    }
}
