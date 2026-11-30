package com.metalutensils.stockinout.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.metalutensils.stockinout.entity.TransactionType;
import com.metalutensils.stockinout.entity.UnitType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class TransactionDto {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TransactionItemRequest {
        @NotNull(message = "Product ID is required")
        @JsonAlias({"product_id", "id"})
        private UUID productId;

        @NotNull(message = "Quantity is required")
        @DecimalMin(value = "0.001", message = "Quantity must be greater than zero")
        private BigDecimal quantity;

        @DecimalMin(value = "0.0", message = "Unit price must be non-negative")
        @JsonAlias({"unit_price", "price"})
        private BigDecimal unitPrice;

        public UUID productId() { return productId; }
        public BigDecimal quantity() { return quantity; }
        public BigDecimal unitPrice() { return unitPrice; }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CreateTransactionRequest {
        @NotNull(message = "Transaction type is required (SALE, PURCHASE, ADJUSTMENT)")
        @JsonAlias({"transaction_type", "type"})
        private TransactionType type;

        @JsonAlias("reference_no")
        private String referenceNo;

        @JsonAlias("party_name")
        private String partyName;

        @JsonAlias({"reason", "notes"})
        private String notes;

        @JsonAlias("transaction_date")
        private OffsetDateTime transactionDate;

        @NotEmpty(message = "Transaction must have at least one item")
        @Valid
        private List<TransactionItemRequest> items;

        public TransactionType type() { return type; }
        public String referenceNo() { return referenceNo; }
        public String partyName() { return partyName; }
        public String notes() { return notes; }
        public OffsetDateTime transactionDate() { return transactionDate; }
        public List<TransactionItemRequest> items() { return items; }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class UpdateTransactionRequest {
        @JsonAlias({"transaction_type", "type"})
        private TransactionType type;

        @JsonAlias("reference_no")
        private String referenceNo;

        @JsonAlias("party_name")
        private String partyName;

        @JsonAlias({"reason", "notes"})
        private String notes;

        @JsonAlias("transaction_date")
        private OffsetDateTime transactionDate;

        @Valid
        private List<TransactionItemRequest> items;

        public TransactionType type() { return type; }
        public String referenceNo() { return referenceNo; }
        public String partyName() { return partyName; }
        public String notes() { return notes; }
        public OffsetDateTime transactionDate() { return transactionDate; }
        public List<TransactionItemRequest> items() { return items; }
    }

    public record TransactionItemResponseDto(
            UUID id,
            UUID productId,
            String productName,
            UnitType unitType,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal historicalCost,
            BigDecimal subtotal
    ) {}

    public record TransactionResponseDto(
            UUID id,
            TransactionType type,
            String referenceNo,
            String partyName,
            BigDecimal totalAmount,
            String notes,
            OffsetDateTime transactionDate,
            List<TransactionItemResponseDto> items,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {}
}
