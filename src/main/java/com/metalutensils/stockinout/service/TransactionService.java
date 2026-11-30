package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.TransactionDto;
import com.metalutensils.stockinout.entity.*;
import com.metalutensils.stockinout.exception.BusinessValidationException;
import com.metalutensils.stockinout.repository.ProductRepository;
import com.metalutensils.stockinout.repository.StockLedgerRepository;
import com.metalutensils.stockinout.repository.TransactionRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionService {

    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DATE_PREFIX_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final TransactionRepository transactionRepository;
    private final ProductRepository productRepository;
    private final StockLedgerRepository stockLedgerRepository;

    @Transactional(readOnly = true)
    public List<TransactionDto.TransactionResponseDto> getTransactions(
            TransactionType type,
            OffsetDateTime startDate,
            OffsetDateTime endDate,
            String search) {
        String searchPattern = (search == null || search.isBlank())
                ? null
                : "%" + search.trim().toLowerCase() + "%";
        return transactionRepository.findFilteredTransactions(type, startDate, endDate, searchPattern).stream()
                .map(this::mapToResponseDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public TransactionDto.TransactionResponseDto getTransactionById(UUID id) {
        Transaction transaction = transactionRepository.findByIdWithItems(id)
                .orElseThrow(() -> new EntityNotFoundException("Transaction not found with id: " + id));
        return mapToResponseDto(transaction);
    }

    @Transactional(rollbackFor = Exception.class)
    public TransactionDto.TransactionResponseDto createTransaction(TransactionDto.CreateTransactionRequest request) {
        TransactionType type = request.type();
        OffsetDateTime txDate = request.transactionDate() != null ? request.transactionDate() : OffsetDateTime.now();
        String referenceNo = resolveReferenceNo(request.referenceNo());

        Transaction transaction = Transaction.builder()
                .type(type)
                .referenceNo(referenceNo)
                .partyName(request.partyName())
                .notes(request.notes())
                .transactionDate(txDate)
                .totalAmount(BigDecimal.ZERO)
                .build();

        BigDecimal runningTotal = BigDecimal.ZERO;
        List<StockLedger> pendingLedgers = new ArrayList<>();

        for (TransactionDto.TransactionItemRequest itemReq : request.items()) {
            if (itemReq.quantity() == null || itemReq.quantity().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessValidationException("Quantity must be greater than zero");
            }

            Product product = productRepository.findById(itemReq.productId())
                    .orElseThrow(() -> new EntityNotFoundException("Product not found with id: " + itemReq.productId()));

            BigDecimal qty = itemReq.quantity();
            BigDecimal unitPrice = itemReq.unitPrice();
            if (unitPrice == null) {
                unitPrice = (type == TransactionType.SALE) ? product.getSellingPrice() : product.getCostPrice();
            }
            if (unitPrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessValidationException("Unit price cannot be negative");
            }

            BigDecimal historicalCost = product.getCostPrice() != null ? product.getCostPrice() : BigDecimal.ZERO;
            BigDecimal subtotal = qty.multiply(unitPrice);
            runningTotal = runningTotal.add(subtotal);

            // Stock calculation and validation
            BigDecimal delta;
            BigDecimal newStock;
            if (type == TransactionType.SALE) {
                if (product.getCurrentStock().compareTo(qty) < 0) {
                    throw new BusinessValidationException(String.format(
                            "Insufficient stock for %s: available %s %s",
                            product.getName(), product.getCurrentStock(), product.getUnitType()));
                }
                delta = qty.negate();
                newStock = product.getCurrentStock().subtract(qty);
            } else if (type == TransactionType.PURCHASE) {
                delta = qty;
                newStock = product.getCurrentStock().add(qty);
            } else { // ADJUSTMENT
                delta = qty;
                newStock = product.getCurrentStock().add(qty);
                if (newStock.compareTo(BigDecimal.ZERO) < 0) {
                    throw new BusinessValidationException(String.format(
                            "Insufficient stock for %s: current stock %s %s cannot be adjusted by %s",
                            product.getName(), product.getCurrentStock(), product.getUnitType(), qty));
                }
            }

            product.setCurrentStock(newStock);
            Product savedProduct = productRepository.save(product);

            TransactionItem item = TransactionItem.builder()
                    .product(savedProduct)
                    .quantity(qty)
                    .unitPrice(unitPrice)
                    .historicalCost(historicalCost)
                    .subtotal(subtotal)
                    .build();
            transaction.addItem(item);

            StockLedger ledger = StockLedger.builder()
                    .product(savedProduct)
                    .changeType(type)
                    .quantityDelta(delta)
                    .balanceAfter(newStock)
                    .reason(formatLedgerReason(type, transaction.getReferenceNo(), transaction.getPartyName()))
                    .build();
            pendingLedgers.add(ledger);
        }

        transaction.setTotalAmount(runningTotal);
        Transaction savedTx = transactionRepository.save(transaction);

        for (StockLedger sl : pendingLedgers) {
            sl.setTransaction(savedTx);
            stockLedgerRepository.save(sl);
        }

        log.info("Created transaction ID: {}, type: {}, total: {}", savedTx.getId(), savedTx.getType(), savedTx.getTotalAmount());
        return mapToResponseDto(savedTx);
    }

    @Transactional(rollbackFor = Exception.class)
    public TransactionDto.TransactionResponseDto updateTransaction(UUID id, TransactionDto.UpdateTransactionRequest request) {
        Transaction existing = transactionRepository.findByIdWithItems(id)
                .orElseThrow(() -> new EntityNotFoundException("Transaction not found with id: " + id));

        // When request.items() == null, perform metadata-only update without altering stock or items
        if (request.items() == null) {
            if (request.type() != null) existing.setType(request.type());
            if (request.referenceNo() != null) existing.setReferenceNo(request.referenceNo());
            if (request.partyName() != null) existing.setPartyName(request.partyName());
            if (request.notes() != null) existing.setNotes(request.notes());
            if (request.transactionDate() != null) existing.setTransactionDate(request.transactionDate());

            Transaction savedTx = transactionRepository.save(existing);
            log.info("Updated transaction metadata ID: {}, type: {}, total: {}", savedTx.getId(), savedTx.getType(), savedTx.getTotalAmount());
            return mapToResponseDto(savedTx);
        }

        if (request.items().isEmpty()) {
            throw new BusinessValidationException("Transaction must have at least one item");
        }

        // 1. Reverse the existing transaction's stock movement
        for (TransactionItem oldItem : existing.getItems()) {
            Product product = oldItem.getProduct();
            BigDecimal oldQty = oldItem.getQuantity();

            if (existing.getType() == TransactionType.SALE) {
                // Sale took stock away, reversal adds it back
                product.setCurrentStock(product.getCurrentStock().add(oldQty));
            } else if (existing.getType() == TransactionType.PURCHASE) {
                // Purchase added stock, reversal takes it away
                product.setCurrentStock(product.getCurrentStock().subtract(oldQty));
            } else if (existing.getType() == TransactionType.ADJUSTMENT) {
                // Adjustment was delta, reversal subtracts delta
                product.setCurrentStock(product.getCurrentStock().subtract(oldQty));
            }
            productRepository.save(product);
        }

        // Delete old ledger entries for this transaction
        stockLedgerRepository.deleteByTransactionId(existing.getId());

        // 2. Validate and apply the new items
        TransactionType newType = request.type() != null ? request.type() : existing.getType();
        existing.setType(newType);
        if (request.referenceNo() != null) existing.setReferenceNo(request.referenceNo());
        if (request.partyName() != null) existing.setPartyName(request.partyName());
        if (request.notes() != null) existing.setNotes(request.notes());
        if (request.transactionDate() != null) existing.setTransactionDate(request.transactionDate());

        existing.getItems().clear();

        BigDecimal runningTotal = BigDecimal.ZERO;
        List<StockLedger> pendingLedgers = new ArrayList<>();

        for (TransactionDto.TransactionItemRequest itemReq : request.items()) {
            if (itemReq.quantity() == null || itemReq.quantity().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessValidationException("Quantity must be greater than zero");
            }

            Product product = productRepository.findById(itemReq.productId())
                    .orElseThrow(() -> new EntityNotFoundException("Product not found with id: " + itemReq.productId()));

            BigDecimal qty = itemReq.quantity();
            BigDecimal unitPrice = itemReq.unitPrice();
            if (unitPrice == null) {
                unitPrice = (newType == TransactionType.SALE) ? product.getSellingPrice() : product.getCostPrice();
            }
            if (unitPrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessValidationException("Unit price cannot be negative");
            }

            BigDecimal historicalCost = product.getCostPrice() != null ? product.getCostPrice() : BigDecimal.ZERO;
            BigDecimal subtotal = qty.multiply(unitPrice);
            runningTotal = runningTotal.add(subtotal);

            BigDecimal delta;
            BigDecimal newStock;
            if (newType == TransactionType.SALE) {
                if (product.getCurrentStock().compareTo(qty) < 0) {
                    throw new BusinessValidationException(String.format(
                            "Insufficient stock for %s: available %s %s",
                            product.getName(), product.getCurrentStock(), product.getUnitType()));
                }
                delta = qty.negate();
                newStock = product.getCurrentStock().subtract(qty);
            } else if (newType == TransactionType.PURCHASE) {
                delta = qty;
                newStock = product.getCurrentStock().add(qty);
            } else { // ADJUSTMENT
                delta = qty;
                newStock = product.getCurrentStock().add(qty);
                if (newStock.compareTo(BigDecimal.ZERO) < 0) {
                    throw new BusinessValidationException(String.format(
                            "Insufficient stock for %s: current stock %s %s cannot be adjusted by %s",
                            product.getName(), product.getCurrentStock(), product.getUnitType(), qty));
                }
            }

            product.setCurrentStock(newStock);
            Product savedProduct = productRepository.save(product);

            TransactionItem item = TransactionItem.builder()
                    .product(savedProduct)
                    .quantity(qty)
                    .unitPrice(unitPrice)
                    .historicalCost(historicalCost)
                    .subtotal(subtotal)
                    .build();
            existing.addItem(item);

            StockLedger ledger = StockLedger.builder()
                    .transaction(existing)
                    .product(savedProduct)
                    .changeType(newType)
                    .quantityDelta(delta)
                    .balanceAfter(newStock)
                    .reason(formatLedgerReason(newType, existing.getReferenceNo(), existing.getPartyName()) + " (Updated)")
                    .build();
            pendingLedgers.add(ledger);
        }

        existing.setTotalAmount(runningTotal);
        Transaction savedTx = transactionRepository.save(existing);
        stockLedgerRepository.saveAll(pendingLedgers);

        log.info("Updated transaction ID: {}, type: {}, total: {}", savedTx.getId(), savedTx.getType(), savedTx.getTotalAmount());
        return mapToResponseDto(savedTx);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTransaction(UUID id) {
        Transaction transaction = transactionRepository.findByIdWithItems(id)
                .orElseThrow(() -> new EntityNotFoundException("Transaction not found with id: " + id));

        // Reversal of stock movement before deletion
        for (TransactionItem item : transaction.getItems()) {
            Product product = item.getProduct();
            BigDecimal qty = item.getQuantity();

            if (transaction.getType() == TransactionType.SALE) {
                // Reversing sale: add quantity back to stock
                product.setCurrentStock(product.getCurrentStock().add(qty));
            } else if (transaction.getType() == TransactionType.PURCHASE) {
                // Reversing purchase: subtract quantity from stock
                BigDecimal newStock = product.getCurrentStock().subtract(qty);
                if (newStock.compareTo(BigDecimal.ZERO) < 0) {
                    throw new BusinessValidationException(String.format(
                            "Cannot delete purchase: current stock of %s would become negative (%s %s)",
                            product.getName(), newStock, product.getUnitType()));
                }
                product.setCurrentStock(newStock);
            } else if (transaction.getType() == TransactionType.ADJUSTMENT) {
                // Reversing adjustment: subtract signed delta from stock
                BigDecimal newStock = product.getCurrentStock().subtract(qty);
                if (newStock.compareTo(BigDecimal.ZERO) < 0) {
                    throw new BusinessValidationException(String.format(
                            "Cannot delete adjustment: current stock of %s would become negative (%s %s)",
                            product.getName(), newStock, product.getUnitType()));
                }
                product.setCurrentStock(newStock);
            }

            productRepository.save(product);
        }

        // Delete associated stock ledger rows first
        stockLedgerRepository.deleteByTransactionId(transaction.getId());

        // Delete the transaction (cascades to transaction_items)
        transactionRepository.delete(transaction);
        log.info("Deleted transaction ID: {}", id);
    }

    private String formatLedgerReason(TransactionType type, String ref, String party) {
        StringBuilder sb = new StringBuilder();
        sb.append(type.name());
        if (ref != null && !ref.isBlank()) {
            sb.append(" ref: ").append(ref.trim());
        }
        if (party != null && !party.isBlank()) {
            sb.append(" | ").append(party.trim());
        }
        return sb.toString();
    }

    public TransactionDto.TransactionResponseDto mapToResponseDto(Transaction tx) {
        List<TransactionDto.TransactionItemResponseDto> itemDtos = tx.getItems() != null ?
                tx.getItems().stream()
                        .map(i -> new TransactionDto.TransactionItemResponseDto(
                                i.getId(),
                                i.getProduct().getId(),
                                i.getProduct().getName(),
                                i.getProduct().getUnitType(),
                                i.getQuantity(),
                                i.getUnitPrice(),
                                i.getHistoricalCost(),
                                i.getSubtotal()
                        ))
                        .toList() : List.of();

        return new TransactionDto.TransactionResponseDto(
                tx.getId(),
                tx.getType(),
                tx.getReferenceNo(),
                tx.getPartyName(),
                tx.getTotalAmount(),
                tx.getNotes(),
                tx.getTransactionDate(),
                itemDtos,
                tx.getCreatedAt(),
                tx.getUpdatedAt()
        );
    }

    private String resolveReferenceNo(String inputRef) {
        if (inputRef != null && !inputRef.isBlank()) {
            String trimmed = inputRef.trim();
            if (!"BILL - 101".equalsIgnoreCase(trimmed) && !"BILL-101".equalsIgnoreCase(trimmed)) {
                return trimmed;
            }
        }
        return generateDailyReferenceNo();
    }

    private String generateDailyReferenceNo() {
        String todayStr = LocalDate.now(IST_ZONE).format(DATE_PREFIX_FORMATTER);
        String prefix = todayStr + "-";
        List<String> existingRefs = transactionRepository.findReferenceNosByPrefix(prefix);

        int maxSeq = 0;
        if (existingRefs != null) {
            for (String ref : existingRefs) {
                if (ref != null && ref.startsWith(prefix)) {
                    String suffix = ref.substring(prefix.length());
                    try {
                        int seq = Integer.parseInt(suffix);
                        if (seq > maxSeq) {
                            maxSeq = seq;
                        }
                    } catch (NumberFormatException ignored) {
                        // ignore non-integer suffix
                    }
                }
            }
        }
        return prefix + (maxSeq + 1);
    }
}
