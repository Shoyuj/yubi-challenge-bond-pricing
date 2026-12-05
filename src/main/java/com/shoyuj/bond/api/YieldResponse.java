package com.shoyuj.bond.api;

import java.util.List;

public record YieldResponse(
        double yieldToMaturity,
        PriceResponse valuation
) {
}
