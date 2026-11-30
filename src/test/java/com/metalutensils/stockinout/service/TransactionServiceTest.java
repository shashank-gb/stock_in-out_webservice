package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.TransactionDto;
import com.metalutensils.stockinout.entity.*;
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
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private StockLedgerRepository stockLedgerRepository;

    @InjectMocks
    private TransactionService transactionService;

    private Product product;
    private UUID productId;

    @BeforeEach
    void setUp() {
        productId = UUID.randomUUID();
        product = Product.builder()
                .id(productId)
                .sku("SS-KADHAI-PRE-24CM")
                .name("Deep Kadhai")
                .unitType(UnitType.KG)
                .costPrice(new BigDecimal("350.00"))
                .sellingPrice(new BigDecimal("500.00"))
                .currentStock(new BigDecimal("4.500"))
                .minStockAlert(new BigDecimal("2.000"))
                .isActive(true)
                .version(1L)
                .build();
    }

    @Test
    @DisplayName("SALE: Throws BusinessValidationException when stock is insufficient")
    void shouldThrowExceptionWhenInsufficientStockOnSale() {
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));

        TransactionDto.TransactionItemRequest itemReq =
                new TransactionDto.TransactionItemRequest(productId, new BigDecimal("5.000"), new BigDecimal("500.00"));
        TransactionDto.CreateTransactionRequest request = new TransactionDto.CreateTransactionRequest(
                TransactionType.SALE, "INV-001", "Ramesh Bros", "Test sale", OffsetDateTime.now(), List.of(itemReq)
        );

        assertThatThrownBy(() -> transactionService.createTransaction(request))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("Insufficient stock for Deep Kadhai: available 4.500 KG");

        verify(transactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("SALE: Reduces currentStock, snapshots historicalCost, writes StockLedger")
    void shouldSuccessfullyCreateSaleWhenStockIsAvailable() {
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction tx = i.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });

        TransactionDto.TransactionItemRequest itemReq =
                new TransactionDto.TransactionItemRequest(productId, new BigDecimal("2.500"), new BigDecimal("500.00"));
        TransactionDto.CreateTransactionRequest request = new TransactionDto.CreateTransactionRequest(
                TransactionType.SALE, "INV-001", "Ramesh Bros", "Cash Sale", OffsetDateTime.now(), List.of(itemReq)
        );

        TransactionDto.TransactionResponseDto response = transactionService.createTransaction(request);

        assertThat(response).isNotNull();
        assertThat(response.totalAmount()).isEqualByComparingTo("1250.00");
        assertThat(product.getCurrentStock()).isEqualByComparingTo("2.000");

        // Verify product was saved
        verify(productRepository).save(product);

        // Verify StockLedger entry has negative delta
        ArgumentCaptor<StockLedger> ledgerCaptor = ArgumentCaptor.forClass(StockLedger.class);
        verify(stockLedgerRepository).save(ledgerCaptor.capture());
        StockLedger savedLedger = ledgerCaptor.getValue();
        assertThat(savedLedger.getQuantityDelta()).isEqualByComparingTo("-2.500");
        assertThat(savedLedger.getBalanceAfter()).isEqualByComparingTo("2.000");
        assertThat(savedLedger.getChangeType()).isEqualTo(TransactionType.SALE);
    }

    @Test
    @DisplayName("PURCHASE: Increases currentStock and writes positive StockLedger delta")
    void shouldSuccessfullyCreatePurchase() {
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction tx = i.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });

        TransactionDto.TransactionItemRequest itemReq =
                new TransactionDto.TransactionItemRequest(productId, new BigDecimal("10.000"), new BigDecimal("340.00"));
        TransactionDto.CreateTransactionRequest request = new TransactionDto.CreateTransactionRequest(
                TransactionType.PURCHASE, "PO-100", "Wholesaler X", "Batch purchase", OffsetDateTime.now(), List.of(itemReq)
        );

        TransactionDto.TransactionResponseDto response = transactionService.createTransaction(request);

        assertThat(response).isNotNull();
        assertThat(product.getCurrentStock()).isEqualByComparingTo("14.500");

        ArgumentCaptor<StockLedger> ledgerCaptor = ArgumentCaptor.forClass(StockLedger.class);
        verify(stockLedgerRepository).save(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue().getQuantityDelta()).isEqualByComparingTo("10.000");
        assertThat(ledgerCaptor.getValue().getBalanceAfter()).isEqualByComparingTo("14.500");
    }

    @Test
    @DisplayName("DELETE SALE: Reverses stock by adding quantity back to product")
    void shouldReverseStockOnDeleteSale() {
        UUID txId = UUID.randomUUID();
        Transaction tx = Transaction.builder()
                .id(txId)
                .type(TransactionType.SALE)
                .referenceNo("INV-DELETE")
                .items(new ArrayList<>())
                .build();
        TransactionItem item = TransactionItem.builder()
                .id(UUID.randomUUID())
                .transaction(tx)
                .product(product)
                .quantity(new BigDecimal("2.000"))
                .unitPrice(new BigDecimal("500.00"))
                .build();
        tx.addItem(item);

        when(transactionRepository.findByIdWithItems(txId)).thenReturn(Optional.of(tx));

        transactionService.deleteTransaction(txId);

        // Product stock was 4.500, reversing sale adds 2.000 -> 6.500
        assertThat(product.getCurrentStock()).isEqualByComparingTo("6.500");
        verify(stockLedgerRepository).deleteByTransactionId(txId);
        verify(transactionRepository).delete(tx);
    }

    @Test
    @DisplayName("DELETE PURCHASE: Throws exception if stock would drop below zero")
    void shouldThrowExceptionOnDeletePurchaseIfStockBecomesNegative() {
        UUID txId = UUID.randomUUID();
        Transaction tx = Transaction.builder()
                .id(txId)
                .type(TransactionType.PURCHASE)
                .items(new ArrayList<>())
                .build();
        TransactionItem item = TransactionItem.builder()
                .id(UUID.randomUUID())
                .transaction(tx)
                .product(product) // current stock 4.500
                .quantity(new BigDecimal("10.000")) // deleting 10 would make stock -5.5
                .build();
        tx.addItem(item);

        when(transactionRepository.findByIdWithItems(txId)).thenReturn(Optional.of(tx));

        assertThatThrownBy(() -> transactionService.deleteTransaction(txId))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("Cannot delete purchase");

        verify(transactionRepository, never()).delete(any());
    }

    @Test
    @DisplayName("GET Transactions: Passes null searchPattern when search is null or blank")
    void shouldPassNullSearchPatternWhenSearchIsNullOrBlank() {
        when(transactionRepository.findFilteredTransactions(any(), any(), any(), isNull()))
                .thenReturn(List.of());

        transactionService.getTransactions(null, null, null, null);
        verify(transactionRepository).findFilteredTransactions(isNull(), isNull(), isNull(), isNull());

        transactionService.getTransactions(null, null, null, "   ");
        verify(transactionRepository, times(2)).findFilteredTransactions(isNull(), isNull(), isNull(), isNull());
    }

    @Test
    @DisplayName("GET Transactions: Prepares trimmed lowercase wildcard searchPattern")
    void shouldPrepareTrimmedLowercaseSearchPattern() {
        when(transactionRepository.findFilteredTransactions(any(), any(), any(), eq("%ramesh bros%")))
                .thenReturn(List.of());

        transactionService.getTransactions(null, null, null, "  Ramesh Bros  ");
        verify(transactionRepository).findFilteredTransactions(isNull(), isNull(), isNull(), eq("%ramesh bros%"));
    }

    @Test
    @DisplayName("UPDATE Transaction: Metadata-only PATCH updates fields without altering stock or ledgers")
    void shouldUpdateTransactionMetadataOnlyWithoutAlteringStockOrLedgers() {
        UUID txId = UUID.randomUUID();
        Transaction tx = Transaction.builder()
                .id(txId)
                .type(TransactionType.SALE)
                .referenceNo("INV-ORIGINAL")
                .partyName("Original Party")
                .notes("Original Notes")
                .totalAmount(new BigDecimal("500.00"))
                .items(new ArrayList<>())
                .build();

        TransactionItem item = TransactionItem.builder()
                .id(UUID.randomUUID())
                .transaction(tx)
                .product(product)
                .quantity(new BigDecimal("1.000"))
                .unitPrice(new BigDecimal("500.00"))
                .historicalCost(new BigDecimal("300.00"))
                .subtotal(new BigDecimal("500.00"))
                .build();
        tx.addItem(item);

        when(transactionRepository.findByIdWithItems(txId)).thenReturn(Optional.of(tx));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(i -> i.getArgument(0));

        BigDecimal initialStock = product.getCurrentStock();

        TransactionDto.UpdateTransactionRequest request = TransactionDto.UpdateTransactionRequest.builder()
                .partyName("Royal Party")
                .notes("Updated Notes")
                .build();

        TransactionDto.TransactionResponseDto response = transactionService.updateTransaction(txId, request);

        assertThat(response.partyName()).isEqualTo("Royal Party");
        assertThat(response.notes()).isEqualTo("Updated Notes");
        assertThat(response.referenceNo()).isEqualTo("INV-ORIGINAL");
        assertThat(response.totalAmount()).isEqualByComparingTo("500.00");
        assertThat(product.getCurrentStock()).isEqualByComparingTo(initialStock);

        verify(productRepository, never()).save(any());
        verify(stockLedgerRepository, never()).deleteByTransactionId(any());
        verify(stockLedgerRepository, never()).save(any());
        verify(stockLedgerRepository, never()).saveAll(any());
        verify(transactionRepository).save(tx);
    }

    @Test
    @DisplayName("UPDATE Transaction: Throws BusinessValidationException when items list is empty")
    void shouldThrowWhenUpdateItemsIsEmptyList() {
        UUID txId = UUID.randomUUID();
        Transaction tx = Transaction.builder()
                .id(txId)
                .type(TransactionType.SALE)
                .items(new ArrayList<>())
                .build();

        when(transactionRepository.findByIdWithItems(txId)).thenReturn(Optional.of(tx));

        TransactionDto.UpdateTransactionRequest request = TransactionDto.UpdateTransactionRequest.builder()
                .items(List.of())
                .build();

        assertThatThrownBy(() -> transactionService.updateTransaction(txId, request))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("Transaction must have at least one item");
    }

    @Test
    @DisplayName("CREATE Transaction: Auto-generates daily-resetting referenceNo when null or blank")
    void shouldAutoGenerateDailyReferenceNoWhenNullOrBlank() {
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction tx = i.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });

        String todayStr = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"))
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"));
        String prefix = todayStr + "-";

        when(transactionRepository.findReferenceNosByPrefix(prefix))
                .thenReturn(List.of(prefix + "1", prefix + "2", prefix + "XYZ"));

        TransactionDto.TransactionItemRequest itemReq =
                new TransactionDto.TransactionItemRequest(productId, new BigDecimal("1.000"), new BigDecimal("350.00"));
        TransactionDto.CreateTransactionRequest request = new TransactionDto.CreateTransactionRequest(
                TransactionType.PURCHASE, null, "Supplier", null, OffsetDateTime.now(), List.of(itemReq)
        );

        TransactionDto.TransactionResponseDto response = transactionService.createTransaction(request);

        assertThat(response.referenceNo()).isEqualTo(prefix + "3");
    }

    @Test
    @DisplayName("CREATE Transaction: Auto-generates daily-resetting referenceNo when 'BILL - 101'")
    void shouldAutoGenerateDailyReferenceNoWhenBill101() {
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction tx = i.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });

        String todayStr = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"))
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"));
        String prefix = todayStr + "-";

        when(transactionRepository.findReferenceNosByPrefix(prefix))
                .thenReturn(List.of());

        TransactionDto.TransactionItemRequest itemReq =
                new TransactionDto.TransactionItemRequest(productId, new BigDecimal("1.000"), new BigDecimal("350.00"));
        TransactionDto.CreateTransactionRequest request = new TransactionDto.CreateTransactionRequest(
                TransactionType.PURCHASE, "BILL - 101", "Supplier", null, OffsetDateTime.now(), List.of(itemReq)
        );

        TransactionDto.TransactionResponseDto response = transactionService.createTransaction(request);

        assertThat(response.referenceNo()).isEqualTo(prefix + "1");
    }

    @Test
    @DisplayName("CREATE Transaction: Preserves custom referenceNo when provided")
    void shouldPreserveCustomReferenceNoWhenProvided() {
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction tx = i.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });

        TransactionDto.TransactionItemRequest itemReq =
                new TransactionDto.TransactionItemRequest(productId, new BigDecimal("1.000"), new BigDecimal("350.00"));
        TransactionDto.CreateTransactionRequest request = new TransactionDto.CreateTransactionRequest(
                TransactionType.PURCHASE, "INV-9842", "Supplier", null, OffsetDateTime.now(), List.of(itemReq)
        );

        TransactionDto.TransactionResponseDto response = transactionService.createTransaction(request);

        assertThat(response.referenceNo()).isEqualTo("INV-9842");
    }
}
