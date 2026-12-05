package com.shoyuj.bond.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record BatchPriceRequest(
        @NotEmpty(message = "bonds list must not be empty")
        List<@Valid PriceRequest> bonds
) {
}
