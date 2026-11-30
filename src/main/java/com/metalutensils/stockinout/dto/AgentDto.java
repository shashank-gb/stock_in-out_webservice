package com.metalutensils.stockinout.dto;

import com.metalutensils.stockinout.entity.UnitType;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public class AgentDto {

    @lombok.Data
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    @lombok.Builder
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public static class ChatRequest {
        @NotBlank(message = "Message cannot be empty")
        private String message;

        public String message() { return message; }
    }

    public record ProfitAndLossReport(
            String startDate,
            String endDate,
            String materialName,
            BigDecimal totalSales,
            BigDecimal totalPurchases,
            BigDecimal costOfGoodsSold,
            BigDecimal grossProfit,
            String currency
    ) {}

    public record LowStockProductDto(
            UUID productId,
            String sku,
            String name,
            String materialName,
            String brandName,
            BigDecimal currentStock,
            BigDecimal minStockAlert,
            UnitType unitType,
            BigDecimal deficit
    ) {}

    public record MaterialValuationDto(
            String materialName,
            Long productCount,
            BigDecimal totalQuantity,
            BigDecimal totalCostValue,
            BigDecimal totalRetailValue,
            BigDecimal potentialProfit
    ) {}

    public record TopSellingProductDto(
            UUID productId,
            String sku,
            String name,
            String unitType,
            BigDecimal totalQuantity,
            BigDecimal totalRevenue,
            BigDecimal totalProfit
    ) {}
}
