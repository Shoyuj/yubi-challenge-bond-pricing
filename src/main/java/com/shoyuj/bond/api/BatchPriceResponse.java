package com.shoyuj.bond.api;

import java.util.List;

public record BatchPriceResponse(
        int total,
        int succeeded,
        int failed,
        long elapsedNanos,
        List<BatchItemResult> results
) {
}
