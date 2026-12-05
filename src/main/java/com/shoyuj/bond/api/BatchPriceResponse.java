package com.shoyuj.bond.api;

import java.util.List;

public record BatchPriceResponse(
        int count,
        long elapsedNanos,
        List<PriceResponse> results
) {
}
