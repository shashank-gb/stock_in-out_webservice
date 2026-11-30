package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.ProductDto;
import com.metalutensils.stockinout.entity.*;
import com.metalutensils.stockinout.exception.BusinessValidationException;
import com.metalutensils.stockinout.repository.ProductRepository;
import com.metalutensils.stockinout.repository.StockLedgerRepository;
import com.metalutensils.stockinout.repository.TransactionRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private StockLedgerRepository stockLedgerRepository;

    @Mock
    private SkuGeneratorService skuGeneratorService;

    @InjectMocks
    private ProductService productService;

    private Material material;
    private Brand brand;

    @BeforeEach
    void setUp() {
        material = Material.builder().id(1L).name("Stainless Steel").code("SS").build();
        brand = Brand.builder().id(1L).name("Prestige").code("PRE").build();
    }

    @Test
    @DisplayName("Create Product: Auto-creates opening stock ADJUSTMENT transaction if openingStock > 0")
    void shouldCreateAdjustmentTxWhenOpeningStockIsPositive() {
        when(skuGeneratorService.resolveOrCreateMaterial("Stainless Steel", null)).thenReturn(material);
        when(skuGeneratorService.resolveOrCreateBrand("Prestige", null)).thenReturn(brand);
        when(skuGeneratorService.generateSku("SS", "Kadhai", "PRE", "24cm")).thenReturn("SS-KADHAI-PRE-24CM");

        UUID generatedId = UUID.randomUUID();
        when(productRepository.save(any(Product.class))).thenAnswer(i -> {
            Product p = i.getArgument(0);
            p.setId(generatedId);
            return p;
        });
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction tx = i.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });

        ProductDto.CreateProductRequest request = new ProductDto.CreateProductRequest(
                null,
                "Kadhai",
                "Deluxe",
                "Stainless Steel",
                null,
                "Prestige",
                null,
                "24cm",
                UnitType.PCS,
                new BigDecimal("400.00"),
                new BigDecimal("600.00"),
                new BigDecimal("25.000"), // openingStock
                new BigDecimal("5.000"),
                true
        );

        ProductDto.ProductResponseDto response = productService.createProduct(request);

        assertThat(response).isNotNull();
        assertThat(response.sku()).isEqualTo("SS-KADHAI-PRE-24CM");
        assertThat(response.currentStock()).isEqualByComparingTo("25.000");
        assertThat(response.materialName()).isEqualTo("Stainless Steel");
        assertThat(response.brandName()).isEqualTo("Prestige");

        // Verify that initial transaction and ledger were saved
        verify(transactionRepository).save(any(Transaction.class));
        verify(stockLedgerRepository).save(any(StockLedger.class));
    }

    @Test
    @DisplayName("Create Product: Throws exception when manual SKU already exists")
    void shouldThrowExceptionWhenManualSkuExists() {
        when(skuGeneratorService.resolveOrCreateMaterial(any(), any())).thenReturn(material);
        when(skuGeneratorService.resolveOrCreateBrand(any(), any())).thenReturn(brand);
        when(productRepository.existsBySku("CUSTOM-SKU-123")).thenReturn(true);

        ProductDto.CreateProductRequest request = new ProductDto.CreateProductRequest(
                "CUSTOM-SKU-123",
                "Kadhai",
                null,
                "Stainless Steel",
                null,
                "Prestige",
                null,
                "24cm",
                UnitType.PCS,
                new BigDecimal("400.00"),
                new BigDecimal("600.00"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                true
        );

        assertThatThrownBy(() -> productService.createProduct(request))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("SKU already exists");
    }

    @Test
    @DisplayName("Patch Product: Partial updates and soft-delete toggle")
    void shouldPatchProductFieldsSuccessfully() {
        UUID id = UUID.randomUUID();
        Product product = Product.builder()
                .id(id)
                .sku("SS-POT-PRE-STD")
                .name("Cooking Pot")
                .unitType(UnitType.PCS)
                .costPrice(new BigDecimal("300.00"))
                .sellingPrice(new BigDecimal("450.00"))
                .currentStock(new BigDecimal("10.000"))
                .minStockAlert(new BigDecimal("2.000"))
                .isActive(true)
                .build();

        when(productRepository.findById(id)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

        ProductDto.UpdateProductRequest patchReq = new ProductDto.UpdateProductRequest(
                "Premium Cooking Pot",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new BigDecimal("500.00"), // updated price
                null,
                false // soft delete
        );

        ProductDto.ProductResponseDto patched = productService.patchProduct(id, patchReq);

        assertThat(patched.name()).isEqualTo("Premium Cooking Pot");
        assertThat(patched.sellingPrice()).isEqualByComparingTo("500.00");
        assertThat(patched.isActive()).isFalse();
    }

    @Test
    @DisplayName("GET Products: Passes null searchPattern when search is null or blank")
    void shouldPassNullSearchPatternWhenSearchIsNullOrBlank() {
        when(productRepository.searchProducts(isNull(), any(), any(), any()))
                .thenReturn(List.of());

        productService.getProducts(null, null, null, null);
        verify(productRepository).searchProducts(isNull(), isNull(), isNull(), isNull());

        productService.getProducts("   ", null, null, null);
        verify(productRepository, times(2)).searchProducts(isNull(), isNull(), isNull(), isNull());
    }

    @Test
    @DisplayName("GET Products: Prepares trimmed lowercase wildcard searchPattern")
    void shouldPrepareTrimmedLowercaseSearchPatternForProducts() {
        when(productRepository.searchProducts(eq("%kadhai%"), any(), any(), any()))
                .thenReturn(List.of());

        productService.getProducts("  Kadhai  ", null, null, null);
        verify(productRepository).searchProducts(eq("%kadhai%"), isNull(), isNull(), isNull());
    }

    @Test
    @DisplayName("GET Product: Fetches single product successfully")
    void shouldGetProductByIdSuccessfully() {
        UUID id = UUID.randomUUID();
        Product product = Product.builder()
                .id(id)
                .sku("SS-POT-PRE-STD")
                .name("Cooking Pot")
                .material(material)
                .brand(brand)
                .unitType(UnitType.PCS)
                .costPrice(new BigDecimal("300.00"))
                .sellingPrice(new BigDecimal("450.00"))
                .currentStock(new BigDecimal("10.000"))
                .minStockAlert(new BigDecimal("2.000"))
                .isActive(true)
                .build();

        when(productRepository.findById(id)).thenReturn(Optional.of(product));

        ProductDto.ProductResponseDto result = productService.getProductById(id);

        assertThat(result.id()).isEqualTo(id);
        assertThat(result.name()).isEqualTo("Cooking Pot");
        assertThat(result.materialName()).isEqualTo("Stainless Steel");
        assertThat(result.brandName()).isEqualTo("Prestige");
        assertThat(result.currentStock()).isEqualByComparingTo("10.000");
    }

    @Test
    @DisplayName("GET Product: Throws EntityNotFoundException when product does not exist")
    void shouldThrowEntityNotFoundWhenProductDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(productRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProductById(id))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining("Product not found with id: " + id);
    }

    @Test
    @DisplayName("UPDATE Product: Updates all pricing & metadata fields resolving material/brand without altering currentStock")
    void shouldUpdateAllFieldsResolvingMaterialAndBrandWithoutAlteringCurrentStock() {
        UUID id = UUID.randomUUID();
        Product product = Product.builder()
                .id(id)
                .sku("SS-POT-PRE-STD")
                .name("Old Pot")
                .modelName("Old Model")
                .material(material)
                .brand(brand)
                .sizeLabel("Small")
                .unitType(UnitType.PCS)
                .costPrice(new BigDecimal("300.00"))
                .sellingPrice(new BigDecimal("450.00"))
                .currentStock(new BigDecimal("15.500"))
                .minStockAlert(new BigDecimal("2.000"))
                .isActive(true)
                .build();

        Material brassMaterial = Material.builder().id(2L).name("Brass").code("BRS").build();
        Brand hawkinsBrand = Brand.builder().id(2L).name("Hawkins").code("HAW").build();

        when(productRepository.findById(id)).thenReturn(Optional.of(product));
        when(skuGeneratorService.resolveOrCreateMaterial("Brass", null)).thenReturn(brassMaterial);
        when(skuGeneratorService.resolveOrCreateBrand("Hawkins", null)).thenReturn(hawkinsBrand);
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

        ProductDto.UpdateProductRequest updateReq = ProductDto.UpdateProductRequest.builder()
                .name("New Brass Handi")
                .modelName("Handi Pro")
                .materialName("Brass")
                .brandName("Hawkins")
                .sizeLabel("Medium")
                .unitType(UnitType.KG)
                .costPrice(new BigDecimal("500.00"))
                .sellingPrice(new BigDecimal("750.00"))
                .minStockAlert(new BigDecimal("4.000"))
                .isActive(false)
                .build();

        ProductDto.ProductResponseDto result = productService.patchProduct(id, updateReq);

        assertThat(result.name()).isEqualTo("New Brass Handi");
        assertThat(result.modelName()).isEqualTo("Handi Pro");
        assertThat(result.materialName()).isEqualTo("Brass");
        assertThat(result.brandName()).isEqualTo("Hawkins");
        assertThat(result.sizeLabel()).isEqualTo("Medium");
        assertThat(result.unitType()).isEqualTo(UnitType.KG);
        assertThat(result.costPrice()).isEqualByComparingTo("500.00");
        assertThat(result.sellingPrice()).isEqualByComparingTo("750.00");
        assertThat(result.minStockAlert()).isEqualByComparingTo("4.000");
        assertThat(result.isActive()).isFalse();
        // Crucial invariant: currentStock must NOT be altered
        assertThat(result.currentStock()).isEqualByComparingTo("15.500");
    }
}
