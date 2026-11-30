package com.metalutensils.stockinout.dto;

import com.metalutensils.stockinout.entity.TransactionType;
import com.metalutensils.stockinout.entity.UnitType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public class StockLedgerDto {

    public record StockLedgerResponseDto(
            UUID id,
            UUID transactionId,
            UUID productId,
            String productName,
            UnitType unitType,
            TransactionType changeType,
            BigDecimal quantityDelta,
            BigDecimal balanceAfter,
            String reason,
            OffsetDateTime createdAt
    ) {}
}
