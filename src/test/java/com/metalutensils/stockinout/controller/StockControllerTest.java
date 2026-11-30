package com.metalutensils.stockinout.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.metalutensils.stockinout.dto.StockAdjustmentDto;
import com.metalutensils.stockinout.dto.StockLedgerDto;
import com.metalutensils.stockinout.dto.TransactionDto;
import com.metalutensils.stockinout.entity.TransactionType;
import com.metalutensils.stockinout.entity.UnitType;
import com.metalutensils.stockinout.exception.GlobalExceptionHandler;
import com.metalutensils.stockinout.service.StockService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(StockController.class)
@Import(GlobalExceptionHandler.class)
class StockControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private StockService stockService;

    @Test
    @DisplayName("POST /api/v1/stock/adjust returns HTTP 201 on valid adjustment")
    void shouldAdjustStockSuccessfully() throws Exception {
        UUID prodId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        TransactionDto.TransactionResponseDto responseDto = new TransactionDto.TransactionResponseDto(
                txId, TransactionType.ADJUSTMENT, "ADJ-12345", "Quick Adjustment",
                BigDecimal.ZERO, "Annual inventory audit correction", OffsetDateTime.now(),
                List.of(), OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(stockService.adjustStock(any())).thenReturn(responseDto);

        StockAdjustmentDto.StockAdjustmentRequest request = new StockAdjustmentDto.StockAdjustmentRequest(
                prodId, new BigDecimal("5.000"), "Annual inventory audit correction"
        );

        mockMvc.perform(post("/api/v1/stock/adjust")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(txId.toString()))
                .andExpect(jsonPath("$.type").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.referenceNo").value("ADJ-12345"));
    }

    @Test
    @DisplayName("POST /api/v1/stock/adjust accepts snake_case product_id and quantity_delta")
    void shouldAcceptSnakeCaseStockAdjustment() throws Exception {
        UUID prodId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        TransactionDto.TransactionResponseDto responseDto = new TransactionDto.TransactionResponseDto(
                txId, TransactionType.ADJUSTMENT, "ADJ-9999", "Quick Adjustment",
                BigDecimal.ZERO, "Stock reconciliation", OffsetDateTime.now(),
                List.of(), OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(stockService.adjustStock(any())).thenReturn(responseDto);

        String snakeCaseJson = String.format("""
                {
                    "product_id": "%s",
                    "quantity_delta": 10.000,
                    "notes": "Stock reconciliation"
                }
                """, prodId);

        mockMvc.perform(post("/api/v1/stock/adjust")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(snakeCaseJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(txId.toString()));
    }

    @Test
    @DisplayName("GET /api/v1/stock/ledger returns stock ledger history")
    void shouldReturnStockLedger() throws Exception {
        UUID prodId = UUID.randomUUID();
        StockLedgerDto.StockLedgerResponseDto ledgerEntry = new StockLedgerDto.StockLedgerResponseDto(
                UUID.randomUUID(), UUID.randomUUID(), prodId, "Copper Jug",
                UnitType.PCS, TransactionType.SALE, new BigDecimal("-1.000"), new BigDecimal("9.000"),
                "Sale ref: INV-01", OffsetDateTime.now()
        );

        when(stockService.getLedger(eq(prodId), eq(50))).thenReturn(List.of(ledgerEntry));

        mockMvc.perform(get("/api/v1/stock/ledger?productId=" + prodId + "&limit=50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].productName").value("Copper Jug"))
                .andExpect(jsonPath("$[0].unitType").value("PCS"))
                .andExpect(jsonPath("$[0].quantityDelta").value(-1.0))
                .andExpect(jsonPath("$[0].balanceAfter").value(9.0));
    }
}
