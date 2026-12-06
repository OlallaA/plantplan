package com.olalla.plantplan.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record SeedStockQuantityRequest(
        @NotNull @PositiveOrZero Long expectedQuantity,
        @NotNull @PositiveOrZero Integer quantity
) {
}
