package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.entity.Brand;
import com.metalutensils.stockinout.entity.Material;
import com.metalutensils.stockinout.repository.BrandRepository;
import com.metalutensils.stockinout.repository.MaterialRepository;
import com.metalutensils.stockinout.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SkuGeneratorServiceTest {

    @Mock
    private MaterialRepository materialRepository;

    @Mock
    private BrandRepository brandRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private SkuGeneratorService skuGeneratorService;

    @Test
    @DisplayName("Auto-creates Material with clean code when not existing")
    void shouldAutoCreateMaterialWhenNotExisting() {
        when(materialRepository.findByNameIgnoreCase("Stainless Steel")).thenReturn(Optional.empty());
        when(materialRepository.existsByCodeIgnoreCase("SS")).thenReturn(false);
        when(materialRepository.save(any(Material.class))).thenAnswer(i -> {
            Material m = i.getArgument(0);
            m.setId(1L);
            return m;
        });

        Material result = skuGeneratorService.resolveOrCreateMaterial("Stainless Steel", null);

        assertThat(result).isNotNull();
        assertThat(result.getName()).isEqualTo("Stainless Steel");
        assertThat(result.getCode()).isEqualTo("SS");
        verify(materialRepository).save(any(Material.class));
    }

    @Test
    @DisplayName("Uses existing Material when found by name")
    void shouldReturnExistingMaterialWhenFound() {
        Material existing = Material.builder().id(2L).name("Brass").code("BRS").build();
        when(materialRepository.findByNameIgnoreCase("Brass")).thenReturn(Optional.of(existing));

        Material result = skuGeneratorService.resolveOrCreateMaterial("Brass", null);

        assertThat(result).isSameAs(existing);
        verify(materialRepository, never()).save(any());
    }

    @Test
    @DisplayName("Generates deterministic SKU and handles collision by appending suffix")
    void shouldGenerateDeterministicSkuWithSuffixOnCollision() {
        // First candidate exists
        when(productRepository.existsBySku("SS-KADHAI-PRE-24CM")).thenReturn(true);
        // Second candidate (-02) is available
        when(productRepository.existsBySku("SS-KADHAI-PRE-24CM-02")).thenReturn(false);

        String sku = skuGeneratorService.generateSku("SS", "Kadhai", "PRE", "24cm");

        assertThat(sku).isEqualTo("SS-KADHAI-PRE-24CM-02");
    }

    @Test
    @DisplayName("Generates clean SKU when no collision occurs")
    void shouldGenerateCleanSkuWhenNoCollision() {
        when(productRepository.existsBySku("BRS-THALI-HAW-STD")).thenReturn(false);

        String sku = skuGeneratorService.generateSku("BRS", "Thali", "HAW", "");

        assertThat(sku).isEqualTo("BRS-THALI-HAW-STD");
    }
}
