package com.metalutensils.stockinout.repository;

import com.metalutensils.stockinout.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductRepository extends JpaRepository<Product, UUID> {

    Optional<Product> findBySku(String sku);

    boolean existsBySku(String sku);

    @Query("SELECT p FROM Product p " +
           "JOIN FETCH p.material m " +
           "JOIN FETCH p.brand b " +
           "WHERE (:activeOnly IS NULL OR p.isActive = :activeOnly) " +
           "AND (:materialId IS NULL OR m.id = :materialId) " +
           "AND (:brandId IS NULL OR b.id = :brandId) " +
           "AND (:searchPattern IS NULL " +
           "     OR LOWER(p.name) LIKE :searchPattern " +
           "     OR LOWER(p.sku) LIKE :searchPattern " +
           "     OR LOWER(COALESCE(p.modelName, '')) LIKE :searchPattern) " +
           "ORDER BY p.name ASC")
    List<Product> searchProducts(@Param("searchPattern") String searchPattern,
                                 @Param("materialId") Long materialId,
                                 @Param("brandId") Long brandId,
                                 @Param("activeOnly") Boolean activeOnly);

    @Query("SELECT p FROM Product p " +
           "JOIN FETCH p.material m " +
           "JOIN FETCH p.brand b " +
           "WHERE p.isActive = true AND p.currentStock <= p.minStockAlert " +
           "ORDER BY (p.minStockAlert - p.currentStock) DESC")
    List<Product> findLowStockAlerts();

    interface MaterialValuationProjection {
        String getMaterialName();
        Long getProductCount();
        java.math.BigDecimal getTotalQuantity();
        java.math.BigDecimal getTotalCostValue();
        java.math.BigDecimal getTotalRetailValue();
    }

    @Query("SELECT m.name AS materialName, " +
           "COUNT(p) AS productCount, " +
           "COALESCE(SUM(p.currentStock), 0) AS totalQuantity, " +
           "COALESCE(SUM(p.currentStock * p.costPrice), 0) AS totalCostValue, " +
           "COALESCE(SUM(p.currentStock * p.sellingPrice), 0) AS totalRetailValue " +
           "FROM Product p " +
           "JOIN p.material m " +
           "WHERE p.isActive = true " +
           "GROUP BY m.name " +
           "ORDER BY m.name ASC")
    List<MaterialValuationProjection> getStockValuationByMaterial();
}
