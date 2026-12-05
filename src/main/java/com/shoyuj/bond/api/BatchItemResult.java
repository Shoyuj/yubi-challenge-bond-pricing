package com.shoyuj.bond.api;

public record BatchItemResult(
        int index,
        boolean success,
        PriceResponse valuation,
        String error
) {
    public static BatchItemResult ok(int index, PriceResponse valuation) {
        return new BatchItemResult(index, true, valuation, null);
    }

    public static BatchItemResult failed(int index, String error) {
        return new BatchItemResult(index, false, null, error);
    }
}
