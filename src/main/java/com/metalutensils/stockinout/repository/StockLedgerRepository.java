package com.metalutensils.stockinout.repository;

import com.metalutensils.stockinout.entity.StockLedger;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface StockLedgerRepository extends JpaRepository<StockLedger, UUID> {

    @Query("SELECT sl FROM StockLedger sl " +
           "JOIN FETCH sl.product p " +
           "LEFT JOIN FETCH sl.transaction t " +
           "WHERE (:productId IS NULL OR p.id = :productId) " +
           "ORDER BY sl.createdAt DESC")
    List<StockLedger> findLedgerEntries(@Param("productId") UUID productId, Pageable pageable);

    List<StockLedger> findByTransactionId(UUID transactionId);

    @Modifying
    @Query("DELETE FROM StockLedger sl WHERE sl.transaction.id = :transactionId")
    void deleteByTransactionId(@Param("transactionId") UUID transactionId);
}
