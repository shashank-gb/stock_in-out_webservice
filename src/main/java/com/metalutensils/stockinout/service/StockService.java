package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.StockAdjustmentDto;
import com.metalutensils.stockinout.dto.StockLedgerDto;
import com.metalutensils.stockinout.dto.TransactionDto;
import com.metalutensils.stockinout.entity.*;
import com.metalutensils.stockinout.exception.BusinessValidationException;
import com.metalutensils.stockinout.repository.ProductRepository;
import com.metalutensils.stockinout.repository.StockLedgerRepository;
import com.metalutensils.stockinout.repository.TransactionRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockService {

    private final ProductRepository productRepository;
    private final TransactionRepository transactionRepository;
    private final StockLedgerRepository stockLedgerRepository;
    private final TransactionService transactionService;

    @Transactional(rollbackFor = Exception.class)
    public TransactionDto.TransactionResponseDto adjustStock(StockAdjustmentDto.StockAdjustmentRequest request) {
        Product product = productRepository.findById(request.productId())
                .orElseThrow(() -> new EntityNotFoundException("Product not found with id: " + request.productId()));

        BigDecimal delta = request.delta();
        if (delta.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessValidationException("Adjustment delta cannot be zero");
        }

        BigDecimal newStock = product.getCurrentStock().add(delta);
        if (newStock.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessValidationException(String.format(
                    "Insufficient stock to reduce for %s: available %s %s, requested delta %s",
                    product.getName(), product.getCurrentStock(), product.getUnitType(), delta));
        }

        product.setCurrentStock(newStock);
        Product savedProduct = productRepository.save(product);

        String refNo = "ADJ-" + System.currentTimeMillis();
        Transaction transaction = Transaction.builder()
                .type(TransactionType.ADJUSTMENT)
                .referenceNo(refNo)
                .partyName("Quick Adjustment")
                .notes(request.reason())
                .totalAmount(BigDecimal.ZERO)
                .transactionDate(OffsetDateTime.now())
                .build();

        TransactionItem item = TransactionItem.builder()
                .product(savedProduct)
                .quantity(delta)
                .unitPrice(BigDecimal.ZERO)
                .historicalCost(savedProduct.getCostPrice() != null ? savedProduct.getCostPrice() : BigDecimal.ZERO)
                .subtotal(BigDecimal.ZERO)
                .build();
        transaction.addItem(item);

        Transaction savedTx = transactionRepository.save(transaction);

        StockLedger ledger = StockLedger.builder()
                .transaction(savedTx)
                .product(savedProduct)
                .changeType(TransactionType.ADJUSTMENT)
                .quantityDelta(delta)
                .balanceAfter(newStock)
                .reason(request.reason())
                .build();
        stockLedgerRepository.save(ledger);

        log.info("Quick stock adjustment applied to product: {} ({}), delta: {}, new balance: {}",
                savedProduct.getName(), savedProduct.getSku(), delta, newStock);

        return transactionService.mapToResponseDto(savedTx);
    }

    @Transactional(readOnly = true)
    public List<StockLedgerDto.StockLedgerResponseDto> getLedger(UUID productId, int limit) {
        int pageLimit = (limit <= 0) ? 50 : Math.min(limit, 500);
        return stockLedgerRepository.findLedgerEntries(productId, PageRequest.of(0, pageLimit)).stream()
                .map(this::mapToLedgerDto)
                .toList();
    }

    private StockLedgerDto.StockLedgerResponseDto mapToLedgerDto(StockLedger sl) {
        return new StockLedgerDto.StockLedgerResponseDto(
                sl.getId(),
                sl.getTransaction() != null ? sl.getTransaction().getId() : null,
                sl.getProduct().getId(),
                sl.getProduct().getName(),
                sl.getProduct().getUnitType(),
                sl.getChangeType(),
                sl.getQuantityDelta(),
                sl.getBalanceAfter(),
                sl.getReason(),
                sl.getCreatedAt()
        );
    }
}
