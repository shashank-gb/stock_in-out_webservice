package com.metalutensils.stockinout.repository;

import com.metalutensils.stockinout.entity.Transaction;
import com.metalutensils.stockinout.entity.TransactionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    @Query("SELECT DISTINCT t FROM Transaction t " +
           "LEFT JOIN FETCH t.items ti " +
           "LEFT JOIN FETCH ti.product p " +
           "WHERE (:type IS NULL OR t.type = :type) " +
           "AND (CAST(:startDate AS timestamp) IS NULL OR t.transactionDate >= :startDate) " +
           "AND (CAST(:endDate AS timestamp) IS NULL OR t.transactionDate <= :endDate) " +
           "AND (:searchPattern IS NULL " +
           "     OR LOWER(COALESCE(t.partyName, '')) LIKE :searchPattern " +
           "     OR LOWER(COALESCE(t.referenceNo, '')) LIKE :searchPattern) " +
           "ORDER BY t.transactionDate DESC, t.createdAt DESC")
    List<Transaction> findFilteredTransactions(@Param("type") TransactionType type,
                                               @Param("startDate") OffsetDateTime startDate,
                                               @Param("endDate") OffsetDateTime endDate,
                                               @Param("searchPattern") String searchPattern);

    @Query("SELECT t FROM Transaction t LEFT JOIN FETCH t.items ti LEFT JOIN FETCH ti.product WHERE t.id = :id")
    Optional<Transaction> findByIdWithItems(@Param("id") UUID id);

    @Query("SELECT t.referenceNo FROM Transaction t WHERE t.referenceNo LIKE CONCAT(:prefix, '%')")
    List<String> findReferenceNosByPrefix(@Param("prefix") String prefix);
}
