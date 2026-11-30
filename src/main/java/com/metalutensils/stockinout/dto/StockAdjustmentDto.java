package com.metalutensils.stockinout.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

public class StockAdjustmentDto {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class StockAdjustmentRequest {
        @NotNull(message = "Product ID is required")
        @JsonAlias({"product_id", "id"})
        private UUID productId;

        @NotNull(message = "Adjustment delta is required")
        @JsonAlias({"quantityDelta", "quantity_delta"})
        private BigDecimal delta;

        @NotBlank(message = "Reason for adjustment is required")
        @JsonAlias({"notes", "reason"})
        private String reason;

        public UUID productId() { return productId; }
        public BigDecimal delta() { return delta; }
        public String reason() { return reason; }
    }
}
