package com.metalutensils.stockinout.repository;

import com.metalutensils.stockinout.entity.TransactionItem;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface TransactionItemRepository extends JpaRepository<TransactionItem, UUID> {

    List<TransactionItem> findByTransactionId(UUID transactionId);

    List<TransactionItem> findByProductId(UUID productId);

    interface TopSellingProductProjection {
        UUID getProductId();
        String getProductName();
        String getProductSku();
        String getUnitType();
        BigDecimal getTotalQuantity();
        BigDecimal getTotalRevenue();
        BigDecimal getTotalProfit();
    }

    @Query("SELECT p.id AS productId, " +
           "p.name AS productName, " +
           "p.sku AS productSku, " +
           "CAST(p.unitType AS string) AS unitType, " +
           "COALESCE(SUM(ti.quantity), 0) AS totalQuantity, " +
           "COALESCE(SUM(ti.subtotal), 0) AS totalRevenue, " +
           "COALESCE(SUM((ti.unitPrice - ti.historicalCost) * ti.quantity), 0) AS totalProfit " +
           "FROM TransactionItem ti " +
           "JOIN ti.transaction t " +
           "JOIN ti.product p " +
           "WHERE t.type = com.metalutensils.stockinout.entity.TransactionType.SALE " +
           "AND (CAST(:startDate AS timestamp) IS NULL OR t.transactionDate >= :startDate) " +
           "AND (CAST(:endDate AS timestamp) IS NULL OR t.transactionDate <= :endDate) " +
           "GROUP BY p.id, p.name, p.sku, p.unitType " +
           "ORDER BY SUM(ti.subtotal) DESC")
    List<TopSellingProductProjection> findTopSellingProducts(
            @Param("startDate") OffsetDateTime startDate,
            @Param("endDate") OffsetDateTime endDate,
            Pageable pageable);

    interface ProfitAndLossProjection {
        BigDecimal getTotalSales();
        BigDecimal getTotalCogs();
        BigDecimal getGrossProfit();
    }

    @Query("SELECT " +
           "COALESCE(SUM(ti.subtotal), 0) AS totalSales, " +
           "COALESCE(SUM(ti.historicalCost * ti.quantity), 0) AS totalCogs, " +
           "COALESCE(SUM((ti.unitPrice - ti.historicalCost) * ti.quantity), 0) AS grossProfit " +
           "FROM TransactionItem ti " +
           "JOIN ti.transaction t " +
           "JOIN ti.product p " +
           "JOIN p.material m " +
           "WHERE t.type = com.metalutensils.stockinout.entity.TransactionType.SALE " +
           "AND (CAST(:startDate AS timestamp) IS NULL OR t.transactionDate >= :startDate) " +
           "AND (CAST(:endDate AS timestamp) IS NULL OR t.transactionDate <= :endDate) " +
           "AND (:materialName IS NULL OR LOWER(m.name) = :materialName)")
    ProfitAndLossProjection calculateSalesAndProfit(
            @Param("startDate") OffsetDateTime startDate,
            @Param("endDate") OffsetDateTime endDate,
            @Param("materialName") String materialName);

    @Query("SELECT COALESCE(SUM(ti.subtotal), 0) " +
           "FROM TransactionItem ti " +
           "JOIN ti.transaction t " +
           "JOIN ti.product p " +
           "JOIN p.material m " +
           "WHERE t.type = com.metalutensils.stockinout.entity.TransactionType.PURCHASE " +
           "AND (CAST(:startDate AS timestamp) IS NULL OR t.transactionDate >= :startDate) " +
           "AND (CAST(:endDate AS timestamp) IS NULL OR t.transactionDate <= :endDate) " +
           "AND (:materialName IS NULL OR LOWER(m.name) = :materialName)")
    BigDecimal calculatePurchases(
            @Param("startDate") OffsetDateTime startDate,
            @Param("endDate") OffsetDateTime endDate,
            @Param("materialName") String materialName);
}
