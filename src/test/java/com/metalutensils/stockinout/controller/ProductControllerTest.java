package com.metalutensils.stockinout.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.metalutensils.stockinout.dto.ProductDto;
import com.metalutensils.stockinout.entity.UnitType;
import com.metalutensils.stockinout.exception.GlobalExceptionHandler;
import com.metalutensils.stockinout.service.ProductService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ProductController.class)
@Import(GlobalExceptionHandler.class)
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProductService productService;

    @Test
    @DisplayName("GET /api/v1/products returns list of products")
    void shouldReturnProductsList() throws Exception {
        UUID id = UUID.randomUUID();
        ProductDto.ProductResponseDto dto = new ProductDto.ProductResponseDto(
                id, "SS-KADHAI-PRE-24CM", "Deep Kadhai", "Deluxe",
                "Stainless Steel", "Prestige",
                "24cm", UnitType.PCS, new BigDecimal("400.00"), new BigDecimal("600.00"),
                new BigDecimal("10.000"), new BigDecimal("2.000"), true, 0L,
                OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(productService.getProducts(any(), any(), any(), any())).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sku").value("SS-KADHAI-PRE-24CM"))
                .andExpect(jsonPath("$[0].name").value("Deep Kadhai"))
                .andExpect(jsonPath("$[0].materialName").value("Stainless Steel"))
                .andExpect(jsonPath("$[0].brandName").value("Prestige"));
    }

    @Test
    @DisplayName("POST /api/v1/products creates product and returns HTTP 201")
    void shouldCreateProduct() throws Exception {
        UUID id = UUID.randomUUID();
        ProductDto.ProductResponseDto dto = new ProductDto.ProductResponseDto(
                id, "BRS-THALI-HAW-STD", "Brass Thali", null,
                "Brass", "Hawkins", "Standard", UnitType.PCS,
                new BigDecimal("500.00"), new BigDecimal("750.00"),
                new BigDecimal("5.000"), new BigDecimal("1.000"), true, 0L,
                OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(productService.createProduct(any())).thenReturn(dto);

        ProductDto.CreateProductRequest request = new ProductDto.CreateProductRequest(
                null, "Brass Thali", null, "Brass", null,
                "Hawkins", null, "Standard", UnitType.PCS,
                new BigDecimal("500.00"), new BigDecimal("750.00"),
                new BigDecimal("5.000"), new BigDecimal("1.000"), true
        );

        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("BRS-THALI-HAW-STD"))
                .andExpect(jsonPath("$.materialName").value("Brass"))
                .andExpect(jsonPath("$.brandName").value("Hawkins"));
    }

    @Test
    @DisplayName("POST /api/v1/products accepts snake_case incoming JSON keys via @JsonAlias")
    void shouldAcceptSnakeCaseIncomingJson() throws Exception {
        UUID id = UUID.randomUUID();
        ProductDto.ProductResponseDto dto = new ProductDto.ProductResponseDto(
                id, "BRS-KADAI-HAW-STD", "Brass Kadai", "Model X",
                "Brass", "Hawkins", "Standard", UnitType.PCS,
                new BigDecimal("300.00"), new BigDecimal("500.00"),
                new BigDecimal("10.000"), new BigDecimal("2.000"), true, 0L,
                OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(productService.createProduct(any())).thenReturn(dto);

        String snakeCaseJson = """
                {
                    "name": "Brass Kadai",
                    "model_name": "Model X",
                    "material_name": "Brass",
                    "brand_name": "Hawkins",
                    "size_label": "Standard",
                    "unit_type": "PCS",
                    "cost_price": 300.00,
                    "selling_price": 500.00,
                    "opening_stock": 10.000,
                    "min_stock_alert": 2.000,
                    "is_active": true
                }
                """;

        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(snakeCaseJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("BRS-KADAI-HAW-STD"))
                .andExpect(jsonPath("$.materialName").value("Brass"));
    }

    @Test
    @DisplayName("POST /api/v1/products returns HTTP 400 when validation fails")
    void shouldReturn400WhenNameIsBlank() throws Exception {
        ProductDto.CreateProductRequest request = new ProductDto.CreateProductRequest(
                null, "", null, "Brass", null,
                "Hawkins", null, "Standard", UnitType.PCS,
                new BigDecimal("500.00"), new BigDecimal("750.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, true
        );

        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    @DisplayName("PUT /api/v1/products/{id} updates product and returns HTTP 200")
    void shouldUpdateProductViaPut() throws Exception {
        UUID id = UUID.randomUUID();
        ProductDto.ProductResponseDto dto = new ProductDto.ProductResponseDto(
                id, "BRS-THALI-HAW-STD", "Brass Thali Updated", null,
                "Brass", "Hawkins", "Standard", UnitType.PCS,
                new BigDecimal("550.00"), new BigDecimal("800.00"),
                new BigDecimal("5.000"), new BigDecimal("1.000"), true, 1L,
                OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(productService.patchProduct(any(), any())).thenReturn(dto);

        ProductDto.UpdateProductRequest request = new ProductDto.UpdateProductRequest();
        request.setName("Brass Thali Updated");
        request.setSellingPrice(new BigDecimal("800.00"));

        mockMvc.perform(put("/api/v1/products/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.name").value("Brass Thali Updated"))
                .andExpect(jsonPath("$.sellingPrice").value(800.00));
    }

    @Test
    @DisplayName("PATCH /api/v1/products/{id} updates product and returns HTTP 200")
    void shouldUpdateProductViaPatch() throws Exception {
        UUID id = UUID.randomUUID();
        ProductDto.ProductResponseDto dto = new ProductDto.ProductResponseDto(
                id, "BRS-THALI-HAW-STD", "Brass Thali Patched", null,
                "Brass", "Hawkins", "Standard", UnitType.PCS,
                new BigDecimal("500.00"), new BigDecimal("750.00"),
                new BigDecimal("5.000"), new BigDecimal("1.000"), true, 1L,
                OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(productService.patchProduct(any(), any())).thenReturn(dto);

        ProductDto.UpdateProductRequest request = new ProductDto.UpdateProductRequest();
        request.setName("Brass Thali Patched");

        mockMvc.perform(patch("/api/v1/products/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.name").value("Brass Thali Patched"));
    }

    @Test
    @DisplayName("GET /api/v1/products/{id} returns product details with HTTP 200")
    void shouldGetProductByIdSuccessfully() throws Exception {
        UUID id = UUID.randomUUID();
        ProductDto.ProductResponseDto dto = new ProductDto.ProductResponseDto(
                id, "SS-KADHAI-PRE-24CM", "Deep Kadhai", "Deluxe",
                "Stainless Steel", "Prestige",
                "24cm", UnitType.PCS, new BigDecimal("400.00"), new BigDecimal("600.00"),
                new BigDecimal("10.000"), new BigDecimal("2.000"), true, 0L,
                OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(productService.getProductById(id)).thenReturn(dto);

        mockMvc.perform(get("/api/v1/products/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.sku").value("SS-KADHAI-PRE-24CM"))
                .andExpect(jsonPath("$.name").value("Deep Kadhai"))
                .andExpect(jsonPath("$.costPrice").value(400.00))
                .andExpect(jsonPath("$.sellingPrice").value(600.00))
                .andExpect(jsonPath("$.currentStock").value(10.000))
                .andExpect(jsonPath("$.minStockAlert").value(2.000))
                .andExpect(jsonPath("$.isActive").value(true));
    }

    @Test
    @DisplayName("GET /api/v1/products/{id} returns HTTP 404 when product not found")
    void shouldReturn404WhenProductNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        when(productService.getProductById(id)).thenThrow(new EntityNotFoundException("Product not found with id: " + id));

        mockMvc.perform(get("/api/v1/products/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Product not found with id: " + id));
    }
}
