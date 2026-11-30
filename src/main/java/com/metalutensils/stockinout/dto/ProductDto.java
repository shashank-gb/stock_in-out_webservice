package com.metalutensils.stockinout.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.metalutensils.stockinout.entity.UnitType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public class ProductDto {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CreateProductRequest {
        private String sku;

        @NotBlank(message = "Product name is required")
        @JsonAlias({"product_name", "productName"})
        private String name;

        @JsonAlias("model_name")
        private String modelName;

        @JsonAlias({"material_name", "material"})
        private String materialName;

        @JsonAlias("material_id")
        private Long materialId;

        @JsonAlias({"brand_name", "brand"})
        private String brandName;

        @JsonAlias("brand_id")
        private Long brandId;

        @JsonAlias("size_label")
        private String sizeLabel;

        @NotNull(message = "Unit type is required (PCS, PKT, KG)")
        @JsonAlias("unit_type")
        private UnitType unitType;

        @NotNull(message = "Cost price is required")
        @DecimalMin(value = "0.0", message = "Cost price must be non-negative")
        @JsonAlias("cost_price")
        private BigDecimal costPrice;

        @NotNull(message = "Selling price is required")
        @DecimalMin(value = "0.0", message = "Selling price must be non-negative")
        @JsonAlias("selling_price")
        private BigDecimal sellingPrice;

        @DecimalMin(value = "0.0", message = "Opening stock must be non-negative")
        @JsonAlias({"opening_stock", "currentStock", "current_stock"})
        private BigDecimal openingStock;

        @DecimalMin(value = "0.0", message = "Min stock alert must be non-negative")
        @JsonAlias("min_stock_alert")
        private BigDecimal minStockAlert;

        @JsonAlias("is_active")
        private Boolean isActive;

        public String sku() { return sku; }
        public String name() { return name; }
        public String modelName() { return modelName; }
        public String materialName() { return materialName; }
        public Long materialId() { return materialId; }
        public String brandName() { return brandName; }
        public Long brandId() { return brandId; }
        public String sizeLabel() { return sizeLabel; }
        public UnitType unitType() { return unitType; }
        public BigDecimal costPrice() { return costPrice; }
        public BigDecimal sellingPrice() { return sellingPrice; }
        public BigDecimal openingStock() { return openingStock; }
        public BigDecimal minStockAlert() { return minStockAlert; }
        public Boolean isActive() { return isActive; }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class UpdateProductRequest {
        @JsonAlias({"product_name", "productName"})
        private String name;

        @JsonAlias("model_name")
        private String modelName;

        @JsonAlias({"material_name", "material"})
        private String materialName;

        @JsonAlias("material_id")
        private Long materialId;

        @JsonAlias({"brand_name", "brand"})
        private String brandName;

        @JsonAlias("brand_id")
        private Long brandId;

        @JsonAlias("size_label")
        private String sizeLabel;

        @JsonAlias("unit_type")
        private UnitType unitType;

        @JsonAlias("cost_price")
        private BigDecimal costPrice;

        @JsonAlias("selling_price")
        private BigDecimal sellingPrice;

        @JsonAlias("min_stock_alert")
        private BigDecimal minStockAlert;

        @JsonAlias("is_active")
        private Boolean isActive;

        public String name() { return name; }
        public String modelName() { return modelName; }
        public String materialName() { return materialName; }
        public Long materialId() { return materialId; }
        public String brandName() { return brandName; }
        public Long brandId() { return brandId; }
        public String sizeLabel() { return sizeLabel; }
        public UnitType unitType() { return unitType; }
        public BigDecimal costPrice() { return costPrice; }
        public BigDecimal sellingPrice() { return sellingPrice; }
        public BigDecimal minStockAlert() { return minStockAlert; }
        public Boolean isActive() { return isActive; }
    }

    public record ProductResponseDto(
            UUID id,
            String sku,
            String name,
            String modelName,
            String materialName,
            String brandName,
            String sizeLabel,
            UnitType unitType,
            BigDecimal costPrice,
            BigDecimal sellingPrice,
            BigDecimal currentStock,
            BigDecimal minStockAlert,
            Boolean isActive,
            Long version,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {}
}
