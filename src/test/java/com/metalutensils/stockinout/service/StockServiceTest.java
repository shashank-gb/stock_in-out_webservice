package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.StockAdjustmentDto;
import com.metalutensils.stockinout.dto.TransactionDto;
import com.metalutensils.stockinout.entity.Product;
import com.metalutensils.stockinout.entity.StockLedger;
import com.metalutensils.stockinout.entity.Transaction;
import com.metalutensils.stockinout.entity.UnitType;
import com.metalutensils.stockinout.exception.BusinessValidationException;
import com.metalutensils.stockinout.repository.ProductRepository;
import com.metalutensils.stockinout.repository.StockLedgerRepository;
import com.metalutensils.stockinout.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StockServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private StockLedgerRepository stockLedgerRepository;

    @Mock
    private TransactionService transactionService;

    @InjectMocks
    private StockService stockService;

    private Product product;
    private UUID productId;

    @BeforeEach
    void setUp() {
        productId = UUID.randomUUID();
        product = Product.builder()
                .id(productId)
                .sku("SS-PANCH-PRE-STD")
                .name("Stainless Steel Pan")
                .unitType(UnitType.PCS)
                .currentStock(new BigDecimal("15.000"))
                .costPrice(new BigDecimal("200.00"))
                .build();
    }

    @Test
    @DisplayName("Quick Adjustment: Successfully adds stock when delta is positive")
    void shouldIncreaseStockOnPositiveAdjustment() {
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction tx = i.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });

        StockAdjustmentDto.StockAdjustmentRequest request =
                new StockAdjustmentDto.StockAdjustmentRequest(productId, new BigDecimal("5.000"), "Found extra stock");

        stockService.adjustStock(request);

        assertThat(product.getCurrentStock()).isEqualByComparingTo("20.000");

        ArgumentCaptor<StockLedger> ledgerCaptor = ArgumentCaptor.forClass(StockLedger.class);
        verify(stockLedgerRepository).save(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue().getQuantityDelta()).isEqualByComparingTo("5.000");
        assertThat(ledgerCaptor.getValue().getBalanceAfter()).isEqualByComparingTo("20.000");
    }

    @Test
    @DisplayName("Quick Adjustment: Throws exception when reduction exceeds available stock")
    void shouldThrowExceptionWhenDeltaCausesNegativeStock() {
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));

        StockAdjustmentDto.StockAdjustmentRequest request =
                new StockAdjustmentDto.StockAdjustmentRequest(productId, new BigDecimal("-20.000"), "Damaged goods");

        assertThatThrownBy(() -> stockService.adjustStock(request))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("Insufficient stock to reduce for Stainless Steel Pan");

        verify(transactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Quick Adjustment: Throws exception when delta is zero")
    void shouldThrowExceptionWhenDeltaIsZero() {
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));

        StockAdjustmentDto.StockAdjustmentRequest request =
                new StockAdjustmentDto.StockAdjustmentRequest(productId, BigDecimal.ZERO, "No change");

        assertThatThrownBy(() -> stockService.adjustStock(request))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("Adjustment delta cannot be zero");
    }
}
