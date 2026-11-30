package com.metalutensils.stockinout.controller;

import com.metalutensils.stockinout.dto.StockAdjustmentDto;
import com.metalutensils.stockinout.dto.StockLedgerDto;
import com.metalutensils.stockinout.dto.TransactionDto;
import com.metalutensils.stockinout.service.StockService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/stock")
@RequiredArgsConstructor
public class StockController {

    private final StockService stockService;

    @PostMapping("/adjust")
    public ResponseEntity<TransactionDto.TransactionResponseDto> adjustStock(
            @Valid @RequestBody StockAdjustmentDto.StockAdjustmentRequest request) {
        TransactionDto.TransactionResponseDto result = stockService.adjustStock(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @GetMapping("/ledger")
    public ResponseEntity<List<StockLedgerDto.StockLedgerResponseDto>> getLedger(
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false, defaultValue = "50") int limit) {
        return ResponseEntity.ok(stockService.getLedger(productId, limit));
    }
}
