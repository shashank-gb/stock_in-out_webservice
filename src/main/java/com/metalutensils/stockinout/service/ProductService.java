package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.AttributeDto;
import com.metalutensils.stockinout.dto.ProductDto;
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
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final TransactionRepository transactionRepository;
    private final StockLedgerRepository stockLedgerRepository;
    private final SkuGeneratorService skuGeneratorService;

    @Transactional(readOnly = true)
    public List<ProductDto.ProductResponseDto> getProducts(String search, Long materialId, Long brandId, Boolean activeOnly) {
        String searchPattern = (search == null || search.isBlank())
                ? null
                : "%" + search.trim().toLowerCase() + "%";
        return productRepository.searchProducts(searchPattern, materialId, brandId, activeOnly).stream()
                .map(this::mapToResponseDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductDto.ProductResponseDto getProductById(UUID id) {
        Product product = findProductById(id);
        return mapToResponseDto(product);
    }

    @Transactional(readOnly = true)
    public Product findProductById(UUID id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Product not found with id: " + id));
    }

    @Transactional(rollbackFor = Exception.class)
    public ProductDto.ProductResponseDto createProduct(ProductDto.CreateProductRequest request) {
        Material material = skuGeneratorService.resolveOrCreateMaterial(request.materialName(), request.materialId());
        Brand brand = skuGeneratorService.resolveOrCreateBrand(request.brandName(), request.brandId());

        String sku;
        if (request.sku() != null && !request.sku().trim().isEmpty()) {
            String trimmedSku = request.sku().trim().toUpperCase();
            if (productRepository.existsBySku(trimmedSku)) {
                throw new BusinessValidationException("SKU already exists: " + trimmedSku);
            }
            sku = trimmedSku;
        } else {
            sku = skuGeneratorService.generateSku(material.getCode(), request.name(), brand.getCode(), request.sizeLabel());
        }

        BigDecimal costPrice = request.costPrice() != null ? request.costPrice() : BigDecimal.ZERO;
        BigDecimal sellingPrice = request.sellingPrice() != null ? request.sellingPrice() : BigDecimal.ZERO;
        BigDecimal openingStock = request.openingStock() != null ? request.openingStock() : BigDecimal.ZERO;
        BigDecimal minStockAlert = request.minStockAlert() != null ? request.minStockAlert() : BigDecimal.ZERO;
        Boolean isActive = request.isActive() != null ? request.isActive() : true;

        Product product = Product.builder()
                .sku(sku)
                .name(request.name().trim())
                .modelName(request.modelName() != null ? request.modelName().trim() : null)
                .material(material)
                .brand(brand)
                .sizeLabel(request.sizeLabel() != null ? request.sizeLabel().trim() : null)
                .unitType(request.unitType())
                .costPrice(costPrice)
                .sellingPrice(sellingPrice)
                .currentStock(openingStock)
                .minStockAlert(minStockAlert)
                .isActive(isActive)
                .build();

        Product savedProduct = productRepository.save(product);
        log.info("Created product: {} ({}) with initial stock: {}", savedProduct.getName(), savedProduct.getSku(), openingStock);

        if (openingStock.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal totalAmount = openingStock.multiply(costPrice);

            Transaction transaction = Transaction.builder()
                    .type(TransactionType.ADJUSTMENT)
                    .referenceNo("INIT-" + savedProduct.getSku())
                    .partyName("Opening Stock")
                    .notes("Initial opening stock upon product creation")
                    .totalAmount(totalAmount)
                    .transactionDate(OffsetDateTime.now())
                    .build();

            TransactionItem item = TransactionItem.builder()
                    .transaction(transaction)
                    .product(savedProduct)
                    .quantity(openingStock)
                    .unitPrice(costPrice)
                    .historicalCost(costPrice)
                    .subtotal(totalAmount)
                    .build();
            transaction.addItem(item);

            Transaction savedTx = transactionRepository.save(transaction);

            StockLedger ledger = StockLedger.builder()
                    .transaction(savedTx)
                    .product(savedProduct)
                    .changeType(TransactionType.ADJUSTMENT)
                    .quantityDelta(openingStock)
                    .balanceAfter(openingStock)
                    .reason("Initial opening stock")
                    .build();
            stockLedgerRepository.save(ledger);
        }

        return mapToResponseDto(savedProduct);
    }

    @Transactional(rollbackFor = Exception.class)
    public ProductDto.ProductResponseDto patchProduct(UUID id, ProductDto.UpdateProductRequest request) {
        Product product = findProductById(id);

        if (request.name() != null && !request.name().trim().isEmpty()) {
            product.setName(request.name().trim());
        }
        if (request.modelName() != null) {
            product.setModelName(request.modelName().trim());
        }
        if (request.materialId() != null || (request.materialName() != null && !request.materialName().trim().isEmpty())) {
            Material material = skuGeneratorService.resolveOrCreateMaterial(request.materialName(), request.materialId());
            product.setMaterial(material);
        }
        if (request.brandId() != null || (request.brandName() != null && !request.brandName().trim().isEmpty())) {
            Brand brand = skuGeneratorService.resolveOrCreateBrand(request.brandName(), request.brandId());
            product.setBrand(brand);
        }
        if (request.sizeLabel() != null) {
            product.setSizeLabel(request.sizeLabel().trim());
        }
        if (request.unitType() != null) {
            product.setUnitType(request.unitType());
        }
        if (request.costPrice() != null) {
            if (request.costPrice().compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessValidationException("Cost price cannot be negative");
            }
            product.setCostPrice(request.costPrice());
        }
        if (request.sellingPrice() != null) {
            if (request.sellingPrice().compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessValidationException("Selling price cannot be negative");
            }
            product.setSellingPrice(request.sellingPrice());
        }
        if (request.minStockAlert() != null) {
            if (request.minStockAlert().compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessValidationException("Min stock alert cannot be negative");
            }
            product.setMinStockAlert(request.minStockAlert());
        }
        if (request.isActive() != null) {
            product.setIsActive(request.isActive());
        }

        Product updated = productRepository.save(product);
        log.info("Updated product: {} (ID: {})", updated.getName(), updated.getId());
        return mapToResponseDto(updated);
    }

    public ProductDto.ProductResponseDto mapToResponseDto(Product product) {
        String materialName = product.getMaterial() != null ? product.getMaterial().getName() : null;
        String brandName = product.getBrand() != null ? product.getBrand().getName() : null;

        return new ProductDto.ProductResponseDto(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getModelName(),
                materialName,
                brandName,
                product.getSizeLabel(),
                product.getUnitType(),
                product.getCostPrice(),
                product.getSellingPrice(),
                product.getCurrentStock(),
                product.getMinStockAlert(),
                product.getIsActive(),
                product.getVersion(),
                product.getCreatedAt(),
                product.getUpdatedAt()
        );
    }
}
