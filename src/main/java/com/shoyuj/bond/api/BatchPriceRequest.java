package com.shoyuj.bond.api;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record BatchPriceRequest(
        @NotEmpty(message = "bonds list must not be empty")
        @Size(max = MAX_BATCH_SIZE, message = "Batch size must not exceed " + MAX_BATCH_SIZE + " bonds")
        List<PriceRequest> bonds
) {
    public static final int MAX_BATCH_SIZE = 10_000;
}
