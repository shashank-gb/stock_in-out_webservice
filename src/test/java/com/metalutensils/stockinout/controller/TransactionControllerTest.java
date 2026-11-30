package com.metalutensils.stockinout.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.metalutensils.stockinout.dto.TransactionDto;
import com.metalutensils.stockinout.entity.TransactionType;
import com.metalutensils.stockinout.entity.UnitType;
import com.metalutensils.stockinout.exception.BusinessValidationException;
import com.metalutensils.stockinout.exception.GlobalExceptionHandler;
import com.metalutensils.stockinout.service.TransactionService;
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
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TransactionController.class)
@Import(GlobalExceptionHandler.class)
class TransactionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TransactionService transactionService;

    @Test
    @DisplayName("POST /api/v1/transactions returns HTTP 201 on success")
    void shouldCreateTransactionSuccessfully() throws Exception {
        UUID txId = UUID.randomUUID();
        UUID prodId = UUID.randomUUID();

        TransactionDto.TransactionItemResponseDto itemDto = new TransactionDto.TransactionItemResponseDto(
                UUID.randomUUID(), prodId, "Pan", UnitType.PCS,
                new BigDecimal("2.000"), new BigDecimal("300.00"), new BigDecimal("200.00"), new BigDecimal("600.00")
        );

        TransactionDto.TransactionResponseDto responseDto = new TransactionDto.TransactionResponseDto(
                txId, TransactionType.SALE, "INV-101", "Walk-in Customer",
                new BigDecimal("600.00"), "Cash payment", OffsetDateTime.now(),
                List.of(itemDto), OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(transactionService.createTransaction(any())).thenReturn(responseDto);

        TransactionDto.TransactionItemRequest itemReq =
                new TransactionDto.TransactionItemRequest(prodId, new BigDecimal("2.000"), new BigDecimal("300.00"));
        TransactionDto.CreateTransactionRequest request = new TransactionDto.CreateTransactionRequest(
                TransactionType.SALE, "INV-101", "Walk-in Customer", "Cash payment",
                OffsetDateTime.now(), List.of(itemReq)
        );

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(txId.toString()))
                .andExpect(jsonPath("$.type").value("SALE"))
                .andExpect(jsonPath("$.totalAmount").value(600.00))
                .andExpect(jsonPath("$.items[0].productName").value("Pan"));
    }

    @Test
    @DisplayName("POST /api/v1/transactions accepts snake_case with product_id and unit_price via @JsonAlias")
    void shouldAcceptSnakeCaseTransactionWithProductId() throws Exception {
        UUID txId = UUID.randomUUID();
        UUID prodId = UUID.randomUUID();

        TransactionDto.TransactionItemResponseDto itemDto = new TransactionDto.TransactionItemResponseDto(
                UUID.randomUUID(), prodId, "Kadai", UnitType.KG,
                new BigDecimal("3.500"), new BigDecimal("450.00"), new BigDecimal("320.00"), new BigDecimal("1575.00")
        );

        TransactionDto.TransactionResponseDto responseDto = new TransactionDto.TransactionResponseDto(
                txId, TransactionType.SALE, "INV-202", "Ramesh Bros",
                new BigDecimal("1575.00"), "Immediate settlement", OffsetDateTime.now(),
                List.of(itemDto), OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(transactionService.createTransaction(any())).thenReturn(responseDto);

        String snakeCaseJson = String.format("""
                {
                    "type": "SALE",
                    "reference_no": "INV-202",
                    "party_name": "Ramesh Bros",
                    "notes": "Immediate settlement",
                    "items": [
                        {
                            "product_id": "%s",
                            "quantity": 3.500,
                            "unit_price": 450.00
                        }
                    ]
                }
                """, prodId);

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(snakeCaseJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(txId.toString()))
                .andExpect(jsonPath("$.items[0].productName").value("Kadai"));
    }

    @Test
    @DisplayName("POST /api/v1/transactions returns HTTP 400 when BusinessValidationException thrown")
    void shouldReturn400OnInsufficientStock() throws Exception {
        UUID prodId = UUID.randomUUID();
        when(transactionService.createTransaction(any()))
                .thenThrow(new BusinessValidationException("Insufficient stock for Deep Kadhai: available 4.500 KG"));

        TransactionDto.TransactionItemRequest itemReq =
                new TransactionDto.TransactionItemRequest(prodId, new BigDecimal("10.000"), new BigDecimal("500.00"));
        TransactionDto.CreateTransactionRequest request = new TransactionDto.CreateTransactionRequest(
                TransactionType.SALE, "INV-101", "Customer", "Notes",
                OffsetDateTime.now(), List.of(itemReq)
        );

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Insufficient stock for Deep Kadhai: available 4.500 KG"));
    }

    @Test
    @DisplayName("DELETE /api/v1/transactions/{id} returns HTTP 204 No Content")
    void shouldDeleteTransaction() throws Exception {
        UUID id = UUID.randomUUID();
        doNothing().when(transactionService).deleteTransaction(id);

        mockMvc.perform(delete("/api/v1/transactions/" + id))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("POST /api/v1/transactions accepts payload containing both camelCase and snake_case keys without error")
    void shouldAcceptPayloadWithBothCamelCaseAndSnakeCaseDuplicateKeys() throws Exception {
        UUID txId = UUID.randomUUID();
        UUID prodId = UUID.randomUUID();

        TransactionDto.TransactionItemResponseDto itemDto = new TransactionDto.TransactionItemResponseDto(
                UUID.randomUUID(), prodId, "Pan", UnitType.PCS,
                new BigDecimal("65.0"), new BigDecimal("350.0"), new BigDecimal("300.0"), new BigDecimal("22750.0")
        );

        TransactionDto.TransactionResponseDto responseDto = new TransactionDto.TransactionResponseDto(
                txId, TransactionType.PURCHASE, "PO-501", null,
                new BigDecimal("22750.00"), null, OffsetDateTime.now(),
                List.of(itemDto), OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(transactionService.createTransaction(any())).thenReturn(responseDto);

        String duplicatePayload = String.format("""
                {
                    "type": "PURCHASE",
                    "partyName": null,
                    "party_name": null,
                    "items": [
                        {
                            "productId": "%s",
                            "product_id": "%s",
                            "quantity": 65.0,
                            "unitPrice": 350.0,
                            "unit_price": 350.0
                        }
                    ]
                }
                """, prodId, prodId);

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicatePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(txId.toString()))
                .andExpect(jsonPath("$.type").value("PURCHASE"));
    }

    @Test
    @DisplayName("PUT /api/v1/transactions/{id} updates transaction and returns HTTP 200")
    void shouldUpdateTransactionViaPut() throws Exception {
        UUID txId = UUID.randomUUID();
        UUID prodId = UUID.randomUUID();
        TransactionDto.TransactionResponseDto responseDto = new TransactionDto.TransactionResponseDto(
                txId, TransactionType.PURCHASE, "PO-501", "Supplier A",
                new BigDecimal("1000.00"), "Updated notes", OffsetDateTime.now(),
                List.of(), OffsetDateTime.now(), OffsetDateTime.now()
        );
        when(transactionService.updateTransaction(any(), any())).thenReturn(responseDto);

        TransactionDto.TransactionItemRequest itemReq =
                new TransactionDto.TransactionItemRequest(prodId, new BigDecimal("2.000"), new BigDecimal("500.00"));
        TransactionDto.UpdateTransactionRequest request = TransactionDto.UpdateTransactionRequest.builder()
                .referenceNo("PO-501-UPDATED")
                .partyName("Supplier A")
                .notes("Updated notes")
                .transactionDate(OffsetDateTime.now())
                .items(List.of(itemReq))
                .build();

        mockMvc.perform(put("/api/v1/transactions/" + txId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(txId.toString()))
                .andExpect(jsonPath("$.notes").value("Updated notes"));
    }

    @Test
    @DisplayName("PATCH /api/v1/transactions/{id} updates transaction metadata without items and returns HTTP 200")
    void shouldUpdateTransactionViaPatch() throws Exception {
        UUID txId = UUID.randomUUID();
        TransactionDto.TransactionResponseDto responseDto = new TransactionDto.TransactionResponseDto(
                txId, TransactionType.PURCHASE, "PO-501", "Supplier A",
                new BigDecimal("1000.00"), "Patched notes", OffsetDateTime.now(),
                List.of(), OffsetDateTime.now(), OffsetDateTime.now()
        );
        when(transactionService.updateTransaction(any(), any())).thenReturn(responseDto);

        TransactionDto.UpdateTransactionRequest request = TransactionDto.UpdateTransactionRequest.builder()
                .partyName("Supplier A")
                .notes("Patched notes")
                .build();

        mockMvc.perform(patch("/api/v1/transactions/" + txId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(txId.toString()))
                .andExpect(jsonPath("$.notes").value("Patched notes"));
    }
}
