package com.shoyuj.bond.api;

import com.shoyuj.bond.pricing.BondSpec;
import com.shoyuj.bond.pricing.PricingEngine;
import com.shoyuj.bond.pricing.PricingResult;
import com.shoyuj.bond.pricing.YieldSolver;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Thin REST controller delegating all financial computation to the stateless core engine.
 */
@RestController
public class BondPricingController {

    private final PricingEngine engine;
    private final YieldSolver solver;
    private final Validator validator;

    public BondPricingController(PricingEngine engine, YieldSolver solver, Validator validator) {
        this.engine = engine;
        this.solver = solver;
        this.validator = validator;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "engine", "BondPricingEngine",
                "precisionModes", List.of("double", "DECIMAL128"),
                "maxBatchSize", BatchPriceRequest.MAX_BATCH_SIZE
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
        List<PriceRequest> bonds = request.bonds();
        List<BatchItemResult> results = IntStream.range(0, bonds.size())
                .parallel()
                .mapToObj(idx -> priceBatchItem(idx, bonds.get(idx)))
                .toList();
        long elapsed = System.nanoTime() - start;
        int succeeded = (int) results.stream().filter(BatchItemResult::success).count();
        int failed = results.size() - succeeded;
        return new BatchPriceResponse(results.size(), succeeded, failed, elapsed, results);
    }

    private BatchItemResult priceBatchItem(int index, PriceRequest req) {
        if (req == null) {
            return BatchItemResult.failed(index, "Item must not be null");
        }
        Set<ConstraintViolation<PriceRequest>> violations = validator.validate(req);
        if (!violations.isEmpty()) {
            String msg = violations.stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; "));
            return BatchItemResult.failed(index, msg);
        }
        try {
            BondSpec spec = req.toBondSpec();
            PricingResult res = Boolean.TRUE.equals(req.exactDecimal())
                    ? engine.priceExact(spec, req.settlementDate(), req.yield())
                    : engine.price(spec, req.settlementDate(), req.yield());
            return BatchItemResult.ok(index, PriceResponse.from(res, req.yield()));
        } catch (IllegalArgumentException ex) {
            return BatchItemResult.failed(index, ex.getMessage());
        }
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
