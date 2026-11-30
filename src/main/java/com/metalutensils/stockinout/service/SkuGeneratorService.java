package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.entity.Brand;
import com.metalutensils.stockinout.entity.Material;
import com.metalutensils.stockinout.exception.BusinessValidationException;
import com.metalutensils.stockinout.repository.BrandRepository;
import com.metalutensils.stockinout.repository.MaterialRepository;
import com.metalutensils.stockinout.repository.ProductRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class SkuGeneratorService {

    private final MaterialRepository materialRepository;
    private final BrandRepository brandRepository;
    private final ProductRepository productRepository;

    @Transactional
    public Material resolveOrCreateMaterial(String name, Long id) {
        if (id != null) {
            return materialRepository.findById(id)
                    .orElseThrow(() -> new EntityNotFoundException("Material not found with id: " + id));
        }
        if (name == null || name.trim().isEmpty()) {
            throw new BusinessValidationException("Material name or ID is required");
        }
        String trimmedName = name.trim();
        return materialRepository.findByNameIgnoreCase(trimmedName)
                .orElseGet(() -> {
                    String code = generateUniqueMaterialCode(trimmedName);
                    Material newMaterial = Material.builder()
                            .name(trimmedName)
                            .code(code)
                            .build();
                    log.info("Auto-creating new material: {} with code: {}", trimmedName, code);
                    return materialRepository.save(newMaterial);
                });
    }

    @Transactional
    public Brand resolveOrCreateBrand(String name, Long id) {
        if (id != null) {
            return brandRepository.findById(id)
                    .orElseThrow(() -> new EntityNotFoundException("Brand not found with id: " + id));
        }
        if (name == null || name.trim().isEmpty()) {
            throw new BusinessValidationException("Brand name or ID is required");
        }
        String trimmedName = name.trim();
        return brandRepository.findByNameIgnoreCase(trimmedName)
                .orElseGet(() -> {
                    String code = generateUniqueBrandCode(trimmedName);
                    Brand newBrand = Brand.builder()
                            .name(trimmedName)
                            .code(code)
                            .build();
                    log.info("Auto-creating new brand: {} with code: {}", trimmedName, code);
                    return brandRepository.save(newBrand);
                });
    }

    public String generateSku(String materialCode, String productName, String brandCode, String sizeLabel) {
        String cleanMat = sanitizeForSku(materialCode, 4);
        String cleanName = sanitizeName(productName, 15);
        String cleanBrand = sanitizeForSku(brandCode, 4);
        String cleanSize = sanitizeSize(sizeLabel);

        String baseSku = String.format("%s-%s-%s-%s", cleanMat, cleanName, cleanBrand, cleanSize);

        if (!productRepository.existsBySku(baseSku)) {
            return baseSku;
        }

        int suffix = 2;
        String candidateSku;
        do {
            candidateSku = String.format("%s-%02d", baseSku, suffix++);
        } while (productRepository.existsBySku(candidateSku));

        return candidateSku;
    }

    private String generateUniqueMaterialCode(String name) {
        String baseCode = extractInitialCode(name);
        String code = baseCode;
        int counter = 2;
        while (materialRepository.existsByCodeIgnoreCase(code)) {
            code = baseCode + counter++;
        }
        return code;
    }

    private String generateUniqueBrandCode(String name) {
        String baseCode = extractInitialCode(name);
        String code = baseCode;
        int counter = 2;
        while (brandRepository.existsByCodeIgnoreCase(code)) {
            code = baseCode + counter++;
        }
        return code;
    }

    private String extractInitialCode(String text) {
        String[] words = text.trim().split("\\s+");
        if (words.length > 1) {
            StringBuilder sb = new StringBuilder();
            for (String word : words) {
                String cleaned = word.replaceAll("[^a-zA-Z0-9]", "");
                if (!cleaned.isEmpty()) {
                    sb.append(cleaned.charAt(0));
                }
            }
            if (sb.length() >= 2) {
                return sb.substring(0, Math.min(sb.length(), 4)).toUpperCase(Locale.ROOT);
            }
        }
        String singleCleaned = text.replaceAll("[^a-zA-Z0-9]", "").toUpperCase(Locale.ROOT);
        if (singleCleaned.length() <= 3) {
            return singleCleaned.isEmpty() ? "GEN" : singleCleaned;
        }
        return singleCleaned.substring(0, 3);
    }

    private String sanitizeForSku(String input, int maxLen) {
        if (input == null || input.isBlank()) return "GEN";
        String cleaned = input.replaceAll("[^a-zA-Z0-9]", "").toUpperCase(Locale.ROOT);
        return cleaned.substring(0, Math.min(cleaned.length(), maxLen));
    }

    private String sanitizeName(String input, int maxLen) {
        if (input == null || input.isBlank()) return "ITEM";
        String cleaned = input.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "-");
        if (cleaned.startsWith("-")) cleaned = cleaned.substring(1);
        if (cleaned.endsWith("-")) cleaned = cleaned.substring(0, cleaned.length() - 1);
        return cleaned.substring(0, Math.min(cleaned.length(), maxLen));
    }

    private String sanitizeSize(String input) {
        if (input == null || input.isBlank()) return "STD";
        String cleaned = input.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "");
        return cleaned.isEmpty() ? "STD" : cleaned;
    }
}
