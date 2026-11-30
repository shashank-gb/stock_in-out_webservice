package com.metalutensils.stockinout.controller;

import com.metalutensils.stockinout.dto.ProductDto;
import com.metalutensils.stockinout.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @GetMapping
    public ResponseEntity<List<ProductDto.ProductResponseDto>> getProducts(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long materialId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Boolean activeOnly) {
        return ResponseEntity.ok(productService.getProducts(search, materialId, brandId, activeOnly));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductDto.ProductResponseDto> getProductById(@PathVariable UUID id) {
        return ResponseEntity.ok(productService.getProductById(id));
    }

    @PostMapping
    public ResponseEntity<ProductDto.ProductResponseDto> createProduct(
            @Valid @RequestBody ProductDto.CreateProductRequest request) {
        ProductDto.ProductResponseDto created = productService.createProduct(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @RequestMapping(value = "/{id}", method = {RequestMethod.PUT, RequestMethod.PATCH})
    public ResponseEntity<ProductDto.ProductResponseDto> updateProduct(
            @PathVariable UUID id,
            @RequestBody ProductDto.UpdateProductRequest request) {
        return ResponseEntity.ok(productService.patchProduct(id, request));
    }
}
