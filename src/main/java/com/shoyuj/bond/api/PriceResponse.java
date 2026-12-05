package com.shoyuj.bond.api;

import com.shoyuj.bond.elasticity.ElasticityModel;
import com.shoyuj.bond.pricing.PricingResult;

public record PriceResponse(
        double cleanPrice,
        double dirtyPrice,
        double accruedInterest,
        double macaulayDuration,
        double modifiedDuration,
        double convexity,
        double dv01,
        double priceElasticityToYield,
        int remainingCashFlows,
        boolean settledAtMaturity
) {
    public static PriceResponse from(PricingResult res, double yield) {
        return new PriceResponse(
                res.cleanPrice(),
                res.dirtyPrice(),
                res.accruedInterest(),
                res.risk().macaulayDuration(),
                res.risk().modifiedDuration(),
                res.risk().convexity(),
                res.risk().dv01(),
                ElasticityModel.priceElasticityToYield(res.risk().modifiedDuration(), yield),
                res.remainingCashFlows(),
                res.settledAtMaturity()
        );
    }
}
